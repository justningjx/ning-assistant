import contextlib, io, json, os, sys, tempfile, unittest
from unittest import mock
sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

from ning.assistant import Assistant, default_assistant, load_assistant
from ning.providers import (PROVIDERS, ChatClient, ConfigStore, auth_header,
                            clean_key, friendly_error, pref_key)
from ning.stt import (pick_provider, endpoint, build_multipart,
                      gemini_body, parse_transcript, STT_MODELS)
from ning.memory import Memory, MAIN
from ning.agent import (run_agent, system_prompt, parse_options, parse_tool,
                        strip_protocol, looks_like_tool_call)
from ning import tools as toolmod
from ning.briefing import generate_briefing
from ning.ideas import (IdeasStore, generate_ideas,
                        idea_to_side_chat, idea_to_goal)
from ning.connectors import CONNECTORS, by_name, connector_search, connector_open
from ning import cli


def mock_assistant():
    return Assistant(provider="mock", model="demo")


class TestAssistant(unittest.TestCase):
    def test_single_xiaobai_fixed_personality(self):
        a = default_assistant()
        self.assertEqual(a.name, "小白")
        self.assertIn("温暖", a.personality)
        self.assertIn(a.provider, PROVIDERS)
        # 配置里写别的名字/性格也不生效
        b = Assistant.from_dict({"name": "别人", "personality": "冷淡",
                                 "provider": "groq", "model": ""})
        self.assertEqual(b.name, "小白")
        self.assertEqual(b.personality, a.personality)
        self.assertEqual(b.model, PROVIDERS["groq"].models[0])

    def test_provider_model_selectable_from_free_presets(self):
        for pid, p in PROVIDERS.items():
            a = Assistant(provider=pid, model="")
            self.assertEqual(a.model, p.models[0])
        with self.assertRaises(ValueError):
            Assistant(provider="不存在的服务商")

    def test_env_and_config_resolution(self):
        with tempfile.TemporaryDirectory() as d:
            cfg = os.path.join(d, "assistant.json")
            with open(cfg, "w", encoding="utf-8") as f:
                json.dump({"name": "小白", "provider": "groq",
                           "model": "llama-3.1-8b-instant"}, f)
            a = load_assistant(cfg, env={})
            self.assertEqual((a.provider, a.model),
                             ("groq", "llama-3.1-8b-instant"))
            # 环境变量优先于配置文件；换服务商时旧模型不带过去
            a = load_assistant(cfg, env={"NING_PROVIDER": "mock"})
            self.assertEqual((a.provider, a.model), ("mock", "demo"))
            a = load_assistant(env={"NING_PROVIDER": "ollama",
                                    "NING_MODEL": "qwen2.5:7b"})
            self.assertEqual((a.provider, a.model), ("ollama", "qwen2.5:7b"))


class TestMemory(unittest.TestCase):
    def test_history_and_facts(self):
        with tempfile.TemporaryDirectory() as d:
            m = Memory(os.path.join(d, "m.db"))
            m.add(MAIN, "user", "你好")
            m.add(MAIN, "assistant", "你好呀")
            self.assertEqual(len(m.history(MAIN)), 2)
            self.assertEqual(len(m.history()), 2)  # 默认主聊天
            m.remember("city", "章丘")
            self.assertEqual(m.recall("city"), "章丘")

    def test_side_chats_isolated_and_archivable(self):
        with tempfile.TemporaryDirectory() as d:
            m = Memory(os.path.join(d, "m.db"))
            cid = m.create_side_chat("摄影练习")
            m.add(cid, "user", "侧聊里的话")
            m.add(MAIN, "user", "主聊天的话")
            self.assertEqual([h["content"] for h in m.history(cid)],
                             ["侧聊里的话"])
            self.assertEqual([h["content"] for h in m.history(MAIN)],
                             ["主聊天的话"])
            self.assertEqual([c["title"] for c in m.side_chats()], ["摄影练习"])
            m.rename_conversation(cid, "摄影复盘")
            self.assertEqual(m.conversation(cid)["title"], "摄影复盘")
            m.archive_side_chat(cid)
            self.assertEqual(m.side_chats(), [])
            self.assertEqual(len(m.side_chats(include_archived=True)), 1)
            with self.assertRaises(ValueError):
                m.archive_side_chat(MAIN)
            m.delete_side_chat(cid)
            self.assertIsNone(m.conversation(cid))
            self.assertEqual(m.history(cid), [])

    def test_goals_notes_spaces_resources(self):
        with tempfile.TemporaryDirectory() as d:
            m = Memory(os.path.join(d, "m.db"))
            gid = m.add_goal("学摄影")
            m.goal_progress(gid, "拍了3张")
            self.assertIn("拍了3张", m.goals()[0]["notes"])
            m.goal_done(gid)
            self.assertTrue(m.goals()[0]["done"])
            m.add_note("百脉泉机位")
            self.assertEqual(m.notes(), ["百脉泉机位"])
            sid = m.create_space("章丘宣传", "素材与文案")
            m.add_resource(sid, "古城照片", "photos/gucheng.jpg", kind="file")
            m.add_resource(sid, "参考链接", "https://example.com")
            self.assertEqual(m.spaces()[0]["name"], "章丘宣传")
            self.assertEqual(len(m.resources(sid)), 2)
            self.assertEqual(len(m.resources()), 2)


class TestAgent(unittest.TestCase):
    def test_options_protocol(self):
        self.assertEqual(parse_options("选一个\n[[OPTIONS: 甲 | 乙]]"), ["甲", "乙"])
        self.assertEqual(strip_protocol("你好\n[[OPTIONS: 甲]]"), "你好")

    def test_tool_protocol_and_calc(self):
        name, args = parse_tool('[[TOOL: calc {"expr":"123*456"}]]')
        self.assertEqual(name, "calc")
        self.assertEqual(toolmod.execute(name, args), "123*456 = 56088")

    def test_agent_tool_loop_mock(self):
        with tempfile.TemporaryDirectory() as d:
            m = Memory(os.path.join(d, "m.db"))
            r = run_agent(mock_assistant(), "现在几点", memory=m)
            self.assertEqual(r["tools_used"], ["local_brain"])  # v0.6.9 本机直答
            self.assertTrue(r["reply"])
            self.assertEqual(len(m.history(MAIN)), 2)

    def test_agent_in_side_chat(self):
        with tempfile.TemporaryDirectory() as d:
            m = Memory(os.path.join(d, "m.db"))
            cid = m.create_side_chat("摄影练习")
            r = run_agent(mock_assistant(), "123*456", memory=m,
                          conversation_id=cid)
            self.assertEqual(r["tools_used"], ["local_brain"])  # v0.6.9 本机直答
            self.assertIn("56088", r["reply"])
            self.assertEqual(m.history(MAIN), [])
            self.assertEqual(len(m.history(cid)), 2)
            self.assertIn("摄影练习", system_prompt(mock_assistant(), m, cid))

    def test_remember_and_facts_in_prompt(self):
        with tempfile.TemporaryDirectory() as d:
            m = Memory(os.path.join(d, "m.db"))
            r = run_agent(mock_assistant(), "记住我喜欢喝茶", memory=m)
            self.assertEqual(r["tools_used"], ["local_brain"])  # v0.6.9 本机直答
            self.assertIn("我喜欢喝茶", m.facts())
            self.assertIn("我喜欢喝茶", system_prompt(mock_assistant(), m))

    def test_briefing_mock(self):
        out = generate_briefing(mock_assistant(), city="不存在的城市xyz")
        self.assertTrue(out)


class TestIdeasFeed(unittest.TestCase):
    def test_generate_ideas_mock(self):
        with tempfile.TemporaryDirectory() as d:
            m = Memory(os.path.join(d, "m.db"))
            m.add_goal("学摄影")
            ideas = generate_ideas(mock_assistant(), memory=m)
            self.assertEqual(len(ideas), 4)
            self.assertTrue(all(i.title and i.desc for i in ideas))

    def test_store_persistence_and_status(self):
        with tempfile.TemporaryDirectory() as d:
            path = os.path.join(d, "ideas.json")
            s = IdeasStore(path)
            idea = s.add_idea("晨间摄影练习", "每天拍一组")
            s.set_idea_status(idea.id, "fav")
            s.add_feed("🌅", "晨间简报已生成", "摘要")
            s2 = IdeasStore(path)
            self.assertEqual(len(s2.ideas), 1)
            self.assertEqual(s2.ideas[0].status, "fav")
            self.assertEqual(s2.feed[0].title, "晨间简报已生成")
            with self.assertRaises(KeyError):
                s2.set_idea_status("不存在", "fav")

    def test_idea_to_side_chat_and_goal(self):
        with tempfile.TemporaryDirectory() as d:
            m = Memory(os.path.join(d, "m.db"))
            idea = generate_ideas(mock_assistant())[0]
            cid = idea_to_side_chat(idea, m)
            self.assertEqual(m.conversation(cid)["title"], idea.title)
            self.assertIn(idea.title, m.history(cid)[0]["content"])
            gid = idea_to_goal(idea, m)
            self.assertEqual(m.goals()[0]["id"], gid)


class TestConnectors(unittest.TestCase):
    def test_categorized_services(self):
        # v0.7.3 分类版：65 个国内常用（设备类 5 个只在手机端）
        self.assertEqual(len(CONNECTORS), 65)
        for name in ("微信", "淘宝", "京东", "美团", "支付宝",
                     "小红书", "抖音", "快手", "微博", "汽水音乐",
                     "高德地图", "百度地图", "铁路12306", "携程旅行", "滴滴出行",
                     "拼多多", "哔哩哔哩", "知乎", "网易云音乐", "QQ音乐"):
            self.assertIsNotNone(by_name(name), name)
        from ning.connectors import CATEGORIES, in_category
        self.assertEqual(CATEGORIES[0], "来自你的设备")  # 设备置顶
        self.assertTrue(in_category("精选"))
        for cat in CATEGORIES[2:]:
            self.assertTrue(in_category(cat), cat)

    def test_search_links_official(self):
        self.assertIn("s.taobao.com", connector_search("淘宝", "章丘铁锅"))
        self.assertIn("search.jd.com", connector_search("京东", "手表"))
        self.assertIn("xiaohongshu.com", connector_search("小红书", "故宫雪"))
        self.assertIn("没有这个连接器", connector_search("不存在的平台", "x"))

    def test_open_link(self):
        self.assertIn("weibo.com", connector_open("微博"))


class TestCli(unittest.TestCase):
    def run_cli(self, argv, env):
        out = io.StringIO()
        with mock.patch.dict(os.environ, env, clear=False):
            with contextlib.redirect_stdout(out):
                cli.main(argv)
        return out.getvalue()

    def test_cli_flow_mock(self):
        with tempfile.TemporaryDirectory() as d:
            env = {"NING_MEMORY": os.path.join(d, "m.db"),
                   "NING_IDEAS": os.path.join(d, "ideas.json"),
                   "NING_PROVIDER": "", "NING_MODEL": "",
                   "NING_ASSISTANT": ""}
            out = self.run_cli(["--provider", "mock", "chat", "现在几点"], env)
            self.assertIn("小白", out)
            out = self.run_cli(["side-chats", "摄影练习"], env)
            self.assertIn("摄影练习", out)
            out = self.run_cli(["side-chats"], env)
            self.assertIn("摄影练习", out)
            out = self.run_cli(["ideas", "--provider", "mock"], env)
            self.assertIn("晨间摄影练习", out)
            out = self.run_cli(["feed", "--add", "测试动态", "--body", "正文"], env)
            self.assertIn("测试动态", out)
            out = self.run_cli(["connectors"], env)
            self.assertIn("淘宝", out)
            self.assertIn("汽水音乐", out)
            out = self.run_cli(["goals", "学摄影"], env)
            self.assertIn("学摄影", out)



class TestTtsVoice(unittest.TestCase):
    def test_split_sentences(self):
        from ning.tts import split_sentences
        self.assertEqual(split_sentences("你好，我是小白。今天天气不错！要出门吗？"),
                         ["你好，我是小白。","今天天气不错！","要出门吗？"])
        self.assertEqual(split_sentences(""), [])
        self.assertEqual(split_sentences("null"), [])
        long = "这是一句很长的话，"*10 + "结束。"
        parts = split_sentences(long)
        self.assertTrue(all(len(x) <= 95 for x in parts))
        self.assertGreater(len(parts), 1)
    def test_clean_for_speech(self):
        from ning.tts import clean_for_speech
        out = clean_for_speech("**你好**，看 https://example.com/a 好吗？😊")
        self.assertNotIn("*", out); self.assertNotIn("http", out); self.assertIn("链接", out)
    def test_build_request(self):
        from ning.tts import build_request, MODEL
        r = build_request("你好", voice="claire", speed=3.0)
        self.assertEqual(r["model"], MODEL)
        self.assertEqual(r["voice"], MODEL+":claire")
        self.assertEqual(r["response_format"], "mp3")
        self.assertEqual(r["speed"], 2.0)
        self.assertEqual(build_request("你好", voice="不存在")["voice"], MODEL+":claire")
    def test_channel_fallback_logic(self):
        from ning.tts import pick_channel, diagnostic
        self.assertEqual(pick_channel(True, True), "system")   # 自带引擎优先
        self.assertEqual(pick_channel(False, True), "system")
        self.assertEqual(pick_channel(True, False), "cloud")   # 华为机无系统中文朗读云端兜底
        self.assertEqual(pick_channel(False, False), "none")
        self.assertIn("中文语音包", diagnostic(False, False))
        self.assertIn("兜底", diagnostic(True, False))
        self.assertIn("自带语音引擎", diagnostic(True, True))
    def test_voice_loop_never_hangs(self):
        from ning.tts import VoiceLoop
        loop = VoiceLoop()
        loop.on_heard("你能说话吗")
        self.assertEqual(loop.reply_or_fallback("你能说话吗", ""), "我听到了，你说的是：你能说话吗。")
        self.assertEqual(loop.reply_or_fallback("x", " 能呀 "), "能呀")
        self.assertTrue(loop.speak("能呀", lambda t: True))
        self.assertEqual(loop.state, "listening")
        def boom(t): raise RuntimeError("tts down")
        self.assertFalse(loop.speak("能呀", boom))
        self.assertEqual(loop.state, "listening")  # 失败也回到聆听，不挂死
        loop.barge_in(); self.assertEqual(loop.state, "listening")

if __name__ == "__main__":
    unittest.main()


class TestKeyConfig(unittest.TestCase):
    def test_catalog_complete(self):
        self.assertEqual(set(PROVIDERS), {"gemini", "groq", "openrouter",
                                          "siliconflow", "zhipu", "modelscope",
                                          "dashscope", "ark", "qianfan",
                                          "hunyuan", "ollama", "mock"})
        sf = PROVIDERS["siliconflow"].models
        for m in ("Qwen/Qwen2.5-7B-Instruct", "Qwen/Qwen3-8B",
                  "THUDM/glm-4-9b-chat",
                  "deepseek-ai/DeepSeek-R1-Distill-Qwen-7B"):
            self.assertIn(m, sf)
        self.assertTrue(all(m.endswith(":free")
                            for m in PROVIDERS["openrouter"].models))
        for p in PROVIDERS.values():
            self.assertTrue(p.models, p.id)

    def test_clean_key_and_header_mapping(self):
        self.assertEqual(clean_key("  sk-abc \n"), "sk-abc")
        self.assertEqual(clean_key("Bearer sk-abc"), "sk-abc")
        self.assertEqual(clean_key('"sk-abc"'), "sk-abc")
        self.assertEqual(clean_key("sk-a b\tc"), "sk-abc")
        self.assertEqual(pref_key("siliconflow"), "key_siliconflow")
        self.assertEqual(auth_header(" Bearer sk-x "), "Bearer sk-x")
        # 保存端 pref_key 与请求头不重复 Bearer
        c = ChatClient("siliconflow", "Qwen/Qwen2.5-7B-Instruct",
                       api_key="Bearer sk-test")
        self.assertEqual(c.api_key, "sk-test")
        self.assertEqual(auth_header(c.api_key), "Bearer sk-test")

    def test_friendly_errors(self):
        self.assertIn("Key 无效", friendly_error("硅基流动", 401, "Token is invalid"))
        self.assertIn("模型不存在", friendly_error("Groq", 404))
        self.assertIn("限流", friendly_error("Gemini", 429))


class TestStt(unittest.TestCase):
    def test_pick_provider(self):
        keys = {"siliconflow": "sk-a", "groq": "gsk-b"}
        self.assertEqual(pick_provider("groq", keys), "groq")
        self.assertEqual(pick_provider("openrouter", keys), "siliconflow")
        self.assertEqual(pick_provider("mock", {"gemini": "k"}), "gemini")
        self.assertIsNone(pick_provider("mock", {}))
        self.assertIsNone(pick_provider("siliconflow", {"siliconflow": "  "}))

    def test_endpoints_and_models(self):
        self.assertEqual(endpoint("siliconflow"),
                         "https://api.siliconflow.cn/v1/audio/transcriptions")
        self.assertEqual(endpoint("groq"),
                         "https://api.groq.com/openai/v1/audio/transcriptions")
        self.assertEqual(STT_MODELS["siliconflow"], "FunAudioLLM/SenseVoiceSmall")
        self.assertEqual(STT_MODELS["groq"], "whisper-large-v3-turbo")

    def test_multipart_construction(self):
        body, ctype = build_multipart("siliconflow", b"AUDIOBYTES", "BOUND")
        self.assertIn("multipart/form-data; boundary=BOUND", ctype)
        self.assertIn(b'name="model"', body)
        self.assertIn(b"FunAudioLLM/SenseVoiceSmall", body)
        self.assertIn(b'filename="voice.m4a"', body)
        self.assertIn(b"AUDIOBYTES", body)
        self.assertTrue(body.endswith(b"--BOUND--\r\n"))
        gbody, _ = build_multipart("groq", b"X" * 10, "B")
        self.assertIn(b"whisper-large-v3-turbo", gbody)
        self.assertIn(b'name="language"', gbody)

    def test_gemini_body_and_parse(self):
        body = gemini_body(b"abc")
        part = body["contents"][0]["parts"][1]["inline_data"]
        self.assertEqual(part["mime_type"], "audio/mp4")
        self.assertEqual(part["data"], "YWJj")
        payload = {"candidates": [{"content": {"parts": [{"text": "你好"}]}}]}
        self.assertEqual(parse_transcript("gemini", payload), "你好")
        self.assertEqual(parse_transcript("siliconflow", {"text": " 章丘天气 "}),
                         "章丘天气")
        self.assertEqual(parse_transcript("groq", {}), "")


class TestConfigPersistence(unittest.TestCase):
    def test_spinner_init_async_callback_does_not_reset_saved_model(self):
        # 复现真机 bug：保存值 DeepSeek-R1，重开设置页异步回调曾把界面重置成 Qwen
        data = {"provider": "siliconflow",
                "model": "deepseek-ai/DeepSeek-R1-Distill-Qwen-7B"}
        cfg = ConfigStore(data)
        # 初始化期间的异步回调（旧 bug 的重置路径）必须被忽略
        cfg.on_provider_selected("siliconflow")
        cfg.on_model_selected("siliconflow", "Qwen/Qwen2.5-7B-Instruct")
        self.assertEqual(cfg.model(), "deepseek-ai/DeepSeek-R1-Distill-Qwen-7B")
        cfg.finish_init()
        cfg.on_provider_selected("siliconflow")  # 迟到的重复回调也不得重置
        self.assertEqual(cfg.model(), "deepseek-ai/DeepSeek-R1-Distill-Qwen-7B")

    def test_select_saves_immediately_and_single_source(self):
        cfg = ConfigStore({"provider": "siliconflow",
                           "model": "deepseek-ai/DeepSeek-R1-Distill-Qwen-7B"})
        cfg.finish_init()
        cfg.on_model_selected("siliconflow", "Qwen/Qwen2.5-7B-Instruct")
        self.assertEqual(cfg.model(), "Qwen/Qwen2.5-7B-Instruct")
        cfg.on_provider_selected("groq")
        self.assertEqual((cfg.provider_id(), cfg.model()),
                         ("groq", PROVIDERS["groq"].models[0]))
        cfg.save_key("siliconflow", " Bearer sk-xvjd\n")
        self.assertEqual(cfg.api_key("siliconflow"), "sk-xvjd")
        self.assertEqual(cfg.data[pref_key("siliconflow")], "sk-xvjd")

    def test_stale_model_callback_ignored(self):
        cfg = ConfigStore({"provider": "siliconflow",
                           "model": "Qwen/Qwen2.5-7B-Instruct"})
        cfg.finish_init()
        cfg.on_model_selected("groq", "llama-3.3-70b-versatile")  # 过期回调
        self.assertEqual(cfg.model(), "Qwen/Qwen2.5-7B-Instruct")

    def test_timeout_friendly_error(self):
        self.assertIn("超时", friendly_error("硅基流动", 504))

class TestDomesticProviders(unittest.TestCase):
    def test_domestic_free_catalog(self):
        expect = {
            "zhipu": ("https://open.bigmodel.cn/api/paas/v4", "glm-4.7-flash"),
            "modelscope": ("https://api-inference.modelscope.cn/v1", "Qwen/Qwen3-8B"),
            "dashscope": ("https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-turbo"),
            "ark": ("https://ark.cn-beijing.volces.com/api/v3", "doubao-seed-2.0-lite"),
            "qianfan": ("https://qianfan.baidubce.com/v2", "ernie-speed-8k"),
            "hunyuan": ("https://api.hunyuan.cloud.tencent.com/v1", "hunyuan-lite"),
        }
        for pid, (base, model) in expect.items():
            p = PROVIDERS[pid]
            self.assertEqual(p.base_url, base, pid)
            self.assertIn(model, p.models, pid)
            self.assertTrue(p.key_url.startswith("https://"), pid)
            self.assertTrue(p.free_note, pid)
            cfg = ConfigStore({"provider": pid, "model": model})
            self.assertEqual(cfg.model(), model)


class TestToolCallParsing(unittest.TestCase):
    """工具调用泄漏修复——智谱丢外壳等全格式解析。"""
    def test_screenshot_exact_strings(self):
        self.assertEqual(parse_tool("time {}"), ("time", {}))
        self.assertEqual(parse_tool('weather {"city":"章丘"}'),
                         ("weather", {"city": "章丘"}))
    def test_all_formats(self):
        cases = [
            ('[[TOOL: weather {"city":"章丘"}]]', ("weather", {"city": "章丘"})),
            ('[[TOOL: remind {"minutes":10,"text":"喝水"}]]',
             ("remind", {"minutes": 10, "text": "喝水"})),
            ('<tool_call>{"name":"weather","arguments":{"city":"济南"}}</tool_call>',
             ("weather", {"city": "济南"})),
            ('<tool_call>weather {"city":"济南"}</tool_call>',
             ("weather", {"city": "济南"})),
            ('```json\n{"tool":"weather","args":{"city":"北京"}}\n```',
             ("weather", {"city": "北京"})),
            ('{"tool":"calc","args":{"expr":"1+2*3"}}', ("calc", {"expr": "1+2*3"})),
            ('{"name":"time","arguments":{}}', ("time", {})),
            ('{"name":"weather","arguments":"{\\"city\\":\\"上海\\"}"}',
             ("weather", {"city": "上海"})),
            ('weather("章丘")', ("weather", {"city": "章丘"})),
            ('calc(123*456)', ("calc", {"expr": "123*456"})),
            ('weather 章丘', ("weather", {"city": "章丘"})),
            ('search 今天章丘新闻', ("search", {"query": "今天章丘新闻"})),
            ('get_weather {"city":"章丘"}', ("weather", {"city": "章丘"})),
            ("weather {'city':'章丘'}", ("weather", {"city": "章丘"})),
            ('weather {city:"章丘",}', ("weather", {"city": "章丘"})),
            ('我来查一下\nweather {"city":"章丘"}', ("weather", {"city": "章丘"})),
            ('connector_open {"service":"淘宝"}', ("connector_open", {"service": "淘宝"})),
            ('recall {}', ("recall", {})),
        ]
        for text, expected in cases:
            self.assertEqual(parse_tool(text), expected, text)
    def test_no_false_positives(self):
        self.assertIsNone(parse_tool("今天天气不错，适合出门散步。"))
        self.assertIsNone(parse_tool("Search results are shown below."))
        self.assertIsNone(parse_tool("Time is money, as the saying goes."))
    def test_strip_never_leaks(self):
        self.assertEqual(strip_protocol("time {}"), "")
        self.assertEqual(strip_protocol('weather {"city":"章丘"}'), "")
        self.assertEqual(strip_protocol('我来查一下\nweather {"city":"章丘"}'), "我来查一下")
        self.assertEqual(strip_protocol('weather {"ci'), "")   # 流式半截
        self.assertEqual(strip_protocol("weath"), "")
        self.assertEqual(strip_protocol("[[TO"), "")
        self.assertEqual(strip_protocol("章丘现在 2°C，晴。"), "章丘现在 2°C，晴。")
        self.assertTrue(looks_like_tool_call('weather {"city":}'))
    def test_agent_loop_executes_leaked_format(self):
        # 模型吐裸格式 -> 执行工具 -> 自然回答，用户看不到工具语法
        replies = iter(['weather {"city":"章丘"}', "章丘现在晴，2°C。"])
        class FakeClient:
            def chat(self, msgs):
                return next(replies)
        a = mock_assistant()
        a.client = lambda api_keys=None: FakeClient()
        with mock.patch.object(toolmod, "weather", return_value="章丘现在 2°C，晴"):
            r = run_agent(a, "今天天气怎么样")
        self.assertEqual(r["tools_used"], ["weather"])
        self.assertIn("章丘", r["reply"])
        self.assertNotIn("weather", r["reply"])
    def test_system_prompt_has_context_and_strict_format(self):
        sp = system_prompt(mock_assistant())
        self.assertIn("当前上下文", sp)
        self.assertIn("绝对不要只写", sp)
        self.assertIn("search", sp)
    def test_tools_time_recall_search_parse(self):
        self.assertIn("星期", toolmod.execute("time", {}))
        with tempfile.TemporaryDirectory() as d:
            mem = Memory(os.path.join(d, "m.db"))
            mem.remember_fact("用户住在章丘")
            self.assertIn("章丘", toolmod.execute("recall", {}, mem))
        html = ('<a class="result__a" href="//duckduckgo.com/l/?uddg='
                'https%3A%2F%2Fexample.com">标题</a>'
                '<a class="result__snippet">摘要</a>')
        self.assertIn("example.com", toolmod._parse_search_html(html))

class TestNullSpam(unittest.TestCase):
    """硅基流动推理模型 SSE 的 content=null 曾被拼成 null 刷屏。"""
    def test_siliconflow_sse_reasoning_null_content(self):
        from ning.providers import parse_sse_stream
        def chunk(delta, finish=None):
            return "data: " + json.dumps(
                {"id": "chatcmpl-x", "object": "chat.completion.chunk",
                 "model": "deepseek-ai/DeepSeek-R1-Distill-Qwen-7B",
                 "choices": [{"index": 0, "delta": delta,
                              "finish_reason": finish}]}, ensure_ascii=False)
        lines = [": keepalive", ""]
        # 硅基流动推理阶段：reasoning_content 有值、content 为 JSON null
        for t in ["用户问能干什么", "，介绍能力", "，用大白话"]:
            lines.append(chunk({"role": "assistant", "content": None,
                                "reasoning_content": t}))
        # 正文阶段：reasoning_content 变 null
        for t in ["我是小白，", "能查天气、", "联网搜索、记事和设提醒。"]:
            lines.append(chunk({"content": t, "reasoning_content": None}))
        lines.append(chunk({}, finish="stop"))          # finish 块 delta 为空
        lines.append(chunk({"content": None}, finish="stop"))
        lines.append("data: [DONE]")
        full, reasoning, name, args = parse_sse_stream(lines)
        self.assertEqual(full, "我是小白，能查天气、联网搜索、记事和设提醒。")
        self.assertNotIn("null", full)
        self.assertEqual(reasoning, "用户问能干什么，介绍能力，用大白话")
    def test_json_text_null_variants(self):
        from ning.providers import json_text
        self.assertEqual(json_text({"content": None}, "content"), "")
        self.assertEqual(json_text({"content": "null"}, "content"), "")
        self.assertEqual(json_text({}, "content"), "")
        self.assertEqual(json_text(None, "content", "兜底"), "兜底")
        self.assertEqual(json_text({"content": "你好"}, "content"), "你好")
    def test_clean_null_spam_screenshot_scenario(self):
        from ning.providers import clean_null_spam
        polluted = "null" * 300 + "我是小白，能帮你查天气。\n你想让我帮你做什么呢？null"
        self.assertEqual(clean_null_spam(polluted),
                         "我是小白，能帮你查天气。\n你想让我帮你做什么呢？")
        self.assertEqual(clean_null_spam("nullnullnull"), "")
        self.assertEqual(clean_null_spam("null"), "")
        # 正文单个合法英文词 null 保留
        self.assertIn("null", clean_null_spam("编程里 null 表示空值。"))
        # 旧会话历史经 strip_protocol 也干净
        self.assertNotIn("null", strip_protocol("null" * 50 + "你好，我是小白。"))
    def test_system_prompt_capability_plain_chinese(self):
        sp = system_prompt(mock_assistant())
        self.assertIn("介绍能力时", sp)
        self.assertIn("不要展示任何工具语法", sp)
    def test_plain_language_guard(self):
        dirty = ('我能帮你：\n1. 告诉你现在几点（调用`time {}`）\n'
                 '2. 查询天气（调用weather {"city":"城市名"}，比如weather {"city":"章丘"}）\n'
                 '3. 快速计算 undefined undefined')
        out = strip_protocol(dirty)
        self.assertNotIn("weather", out)
        self.assertNotIn("{", out)
        self.assertNotIn("undefined", out)
        self.assertIn("查询天气", out)
        self.assertIn("说人话", system_prompt(mock_assistant()))


class TestChatPersonality(unittest.TestCase):
    """v0.6.0：像朋友聊天的人格、自然演示回复、工具不泄漏。"""
    def test_version_unified(self):
        import ning
        self.assertEqual(ning.__version__, "0.6.9")

    def test_system_prompt_friend_personality(self):
        sp = system_prompt(mock_assistant())
        for key in ("像朋友聊天", "简短自然", "说人话", "接得住上下文",
                    "自然地提起", "追问", "闲聊和办事分清", "直接调用工具",
                    "汇报结果", "下一步", "真需要用户二选一", "出错时",
                    "立刻照做的下一步"):
            self.assertIn(key, sp, key)
        a = mock_assistant()
        self.assertIn("朋友", a.personality)
        self.assertIn("像朋友发消息", a.system_prompt)
        self.assertIn("[[OPTIONS:", a.system_prompt)

    def test_system_prompt_memory_natural_reference(self):
        with tempfile.TemporaryDirectory() as d:
            m = Memory(os.path.join(d, "m.db"))
            m.remember_fact("用户喜欢喝茶")
            sp = system_prompt(mock_assistant(), m)
            self.assertIn("用户喜欢喝茶", sp)
            self.assertIn("像朋友记得一样", sp)
            self.assertIn("不要逐条复述", sp)

    def test_mock_replies_natural_no_demo_label(self):
        client = ChatClient("mock", "demo")
        cases = {
            "你好": "你好呀",
            "你能干什么": "查天气",
            "谢谢你": "不客气",
            "随便聊聊吧": "免费模型",   # 兜底里偶尔一句说明即可
        }
        for text, expect in cases.items():
            out = client.chat([{"role": "user", "content": text}])
            self.assertIn(expect, out, text)
            self.assertNotIn("演示回复", out, text)
            self.assertNotIn("演示模式", out, text)
        # v0.6.9 打招呼走本机小脑直答（不绕云端、无选项），正文不含协议
        r = run_agent(mock_assistant(), "你好")
        self.assertIn("小白", r["reply"])
        self.assertEqual(r["tools_used"], ["local_brain"])
        self.assertNotIn("演示", r["reply"])
        self.assertNotIn("[[", r["reply"])

    def test_mock_tool_result_and_briefing_natural(self):
        client = ChatClient("mock", "demo")
        out = client.chat([{"role": "user",
                            "content": "【工具结果】123*456 = 56088"}])
        self.assertIn("56088", out)
        self.assertNotIn("演示", out)
        self.assertEqual(parse_options(out), ["再查一个", "换个话题"])
        briefing = client.chat([{"role": "user",
                                 "content": "请生成今天的晨间简报"}])
        self.assertIn("晨间简报", briefing)
        self.assertNotIn("演示", briefing)
        import re as _re
        self.assertIsNone(_re.search(r"[\U0001F000-\U0001FAFF☀-➿]", briefing))

    def test_agent_tool_reply_never_leaks_protocol(self):
        r = run_agent(mock_assistant(), "123*456")
        self.assertEqual(r["tools_used"], ["local_brain"])  # v0.6.9 本机直答
        self.assertIn("56088", r["reply"])
        for leak in ("[[TOOL", "[[OPTIONS", "calc", "null", "演示"):
            self.assertNotIn(leak, r["reply"], leak)
        # 工具语法与选项混排时，正文干净、选项可解析
        dirty = '好啦。\nweather {"city":"章丘"}\n[[OPTIONS: 再查一个 | 换个话题]]'
        self.assertEqual(strip_protocol(dirty), "好啦。")
        self.assertEqual(parse_options(dirty), ["再查一个", "换个话题"])

    def test_tool_result_marker_never_leaks(self):
        # v0.6.2 真机泄漏回归：模型把【工具结果】原样吐回
        dirty = "【工具结果】济南章丘今天小雨，气温 12°C 到 4°C，北风 3级，空气质量良。"
        out = strip_protocol(dirty)
        self.assertNotIn("工具结果", out)
        self.assertNotIn("【", out)
        self.assertIn("章丘今天小雨", out)
        self.assertNotIn("系统", strip_protocol("【系统】你刚才输出的是工具语法"))
        self.assertEqual(strip_protocol("工具结果：123*456 = 56088"), "123*456 = 56088")


class TestLocalBrain(unittest.TestCase):
    """v0.6.9 本机小脑：短句明确意图直答，复杂/含糊返回 None 走云端。"""
    def setUp(self):
        from datetime import datetime
        from ning.local_brain import try_local_reply
        self.reply = try_local_reply
        self.now = datetime(2026, 12, 25, 17, 30)   # 周五

    def test_greeting_and_identity(self):
        self.assertIn("小白", self.reply("你好", now=self.now))
        self.assertIn("晚上好", self.reply("晚上好", now=self.now))
        self.assertIn("在呢", self.reply("在吗？", now=self.now))
        self.assertIn("不客气", self.reply("谢谢", now=self.now))
        self.assertIn("小白", self.reply("你是谁", now=self.now))
        self.assertIn("查天气", self.reply("你能干什么", now=self.now))

    def test_time_and_date(self):
        self.assertIn("17点30分", self.reply("现在几点", now=self.now))
        self.assertIn("12月25日", self.reply("今天几号", now=self.now))
        self.assertIn("星期五", self.reply("今天星期几", now=self.now))
        self.assertIn("星期六", self.reply("明天星期几", now=self.now))
        self.assertIn("12月27日", self.reply("后天几号", now=self.now))

    def test_calc(self):
        self.assertIn("56088", self.reply("123*456", now=self.now))
        self.assertIn("56088", self.reply("算一下123乘以456", now=self.now))
        self.assertIn("= 14", self.reply("(3+4)*2等于多少", now=self.now))
        self.assertIn("是30", self.reply("200的百分之15是多少", now=self.now))
        self.assertIn("是144", self.reply("12的平方", now=self.now))
        self.assertIn("除数不能是 0", self.reply("10/0", now=self.now))

    def test_unit_convert(self):
        self.assertIn("5000米", self.reply("5公里等于多少米", now=self.now))
        self.assertIn("50公斤", self.reply("100斤是多少公斤", now=self.now))
        self.assertIn("500克", self.reply("一斤等于多少克", now=self.now))
        self.assertIn("212华氏度", self.reply("100摄氏度是多少华氏度", now=self.now))
        self.assertIn("120分钟", self.reply("2小时等于多少分钟", now=self.now))
        self.assertIsNone(self.reply("5公里等于多少公斤", now=self.now))  # 跨类不接

    def test_reminder_note_memory_goal(self):
        with tempfile.TemporaryDirectory() as d:
            m = Memory(os.path.join(d, "m.db"))
            r = self.reply("10分钟后提醒我喝水", memory=m, now=self.now)
            self.assertIn("喝水", r)
            self.assertEqual(len(m.reminders()), 1)
            r = self.reply("提醒我明天早上8点开会", memory=m, now=self.now)
            self.assertIn("开会", r)
            self.assertIn("喝水", self.reply("我的提醒", memory=m, now=self.now))
            self.assertIn("记到笔记", self.reply("记一下买牛奶", memory=m, now=self.now))
            self.assertIn("买牛奶", self.reply("我的笔记", memory=m, now=self.now))
            self.reply("记住我喜欢摄影", memory=m, now=self.now)
            self.assertIn("我喜欢摄影", self.reply("你记得什么", memory=m, now=self.now))
            self.assertIn("目标记下了", self.reply("新建目标：学会摄影", memory=m, now=self.now))
            self.assertIn("学会摄影", self.reply("我的目标", memory=m, now=self.now))
            # 无存储时不答应存东西，交云端
            self.assertIsNone(self.reply("记住我喜欢茶", now=self.now))
            self.assertIsNone(self.reply("10分钟后提醒我喝水", now=self.now))

    def test_no_false_positive_goes_cloud(self):
        for text in ("你好，帮我写一首关于秋天的诗", "为什么天空是蓝色的",
                     "章丘天气怎么样", "帮我分析一下这只股票",
                     "记住我刚才说的话了吗", "2026-12-25", "13800138000",
                     "我今天心情不太好，工作上遇到了很多烦心事，想跟你聊聊",
                     "提醒我开会", "3加", "你觉得我该不该辞职"):
            self.assertIsNone(self.reply(text, now=self.now), text)

    def test_run_agent_local_bypasses_cloud_and_records_history(self):
        with tempfile.TemporaryDirectory() as d:
            m = Memory(os.path.join(d, "m.db"))
            r = run_agent(mock_assistant(), "你好", memory=m)
            self.assertEqual(r["tools_used"], ["local_brain"])
            self.assertEqual(len(m.history(MAIN)), 2)


class TestLocalBrainBirthdayAndCache(unittest.TestCase):
    """v0.6.9 补充：生日问候/提前提醒、天气缓存、记忆搜索、闹钟、日历联系人导入。"""
    def setUp(self):
        from datetime import datetime
        from ning.local_brain import try_local_reply, birthday_greeting
        self.reply = try_local_reply
        self.greet = birthday_greeting
        self.now = datetime(2026, 12, 25, 9, 0)

    def test_birthday_remember_query_and_greeting(self):
        with tempfile.TemporaryDirectory() as d:
            m = Memory(os.path.join(d, "m.db"))
            r = self.reply("记住我的生日是12月25日", memory=m, now=self.now)
            self.assertIn("当天我会主动向你问候", r)
            self.assertIn("12月25日", self.reply("我的生日是什么时候", memory=m, now=self.now))
            self.reply("记住妈妈的生日是12月26日", memory=m, now=self.now)
            self.assertIn("妈妈", self.reply("明天谁过生日", memory=m, now=self.now))
            self.assertIn("生日快乐", self.reply("今天谁过生日", memory=m, now=self.now))
            self.assertIn("妈妈", self.reply("最近谁过生日", memory=m, now=self.now))
            # 主动问候：今天自己生日 + 明天妈妈生日，每天只说一次
            g = self.greet(m, now=self.now)
            self.assertIn("生日快乐", g)
            self.assertIn("明天是妈妈的生日", g)
            self.assertIsNone(self.greet(m, now=self.now))

    def test_import_ics_vcf(self):
        from ning.local_brain import import_birthdays_ics, import_birthdays_vcf
        with tempfile.TemporaryDirectory() as d:
            m = Memory(os.path.join(d, "m.db"))
            ics = ("BEGIN:VCALENDAR\nBEGIN:VEVENT\nSUMMARY:爸爸的生日\n"
                   "DTSTART;VALUE=DATE:19600305\nEND:VEVENT\n"
                   "BEGIN:VEVENT\nSUMMARY:开会\nDTSTART:20261225T090000\n"
                   "END:VEVENT\nEND:VCALENDAR")
            self.assertEqual(import_birthdays_ics(ics, m), 1)
            vcf = ("BEGIN:VCARD\nFN:小明\nBDAY:1995-06-15\nEND:VCARD\n"
                   "BEGIN:VCARD\nFN:无生日\nEND:VCARD")
            self.assertEqual(import_birthdays_vcf(vcf, m), 1)
            names = {b["name"] for b in m.birthdays()}
            self.assertEqual(names, {"爸爸", "小明"})

    def test_weather_cache_memory_search_alarm(self):
        import time as _time
        with tempfile.TemporaryDirectory() as d:
            m = Memory(os.path.join(d, "m.db"))
            # 无缓存时天气走云端（返回 None），有新鲜缓存本机直答
            toolmod._WEATHER_CACHE.clear()
            self.assertIsNone(self.reply("章丘天气怎么样", memory=m, now=self.now))
            toolmod._WEATHER_CACHE["章丘|v2"] = (_time.time(), "章丘现在晴，5度。")
            self.assertIn("刚查过", self.reply("章丘天气怎么样", memory=m, now=self.now))
            toolmod._WEATHER_CACHE.clear()
            # 记忆搜索本机
            self.reply("记住我喜欢摄影", memory=m, now=self.now)
            self.assertIn("摄影", self.reply("搜一下记忆里关于摄影", memory=m, now=self.now))
            self.assertIn("没找到", self.reply("我记过关于钓鱼的吗", memory=m, now=self.now))
            # 闹钟本机
            r = self.reply("定个闹钟明天早上7点", memory=m, now=self.now)
            self.assertIn("起床", r)
            r = self.reply("明天早上7点叫我起床", memory=m, now=self.now)
            self.assertIn("提醒你起床", r)

class TestV071Fixes(unittest.TestCase):
    def test_call_ack_local_preset(self):
        from ning.local_brain import call_ack
        self.assertEqual(call_ack("海口的天气怎么样"), "好，我看看天气。")
        self.assertEqual(call_ack("帮我查一下新闻"), "好，我查一下。")
        self.assertIsNone(call_ack("现在几点"))  # 直接答时间，不应好嘞
        self.assertIsNone(call_ack("你好"))
        self.assertIsNone(call_ack("为什么天空是蓝色的"))
        self.assertIsNone(call_ack("陪我聊聊天吧"))
        self.assertEqual(call_ack("提醒我明天开会"), "好嘞，我这就办。")
    def test_pick_place_haikou_is_hainan_city(self):
        # 海口首条地理编码是云南同名镇，必须选海南海口市
        def fake(url):
            if "%E5%B8%82" in url:  # 海口市
                return {"results": [{"name": "海口市", "country": "中国",
                                     "population": 3001600,
                                     "latitude": 20.03, "longitude": 110.35}]}
            return {"results": [{"name": "海口", "country": "中国",
                                 "population": 112644,
                                 "latitude": 24.78, "longitude": 102.58}]}
        with mock.patch.object(toolmod, "_get_json", side_effect=fake):
            place = toolmod._pick_place("海口")
        self.assertEqual(place["name"], "海口市")
        self.assertAlmostEqual(place["latitude"], 20.03)


class TestAutobiography(unittest.TestCase):
    def test_habit_no_disturb_never_chatty(self):
        from ning.autobiography import can_prompt_idle, wants_no_disturb, wants_chatty
        self.assertTrue(wants_no_disturb("别打扰我，安静点"))
        self.assertTrue(wants_chatty("我喜欢聊天，多陪我聊聊"))
        # 不想被打扰：分数再高也不主动
        self.assertFalse(can_prompt_idle(True, 10, 0, 10**10))
        # 未知/偏安静：不主动话唠
        self.assertFalse(can_prompt_idle(False, 0, 0, 10**10))
        self.assertFalse(can_prompt_idle(False, 1, 0, 10**10))
        # 喜欢聊且不在冷却期：才主动
        self.assertTrue(can_prompt_idle(False, 3, 0, 10**10))
        self.assertFalse(can_prompt_idle(False, 3, 10**10 - 3600, 10**10))
    def test_topics_and_gentle_followup(self):
        from ning.autobiography import topic_of, gentle_reply, wants_bio, declines
        self.assertTrue(wants_bio("帮我写自传"))
        self.assertEqual(topic_of("聊聊童年记忆"), "童年记忆")
        self.assertEqual(topic_of("我奶奶以前常说"), "家人与朋友")
        self.assertTrue(declines("不用了"))
        r = gentle_reply("童年记忆", "小时候我养了两只小兔子，过年时被父亲杀了，我特别伤心", 0)
        self.assertIn("谢谢你愿意", r)
        self.assertIn("多大年纪", r)
    def test_other_topic_companion_and_book(self):
        from ning.autobiography import is_other_topic, book_text
        self.assertTrue(is_other_topic("聊聊别的吧"))
        self.assertTrue(is_other_topic("今天天气怎么样"))
        self.assertFalse(is_other_topic("小时候家里住在村东头"))
        book = book_text([("童年记忆", "我的童年", "小时候家里很热闹。"),
                          ("家人与朋友", "", "奶奶总护着我。")])
        self.assertIn("## 童年记忆", book)
        self.assertIn("奶奶总护着我", book)
        self.assertIn("还没有记下往事", book_text([]))

"""免费大模型服务商配置（全部 OpenAI 兼容接口）。"""
from __future__ import annotations
import json, os, re, time, urllib.request, urllib.error
from dataclasses import dataclass, field

@dataclass
class Provider:
    id: str; name: str; base_url: str; models: list; env_key: str = ""
    key_url: str = ""; free_note: str = ""; needs_key: bool = True

PROVIDERS = {
 "gemini": Provider("gemini","Google Gemini（免费额度）",
   "https://generativelanguage.googleapis.com/v1beta/openai",
   ["gemini-2.0-flash","gemini-2.0-flash-lite","gemini-2.5-flash","gemini-2.5-flash-lite"],
   "GEMINI_API_KEY","https://aistudio.google.com/apikey","AI Studio 免费申请，有每日免费额度"),
 "groq": Provider("groq","Groq（免费额度，速度快）",
   "https://api.groq.com/openai/v1",
   ["llama-3.3-70b-versatile","openai/gpt-oss-120b","openai/gpt-oss-20b","llama-3.1-8b-instant","qwen/qwen3-32b"],
   "GROQ_API_KEY","https://console.groq.com/keys","注册即有免费额度。速度推荐：极速，适合闲聊"),
 "openrouter": Provider("openrouter","OpenRouter（免费模型）",
   "https://openrouter.ai/api/v1",
   ["meta-llama/llama-3.3-70b-instruct:free","deepseek/deepseek-r1:free","deepseek/deepseek-r1-0528:free","google/gemma-3-27b-it:free","openai/gpt-oss-120b:free","qwen/qwen3-8b:free"],
   "OPENROUTER_API_KEY","https://openrouter.ai/keys","带 :free 后缀的模型免费（有速率限制）"),
 "siliconflow": Provider("siliconflow","硅基流动 SiliconFlow（免费模型）",
   "https://api.siliconflow.cn/v1",
   ["Qwen/Qwen2.5-7B-Instruct","Qwen/Qwen3-8B","THUDM/glm-4-9b-chat","THUDM/GLM-4-9B-0414","THUDM/GLM-Z1-9B-0414","deepseek-ai/DeepSeek-R1-Distill-Qwen-7B","deepseek-ai/DeepSeek-R1-0528-Qwen3-8B","Qwen/Qwen2.5-Coder-7B-Instruct","internlm/internlm2_5-7b-chat"],
   "SILICONFLOW_API_KEY","https://cloud.siliconflow.cn/account/ak","小参数模型免费，国内直连。速度推荐：Qwen/Qwen2.5-7B-Instruct 首字最快"),
 "zhipu": Provider("zhipu","智谱 BigModel（免费模型·国内直连）",
   "https://open.bigmodel.cn/api/paas/v4",
   ["glm-4.7-flash","glm-4-flash-250414","glm-4.6v-flash"],
   "ZAI_API_KEY","https://bigmodel.cn/usercenter/proj-mgmt/apikeys","GLM-4.7-Flash 等输入输出均免费，需实名。速度推荐：国内直连首字快"),
 "modelscope": Provider("modelscope","魔搭 ModelScope（免费额度·国内直连）",
   "https://api-inference.modelscope.cn/v1",
   ["Qwen/Qwen3-8B","Qwen/Qwen3-32B","Qwen/Qwen3-Coder-480B-A35B-Instruct","Qwen/Qwen3-235B-A22B-Thinking-2507"],
   "MODELSCOPE_API_KEY","https://modelscope.cn/my/myaccesstoken","注册用户每日免费调用额度，需绑阿里云实名"),
 "dashscope": Provider("dashscope","阿里云百炼（新人额度·国内直连）",
   "https://dashscope.aliyuncs.com/compatible-mode/v1",
   ["qwen-turbo","qwen-plus","qwen-max"],
   "DASHSCOPE_API_KEY","https://bailian.console.aliyun.com/","新人每模型约100万免费Token（90天，华北2）；用完转付费，注意余额"),
 "ark": Provider("ark","火山方舟·豆包（免费额度·国内直连）",
   "https://ark.cn-beijing.volces.com/api/v3",
   ["doubao-seed-2.0-lite","doubao-seed-2.0-mini","doubao-1-5-lite-32k-250115"],
   "ARK_API_KEY","https://console.volcengine.com/ark/region:ark+cn-beijing/apiKey","每模型50万免费Token，需逐个开通；务必开用完即停"),
 "qianfan": Provider("qianfan","百度千帆·文心（免费模型·国内直连）",
   "https://qianfan.baidubce.com/v2",
   ["ernie-speed-8k","ernie-speed-128k","ernie-lite-8k","ernie-lite-128k"],
   "QIANFAN_API_KEY","https://console.bce.baidu.com/qianfan/","ERNIE Speed/Lite 系列长期免费，需实名开通"),
 "hunyuan": Provider("hunyuan","腾讯混元（免费模型·国内直连）",
   "https://api.hunyuan.cloud.tencent.com/v1",
   ["hunyuan-lite"],
   "HUNYUAN_API_KEY","https://cloud.tencent.com/product/hunyuan","hunyuan-lite 永久免费，需实名开通"),
 "ollama": Provider("ollama","Ollama 本地模型（完全免费）",
   "http://localhost:11434/v1",
   ["llama3.2","qwen2.5:7b","qwen3:8b","deepseek-r1:7b","gemma3:4b"],
   "","","本机运行，无需 Key，先 ollama pull 模型", needs_key=False),
 "mock": Provider("mock","演示模式（离线模拟）","",["demo"],
   "","","不联网，验证流程用", needs_key=False),
}

def json_text(obj, key, fallback=""):
    """JSON 字符串提取唯一入口：缺失/None/字面 "null" 一律返回 fallback。

    旧版刷屏根源：硅基流动推理模型流式 SSE 大量块 delta.content 为 JSON null
    （reasoning_content 思考块 / finish_reason 块），安卓 optString 把它变成
    字面 "null" 拼接刷屏。Python 镜像同规则，永不拼 "null"。
    """
    if not isinstance(obj, dict):
        return fallback
    v = obj.get(key)
    if v is None or v == "null":
        return fallback
    return str(v)

def clean_null_spam(text):
    """清理已被 null 污染的文本：重复 null 串/独占行/首尾孤立 null 去掉，
    正文单个合法英文词 null 保留（与安卓 JsonText.clean 一致）。"""
    if not text:
        return ""
    s = str(text)
    s = re.sub(r"(?i)(?:null[ \t\r\n]*){2,}", "", s)
    s = re.sub(r"(?i)(?:undefined[ \t\r\n]*){2,}", "", s)
    s = re.sub(r"(?im)^[ \t]*(?:null|undefined)[ \t]*$", "", s)
    s = re.sub(r"(?im)^[ \t]*null[ \t]*$", "", s)
    s = re.sub(r"(?i)^[ \t\r\n]*null(?=[\s，。！？、：；「『（\u4e00-\u9fff])", "", s)
    s = re.sub(r"(?i)(?<=[\s，。！？、：；」』）\u4e00-\u9fff])null[ \t\r\n]*$", "", s)
    if s.strip().lower() in ("null", "undefined"):
        return ""
    return re.sub(r"\n{3,}", "\n\n", s)

def parse_sse_stream(lines):
    """解析 OpenAI 兼容 SSE 流（硅基流动格式），返回 (正文, 思考, 工具名, 工具参数)。

    硅基流动推理模型：先流 delta.reasoning_content 且 delta.content=null，
    再流 delta.content，末块 delta 为空 + finish_reason="stop"，最后 [DONE]。
    null content 必须跳过，绝不拼成字面 "null"。
    """
    full, reasoning, name, args = [], [], [], []
    for line in lines:
        line = str(line).strip()
        if not line or line.startswith(":") or not line.startswith("data:"):
            continue
        data = line[5:].strip()
        if data == "[DONE]" or not data:
            if data == "[DONE]":
                break
            continue
        try:
            choices = json.loads(data).get("choices") or []
        except Exception:
            continue
        if not choices:
            continue
        delta = choices[0].get("delta") or {}
        for tc in delta.get("tool_calls") or []:
            fn = (tc or {}).get("function") or {}
            if not name:
                name.append(json_text(fn, "name"))
            args.append(json_text(fn, "arguments"))
        fc = delta.get("function_call") or {}
        if fc:
            if not name:
                name.append(json_text(fc, "name"))
            args.append(json_text(fc, "arguments"))
        think = json_text(delta, "reasoning_content")
        if think:
            reasoning.append(think)
        piece = json_text(delta, "content")
        if piece:
            full.append(piece)
    return (clean_null_spam("".join(full)), clean_null_spam("".join(reasoning)),
            "".join(name), "".join(args))


def clean_key(raw):
    """清洗粘贴的 Key：去空白/换行、误带的 Bearer 前缀与引号（与安卓端一致）。"""
    k = (raw or "").strip()
    if len(k) >= 2 and k[0] == k[-1] and k[0] in "\"'":
        k = k[1:-1].strip()
    if k.lower().startswith("bearer "):
        k = k[7:]
    return re.sub(r"\s+", "", k)

def pref_key(provider_id):
    """安卓端 SharedPreferences 里存 Key 的键名（存/读必须一致）。"""
    return "key_" + provider_id

def auth_header(api_key):
    return "Bearer " + (clean_key(api_key) or "ollama")

class ConfigStore:
    """模型配置单一数据源（镜像安卓 Store）：选择即保存，读时现读。

    安卓端旧 bug：Spinner 异步回调在初始化后重填模型列表，把已保存模型
    重置成第一个（界面显示 Qwen、保存值却是 DeepSeek-R1）。这里用
    filled_for 守卫模拟修复后的逻辑：重复/过期回调不重置、不保存。
    """
    def __init__(self, data=None):
        self.data = data if data is not None else {}
        self.initializing = True
        self.filled_for = None
    def provider_id(self):
        return self.data.get("provider", "gemini")
    def model(self):
        prov = PROVIDERS[self.provider_id()]
        m = self.data.get("model", "")
        return m if m in prov.models else prov.models[0]
    def set_model(self, provider_id, model):
        self.data["provider"] = provider_id
        self.data["model"] = model
    def save_key(self, provider_id, raw):
        self.data[pref_key(provider_id)] = clean_key(raw)
    def api_key(self, provider_id):
        return clean_key(self.data.get(pref_key(provider_id), ""))
    def on_provider_selected(self, provider_id):
        """服务商下拉回调：初始化/重复回调忽略；真切换则立即保存。"""
        if self.initializing or provider_id == self.filled_for:
            return
        prov = PROVIDERS[provider_id]
        model = self.model() if provider_id == self.provider_id() else prov.models[0]
        self.filled_for = provider_id
        self.set_model(provider_id, model)
    def on_model_selected(self, provider_id, model):
        if self.initializing or provider_id != self.filled_for:
            return
        if provider_id == self.provider_id() and model == self.model():
            return
        self.set_model(provider_id, model)
    def finish_init(self):
        self.filled_for = self.provider_id()
        self.initializing = False

def friendly_error(provider_name, code, detail=""):
    detail = re.sub(r"\s+", " ", clean_null_spam(detail or "")).strip()[:160]
    if code in (401, 403):
        head = f"Key 无效或填错了（{provider_name} 不认这个 Key）。重新粘贴该服务商官网申请的 Key，再测试连接。"
    elif code == 404:
        head = f"模型不存在或已下线（{provider_name}）。换一个模型再试。"
    elif code == 429:
        head = f"免费额度限流了（{provider_name}）。已自动重试一次，还是限流就等一会儿再试，或换一家免费模型。"
    elif code in (408, 504):
        head = f"等太久了（{provider_name} 超时）。推理模型首字慢，换 Qwen/Qwen2.5-7B-Instruct 这类响应快的模型会稳很多。"
    elif code >= 500:
        head = f"{provider_name} 服务器暂时出问题了，不是你的问题。过一会儿再发一次就行。"
    else:
        head = f"{provider_name} 这次没接上（HTTP {code}）。先重新发一次，还不行就去设置里点「测试连接」看看。"
    return head + (f"\n（详情：{detail}）" if detail else "")

class ChatClient:
    """统一聊天客户端：给定服务商+模型+Key 即可对话。"""
    def __init__(self, provider_id, model, api_key=None, base_url=None, timeout=120):
        self.provider = PROVIDERS[provider_id]
        self.model = model
        self.api_key = clean_key(api_key or os.environ.get(self.provider.env_key, ""))
        self.base_url = (base_url or self.provider.base_url).rstrip("/")
        self.timeout = timeout

    def chat(self, messages):
        if self.provider.id == "mock":
            last = messages[-1]["content"] if messages else ""
            if "【工具结果】" in last:
                result = last.split("【工具结果】",1)[1].strip()
                return f"好啦，{result}\n\n还要我帮你看点别的吗？\n[[OPTIONS: 再查一个 | 换个话题]]"
            if "标题|一句话描述" in last:
                return ("晨间摄影练习|每天黄金时段拍一组，挑最好的3张复盘\n"
                        "章丘泉水地图|把百脉泉周边机位整理成一张打卡地图\n"
                        "一周文案计划|周日晚一次排好一周小红书文案\n"
                        "侧聊复盘|为每个主题开一个侧聊，聊完记一条结论")
            if "晨间简报" in last:
                return ("晨间简报\n"
                        "天气：见上方数据，出门前再瞄一眼温度。\n"
                        "关注领域：今天可以留意 AI 与教育方面的动态；我这边还没接上实时新闻，就不瞎报了。\n"
                        "今日建议：先把目标里最小的一步做了，开个头最重要。")
            if any(k in last for k in ("几点","时间","日期")):
                return '[[TOOL: time {}]]'
            m = re.search(r"[0-9]+\s*[-+*/x×]\s*[0-9]+", last)
            if m:
                expr = re.sub(r"[^0-9+\-*/(). ]", "",
                              last.replace("x", "*").replace("×", "*")).strip()
                return '[[TOOL: calc {"expr":"%s"}]]' % expr
            if "天气" in last:
                m = re.search(r"(北京|上海|广州|深圳|济南|章丘|杭州|成都|西安|武汉)", last)
                return '[[TOOL: weather {"city":"%s"}]]' % (m.group(1) if m else "章丘")
            if any(k in last for k in ("你能干什么", "有什么功能", "你会什么")):
                return ("我能陪你聊天，也能帮你办事：查天气、算个数、记住你说的事、"
                        "设提醒、联网查东西都行。你想先试哪个？\n"
                        "[[OPTIONS: 章丘天气怎么样 | 现在几点]]")
            if any(k in last for k in ("谢谢", "辛苦了")):
                return "不客气，这都是我应该做的。还有什么想聊的，或者要我帮忙的？"
            if re.search(r"(你好|嗨|在吗|早上好|晚上好)", last):
                return ("你好呀，我在呢。今天过得怎么样，有什么想聊的，"
                        "或者要我帮你查点什么？\n"
                        "[[OPTIONS: 章丘天气怎么样 | 记住我喜欢喝茶]]")
            # 兜底：只在这里偶尔说明一次还没接上真正的模型，其余回复不提
            return ("嗯，我听到了。不过说实话，我现在还没接上真正的模型大脑，"
                    "太复杂的问题我还答不好——去设置里选一个免费模型、填上 Key，我就全会啦。"
                    "现在你可以先让我查天气、算个数，或者说「记住……」让我记件事。\n"
                    "[[OPTIONS: 章丘天气怎么样 | 现在几点]]")
        if self.provider.needs_key and not self.api_key:
            raise RuntimeError(f"缺少 {self.provider.name} 的 API Key，请到 {self.provider.key_url} 免费申请后填入设置。")
        payload = {"model": self.model, "messages": messages,
                   "max_tokens": 900, "temperature": 0.7}
        if self.provider.id in ("zhipu", "siliconflow"):
            payload["enable_thinking"] = False   # 关思考拖尾，首字更快
        body = json.dumps(payload).encode()
        last = None
        for attempt in range(2):  # 瞬时失败（429/5xx/网络/空回复）自动重试一次
            req = urllib.request.Request(self.base_url + "/chat/completions", data=body,
                headers={"Content-Type":"application/json",
                         "Authorization": auth_header(self.api_key)})
            try:
                with urllib.request.urlopen(req, timeout=self.timeout) as r:
                    data = json.loads(r.read().decode())
                msg = data["choices"][0].get("message") or {}
                content = clean_null_spam(json_text(msg, "content")).strip()
                if not content:
                    content = clean_null_spam(json_text(msg, "reasoning_content")).strip()
                if content:
                    return content
                last = RuntimeError(f"模型没有返回内容（{self.provider.name} / {self.model}）。"
                                    "推理模型偶尔会这样，已自动重试；还不行就换 Qwen/Qwen2.5-7B-Instruct。")
            except urllib.error.HTTPError as e:
                msg = friendly_error(self.provider.name, e.code,
                                     e.read().decode(errors="ignore"))
                if e.code not in (429,) and e.code < 500:
                    raise RuntimeError(msg)
                last = RuntimeError(msg)
            except (urllib.error.URLError, TimeoutError) as e:
                last = RuntimeError(f"连不上 {self.provider.name}，多半是网络的问题，不是 Key 的问题。"
                                    f"检查一下网络，再重新发一次。（{e}）")
            if attempt == 0:
                time.sleep(1.2)
        raise last

    def prewarm(self):
        """预热：提前探一下服务商地址，DNS/TLS 连接先建好，首字更快。失败忽略。"""
        if self.provider.id == "mock" or not self.base_url:
            return False
        try:
            req = urllib.request.Request(self.base_url + "/models",
                headers={"Authorization": auth_header(self.api_key)})
            urllib.request.urlopen(req, timeout=8).read(64)
            return True
        except Exception:
            return False

    def chat_stream(self, messages, on_delta):
        """流式聊天：逐块回调累计正文（null 安全），返回完整正文。失败抛错由调用方兜底。"""
        if self.provider.id == "mock":
            out = self.chat(messages)
            if on_delta:
                on_delta(out)
            return out
        if self.provider.needs_key and not self.api_key:
            raise RuntimeError(f"缺少 {self.provider.name} 的 API Key，请到 {self.provider.key_url} 免费申请后填入设置。")
        payload = {"model": self.model, "messages": messages, "stream": True,
                   "max_tokens": 900, "temperature": 0.7}
        if self.provider.id in ("zhipu", "siliconflow"):
            payload["enable_thinking"] = False
        req = urllib.request.Request(self.base_url + "/chat/completions",
            data=json.dumps(payload).encode(),
            headers={"Content-Type": "application/json",
                     "Authorization": auth_header(self.api_key)})
        full = ""
        with urllib.request.urlopen(req, timeout=self.timeout) as r:
            for raw in r:
                line = raw.decode(errors="ignore").strip()
                if not line.startswith("data:"):
                    continue
                data = line[5:].strip()
                if data == "[DONE]":
                    break
                try:
                    choices = json.loads(data).get("choices") or []
                except Exception:
                    continue
                if not choices:
                    continue
                piece = json_text(choices[0].get("delta") or {}, "content")
                if piece:
                    full += piece
                    if on_delta:
                        on_delta(clean_null_spam(full))
        return clean_null_spam(full).strip()

import os, sys, tempfile, unittest
sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from ning.partners import Partner, PartnerStore, default_partners
from ning.collaborate import collaborate, roundtable
from ning.memory import Memory
from ning.providers import PROVIDERS

def mock_partner(name, emoji="🤖"):
    return Partner(name, emoji, "测试角色", "认真", "mock", "demo")

class TestPartners(unittest.TestCase):
    def test_defaults_use_free_providers(self):
        for p in default_partners():
            self.assertIn(p.provider, PROVIDERS)
    def test_store_add_remove(self):
        with tempfile.TemporaryDirectory() as d:
            s = PartnerStore(os.path.join(d, "p.json"))
            n = len(s.partners)
            s.add(mock_partner("新伙伴")); self.assertEqual(len(s.partners), n+1)
            s.remove(s.partners[-1].id); self.assertEqual(len(s.partners), n)
    def test_each_partner_own_model(self):
        a, b = default_partners()[0], default_partners()[1]
        self.assertNotEqual((a.provider, a.model), (b.provider, b.model))

class TestCollab(unittest.TestCase):
    def test_pipeline(self):
        team = [mock_partner("策划","🧭"), mock_partner("写手","✍️"), mock_partner("审校","🔍")]
        r = collaborate("写一篇章丘宣传文案", team)
        self.assertEqual(len(r["steps"]), 3)
        self.assertTrue(r["final"])
    def test_roundtable(self):
        r = roundtable("周末去哪玩", [mock_partner("甲"), mock_partner("乙")])
        self.assertEqual(len(r["steps"]), 2)

class TestMemory(unittest.TestCase):
    def test_history_and_facts(self):
        with tempfile.TemporaryDirectory() as d:
            m = Memory(os.path.join(d, "m.db"))
            m.add("小白","user","你好"); m.add("小白","assistant","你好呀")
            self.assertEqual(len(m.history("小白")), 2)
            m.remember("city","章丘"); self.assertEqual(m.recall("city"), "章丘")

if __name__ == "__main__": unittest.main()

from ning.agent import run_agent, parse_options, parse_tool, strip_protocol
from ning import tools as toolmod
from ning.briefing import generate_briefing

class TestAgentV2(unittest.TestCase):
    def test_options_protocol(self):
        self.assertEqual(parse_options("选一个\n[[OPTIONS: 甲 | 乙]]"), ["甲","乙"])
        self.assertEqual(strip_protocol("你好\n[[OPTIONS: 甲]]"), "你好")
    def test_tool_protocol_and_calc(self):
        name,args = parse_tool('[[TOOL: calc {"expr":"123*456"}]]')
        self.assertEqual(name,"calc")
        self.assertEqual(toolmod.execute(name,args), "123*456 = 56088")
    def test_agent_tool_loop_mock(self):
        with tempfile.TemporaryDirectory() as d:
            m=Memory(os.path.join(d,"m.db"))
            r=run_agent(mock_partner("小白"),"现在几点",memory=m)
            self.assertIn("time",r["tools_used"])
            self.assertTrue(r["reply"])
    def test_remember_and_goals(self):
        with tempfile.TemporaryDirectory() as d:
            m=Memory(os.path.join(d,"m.db"))
            r=run_agent(mock_partner("小白"),"记住我喜欢喝茶",memory=m)
            self.assertIn("我喜欢喝茶",m.facts())
            gid=m.add_goal("学摄影"); m.goal_progress(gid,"拍了3张")
            self.assertEqual(m.goals()[0]["title"],"学摄影")
            self.assertIn("拍了3张",m.goals()[0]["notes"])
    def test_briefing_mock(self):
        out=generate_briefing(mock_partner("小白"),city="不存在的城市xyz")
        self.assertTrue(out)

from ning.social import GroupChat, Project, SocialStore, run_project, generate_ideas, idea_to_project

class TestSocialV3(unittest.TestCase):
    def test_group_chat_partners_talk(self):
        team=[mock_partner("甲","🌟"),mock_partner("乙","🧭")]
        g=GroupChat(team)
        replies=g.send("大家讨论一下怎么练摄影")
        self.assertEqual(len(replies),2)
        self.assertEqual(g.log[0]["speaker"],"我")
    def test_group_chat_at_mention(self):
        team=[mock_partner("甲","🌟"),mock_partner("乙","🧭")]
        g=GroupChat(team)
        replies=g.send("@乙 你怎么看？")
        self.assertEqual(len(replies),1)
        self.assertIn("乙",replies[0]["speaker"])
    def test_project_modes(self):
        team=[mock_partner("策划","🧭"),mock_partner("写手","✍️")]
        for mode in ("pipeline","roundtable","group"):
            pr=run_project(Project("测试项目","写一段文案",mode),team)
            self.assertEqual(pr.status,"已完成")
            self.assertTrue(pr.final)
            self.assertGreaterEqual(len(pr.contributions),2)
    def test_ideas_and_feed_store(self):
        with tempfile.TemporaryDirectory() as d:
            s=SocialStore(os.path.join(d,"social.json"))
            ideas=generate_ideas(mock_partner("小白"))
            self.assertEqual(len(ideas),4)
            pr=idea_to_project(ideas[0],[mock_partner("甲")])
            s.add_project(pr); s.add_idea(ideas[0].title,ideas[0].desc)
            s.add_feed("🤝","项目完成","成果摘要")
            s2=SocialStore(os.path.join(d,"social.json"))
            self.assertEqual(len(s2.projects),1)
            self.assertEqual(len(s2.ideas),1)
            self.assertEqual(s2.feed[0].title,"项目完成")

from ning.connectors import CONNECTORS, by_name, connector_search, connector_open

class TestConnectors(unittest.TestCase):
    def test_ten_services(self):
        self.assertEqual(len(CONNECTORS),10)
        for name in ("微信","淘宝","京东","美团","支付宝","小红书","抖音","快手","微博","汽水音乐"):
            self.assertIsNotNone(by_name(name),name)
    def test_search_links_official(self):
        self.assertIn("s.taobao.com",connector_search("淘宝","章丘铁锅"))
        self.assertIn("search.jd.com",connector_search("京东","手表"))
        self.assertIn("xiaohongshu.com",connector_search("小红书","故宫雪"))
        self.assertIn("没有这个连接器",connector_search("不存在的平台","x"))
    def test_open_link(self):
        self.assertIn("weibo.com",connector_open("微博"))

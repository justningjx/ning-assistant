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
            m.add("小宁","user","你好"); m.add("小宁","assistant","你好呀")
            self.assertEqual(len(m.history("小宁")), 2)
            m.remember("city","章丘"); self.assertEqual(m.recall("city"), "章丘")

if __name__ == "__main__": unittest.main()

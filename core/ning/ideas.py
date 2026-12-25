"""点子与动态：小白结合你的目标/记忆出点子，动态记录发生过的事。

点子可以收藏、忽略，或一键变成一个侧聊 / 一个目标继续推进。
本地 JSON 存储（与安卓版数据模型对应）。
"""
from __future__ import annotations
import json, os, time, uuid
from dataclasses import dataclass, field, asdict


@dataclass
class Idea:
    title: str; desc: str; status: str = "new"  # new|fav|dismissed
    id: str = field(default_factory=lambda: uuid.uuid4().hex[:8])
    ts: float = field(default_factory=time.time)


@dataclass
class FeedItem:
    icon: str; title: str; body: str
    id: str = field(default_factory=lambda: uuid.uuid4().hex[:8])
    ts: float = field(default_factory=time.time)


class IdeasStore:
    """点子 / 动态的本地 JSON 存储。"""

    def __init__(self, path="ning_ideas.json"):
        self.path = path
        self.ideas, self.feed = [], []
        if os.path.exists(path):
            with open(path, encoding="utf-8") as f:
                data = json.load(f)
            self.ideas = [Idea(**i) for i in data.get("ideas", [])]
            self.feed = [FeedItem(**f) for f in data.get("feed", [])]

    def save(self):
        with open(self.path, "w", encoding="utf-8") as f:
            json.dump({"ideas": [asdict(i) for i in self.ideas],
                       "feed": [asdict(f) for f in self.feed]},
                      f, ensure_ascii=False, indent=2)

    def add_idea(self, title, desc):
        idea = Idea(title, desc)
        self.ideas.insert(0, idea)
        self.save()
        return idea

    def set_idea_status(self, idea_id, status):
        for idea in self.ideas:
            if idea.id == idea_id:
                idea.status = status
                self.save()
                return idea
        raise KeyError(idea_id)

    def add_feed(self, icon, title, body):
        item = FeedItem(icon, title, body)
        self.feed.insert(0, item)
        self.feed = self.feed[:100]
        self.save()
        return item


def _context(memory):
    if not memory:
        return ""
    parts = []
    goals = [g["title"] for g in memory.goals() if not g["done"]]
    if goals:
        parts.append("我的目标：" + "、".join(goals) + "。")
    facts = memory.facts()
    if facts:
        parts.append("我的情况：" + "；".join(facts) + "。")
    return "".join(parts)


def generate_ideas(assistant, context="", api_keys=None, memory=None):
    """让小白结合目标/记忆出点子，解析「标题|描述」每行一个。"""
    prompt = ("结合我的情况，给我 4 个点子。每行一个，格式严格为：标题|一句话描述。"
              "不要编号，不要多余文字。" + (context or _context(memory)))
    out = assistant.reply([{"role": "user", "content": prompt}], api_keys)
    ideas = []
    for line in out.splitlines():
        if "|" in line:
            title, desc = line.split("|", 1)
            if title.strip():
                ideas.append(Idea(title.strip(), desc.strip()))
    return ideas


def idea_to_side_chat(idea, memory):
    """点子一键变侧聊，在里面和小白继续推进。返回侧聊 id。"""
    cid = memory.create_side_chat(idea.title)
    memory.add(cid, "user", f"我们来推进这个点子：{idea.title}。{idea.desc}")
    return cid


def idea_to_goal(idea, memory):
    """点子一键变目标。返回目标 id。"""
    return memory.add_goal(idea.title)

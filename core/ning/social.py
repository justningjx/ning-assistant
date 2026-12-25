"""伙伴互联 / 协作项目 / 点子 / 动态（与安卓 v0.3.0 对应）。

伙伴由用户自己创建：等于多个不同模型的 Ning 集成在一起，
可以互相沟通（GroupChat 群聊，@点名接力）、相互协作（Project 项目）。
"""
from __future__ import annotations
import json, os, time, uuid
from dataclasses import dataclass, field, asdict


def _system(partner):
    return (f"你是{partner.name}，角色是{partner.role}。性格：{partner.personality}\n"
            "你正在和用户的其他 AI 伙伴协作。你可以用 @伙伴名 点名让某位伙伴接着说。"
            "用中文，简洁有用，不要编造事实。")


def _reply(partner, prompt, api_keys=None):
    msgs = [{"role": "system", "content": _system(partner)},
            {"role": "user", "content": prompt}]
    return partner.client(api_keys).chat(msgs)


class GroupChat:
    """伙伴互联群聊：用户发话题，伙伴轮流发言、互相回应，@点名接力。"""

    def __init__(self, partners, api_keys=None, on_message=None):
        if not partners:
            raise ValueError("至少选一位伙伴")
        self.partners = partners
        self.api_keys = api_keys
        self.on_message = on_message
        self.log = []  # [{"speaker":..., "text":...}]

    def _emit(self, speaker, text):
        msg = {"speaker": speaker, "text": text}
        self.log.append(msg)
        if self.on_message:
            self.on_message(msg)
        return msg

    def send(self, user_text, max_turns=8):
        """用户发一条，伙伴们依次回应；@指定时只让被点名的先答。"""
        self._emit("我", user_text)
        queue = [p for p in self.partners if f"@{p.name}" in user_text] or list(self.partners)
        replies = []
        turns = 0
        while queue and turns < max_turns:
            p = queue.pop(0)
            turns += 1
            transcript = "\n\n".join(f"{m['speaker']}：{m['text']}" for m in self.log)
            prompt = (f"这是伙伴互联群聊记录：\n{transcript}\n\n"
                      f"现在轮到你（{p.name}）发言。回应用户和其他伙伴的话：可以同意、补充、"
                      "提出不同看法，点名回应具体伙伴。想让某位伙伴接着说，就在结尾 @他的名字。"
                      "简洁自然，像真人聊天，不要长篇大论。")
            out = _reply(p, prompt, self.api_keys)
            replies.append(self._emit(f"{p.emoji} {p.name}", out))
            for other in self.partners:
                if other.id != p.id and f"@{other.name}" in out and other not in queue:
                    queue.append(other)
        return replies


@dataclass
class Contribution:
    partner: str; emoji: str; model: str; text: str


@dataclass
class Project:
    title: str; task: str; mode: str = "pipeline"  # pipeline|roundtable|group
    partner_ids: list = field(default_factory=list)
    status: str = "待开始"; final: str = ""
    contributions: list = field(default_factory=list)
    id: str = field(default_factory=lambda: uuid.uuid4().hex[:8])
    ts: float = field(default_factory=time.time)


def run_project(project, partners, api_keys=None, on_step=None):
    """运行协作项目：流水线接力 / 圆桌 / 群聊讨论，最后由第一位伙伴汇总。"""
    if not partners:
        raise ValueError("至少选一位伙伴")
    project.status = "进行中"
    project.contributions = []
    rounds = 1 if project.mode == "pipeline" else 2
    prev = None
    for _ in range(rounds):
        for i, p in enumerate(partners):
            if project.mode == "pipeline":
                prompt = (f"任务：{project.task}\n\n请以你的角色完成你负责的部分，给出可直接使用的成果。"
                          if i == 0 else
                          f"任务：{project.task}\n\n前面伙伴的成果：\n{prev}\n\n"
                          "请在它的基础上以你的角色继续完善/审查，输出改进后的完整成果。")
            else:
                said = "\n\n".join(f"{c.partner}：{c.text}" for c in project.contributions) or "（尚无人发言）"
                prompt = (f"项目任务：{project.task}\n\n伙伴们已经说过：\n{said}\n\n"
                          "请以你的角色发言：回应伙伴的观点（同意/补充/不同意都可以，点名回应），"
                          "给出你的贡献，不要重复别人说过的话。")
            out = _reply(p, prompt, api_keys)
            prev = out
            c = Contribution(p.name, p.emoji, f"{p.provider}/{p.model}", out)
            project.contributions.append(c)
            if on_step:
                on_step(c)
    lead = partners[0]
    all_text = "\n\n".join(f"【{c.partner}】\n{c.text}" for c in project.contributions)
    project.final = _reply(
        lead,
        f"项目任务：{project.task}\n\n伙伴们的全部贡献如下，请汇总成一份干净、可直接交付的最终版（不要提过程）：\n{all_text}",
        api_keys)
    project.status = "已完成"
    return project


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


class SocialStore:
    """项目 / 点子 / 动态的本地 JSON 存储（与安卓版数据模型对应）。"""

    def __init__(self, path="ning_social.json"):
        self.path = path
        self.projects, self.ideas, self.feed = [], [], []
        if os.path.exists(path):
            data = json.load(open(path, encoding="utf-8"))
            self.projects = [Project(**{**p, "contributions": [Contribution(**c) for c in p.get("contributions", [])]})
                             for p in data.get("projects", [])]
            self.ideas = [Idea(**i) for i in data.get("ideas", [])]
            self.feed = [FeedItem(**f) for f in data.get("feed", [])]

    def save(self):
        json.dump({"projects": [asdict(p) for p in self.projects],
                   "ideas": [asdict(i) for i in self.ideas],
                   "feed": [asdict(f) for f in self.feed]},
                  open(self.path, "w", encoding="utf-8"), ensure_ascii=False, indent=2)

    def add_project(self, project):
        self.projects.insert(0, project); self.save(); return project

    def add_idea(self, title, desc):
        idea = Idea(title, desc); self.ideas.insert(0, idea); self.save(); return idea

    def add_feed(self, icon, title, body):
        item = FeedItem(icon, title, body); self.feed.insert(0, item)
        self.feed = self.feed[:100]; self.save(); return item


def generate_ideas(partner, context="", api_keys=None):
    """让伙伴结合目标/记忆出点子，解析「标题|描述」每行一个。"""
    out = _reply(partner,
                 "结合我的情况，给我 4 个点子。每行一个，格式严格为：标题|一句话描述。"
                 f"不要编号，不要多余文字。{context}", api_keys)
    ideas = []
    for line in out.splitlines():
        if "|" in line:
            title, desc = line.split("|", 1)
            if title.strip():
                ideas.append(Idea(title.strip(), desc.strip()))
    return ideas


def idea_to_project(idea, partners):
    """点子一键变协作项目。"""
    return Project(title=idea.title,
                   task=f"{idea.title}。{idea.desc}。请伙伴们协作把这个点子做成可直接使用的成果。",
                   mode="pipeline",
                   partner_ids=[p.id for p in partners[:3]])

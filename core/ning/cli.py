"""命令行：python -m ning.cli chat|partners|collab|group|project|ideas|feed|memory|goals|briefing"""
import argparse, os
from .partners import PartnerStore, Partner
from .providers import PROVIDERS
from .collaborate import collaborate
from .memory import Memory
from .agent import run_agent
from .briefing import generate_briefing
from .social import GroupChat, Project, SocialStore, run_project, generate_ideas

def keys(): return {pid: os.environ.get(p.env_key,"") for pid,p in PROVIDERS.items() if p.env_key}

def main():
    ap = argparse.ArgumentParser(prog="ning", description="多伙伴 AI 助手")
    sub = ap.add_subparsers(dest="cmd", required=True)
    sub.add_parser("partners", help="列出伙伴")
    c = sub.add_parser("chat", help="和某位伙伴聊天（带记忆/工具/选项）")
    c.add_argument("partner"); c.add_argument("message")
    t = sub.add_parser("collab", help="多伙伴协作完成任务"); t.add_argument("task")
    t.add_argument("--with", dest="with_", default="", help="伙伴名，逗号分隔，默认前三位")
    a = sub.add_parser("add", help="新建伙伴")
    a.add_argument("name"); a.add_argument("--emoji",default="🤖"); a.add_argument("--role",default="助手")
    a.add_argument("--provider",default="gemini",choices=list(PROVIDERS)); a.add_argument("--model",default="")
    a.add_argument("--personality",default="友好、靠谱。")
    sub.add_parser("memory", help="查看长期记忆")
    g = sub.add_parser("goals", help="查看/添加目标"); g.add_argument("title", nargs="?", default="")
    gr = sub.add_parser("group", help="伙伴互联群聊：伙伴们互相沟通"); gr.add_argument("topic")
    pj = sub.add_parser("project", help="协作项目：流水线/圆桌/群聊"); pj.add_argument("task")
    pj.add_argument("--mode", default="pipeline", choices=["pipeline","roundtable","group"])
    pj.add_argument("--with", dest="with_", default="")
    sub.add_parser("ideas", help="让伙伴出点子")
    sub.add_parser("feed", help="查看动态")
    b = sub.add_parser("briefing", help="生成晨间简报")
    b.add_argument("--topics", default="AI、世界政治、军事、经济、教育")
    b.add_argument("--city", default="章丘")
    args = ap.parse_args()
    store = PartnerStore(os.environ.get("NING_PARTNERS","partners.json"))
    mem = Memory(os.environ.get("NING_MEMORY","ning_memory.db"))
    if args.cmd == "partners":
        for p in store.partners: print(f"{p.emoji} {p.name}（{p.role}）— {p.provider}/{p.model}")
    elif args.cmd == "add":
        model = args.model or PROVIDERS[args.provider].models[0]
        p = store.add(Partner(args.name,args.emoji,args.role,args.personality,args.provider,model))
        print(f"已创建伙伴 {p.emoji} {p.name}（{p.provider}/{p.model}）")
    elif args.cmd == "chat":
        p = store.get(args.partner)
        r = run_agent(p, args.message, keys(), mem,
                      on_tool=lambda n,a: print(f"· 调用工具 {n} {a} ·"))
        print(f"{p.emoji} {p.name}：{r['reply']}")
        if r["options"]: print("选项：" + " | ".join(r["options"]))
    elif args.cmd == "collab":
        team = [store.get(n.strip()) for n in args.with_.split(",")] if args.with_ else store.partners[:3]
        print("协作团队：" + " → ".join(f"{p.emoji}{p.name}" for p in team))
        result = collaborate(args.task, team, keys(),
            on_step=lambda s: print(f"\n{s['emoji']} {s['partner']}（{s['model']}）：\n{s['output']}"))
        print("\n===== 最终成果 =====\n" + result["final"])
    elif args.cmd == "memory":
        facts = mem.facts()
        print("\n".join(f"- {f}" for f in facts) if facts else "（还没有长期记忆）")
    elif args.cmd == "goals":
        if args.title:
            mem.add_goal(args.title); print(f"已创建目标：{args.title}")
        for g in mem.goals():
            print(("✅ " if g["done"] else "🎯 ") + g["title"] + (f"\n{g['notes']}" if g["notes"] else ""))
    elif args.cmd == "group":
        g = GroupChat(store.partners[:3], keys(),
                      on_message=lambda m: print(f"{m['speaker']}：{m['text']}"))
        g.send(args.topic)
    elif args.cmd == "project":
        team = [store.get(n.strip()) for n in args.with_.split(",")] if args.with_ else store.partners[:3]
        social = SocialStore(os.environ.get("NING_SOCIAL","ning_social.json"))
        pr = social.add_project(Project(args.task[:20], args.task, args.mode,
                                        [p.id for p in team]))
        run_project(pr, team, keys(),
                    on_step=lambda c: print(f"\n{c.emoji} {c.partner}（{c.model}）：\n{c.text}"))
        social.save()
        social.add_feed("🤝", f"协作项目完成：{pr.title}", pr.final[:300])
        print("\n===== 最终成果 =====\n" + pr.final)
    elif args.cmd == "ideas":
        social = SocialStore(os.environ.get("NING_SOCIAL","ning_social.json"))
        for idea in generate_ideas(store.partners[0], api_keys=keys()):
            social.add_idea(idea.title, idea.desc)
            print(f"💡 {idea.title} — {idea.desc}")
    elif args.cmd == "feed":
        social = SocialStore(os.environ.get("NING_SOCIAL","ning_social.json"))
        for f in social.feed:
            print(f"{f.icon} {f.title}\n{f.body}\n")
        if not social.feed: print("（还没有动态）")
    elif args.cmd == "briefing":
        print(generate_briefing(store.partners[0], keys(), args.topics, args.city, mem))
if __name__ == "__main__": main()

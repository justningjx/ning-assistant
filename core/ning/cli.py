"""命令行：python -m ning.cli chat|ideas|feed|memory|goals|briefing|connectors|side-chats|spaces

模型选择：--provider/--model（命令前后均可）> 环境变量
NING_PROVIDER/NING_MODEL > 配置文件（--config 或 NING_ASSISTANT）> 默认。
没配 Key 时用 --provider mock 可离线体验全流程。
"""
import argparse, os
from .assistant import Assistant, load_assistant
from .providers import PROVIDERS
from .memory import Memory, MAIN
from .agent import run_agent
from .briefing import generate_briefing
from .ideas import IdeasStore, generate_ideas
from .connectors import CONNECTORS, by_name, connector_search, connector_open


def keys():
    return {pid: os.environ.get(p.env_key, "")
            for pid, p in PROVIDERS.items() if p.env_key}


def _model_args(parser):
    parser.add_argument("--provider", default=argparse.SUPPRESS,
                        choices=list(PROVIDERS), help="免费服务商预设")
    parser.add_argument("--model", default=argparse.SUPPRESS, help="模型名")
    parser.add_argument("--config", default=argparse.SUPPRESS,
                        help="助手配置文件（JSON）")
    return parser


def build_parser():
    ap = argparse.ArgumentParser(prog="ning", description="小白 —— 个人 AI 助手")
    _model_args(ap)
    sub = ap.add_subparsers(dest="cmd", required=True)

    def add(name, help):
        return _model_args(sub.add_parser(name, help=help))

    c = add("chat", "和小白聊天（带记忆/工具/选项）")
    c.add_argument("message")
    c.add_argument("--conversation", default=MAIN,
                   help="会话 id：main 为主聊天，或某个侧聊 id")

    i = add("ideas", "让小白出点子（结合目标/记忆）")
    i.add_argument("--list", action="store_true", help="只看已存点子，不新生成")

    f = add("feed", "查看动态")
    f.add_argument("--add", default="", help="手动加一条动态标题")
    f.add_argument("--body", default="", help="动态正文")

    add("memory", "查看长期记忆")
    g = add("goals", "查看/添加目标")
    g.add_argument("title", nargs="?", default="")

    b = add("briefing", "生成晨间简报")
    b.add_argument("--topics", default="AI、世界政治、军事、经济、教育")
    b.add_argument("--city", default="章丘")

    cn = add("connectors", "连接器：列出全部，或打开/搜索某个平台")
    cn.add_argument("name", nargs="?", default="", help="平台名，如 淘宝")
    cn.add_argument("--search", default="", help="在该平台搜索的关键词")

    s = add("side-chats", "侧聊：无参数列出，给标题新建")
    s.add_argument("title", nargs="?", default="")
    s.add_argument("--archive", default="", help="归档某个侧聊 id")

    sp = add("spaces", "空间：无参数列出，给名字新建")
    sp.add_argument("name", nargs="?", default="")
    return ap


def resolve_assistant(args):
    assistant = load_assistant(getattr(args, "config", None))
    provider = getattr(args, "provider", None)
    model = getattr(args, "model", None)
    if provider or model:
        assistant = Assistant(
            provider=provider or assistant.provider,
            model=model or (assistant.model if not provider else ""))
    return assistant


def main(argv=None):
    args = build_parser().parse_args(argv)
    assistant = resolve_assistant(args)
    mem = Memory(os.environ.get("NING_MEMORY", "ning_memory.db"))

    if args.cmd == "chat":
        r = run_agent(assistant, args.message, keys(), mem,
                      conversation_id=args.conversation,
                      on_tool=lambda n, a: print(f"· 调用工具 {n} {a} ·"))
        print(f"{assistant.emoji} {assistant.name}：{r['reply']}")
        if r["options"]:
            print("选项：" + " | ".join(r["options"]))
    elif args.cmd == "ideas":
        store = IdeasStore(os.environ.get("NING_IDEAS", "ning_ideas.json"))
        if not args.list:
            for idea in generate_ideas(assistant, api_keys=keys(), memory=mem):
                store.add_idea(idea.title, idea.desc)
        for idea in store.ideas:
            mark = {"fav": "⭐", "dismissed": "🚫"}.get(idea.status, "💡")
            print(f"{mark} [{idea.id}] {idea.title} — {idea.desc}")
        if not store.ideas:
            print("（还没有点子）")
    elif args.cmd == "feed":
        store = IdeasStore(os.environ.get("NING_IDEAS", "ning_ideas.json"))
        if args.add:
            store.add_feed("📌", args.add, args.body)
        for item in store.feed:
            print(f"{item.icon} {item.title}\n{item.body}\n")
        if not store.feed:
            print("（还没有动态）")
    elif args.cmd == "memory":
        facts = mem.facts()
        print("\n".join(f"- {f}" for f in facts) if facts else "（还没有长期记忆）")
    elif args.cmd == "goals":
        if args.title:
            mem.add_goal(args.title)
            print(f"已创建目标：{args.title}")
        for g in mem.goals():
            print(("✅ " if g["done"] else "🎯 ") + g["title"]
                  + (f"\n{g['notes']}" if g["notes"] else ""))
    elif args.cmd == "briefing":
        print(generate_briefing(assistant, keys(), args.topics, args.city, mem))
    elif args.cmd == "connectors":
        if not args.name:
            for c in CONNECTORS.values():
                print(f"{c.icon} {c.name} — {c.desc}")
        elif args.search:
            print(connector_search(args.name, args.search))
        else:
            print(connector_open(args.name))
            c = by_name(args.name)
            if c:
                print(f"登录：{c.login_url}\n说明：{c.api_note}")
    elif args.cmd == "side-chats":
        if args.archive:
            mem.archive_side_chat(args.archive)
            print(f"已归档侧聊 {args.archive}")
        if args.title:
            cid = mem.create_side_chat(args.title)
            print(f"已新建侧聊 [{cid}] {args.title}"
                  f"（用 chat --conversation {cid} \"...\" 继续聊）")
        chats = mem.side_chats()
        for c in chats:
            print(f"💬 [{c['id']}] {c['title']}")
        if not chats and not args.title:
            print("（还没有侧聊，给个标题即可新建）")
    elif args.cmd == "spaces":
        if args.name:
            sid = mem.create_space(args.name)
            print(f"已新建空间 [{sid}] {args.name}")
        for s in mem.spaces():
            print(f"🗂️ [{s['id']}] {s['name']}"
                  + (f" — {s['description']}" if s["description"] else "")
                  + f"（{len(mem.resources(s['id']))} 个资源）")
        if not mem.spaces() and not args.name:
            print("（还没有空间，给个名字即可新建）")


if __name__ == "__main__":
    main()

"""命令行：python -m ning.cli chat|partners|collab"""
import argparse, os, sys
from .partners import PartnerStore, Partner
from .providers import PROVIDERS
from .collaborate import collaborate
from .memory import Memory

def keys(): return {pid: os.environ.get(p.env_key,"") for pid,p in PROVIDERS.items() if p.env_key}

def main():
    ap = argparse.ArgumentParser(prog="ning", description="多伙伴 AI 助手")
    sub = ap.add_subparsers(dest="cmd", required=True)
    sub.add_parser("partners", help="列出伙伴")
    c = sub.add_parser("chat", help="和某位伙伴聊天"); c.add_argument("partner"); c.add_argument("message")
    t = sub.add_parser("collab", help="多伙伴协作完成任务"); t.add_argument("task")
    t.add_argument("--with", dest="with_", default="", help="伙伴名，逗号分隔，默认前三位")
    a = ap.add_parser("add", help="新建伙伴")
    a.add_argument("name"); a.add_argument("--emoji",default="🤖"); a.add_argument("--role",default="助手")
    a.add_argument("--provider",default="gemini",choices=list(PROVIDERS)); a.add_argument("--model",default="")
    a.add_argument("--personality",default="友好、靠谱。")
    args = ap.parse_args()
    store = PartnerStore(os.environ.get("NING_PARTNERS","partners.json"))
    if args.cmd == "partners":
        for p in store.partners: print(f"{p.emoji} {p.name}（{p.role}）— {p.provider}/{p.model}")
    elif args.cmd == "add":
        model = args.model or PROVIDERS[args.provider].models[0]
        p = store.add(Partner(args.name,args.emoji,args.role,args.personality,args.provider,model))
        print(f"已创建伙伴 {p.emoji} {p.name}（{p.provider}/{p.model}）")
    elif args.cmd == "chat":
        p, mem = store.get(args.partner), Memory()
        mem.add(p.name,"user",args.message)
        out = p.reply(mem.history(p.name), keys())
        mem.add(p.name,"assistant",out); print(f"{p.emoji} {p.name}：{out}")
    elif args.cmd == "collab":
        team = [store.get(n.strip()) for n in args.with_.split(",")] if args.with_ else store.partners[:3]
        print("协作团队：" + " → ".join(f"{p.emoji}{p.name}" for p in team))
        result = collaborate(args.task, team, keys(),
            on_step=lambda s: print(f"\n{s['emoji']} {s['partner']}（{s['model']}）：\n{s['output']}"))
        print("\n===== 最终成果 =====\n" + result["final"])
if __name__ == "__main__": main()

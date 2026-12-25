"""晨间简报：由小白生成（天气 + 关注领域 + 目标建议）。"""
from .agent import strip_protocol
from . import tools as toolmod


def generate_briefing(assistant, api_keys=None,
                      topics="AI、世界政治、军事、经济、教育",
                      city="章丘", memory=None):
    weather = ""
    try:
        weather = toolmod.weather(city)
    except Exception:
        pass
    goals = ""
    if memory:
        active = [g["title"] for g in memory.goals() if not g["done"]]
        if active:
            goals = "用户当前目标：" + "、".join(active) + "。"
    prompt = (f"请生成今天的晨间简报，中文，像朋友早上发来的一条消息，简洁分条、说人话。"
              f"关注领域：{topics}。"
              + (f"本地天气（{city}）：{weather}。" if weather else "") + goals
              + "结构用文字小标题，不要用 emoji 图标：天气一句话；关注领域各一条要点"
                "（没有实时新闻源时给出今日值得关注的方向，并注明是建议关注、非实时新闻）；"
                "结合目标给一句今日建议。不要编造新闻和数据。")
    out = assistant.client(api_keys).chat([{"role": "user", "content": prompt}])
    text = strip_protocol(out)
    # v0.6.9 生日主动问候/提前一天提醒（本机判断，每天一次）放在简报最前面
    from .local_brain import birthday_greeting
    greet = birthday_greeting(memory)
    return (greet + "\n\n" + text) if greet else text

"""人生大事记 / 自传回忆（v0.7.8，与三端同步）。

通话久不聊且判定喜欢聊才主动问要不要写自传；不想被打扰绝不话唠；
话题童年/求学/工作/家人/转折，温和追问，往事整理成书；
想聊其他话题也陪聊，不困在自传里。
"""
import re

TOPICS = ["童年记忆", "求学岁月", "工作与选择", "家人与朋友", "人生的转折"]
OPENERS = [
    "从童年说起吧。小时候，家里是什么模样？有没有一件到现在还记得很清楚的小事？",
    "聊聊求学岁月吧。那时的课堂与伙伴，还记得吗？哪位老师或同学让你印象最深？",
    "说说工作与选择吧。初入社会时，有哪些难忘的事？第一份工作是怎样开始的？",
    "聊聊家人与朋友吧。这一路走来，有哪些珍重的相遇？谁对你的影响最大？",
    "说说人生的转折吧。有没有一个决定或一次变故，让后来的路不一样了？",
]
STAGES = [
    ("我的童年", "小时候，家里是什么模样？"),
    ("10", "那时的课堂与伙伴，还记得吗？"),
    ("20", "初入社会时，有哪些难忘的事？"),
    ("30", "三十岁之后，哪些经历仍记得？"),
    ("40", "在陌生的城市，怎样安下了家？"),
    ("50", "那时有哪些重要的转折？"),
    ("60", "这些年，有哪些难忘的人和事？"),
    ("70", "一路走来，有哪些珍重的相遇？"),
    ("80", "有哪些故事，还想讲给家人听？"),
    ("90", "这些年，什么让您最感欣慰？"),
    ("100", "这一生，最想留下哪段回忆？"),
    ("未知年岁", "用法说明：怎样留下人生…"),
]
IDLE_PROMPT = (
    "咱们就这样安安静静待着也挺好。要不，我陪你聊聊从前？把你的故事一段段讲给我听，"
    "我帮你整理成一本属于你自己的自传。想从童年说起，还是先聊聊家人？"
    "不想聊也没关系，咱们接着随便说话。"
)
INTRO = (
    "从一段往事说起，或聊聊人生感悟，我们整理成书。\n"
    "不用想好怎么说，想到哪儿说到哪儿就行；我会慢慢问，你慢慢讲。"
    "每一段都只存在这台手机上，攒多了就能导出成一本书。"
)


def wants_bio(text):
    return bool(re.search(r"写自传|自传|人生大事记|回忆过往|整理成书|人生故事", text or ""))


def declines(text):
    s = (text or "").strip()
    return s in {"不用了", "不想聊", "先不聊", "算了", "不写", "没兴趣"} or "不想写自传" in s


def wants_no_disturb(text):
    return bool(re.search(r"别打扰|不要打扰|不想被打扰|不要主动|安静点|话太多了|太话唠", text or ""))


def wants_chatty(text):
    return bool(re.search(r"喜欢聊天|多陪我聊|陪我聊聊|主动找我聊|爱聊天", text or ""))


def topic_of(text):
    s = text or ""
    for t in TOPICS:
        if t in s:
            return t
    if re.search(r"童年|小时候|儿时", s):
        return TOPICS[0]
    if re.search(r"求学|上学|老师|同学", s):
        return TOPICS[1]
    if re.search(r"工作|上班|职业", s):
        return TOPICS[2]
    if re.search(r"家人|朋友|奶奶|爷爷|妈妈|爸爸", s):
        return TOPICS[3]
    if re.search(r"转折|决定|变故", s):
        return TOPICS[4]
    return None


def opener(topic):
    return OPENERS[TOPICS.index(topic) if topic in TOPICS else 0]


def gentle_reply(topic, story, turn):
    head = "谢谢你愿意把这一段讲给我听。" if turn <= 0 else "嗯，我听着呢，这一段我记下来了。"
    if len((story or "").strip()) <= 6:
        return head + "你慢慢说，那时候是什么情景？身边都有谁？"
    qs = [
        "我想先问一句：这段大概是你多大年纪、什么阶段的事？是还没上学，还是上学时候的？",
        "后来呢？这件事之后，家里人有没有再提起过，还是就这么过去了，只有你自己一直记着？",
        "那时候你心里是什么感受？现在再想起这一段，想法和当年一样吗？",
        "这一段里，有没有哪句话、哪个人，到现在还留在你心里？",
    ]
    return head + qs[turn % len(qs)]


def can_prompt_idle(no_disturb, habit_score, last_prompt_ts, now):
    """判定习惯：喜欢聊（分>=2）才主动；不想被打扰/未知/冷却期绝不话唠。"""
    if no_disturb or habit_score < 2:
        return False
    return not last_prompt_ts or now - last_prompt_ts >= 3 * 24 * 3600


def habit_from_history(user_msg_count, user_total_chars):
    if user_msg_count >= 20 or user_total_chars >= 1500:
        return 3
    if user_msg_count >= 8 or user_total_chars >= 500:
        return 2
    if user_msg_count >= 3:
        return 1
    return 0


def is_other_topic(text):
    """想聊其他话题也陪聊：明确换话题或办事/提问类，退出自传模式正常回复。"""
    s = text or ""
    return bool(re.search(r"聊聊别的|聊点别的|换个话题|换话题|不想聊这个", s)) or bool(
        re.search(r"天气|几点|新闻|笑话|提醒我|闹钟|打开|搜索|查一下|等于多少", s))


def book_text(stories):
    """stories: [(topic, stage, text), ...] 按话题分章整理成书，不编造。"""
    out = ["# 人生大事记\n", "——一段段往事，慢慢讲，慢慢记。\n", f"共 {len(stories)} 段往事。\n"]
    if not stories:
        out.append("\n（还没有记下往事。和小白聊聊童年、求学、工作、家人或人生的转折，"
                   "这里就会慢慢长成一本书。）\n")
        return "".join(out)
    for topic in TOPICS:
        in_topic = [s for s in stories if s[0] == topic]
        if not in_topic:
            continue
        out.append(f"\n## {topic}\n")
        for _, stage, text in in_topic:
            if stage:
                out.append(f"\n**{stage}**\n")
            out.append(f"\n{text.strip()}\n")
    out.append("\n---\n（由小白陪聊整理，故事只存在你的手机上。）\n")
    return "".join(out)

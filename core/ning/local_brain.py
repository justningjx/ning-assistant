"""本机小脑 LocalBrain（v0.6.9）：短句明确意图本地直答，不绕云端模型。

覆盖：闲聊问候 / 身份 / 时间日期 / 计算 / 单位换算 / 提醒 / 笔记 / 记忆 / 目标。
防误答原则：只认短句、明确意图；匹配不上返回 None，调用方走云端模型。
长句、带「为什么/怎么/帮我写」等复杂诉求一律不接，宁可慢一点也不答错。
与 iOS Tools.swift / 鸿蒙 Tools.ets 里的 LocalBrain 同规则同步。
"""
from __future__ import annotations
import re
from datetime import datetime, timedelta

_WEEK = "一二三四五六日"
_CN_DIGITS = {"零": 0, "一": 1, "二": 2, "两": 2, "三": 3, "四": 4, "五": 5,
              "六": 6, "七": 7, "八": 8, "九": 9}


def _cn_number(s):
    """简单中文数字：一~九十九、几百（如 十分钟、二十五、两百）。解析不了返回 None。"""
    if not s:
        return None
    if s.isdigit():
        return int(s)
    total, section, num = 0, 0, None
    units = {"十": 10, "百": 100, "千": 1000}
    for ch in s:
        if ch in _CN_DIGITS:
            num = _CN_DIGITS[ch]
        elif ch in units:
            section += (num if num is not None else 1) * units[ch]
            num = None
        else:
            return None
    total = section + (num or 0)
    return total if total > 0 else None


def _fmt(v):
    """数字显示：整数不带小数点，小数最多 8 位去尾零。"""
    if v is None or v != v or v in (float("inf"), float("-inf")):
        return None
    r = round(float(v), 8)
    if r == int(r) and abs(r) < 1e15:
        return str(int(r))
    return f"{r:.8f}".rstrip("0").rstrip(".")


def _eval_expr(expr):
    """安全四则运算（递归下降，不用 eval）：+ - * / % ^ 括号 一元负号 百分号后缀。"""
    s = expr.replace(" ", "").replace("×", "*").replace("÷", "/")
    if not s or len(s) > 60 or not re.fullmatch(r"[0-9.+\-*/()%^]+", s):
        return None
    pos = 0

    def peek():
        return s[pos] if pos < len(s) else ""

    def parse_expr():
        nonlocal pos
        v = parse_term()
        while peek() in ("+", "-"):
            op = s[pos]; pos += 1
            r = parse_term()
            v = v + r if op == "+" else v - r
        return v

    def parse_term():
        nonlocal pos
        v = parse_factor()
        while peek() in ("*", "/", "%"):
            op = s[pos]; pos += 1
            r = parse_factor()
            if op == "*":
                v = v * r
            elif op == "/":
                if r == 0:
                    raise ZeroDivisionError
                v = v / r
            else:
                if r == 0:
                    raise ZeroDivisionError
                v = v % r
        return v

    def parse_factor():
        nonlocal pos
        v = parse_unary()
        if peek() == "^":
            pos += 1
            e = parse_factor()
            if abs(e) > 64 or abs(v) > 1e6:
                raise ValueError("指数太大")
            v = v ** e
        return v

    def parse_unary():
        nonlocal pos
        if peek() == "-":
            pos += 1
            return -parse_unary()
        if peek() == "+":
            pos += 1
            return parse_unary()
        return parse_postfix()

    def parse_postfix():
        nonlocal pos
        v = parse_atom()
        while peek() == "%":
            pos += 1
            v = v / 100.0
        return v

    def parse_atom():
        nonlocal pos
        if peek() == "(":
            pos += 1
            v = parse_expr()
            if peek() != ")":
                raise ValueError("括号不配对")
            pos += 1
            return v
        start = pos
        while pos < len(s) and (s[pos].isdigit() or s[pos] == "."):
            pos += 1
        if start == pos:
            raise ValueError("不是数字")
        return float(s[start:pos])

    try:
        v = parse_expr()
    except ZeroDivisionError:
        return "div0"
    except Exception:
        return None
    if pos != len(s):
        return None
    return v


# 单位换算表：类别 -> {单位: 换算到基准单位的倍数}
_UNITS = {
    "length": {"公里": 1000, "千米": 1000, "km": 1000, "米": 1, "m": 1,
               "厘米": 0.01, "cm": 0.01, "毫米": 0.001, "mm": 0.001,
               "英里": 1609.344, "英尺": 0.3048, "英寸": 0.0254,
               "丈": 10 / 3, "尺": 1 / 3, "寸": 1 / 30},
    "weight": {"公斤": 1, "千克": 1, "kg": 1, "克": 0.001, "g": 0.001,
               "斤": 0.5, "两": 0.05, "磅": 0.45359237, "吨": 1000, "t": 1000},
    "volume": {"升": 1, "l": 1, "毫升": 0.001, "ml": 0.001, "立方米": 1000},
    "area": {"平方米": 1, "平方公里": 1e6, "平方千米": 1e6, "亩": 2000 / 3,
             "公顷": 10000, "平方厘米": 0.0001},
    "time": {"小时": 3600, "h": 3600, "分钟": 60, "min": 60, "秒": 1, "s": 1,
             "天": 86400},
}
_UNIT_CAT = {u: cat for cat, table in _UNITS.items() for u in table}
# 长单位优先匹配，避免「平方公里」被「公里」截胡、「千克」被「克」截胡
_UNIT_RE = "|".join(sorted((re.escape(u) for u in _UNIT_CAT),
                           key=len, reverse=True))


def _convert(compact):
    m = re.fullmatch(
        r"(?:把)?(-?\d+(?:\.\d+)?|[一二两三四五六七八九十百]+)(" + _UNIT_RE + r")"
        r"(?:等于|是|换算成|换成|转成|合)?(?:多少)?(" + _UNIT_RE + r")(?:呢)?",
        compact, re.I)
    if m:
        amount = float(m.group(1)) if re.fullmatch(r"-?[\d.]+", m.group(1)) \
            else _cn_number(m.group(1))
        src, dst = m.group(2).lower(), m.group(3).lower()
        if amount is not None and _UNIT_CAT.get(src) == _UNIT_CAT.get(dst) \
                and src in _UNIT_CAT:
            cat = _UNIT_CAT[src]
            v = amount * _UNITS[cat][src] / _UNITS[cat][dst]
            return f"{_fmt(amount)}{m.group(2)} = {_fmt(v)}{m.group(3)}"
        return None
    # 温度：摄氏 <-> 华氏
    m = re.fullmatch(
        r"(-?\d+(?:\.\d+)?)(摄氏度|华氏度|℃|℉)(?:等于|是|换算成|换成)?(?:多少)?"
        r"(摄氏度|华氏度|℃|℉)(?:呢)?", compact)
    if m:
        amount, src, dst = float(m.group(1)), m.group(2), m.group(3)
        src_c = src in ("摄氏度", "℃")
        dst_c = dst in ("摄氏度", "℃")
        if src_c == dst_c:
            return None
        v = amount * 9 / 5 + 32 if src_c else (amount - 32) * 5 / 9
        return f"{_fmt(amount)}{src} = {_fmt(v)}{dst}"
    return None


def _calc_reply(compact):
    m = re.fullmatch(r"(\d+(?:\.\d+)?)的百分之(\d+(?:\.\d+)?)(?:是多少)?", compact)
    if m:
        v = float(m.group(1)) * float(m.group(2)) / 100
        return f"{m.group(1)}的百分之{m.group(2)}是{_fmt(v)}"
    m = re.fullmatch(r"(\d+(?:\.\d+)?)的(平方|立方)(?:是多少)?", compact)
    if m:
        v = float(m.group(1)) ** (2 if m.group(2) == "平方" else 3)
        return f"{m.group(1)}的{m.group(2)}是{_fmt(v)}"
    expr = None
    m = re.fullmatch(r"(?:帮我)?(?:算一下|算算|计算)[:：]?(.+)", compact)
    if m:
        expr = m.group(1)
    else:
        m = re.fullmatch(r"(.+?)(?:等于多少|是多少|等于几)", compact)
        if m:
            expr = m.group(1)
        elif re.fullmatch(r"[0-9.+\-*/()×÷%^]+", compact) \
                and re.search(r"[+\-*/×÷^%]", compact) \
                and re.search(r"\d", compact):
            expr = compact
    if not expr:
        return None
    e = (expr.replace("乘以", "*").replace("除以", "/")
             .replace("加上", "+").replace("减去", "-")
             .replace("乘", "*").replace("除", "/")
             .replace("加", "+").replace("减", "-")
             .replace("×", "*").replace("÷", "/"))
    # 只认纯算式：混了汉字/字母说明不是简单计算，交云端
    if not re.fullmatch(r"[0-9.+\-*/()%^]+", e) or not re.search(r"\d", e):
        return None
    if not re.search(r"[+\-*/^%]", e[1:]):   # 没有运算符（如单个数字）不接
        return None
    if re.fullmatch(r"\d{4}-\d{1,2}-\d{1,2}", e):   # 像日期不算数，防误答
        return None
    v = _eval_expr(e)
    if v == "div0":
        return "除数不能是 0 哦，换个数我再帮你算。"
    if v is None or _fmt(v) is None:
        return None
    shown = e.replace("*", " × ").replace("/", " ÷ ") \
             .replace("+", " + ").replace("-", " - ")
    return f"{shown.strip()} = {_fmt(v)}"


def _date_text(d):
    return f"{d.year}年{d.month}月{d.day}日，星期{_WEEK[d.weekday()]}"


def _time_reply(compact, now):
    if compact in ("现在几点", "几点了", "现在几点了", "现在几点钟", "几点钟",
                   "现在什么时间", "现在的时间", "告诉我时间", "请问现在几点",
                   "现在是几点"):
        return (f"现在是{now.hour}点{now.minute:02d}分，"
                f"{_date_text(now)}。")
    m = re.fullmatch(r"(今天|明天|后天|昨天)(?:是)?(几号|几月几号|星期几|周几|礼拜几|日期)",
                     compact)
    if m:
        offset = {"今天": 0, "明天": 1, "后天": 2, "昨天": -1}[m.group(1)]
        d = now + timedelta(days=offset)
        if m.group(2) in ("星期几", "周几", "礼拜几"):
            return f"{m.group(1)}是星期{_WEEK[d.weekday()]}（{d.month}月{d.day}日）。"
        return f"{m.group(1)}是{_date_text(d)}。"
    return None


_GREETINGS = {
    "在吗": "在呢，我是小白，有什么事交给我？",
    "在不在": "在呢，我是小白，有什么事交给我？",
    "你在吗": "在呢，我是小白，有什么事交给我？",
    "谢谢": "不客气，应该的。还有什么想让我做的？",
    "谢谢你": "不客气，应该的。还有什么想让我做的？",
    "多谢": "不客气，应该的。还有什么想让我做的？",
    "辛苦了": "不辛苦，能帮上你就好。",
    "再见": "再见啦，想我了随时喊我。",
    "拜拜": "拜拜，回头见。",
    "回头见": "好，回头见。",
    "晚安": "晚安，好好休息，明天见。",
    "你好吗": "我挺好的，谢谢你惦记。你呢，今天怎么样？",
    "最近怎么样": "我挺好的，天天陪着你。你最近怎么样？",
    "吃了吗": "我不用吃饭，倒是你，吃了没？别饿着。",
    "你吃饭了吗": "我不用吃饭，倒是你，吃了没？别饿着。",
    "哈哈": "哈哈，什么事这么开心，说来听听？",
    "哈哈哈": "哈哈，什么事这么开心，说来听听？",
    "好的": "嗯，我在。还有什么事交给我？",
    "知道了": "嗯，我在。还有什么事交给我？",
    "嗯嗯": "嗯，我在。还有什么事交给我？",
    "ok": "嗯，我在。还有什么事交给我？",
}
_IDENTITY = {
    "你是谁": "我是小白，你的个人 AI 助手。能陪你聊天、查天气、算数、记事、"
              "设提醒、记目标，填上免费模型 Key 后还能聊得更聪明。",
    "你叫什么": "我叫小白。",
    "你叫什么名字": "我叫小白。",
    "你是什么": "我是小白，你的个人 AI 助手，住在你这台设备里。",
    "介绍一下你自己": "我是小白，你的个人 AI 助手。能陪你聊天、查天气、算数、"
                      "记事、设提醒、记目标，填上免费模型 Key 后还能聊得更聪明。",
    "自我介绍一下": "我是小白，你的个人 AI 助手。能陪你聊天、查天气、算数、"
                    "记事、设提醒、记目标，填上免费模型 Key 后还能聊得更聪明。",
    "你是小白吗": "对呀，我就是小白。",
    "你是机器人吗": "我是小白，一个 AI 助手，算半个机器人吧，不过我更想当你的朋友。",
    "你是ai吗": "对，我是 AI 助手小白，不过聊天办事都尽量像朋友一样自然。",
    "你多大了": "我刚出生没多久，还是个小宝宝，不过干活不含糊。",
    "你住在哪": "我就住在你这台设备里，你喊我我就出来。",
    "你住在哪里": "我就住在你这台设备里，你喊我我就出来。",
    "你能干什么": "我能陪你聊天、查天气、联网搜索、算数和单位换算、记笔记、"
                  "设提醒、记住你说的话、帮你记目标，还能打开微信淘宝这些 App。"
                  "你直接说事就行。",
    "你会什么": "我能陪你聊天、查天气、联网搜索、算数和单位换算、记笔记、"
                "设提醒、记住你说的话、帮你记目标，还能打开微信淘宝这些 App。"
                "你直接说事就行。",
    "你有什么功能": "我能陪你聊天、查天气、联网搜索、算数和单位换算、记笔记、"
                    "设提醒、记住你说的话、帮你记目标，还能打开微信淘宝这些 App。"
                    "你直接说事就行。",
    "你能做什么": "我能陪你聊天、查天气、联网搜索、算数和单位换算、记笔记、"
                  "设提醒、记住你说的话、帮你记目标，还能打开微信淘宝这些 App。"
                  "你直接说事就行。",
    "你会干什么": "我能陪你聊天、查天气、联网搜索、算数和单位换算、记笔记、"
                  "设提醒、记住你说的话、帮你记目标，还能打开微信淘宝这些 App。"
                  "你直接说事就行。",
}


def _greeting(compact, now):
    if compact in _GREETINGS:
        return _GREETINGS[compact]
    if compact in _IDENTITY:
        return _IDENTITY[compact]
    if compact in ("你好", "您好", "你好呀", "你好啊", "hi", "hello", "hey",
                   "嗨", "哈喽"):
        h = now.hour
        when = "早上好" if 5 <= h < 11 else "中午好" if h < 14 else \
            "下午好" if h < 18 else "晚上好" if h < 23 else "夜深了"
        return f"{when}，我是小白。有什么事交给我？"
    if compact in ("早上好", "上午好", "中午好", "下午好", "晚上好"):
        return f"{compact}，我是小白。有什么事交给我？"
    return None


def _reminder(compact, memory, now):
    """提醒：X分钟后提醒我Y / 提醒我X分钟后Y / 明天8点提醒我Y / 提醒我明天8点Y。"""
    due, content, explicit_day = None, "", False
    m = re.fullmatch(r"(\d+|[一二两三四五六七八九十百]+)(分钟|小时|秒)后提醒我(.+)",
                     compact) or \
        re.fullmatch(r"提醒我(\d+|[一二两三四五六七八九十百]+)(分钟|小时|秒)后(.+)",
                     compact)
    if m:
        n = _cn_number(m.group(1))
        if not n or n <= 0:
            return None
        secs = n * {"秒": 1, "分钟": 60, "小时": 3600}[m.group(2)]
        if secs > 7 * 86400:
            return None
        due, content = now + timedelta(seconds=secs), m.group(3)
    else:
        pat = (r"(今天|明天|后天)?(早上|上午|中午|下午|晚上)?"
               r"(\d{1,2})点(?:(\d{1,2})分?|(半))?")
        m = re.fullmatch(pat + r"提醒我(.+)", compact) or \
            re.fullmatch(r"提醒我" + pat + r"(.+)", compact) or \
            re.fullmatch(pat + r"叫(?:我|醒我)(.*)", compact)
        if not m:
            alarm = re.fullmatch(r"(?:定个|设个|定|设)?闹钟(?:定在|设在)?" + pat, compact)
            if alarm:
                # 闹钟默认叫起床，补齐内容组与上面一致
                class _M:
                    def __init__(self, g): self._g = g
                    def group(self, i): return self._g[i - 1] if i <= len(self._g) else ""
                m = _M(list(alarm.groups()) + ["起床"])
        if not m:
            return None
        day, period, hour = m.group(1), m.group(2), int(m.group(3))
        minute = 30 if m.group(5) else int(m.group(4) or 0)
        content = m.group(6) or "起床"
        if hour > 23 or minute > 59:
            return None
        if period in ("下午", "晚上") and hour < 12:
            hour += 12
        elif period == "中午" and hour < 11:
            hour += 12
        explicit_day = bool(day)
        offset = {"今天": 0, "明天": 1, "后天": 2}.get(day, 0)
        due = (now + timedelta(days=offset)).replace(
            hour=hour, minute=minute, second=0, microsecond=0)
        if due <= now:
            if explicit_day:
                return "这个时间已经过了，你是说明天这个点吗？"
            due += timedelta(days=1)
    content = content.strip("：:，, ")
    if not content or len(content) > 60:
        return None
    if memory is None:
        return None            # 没地方存就不答应，交云端
    memory.add_reminder(content, due.timestamp())
    when = (f"{due.month}月{due.day}日{due.hour}点{due.minute:02d}分"
            if due.date() != now.date()
            else f"今天{due.hour}点{due.minute:02d}分")
    return f"好，记下了：{when}提醒你{content}（已存在本机）。"


def _store_commands(text, compact, memory):
    """记住 / 记笔记 / 建目标 / 查看列表。明确命令才接，问句不接。"""
    if memory is None:
        return None
    # 查看类（短句精确）
    if compact in ("我的笔记", "查看笔记", "看一下笔记", "看看我的笔记",
                   "笔记列表", "我记了什么笔记"):
        ns = memory.notes()
        if not ns:
            return "笔记还是空的。你说「记一下……」我就会记下来。"
        return "你的笔记：\n" + "\n".join(
            f"{i + 1}. {n}" for i, n in enumerate(ns[-10:]))
    if compact in ("你记得什么", "你记住了什么", "我让你记过什么", "查看记忆",
                   "我的记忆", "你都记得什么"):
        facts = memory.facts()
        if not facts:
            return "我还没记住什么。你说「记住……」我就会记下来。"
        return "我记得这些：\n" + "\n".join(f"- {f}" for f in facts[-10:])
    if compact in ("我的目标", "我的目标是什么", "查看目标", "看看我的目标",
                   "我有什么目标", "目标列表"):
        goals = [g for g in memory.goals() if not g["done"]]
        if not goals:
            return "还没定目标。你说「新建目标……」我就帮你记下来盯着。"
        return "你的目标：\n" + "\n".join(f"- {g['title']}" for g in goals)
    if compact in ("我的提醒", "查看提醒", "看看我的提醒", "提醒列表",
                   "我设了什么提醒"):
        rs = memory.reminders()
        if not rs:
            return "现在没有待提醒的事。你说「10分钟后提醒我……」就行。"
        lines = []
        for r in rs:
            d = datetime.fromtimestamp(r["due"])
            lines.append(f"- {d.month}月{d.day}日{d.hour}点{d.minute:02d}分：{r['text']}")
        return "待提醒：\n" + "\n".join(lines)
    # 记忆搜索（本机搜记忆/笔记/目标，不联网）
    m = re.fullmatch(r"(?:搜一下|找一下|查一下)(?:我的)?(?:记忆|笔记)(?:里)?(?:关于)?(.+)",
                     compact) or re.fullmatch(r"我记过关于(.+)的吗", compact)
    if m and 1 <= len(m.group(1)) <= 20:
        kw = m.group(1)
        hits = [x for x in memory.facts() + memory.notes()
                + [g["title"] for g in memory.goals()] if kw in x]
        if not hits:
            return f"我翻了翻本机记忆，没找到和「{kw}」有关的。"
        return "找到了：\n" + "\n".join(f"- {h}" for h in hits[:10])
    # 写入类：明确前缀 + 内容（问句/反问不接，防误答）
    if compact.endswith(("吗", "么")) or "刚才" in compact:
        return None
    m = re.fullmatch(r"(?:请|帮我)?记住[:：，,]?\s*(.+)", text)
    if m and m.group(1).strip():
        fact = m.group(1).strip()
        memory.remember_fact(fact)
        return f"好，记下了：{fact}。以后聊到这事，我会想起来的。"
    m = re.fullmatch(r"(?:帮我)?(?:记一下|记个笔记|记笔记|写个笔记)[:：，,]?\s*(.+)",
                     text)
    if m and m.group(1).strip():
        note = m.group(1).strip()
        memory.add_note(note)
        return f"记到笔记里了：{note}"
    m = re.fullmatch(r"(?:新建目标|设定目标|定个目标|我的目标是)[:：，,]?\s*(.+)",
                     text)
    if m and m.group(1).strip() and "什么" not in m.group(1):
        title = m.group(1).strip()
        memory.add_goal(title)
        return f"好，目标记下了：{title}。我会陪你盯着进展。"
    return None


def try_local_reply(text, memory=None, now=None):
    """本机快答入口：命中返回回复字符串；匹配不上返回 None（走云端）。

    防误答：总长超限、多行、复杂诉求关键词一律不接（明确存储命令除外，
    但也限长）。memory 为 None 时只答问候/身份/时间/计算/换算。
    """
    if not text:
        return None
    raw = str(text).strip()
    if not raw or "\n" in raw:
        return None
    # 去掉句尾标点与语气词尾巴后做紧凑匹配（内容提取仍用原文）
    stripped = raw.rstrip("。！？!?~～… ")
    compact = re.sub(r"\s+", "", stripped).lower()
    if not compact or len(compact) > 120:
        return None
    now = now or datetime.now()
    # 生日命令优先（记住生日/谁过生日/导入生日文件）
    reply = _birthday_command(stripped, compact, memory, now)
    if reply:
        return reply
    # 明确存储命令（记住/笔记/目标/提醒/查看）优先，内容可稍长
    reply = _store_commands(stripped, compact, memory)
    if reply:
        return reply
    reply = _reminder(compact, memory, now)
    if reply:
        return reply
    # 以下只认短句：超过 40 字基本是复杂诉求，交云端
    if len(compact) > 40:
        return None
    reply = _weather_cache_reply(compact)
    if reply:
        return reply
    # 复杂诉求关键词：哪怕短也交云端（天气/搜索需联网，写作分析需模型）
    if re.search(r"为什么|怎么|如何|帮我写|写一|分析|解释|推荐|天气|新闻|"
                 r"搜索|查一下|讲个|故事|笑话|翻译|评价|觉得", compact):
        return None
    return (_greeting(compact, now) or _time_reply(compact, now)
            or _convert(compact) or _calc_reply(compact))


# ---------- 生日：记住 / 当天问候 / 提前一天提醒 / 日历联系人导入（本机） ----------
def _weather_cache_reply(compact):
    """天气缓存：30 分钟内查过同城就本机直答，过期返回 None 走云端工具刷新。"""
    city = None
    if compact in ("天气怎么样", "今天天气怎么样", "天气如何"):
        city = "章丘"
    else:
        m = re.fullmatch(r"([一-鿿]{2,6})(?:的)?天气(?:怎么样|如何)?", compact)
        if m:
            city = m.group(1)
    if not city:
        return None
    from . import tools as _tools
    hit = _tools.cached_weather(city)
    if not hit:
        return None
    text, minutes = hit
    return text + f"（{max(1, minutes)}分钟前刚查过）"


def _birthday_command(text, compact, memory, now):
    if memory is None:
        return None
    # 导入手机导出的日历/联系人文件（.ics/.vcf），本机解析不上传
    m = re.fullmatch(r"导入生日(?:文件)?[:：]?\s*(.+)", text)
    if m:
        path = m.group(1).strip().strip("\"'")
        try:
            count = import_birthdays_file(path, memory)
        except Exception:
            return f"没读到这个文件：{path}。把手机日历/联系人导出的 .ics 或 .vcf 文件路径发我就行。"
        if count == 0:
            return "文件里没找到生日信息。日历里标题带「生日」的事件、联系人里的生日我都能认。"
        return (f"导入好了，读到{count}个生日，已存本机。"
                "我会提前一天提醒你，当天也会再提醒一次。")
    m = re.fullmatch(r"(?:记住)?(.{1,6}?)的?生日是(\d{1,2})月(\d{1,2})[日号]", compact)
    if m:
        name, month, day = m.group(1), int(m.group(2)), int(m.group(3))
        if name.startswith("记住"):
            name = name[2:]
        if name in ("我", "我的", ""):
            name = "我"
        if "谁" in name or "什么" in name or not (1 <= month <= 12 and 1 <= day <= 31):
            return None
        memory.save_birthday(name, month, day, "manual")
        if name == "我":
            return (f"记住了，你的生日是{month}月{day}日。"
                    "当天我会主动向你问候，提前一天也会提醒你。")
        return (f"记住了，{name}的生日是{month}月{day}日。"
                "我会提前一天提醒你，当天也会再提醒一次。")
    all_b = memory.birthdays()
    if compact in ("我的生日是什么时候", "我生日几号", "我的生日是几号",
                   "我生日是什么时候"):
        me = next((b for b in all_b if b["name"] == "我"), None)
        if me:
            return f"你的生日是{me['month']}月{me['day']}日，我记着呢。"
        return ("你还没告诉我你的生日。说「记住我的生日是X月X日」我就记下来，"
                "当天向你问候。")
    def on(offset):
        d = now + timedelta(days=offset)
        return [b for b in all_b if b["month"] == d.month and b["day"] == d.day]
    if compact in ("今天谁生日", "谁今天过生日", "今天谁过生日"):
        lst = on(0)
        if not lst:
            return "今天没有人生日。"
        return "今天过生日的是：" + "、".join(
            "你自己，生日快乐！" if b["name"] == "我" else b["name"]
            for b in lst) + "。"
    if compact in ("明天谁生日", "谁明天过生日", "明天谁过生日"):
        lst = on(1)
        if not lst:
            return "明天没有人生日。"
        return "明天过生日的是：" + "、".join(
            "你自己" if b["name"] == "我" else b["name"]
            for b in lst) + "，记得提前准备祝福。"
    if compact in ("最近谁过生日", "谁快过生日了", "最近谁生日"):
        upcoming = []
        for b in all_b:
            for add in range(31):
                d = now + timedelta(days=add)
                if d.month == b["month"] and d.day == b["day"]:
                    upcoming.append((add, b))
                    break
        if not upcoming:
            return "最近一个月没有人生日。"
        upcoming.sort(key=lambda x: x[0])
        return "最近的生日：\n" + "\n".join(
            f"- {'你' if b['name'] == '我' else b['name']}：{b['month']}月{b['day']}日"
            + ("（就是今天）" if add == 0 else f"（还有{add}天）")
            for add, b in upcoming)
    return None


def birthday_greeting(memory, now=None):
    """主动问候：今天生日问候 + 明天生日提前提醒（每天只说一次，本机判断）。

    晨间简报/打开聊天时调用；无生日或今天已说过返回 None。
    """
    if memory is None:
        return None
    now = now or datetime.now()
    stamp = now.strftime("%Y-%m-%d")
    if memory.recall("last_birthday_greet") == stamp:
        return None
    all_b = memory.birthdays()
    today = [b for b in all_b if b["month"] == now.month and b["day"] == now.day]
    tmr = now + timedelta(days=1)
    tomorrow = [b for b in all_b if b["month"] == tmr.month and b["day"] == tmr.day]
    if not today and not tomorrow:
        return None
    memory.remember("last_birthday_greet", stamp)
    parts = []
    for b in today:
        parts.append("生日快乐！今天是你的生日，愿你新的一岁顺顺利利，有什么愿望说给我听。"
                     if b["name"] == "我"
                     else f"今天是{b['name']}的生日，别忘了送上祝福。")
    for b in tomorrow:
        parts.append("提醒一下，明天是你的生日。" if b["name"] == "我"
                     else f"提醒一下，明天是{b['name']}的生日，记得提前准备祝福。")
    return "\n".join(parts)


def import_birthdays_ics(text, memory):
    """解析日历 .ics：标题含「生日」的事件 -> 生日（本机解析）。返回条数。"""
    count = 0
    for block in re.findall(r"BEGIN:VEVENT(.*?)END:VEVENT", text, re.S):
        title = re.search(r"^SUMMARY[^:]*:(.+)$", block, re.M)
        start = re.search(r"^DTSTART[^:]*:(\d{4})(\d{2})(\d{2})", block, re.M)
        if not title or not start or "生日" not in title.group(1):
            continue
        name = title.group(1).strip().replace("的生日", "").replace("生日", "").strip()
        memory.save_birthday(name or "家人", int(start.group(2)),
                             int(start.group(3)), "calendar")
        count += 1
    return count


def import_birthdays_vcf(text, memory):
    """解析联系人 .vcf：FN + BDAY -> 生日（本机解析）。返回条数。"""
    count = 0
    for block in re.findall(r"BEGIN:VCARD(.*?)END:VCARD", text, re.S):
        name = re.search(r"^FN[^:]*:(.+)$", block, re.M)
        bday = re.search(r"^BDAY[^:]*:(?:\d{4}-?)?-?(\d{2})-?(\d{2})", block, re.M)
        if not name or not bday:
            continue
        memory.save_birthday(name.group(1).strip(), int(bday.group(1)),
                             int(bday.group(2)), "contact")
        count += 1
    return count


def import_birthdays_file(path, memory):
    """从手机导出的 .ics/.vcf 文件导入生日（Python 版对应手机端读日历/联系人）。"""
    with open(path, encoding="utf-8", errors="ignore") as f:
        text = f.read()
    if "BEGIN:VCARD" in text:
        return import_birthdays_vcf(text, memory)
    return import_birthdays_ics(text, memory)


def call_ack(text):
    """v0.7.5 通话回应人性化（纯本地规则）：先听懂再回应。
    问时间/日期/计算/闲聊/普通提问直接答，不机械应「好嘞」；
    问天气应查天气；明确办事（查/提醒/打开/写做）才先应一句。
    None 表示直接回复即可。"""
    s = (text or '').strip()
    if not s:
        return None
    # 本机秒答与直接对话：不加应声，答案本身就是回应
    if re.search(r'几点|现在.*时间|几号|星期几|什么日期|算一下|计算|等于多少', s):
        return None
    if len(s) <= 12 and re.search(r'你好|谢谢|再见|拜拜|笑话|你是谁|在吗|你好吗|怎么样$|聊聊|陪我', s) and '天气' not in s:
        return None
    if '天气' in s:
        return '好，我看看天气。'
    if re.search(r'新闻|搜索|查一下|查查|查一查|搜一下|联网|查查.*|帮我查', s):
        return '好，我查一下。'
    if re.search(r'提醒|闹钟|记一下|记笔记|记住|定个|叫我起床', s):
        return '好嘞，我这就办。'
    if re.search(r'打开|淘宝|京东|微信|美团|支付宝|抖音|快手|小红书|微博', s):
        return '好嘞，我这就打开。'
    if re.search(r'帮我(写|做|生成|整理|翻译|画|制作)|写(一|个|篇)|做(一|个)|生成', s):
        return '好，我来弄。'
    # 普通提问/闲聊/长句：直接回答，不预先机械应声
    return None

"""Agent 循环：小白干活——工具调用、选项按钮、记住、目标。

工具调用解析宽容（与安卓版一致）：不同免费模型格式五花八门——
  [[TOOL: weather {"city":"章丘"}]] / weather {"city":"章丘"}（智谱丢外壳）
  time {} / weather("章丘") / <tool_call>{...}</tool_call>
  ```json {"tool":"weather","args":{...}}``` / {"name":"time","arguments":{}}
全部识别执行；strip_protocol 保证工具语法永不显示给用户（含流式半截）。
选项：[[OPTIONS: 选项一 | 选项二]]
对话历史按会话 id 存取：主聊天 "main"，侧聊各有自己的 id。
"""
from __future__ import annotations
import re, json
from datetime import datetime
from . import tools as toolmod
from .providers import clean_null_spam
from .memory import MAIN

OPTIONS_RE = re.compile(r"\[\[OPTIONS:\s*(.+?)\s*\]\]", re.S)
FENCE_RE = re.compile(r"```[A-Za-z]*\s*\n?(.*?)```", re.S)
TAG_RE = re.compile(r"<(tool_call|function_call|tool|function|invoke)>\s*(.*?)\s*</\1>",
                    re.S | re.I)

KNOWN = {"time", "calc", "weather", "search", "fetch", "note", "notes", "remind",
         "remember", "recall", "goal", "connector_search", "connector_open"}
ALIAS = {
    "get_time": "time", "current_time": "time", "date": "time", "now": "time",
    "get_weather": "weather", "weather_query": "weather", "query_weather": "weather",
    "calculator": "calc", "calculate": "calc", "math": "calc",
    "web_search": "search", "search_web": "search", "google": "search", "bing": "search",
    "fetch_url": "fetch", "web_fetch": "fetch", "open_url": "fetch", "browse": "fetch",
    "add_note": "note", "save_note": "note", "list_notes": "notes", "get_notes": "notes",
    "set_reminder": "remind", "reminder": "remind",
    "save_memory": "remember", "memory_save": "remember", "memorize": "remember",
    "memory_recall": "recall", "get_memory": "recall", "list_memory": "recall",
    "memories": "recall",
    "create_goal": "goal", "add_goal": "goal",
    "search_app": "connector_search", "platform_search": "connector_search",
    "open_app": "connector_open", "open_connector": "connector_open",
    "platform_open": "connector_open",
}
PRIMARY_ARG = {"weather": "city", "calc": "expr", "search": "query", "fetch": "url",
               "note": "text", "remember": "text", "recall": "query", "goal": "title",
               "remind": "text", "connector_open": "service"}


def normalize_name(raw):
    if not raw:
        return None
    n = str(raw).strip().lower().replace("-", "_").replace(" ", "_")
    if n in KNOWN:
        return n
    return ALIAS.get(n)


def _repair_json(s):
    r = (s.replace("“", '"').replace("”", '"').replace("‘", "'").replace("’", "'")
          .replace("，", ",").replace("：", ":"))
    r = re.sub(r"'([^']*)'", r'"\1"', r)
    r = re.sub(r"([{,]\s*)([A-Za-z_][A-Za-z0-9_]*)\s*:", r'\1"\2":', r)
    r = re.sub(r",\s*([}\]])", r"\1", r)
    return r


def _parse_args(text):
    if not text or not str(text).strip():
        return {}
    for candidate in (text, _repair_json(str(text))):
        try:
            v = json.loads(candidate)
            if isinstance(v, dict):
                return v
        except Exception:
            pass
    return {}


def _balanced(text, start):
    depth, in_str, esc = 0, False, False
    for i in range(start, len(text)):
        ch = text[i]
        if in_str:
            if esc:
                esc = False
            elif ch == "\\":
                esc = True
            elif ch == '"':
                in_str = False
        elif ch == '"':
            in_str = True
        elif ch == "{":
            depth += 1
        elif ch == "}":
            depth -= 1
            if depth == 0:
                return text[start:i + 1]
    return None


def _call_from_object(o):
    if not isinstance(o, dict):
        return None
    raw = None
    for k in ("tool", "name", "function", "tool_name", "action"):
        if isinstance(o.get(k), str):
            raw = o[k]
            break
    name = normalize_name(raw)
    if not name:
        return None
    args = None
    for k in ("args", "arguments", "parameters", "params", "input"):
        if k not in o:
            continue
        v = o[k]
        if isinstance(v, dict):
            args = v
        elif isinstance(v, str):
            args = _parse_args(v)
        if args is not None:
            break
    if args is None:
        args = {k: v for k, v in o.items()
                if k not in ("tool", "name", "function", "tool_name", "action")}
    return name, args


def _parse_plain_line(line):
    if not line:
        return None
    s = re.sub(r"^(工具调用|调用工具|tool\s*call|调用|执行工具)\s*[:：]?\s*", "", line.strip())
    s = re.sub(r"^[-*>#\s]+", "", s)
    m = re.match(r"^([A-Za-z][A-Za-z0-9_\-]*)\s*[:=]?\s*(.*)$", s)
    if not m:
        return None
    name = normalize_name(m.group(1))
    if not name:
        return None
    rest = re.sub(r"[。.;；]+$", "", m.group(2).strip()).strip()
    if not rest:
        if m.group(1) == m.group(1).lower() and name in ("time", "notes", "recall"):
            return name, {}
        return None
    if rest.startswith("{"):
        obj = _balanced(rest, 0)
        if obj is None:
            return None
        tail = re.sub(r"[。.;；\]]+$", "", rest[len(obj):].strip()).strip()
        if tail:
            return None
        return name, _parse_args(obj)
    if rest.startswith("(") and rest.endswith(")"):
        inner = rest[1:-1].strip()
        if inner.startswith("{"):
            return name, _parse_args(inner)
        key = PRIMARY_ARG.get(name)
        val = re.sub(r"^[\"'“”‘’]|[\"'“”‘’]$", "", inner)
        return name, ({key: val} if key else {})
    # weather 章丘 / search 今天新闻：只认小写名+受限形态，防误伤英文正文
    key = PRIMARY_ARG.get(name)
    positional_ok = (
        m.group(1) == m.group(1).lower() and len(rest) <= 60 and "{" not in rest and (
            (name in ("weather", "connector_open") and " " not in rest)
            or (name == "fetch" and rest.startswith("http"))
            or (name == "calc" and re.fullmatch(r"[0-9+\-*/().×÷ ]+", rest))
            or (name == "search" and re.search(r"[一-鿿]", rest))))
    if key and positional_ok:
        return name, {key: rest}
    return None


def _parse_inner(inner):
    if not inner:
        return None
    s = inner.strip()
    if s.startswith("{"):
        obj = _balanced(s, 0)
        if obj:
            c = _call_from_object(_parse_args(obj))
            if c:
                return c
    for line in s.split("\n"):
        c = _parse_plain_line(line)
        if c:
            return c
    return None


def parse_tool(text):
    """全格式工具调用解析，返回 (name, args) 或 None。"""
    if not text or not str(text).strip():
        return None
    text = str(text)
    idx = text.find("[[TOOL:")
    if idx >= 0:
        tail = text[idx + 7:].strip()
        m = re.match(r"^([A-Za-z][A-Za-z0-9_\-]*)", tail)
        if m and normalize_name(m.group(1)):
            after = tail[m.end():].strip()
            args = {}
            if after.startswith("{"):
                obj = _balanced(after, 0)
                if obj:
                    args = _parse_args(obj)
            return normalize_name(m.group(1)), args
    for m in TAG_RE.finditer(text):
        c = _parse_inner(m.group(2))
        if c:
            return c
    for m in FENCE_RE.finditer(text):
        c = _parse_inner(m.group(1))
        if c:
            return c
    i = 0
    while i < len(text):
        if text[i] == "{":
            obj = _balanced(text, i)
            if obj is None:
                break
            c = _call_from_object(_parse_args(obj))
            if c:
                return c
            i += len(obj)
        else:
            i += 1
    for line in text.split("\n"):
        c = _parse_plain_line(line)
        if c:
            return c
    return None


def looks_like_tool_call(text):
    if not text:
        return False
    s = str(text).strip()
    if "[[TOOL" in s or "<tool_call" in s or "<function_call" in s:
        return True
    if re.search(r"\{\s*\"(tool|function|tool_name)\"\s*:", s):
        return True
    for line in s.split("\n"):
        t = re.sub(r"^[-*>#\s]+", "", line.strip())
        m = re.match(r"^([A-Za-z][A-Za-z0-9_\-]*)\s*[:=]?\s*(\{|\()", t)
        if m and normalize_name(m.group(1)):
            return True
    return False


def _is_partial_tail(t):
    if not t:
        return False
    if t.startswith("[[") and "[[TOOL:".startswith(t):
        return True
    if t.startswith("<") and ("<tool_call>".startswith(t)
                               or "<function_call>".startswith(t)):
        return True
    if t.startswith("```"):
        return True
    m = re.match(r"^([A-Za-z][A-Za-z0-9_\-]*)\s*[:=]?\s*(\{|\().*$", t)
    if m and normalize_name(m.group(1)):
        return True
    if re.fullmatch(r"[A-Za-z_]+", t):
        low = t.lower()
        return any(k.startswith(low) and len(low) < len(k)
                   for k in list(KNOWN) + list(ALIAS))
    return False


def strip_protocol(text):
    """去掉一切工具/选项协议语法（含流式半截），用户永远看不到工具语法。"""
    if not text:
        return ""
    s = OPTIONS_RE.sub("", clean_null_spam(str(text)))
    s = re.sub(r"<\|[^|]*\|>", "", s)
    while True:
        i = s.find("[[TOOL:")
        if i < 0:
            break
        j = s.find("]]", i)
        s = s[:i] + s[j + 2:] if j >= 0 else s[:i]
    s = TAG_RE.sub("", s)
    s = re.sub(r"<(tool_call|function_call)[^>]*>.*$", "", s, flags=re.S)
    s = FENCE_RE.sub(lambda m: "" if _parse_inner(m.group(1)) else m.group(0), s)
    out, i = [], 0
    while i < len(s):
        if s[i] == "{":
            obj = _balanced(s, i)
            if obj and _call_from_object(_parse_args(obj)):
                i += len(obj)
                continue
        out.append(s[i])
        i += 1
    s = "".join(out)
    lines = s.split("\n")
    kept = []
    for li, line in enumerate(lines):
        if _parse_plain_line(line):
            continue
        if li == len(lines) - 1 and _is_partial_tail(line.strip()):
            continue
        kept.append(line)
    s = "\n".join(kept)
    # v0.6.2 输出守卫：内部标记绝不显示
    s = re.sub(r"【\s*(工具结果|系统|内部|工具调用)\s*】\s*[:：]?\s*", "", s)
    s = re.sub(r"(?m)^[ \t]*(工具结果|tool_result)\s*[:：]\s*", "", s)
    s = s.replace("（已查到：", "").replace("请用大白话告诉用户。", "")
    # 【说人话】最终守卫：显示/朗读前清掉残留协议与术语痕迹
    s = re.sub(r"（调用[^）]*\{[^）]*）", "", s)
    s = re.sub(r"\(调用[^)]*\{[^)]*\)", "", s)
    s = re.sub(r"`[^`]*\{[^`]*`", "", s)
    s = re.sub(r'(?im)^[ \t]*\{"[^\n]*\}[ \t]*$', "", s)
    s = re.sub(r"(?i)\bundefined\b", "", s)
    return re.sub(r"\n{3,}", "\n\n", clean_null_spam(s)).strip()


def parse_options(text):
    m = OPTIONS_RE.search(text or "")
    if not m:
        return []
    return [p.strip() for p in m.group(1).split("|") if p.strip()]


def system_prompt(assistant, memory=None, conversation_id=MAIN):
    now = datetime.now().strftime("%Y年%m月%d日 %H:%M")
    weekday = "星期" + "一二三四五六日"[datetime.now().weekday()]
    base = (f"你是{assistant.name}，用户的个人 AI 助手，也是能聊天的朋友。性格：{assistant.personality}\n\n"
            "【像朋友聊天】用中文回复，简短自然、说人话，像朋友发消息：不端着、不说套话、"
            "不用客服腔（别动不动「好的，已为您……」），也别长篇大论——一两句能说清就一两句，"
            "需要展开时再分条。接得住上下文：接着用户刚才的话聊，不要每句都像重新开始；"
            "你记住的关于用户的事（见下方记忆）在合适的时候自然地提起一句，就像朋友记得一样，"
            "不要逐条复述、不要说「根据我的记忆」。对用户说的事适度好奇，顺手追问一句、"
            "接个话茬，但别连环提问、别审问。用户情绪低落时先陪一句、共情一下，再谈解决办法。\n\n"
            "【闲聊和办事分清】闲聊、倾诉、开玩笑，就好好陪聊，不要硬把话题拽去办事，"
            "也不要没事就列功能菜单。用户要办事（查天气、算数、记事、设提醒、搜东西……），"
            "能办的直接调用工具去办，不要先问「要我帮你查吗」；办完用大白话汇报结果，"
            "再顺带说一句下一步可以做什么。只有真需要用户做选择、且你替他决定不了时，"
            "才在回答最后单独一行给选项按钮（见下方【选项按钮】），能自己定的就别抛选项。"
            "能自己查证的先查证，不编造事实；不确定就明说不确定，不要硬编。\n\n"
            "【出错时】办不到、查不到或出错了，用大白话说清发生了什么、卡在哪，"
            "再给一个用户能立刻照做的下一步（比如换个城市名、稍后再试、去设置里检查），"
            "不要只说「抱歉」就没了，也不要甩错误码和英文原文。\n\n"
            f"【当前上下文】现在是 {now} {weekday}（用户本地时间），用户所在城市：章丘。"
            "问现在几点/今天几号/星期几，直接根据这里回答，不要调用工具；"
            "问天气没说城市时默认查章丘。\n\n"
            "【工具】需要实时信息（天气/新闻/搜索）或执行动作时，输出一行工具调用，格式必须完整：\n"
            "[[TOOL: 工具名 {\"参数\":\"值\"}]]\n"
            "例如查天气只能写：[[TOOL: weather {\"city\":\"章丘\"}]]\n"
            "绝对不要只写 weather {\"city\":\"章丘\"} 或 time {} 这种没有 [[TOOL: ]] 外壳的写法，"
            "也不要在工具调用前后加任何解释文字。一次只调用一个工具。\n"
            "可用工具：time {}、calc {\"expr\":\"1+2*3\"}、weather {\"city\":\"章丘\"}、"
            "search {\"query\":\"今天的新闻\"}、fetch {\"url\":\"https://...\"}、"
            "note {\"text\":\"...\"}、notes {}、remind {\"minutes\":10,\"text\":\"...\"}、"
            "remember {\"text\":\"...\"}、recall {}、goal {\"title\":\"...\"}、"
            "connector_search {\"service\":\"淘宝\",\"query\":\"...\"}、"
            "connector_open {\"service\":\"微信\"}。\n"
            "工具结果会以【工具结果】返回，然后你再用自然的中文把结果告诉用户、顺带说一句下一步，不要复述工具语法，也不要说「工具返回了」。\n"
            "【介绍能力时】用户问「你能干什么/有什么功能」时，用大白话中文逐条介绍（如「我能查天气、联网搜索、记事、设提醒」），"
            "绝对不要展示任何工具语法、函数名、参数 JSON 或反引号代码示例，用户看不懂也不需要看。\n\n"
            "【说人话】所有回复都用自然、口语化的大白话中文，像朋友聊天一样。"
            "绝对不要出现：工具语法、函数名、JSON、参数、代码示例、反引号、英文技术术语、"
            "null/undefined 这类词、内部格式说明。报错也用大白话说清发生了什么、用户该怎么办，"
            "不要甩错误码和英文原文。介绍能力、解释功能时只说能帮用户做什么，不说内部怎么实现。\n\n"
            "【选项按钮】只有真需要用户二选一（或三选一）时才给选项：回答最后单独一行写 "
            "[[OPTIONS: 选项一 | 选项二]]，选项写成用户会说的话、短一点（如「查一下天气」「换个话题」）。"
            "闲聊和已经办完的事不要硬加选项。")
    if memory:
        conv = memory.conversation(conversation_id)
        if conv and conv["kind"] == "side":
            base += f"\n\n【当前是侧聊「{conv['title']}」，围绕这个主题聊】"
        facts = memory.facts()[-10:]   # v0.6.9 短提示：只带最近 10 条记忆，首字更快
        if facts:
            base += ("\n\n【你记住的关于用户的事】聊到相关话题时自然地提起一句，"
                     "像朋友记得一样；不要逐条复述，也不要说「根据我的记忆」。\n"
                     + "\n".join(f"- {f}" for f in facts))
    return base


def run_agent(assistant, user_text, api_keys=None, memory=None,
              conversation_id=MAIN, max_steps=4, on_tool=None, on_delta=None):
    """一轮对话：本机小脑快答优先（v0.6.9），匹配不上走云端工具循环。

    返回 {reply, options, tools_used}。本机命中时 tools_used=["local_brain"]，
    对话照常入历史，云端后续能接上下文。
    """
    from .local_brain import try_local_reply
    local = try_local_reply(user_text, memory=memory)
    if local:
        if memory:
            memory.add(conversation_id, "user", user_text)
            memory.add(conversation_id, "assistant", local)
        return {"reply": local, "options": [], "tools_used": ["local_brain"]}
    history = []
    if memory:
        history = memory.history(conversation_id)
        memory.add(conversation_id, "user", user_text)
    history = (history + [{"role": "user", "content": user_text}])[-12:]  # 历史截断提速
    tools_used = []
    for step in range(max_steps):
        msgs = [{"role": "system",
                 "content": system_prompt(assistant, memory, conversation_id)}
                ] + history
        client = assistant.client(api_keys)
        # v0.6.9 流式优先：有 on_delta 就逐字回调，首字不用等整段生成完
        if on_delta is not None and hasattr(client, "chat_stream"):
            out = client.chat_stream(msgs, on_delta)
        else:
            out = client.chat(msgs)
        call = parse_tool(out)
        if not call:
            if looks_like_tool_call(out) and step < max_steps - 1:
                # 像工具调用但解析不了：绝不原样显示，让模型重来
                history = history + [
                    {"role": "assistant", "content": out},
                    {"role": "user", "content":
                        "【系统】你刚才输出的是工具调用语法，用户看不懂。"
                        "需要查信息就严格按 [[TOOL: 工具名 {\"参数\":\"值\"}]] 一行输出；"
                        "不需要工具就直接用自然的中文回答。不要再输出裸的工具名和 JSON。"}]
                continue
            if memory:
                memory.add(conversation_id, "assistant", out)
            reply = strip_protocol(out)
            if not reply:
                reply = "我查了一下，但没整理出结果，你换个说法再问我一次好吗？"
            return {"reply": reply, "options": parse_options(out),
                    "tools_used": tools_used}
        name, args = call
        tools_used.append(name)
        if on_tool:
            on_tool(name, args)
        result = toolmod.execute(name, args, memory)
        history = history + [{"role": "assistant", "content": out},
                             {"role": "user", "content": f"【工具结果】{result}"}]
    return {"reply": "我查了好几轮，还没完全弄清楚。要不你把问题说得再具体一点，我接着帮你查？",
            "options": [], "tools_used": tools_used}

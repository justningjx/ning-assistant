"""Agent 循环：小白干活——工具调用、选项按钮、记住、目标。

协议（与安卓版一致，兼容免费模型）：
  工具：[[TOOL: 工具名 {"参数":"值"}]]
  选项：[[OPTIONS: 选项一 | 选项二]]
对话历史按会话 id 存取：主聊天 "main"，侧聊各有自己的 id。
"""
from __future__ import annotations
import re, json
from . import tools as toolmod
from .memory import MAIN

TOOL_RE = re.compile(r"\[\[TOOL:\s*(\w+)\s*(\{.*?\})\s*\]\]", re.S)
OPTIONS_RE = re.compile(r"\[\[OPTIONS:\s*(.+?)\s*\]\]", re.S)


def parse_tool(text):
    m = TOOL_RE.search(text or "")
    if not m:
        return None
    try:
        args = json.loads(m.group(2))
    except Exception:
        args = {}
    return m.group(1), args


def parse_options(text):
    m = OPTIONS_RE.search(text or "")
    if not m:
        return []
    return [p.strip() for p in m.group(1).split("|") if p.strip()]


def strip_protocol(text):
    return OPTIONS_RE.sub("", TOOL_RE.sub("", text or "")).strip()


def system_prompt(assistant, memory=None, conversation_id=MAIN):
    base = (f"你是{assistant.name}，用户的个人 AI 助手。性格：{assistant.personality}\n"
            "你是一个能干活的个人 AI 助手，风格像一位靠谱的朋友：先把事情做完再汇报，"
            "能自己查证的先查证，不编造事实；不确定就明说。用中文回答，简洁有用。\n\n"
            "【工具】需要实时信息或执行动作时，输出一行工具调用（只能一行）：\n"
            "[[TOOL: 工具名 {\"参数\":\"值\"}]]\n"
            "可用工具：time {}、calc {\"expr\":\"1+2*3\"}、weather {\"city\":\"章丘\"}、"
            "fetch {\"url\":\"https://...\"}、note {\"text\":\"...\"}、notes {}、"
            "remember {\"text\":\"...\"}、goal {\"title\":\"...\"}。一次只调用一个。\n\n"
            "【选项按钮】需要用户选择时，回答最后单独一行写：[[OPTIONS: 选项一 | 选项二]]")
    if memory:
        conv = memory.conversation(conversation_id)
        if conv and conv["kind"] == "side":
            base += f"\n\n【当前是侧聊「{conv['title']}」，围绕这个主题聊】"
        facts = memory.facts()
        if facts:
            base += ("\n\n【你记住的用户信息（自然地用上，不要逐条复述）】\n"
                     + "\n".join(f"- {f}" for f in facts))
    return base


def run_agent(assistant, user_text, api_keys=None, memory=None,
              conversation_id=MAIN, max_steps=4, on_tool=None):
    """一轮对话：处理「记住…」直存、工具循环，返回 {reply, options, tools_used}。"""
    text = user_text.strip()
    if text.startswith("记住"):
        fact = re.sub(r"^[：:，,\s]+", "", text[2:])
        if fact and memory:
            memory.remember_fact(fact)
            return {"reply": f"记住了 🧠：{fact}", "options": [],
                    "tools_used": ["remember"]}
    history = []
    if memory:
        history = memory.history(conversation_id)
        memory.add(conversation_id, "user", user_text)
    history = history + [{"role": "user", "content": user_text}]
    tools_used = []
    for _ in range(max_steps):
        msgs = [{"role": "system",
                 "content": system_prompt(assistant, memory, conversation_id)}
                ] + history
        out = assistant.client(api_keys).chat(msgs)
        call = parse_tool(out)
        if not call:
            if memory:
                memory.add(conversation_id, "assistant", out)
            return {"reply": strip_protocol(out), "options": parse_options(out),
                    "tools_used": tools_used}
        name, args = call
        tools_used.append(name)
        if on_tool:
            on_tool(name, args)
        result = toolmod.execute(name, args, memory)
        history = history + [{"role": "assistant", "content": out},
                             {"role": "user", "content": f"【工具结果】{result}"}]
    return {"reply": "工具步骤用完了，见上方查到的信息。", "options": [],
            "tools_used": tools_used}

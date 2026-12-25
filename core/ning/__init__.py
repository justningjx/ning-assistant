"""小白 —— 单一助手 AI 核心（高仿 Muse/Ning 体验，原创实现）。"""
from .assistant import Assistant, default_assistant, load_assistant
from .providers import PROVIDERS, ChatClient
from .memory import Memory, MAIN
from .agent import run_agent, system_prompt, parse_options, parse_tool, strip_protocol
from .local_brain import try_local_reply, birthday_greeting
from .briefing import generate_briefing
from .ideas import (Idea, FeedItem, IdeasStore, generate_ideas,
                    idea_to_side_chat, idea_to_goal)
from .connectors import CONNECTORS, connector_search, connector_open

__version__ = "0.6.9"

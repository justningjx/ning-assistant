"""小白 —— 多伙伴 AI 助手核心（高仿 Muse/Ning 体验，原创实现）。"""
from .partners import Partner, PartnerStore, default_partners
from .providers import PROVIDERS, ChatClient
from .collaborate import collaborate, roundtable
from .memory import Memory
from .agent import run_agent, parse_options, parse_tool, strip_protocol
from .briefing import generate_briefing
__version__ = "0.3.0"
from .social import GroupChat, Project, Idea, FeedItem, SocialStore, run_project, generate_ideas, idea_to_project
from .connectors import CONNECTORS, connector_search, connector_open

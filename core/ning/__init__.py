"""Ning Assistant —— 多伙伴 AI 助手核心。"""
from .partners import Partner, PartnerStore, default_partners
from .providers import PROVIDERS, ChatClient
from .collaborate import collaborate, roundtable
from .memory import Memory
__version__ = "0.1.0"

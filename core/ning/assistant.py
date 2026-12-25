"""小白 —— 唯一的个人 AI 助手。

名字与性格固定（像朋友一样聊天，也能直接动手办事）；可自由选择的只有
免费服务商与模型（见 providers.py 的预设），通过配置文件、环境变量
（NING_PROVIDER / NING_MODEL）或命令行 --provider / --model 指定。
"""
from __future__ import annotations
import json, os
from dataclasses import dataclass
from typing import ClassVar
from .providers import PROVIDERS, ChatClient

PERSONALITY = ("温暖、熟悉，像一位老朋友：说话简短自然、说人话，不端着、不说套话；"
               "接得住上下文，记得用户说过的事并自然地提起，适度好奇、会追问一句；"
               "闲聊就好好陪聊，要办事就直接动手、办完汇报结果和下一步；"
               "能查证的先查证，不编造事实，不确定就明说。")


@dataclass
class Assistant:
    name: str = "小白"
    emoji: str = "🌟"
    role: str = "全能助手"
    provider: str = "gemini"
    model: str = "gemini-2.0-flash"
    personality: ClassVar[str] = PERSONALITY

    def __post_init__(self):
        if self.provider not in PROVIDERS:
            raise ValueError(
                f"未知服务商：{self.provider}。可选：{'、'.join(PROVIDERS)}")
        if not self.model:
            self.model = PROVIDERS[self.provider].models[0]

    @property
    def system_prompt(self):
        return (f"你是{self.name}，用户的个人 AI 助手，也是能聊天的朋友。"
                f"性格：{self.personality}\n"
                "用中文回复，简短自然，像朋友发消息一样，不要长篇大论、不要客服腔。"
                "闲聊就接话陪聊、适度追问；用户要办事，能办的直接办，办完说清结果和下一步，"
                "真需要用户二选一时才在最后单独一行给 [[OPTIONS: 选项一 | 选项二]]。"
                "出错或办不到时，用大白话说清发生了什么，再给一个用户能立刻照做的下一步。")

    def client(self, api_keys=None):
        return ChatClient(self.provider, self.model,
                          (api_keys or {}).get(self.provider))

    def reply(self, history, api_keys=None):
        msgs = [{"role": "system", "content": self.system_prompt}] + list(history)
        return self.client(api_keys).chat(msgs)

    def to_dict(self):
        return {"name": self.name, "emoji": self.emoji, "role": self.role,
                "provider": self.provider, "model": self.model}

    @classmethod
    def from_dict(cls, data):
        """只取 provider/model（名字与性格固定，不接受配置覆盖）。"""
        provider = data.get("provider") or "gemini"
        return cls(provider=provider, model=data.get("model") or "")

    @classmethod
    def from_env(cls, env=None, base=None):
        env = os.environ if env is None else env
        a = base or cls()
        provider = env.get("NING_PROVIDER") or a.provider
        model = env.get("NING_MODEL") or (a.model if provider == a.provider else "")
        return cls(provider=provider, model=model)


def default_assistant(provider=None, model=None):
    return Assistant(provider=provider or "gemini", model=model or "")


def load_assistant(path=None, env=None):
    """优先级：环境变量 > 配置文件（JSON 对象）> 默认值。"""
    env = os.environ if env is None else env
    path = path or env.get("NING_ASSISTANT", "")
    base = None
    if path and os.path.exists(path):
        with open(path, encoding="utf-8") as f:
            base = Assistant.from_dict(json.load(f))
    return Assistant.from_env(env, base)

"""小白 —— 唯一的个人 AI 助手。

名字与性格固定（温暖、能干、像朋友一样帮忙）；可自由选择的只有
免费服务商与模型（见 providers.py 的预设），通过配置文件、环境变量
（NING_PROVIDER / NING_MODEL）或命令行 --provider / --model 指定。
"""
from __future__ import annotations
import json, os
from dataclasses import dataclass
from typing import ClassVar
from .providers import PROVIDERS, ChatClient

PERSONALITY = "温暖聪明，像朋友一样帮忙；先把事情做完再汇报，能查证的先查证，不编造事实。"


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
        return (f"你是{self.name}，用户的个人 AI 助手。性格：{self.personality}"
                "用中文回答，简洁有用。")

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

"""伙伴（Agent）：每个伙伴有自己的名字、性格、角色和模型。"""
from __future__ import annotations
import json, os, uuid
from dataclasses import dataclass, asdict, field
from .providers import ChatClient

@dataclass
class Partner:
    name: str; emoji: str = "🤖"; role: str = "助手"
    personality: str = "友好、靠谱、说人话。"
    provider: str = "gemini"; model: str = "gemini-2.0-flash"
    id: str = field(default_factory=lambda: uuid.uuid4().hex[:8])

    @property
    def system_prompt(self):
        return f"你是{self.name}，角色是{self.role}。性格：{self.personality}用中文回答，简洁有用。"

    def client(self, api_keys=None):
        return ChatClient(self.provider, self.model, (api_keys or {}).get(self.provider))

    def reply(self, history, api_keys=None):
        msgs = [{"role":"system","content":self.system_prompt}] + history
        return self.client(api_keys).chat(msgs)

def default_partners():
    return [
      Partner("小白","🌟","全能助手","温暖聪明，像朋友一样帮忙，先做事后汇报。","gemini","gemini-2.0-flash"),
      Partner("策划师","🧭","任务规划","把大任务拆成清晰步骤，排出优先级。","groq","llama-3.3-70b-versatile"),
      Partner("写手","✍️","文案写作","文笔好，擅长公众号、小红书、邮件和汇报。","siliconflow","Qwen/Qwen2.5-7B-Instruct"),
      Partner("审校","🔍","审查把关","挑错、查逻辑、给修改建议，不留情面但建设性。","openrouter","meta-llama/llama-3.3-70b-instruct:free"),
      Partner("本地管家","🏠","离线助手","只用本地模型，注重隐私。","ollama","llama3.2"),
    ]

class PartnerStore:
    def __init__(self, path="partners.json"):
        self.path = path
        self.partners = self._load()
    def _load(self):
        if os.path.exists(self.path):
            return [Partner(**p) for p in json.load(open(self.path, encoding="utf-8"))]
        return default_partners()
    def save(self):
        json.dump([asdict(p) for p in self.partners], open(self.path,"w",encoding="utf-8"),
                  ensure_ascii=False, indent=2)
    def add(self, partner): self.partners.append(partner); self.save(); return partner
    def remove(self, pid):
        self.partners = [p for p in self.partners if p.id != pid]; self.save()
    def get(self, name_or_id):
        for p in self.partners:
            if p.id == name_or_id or p.name == name_or_id: return p
        raise KeyError(f"没有这个伙伴：{name_or_id}")

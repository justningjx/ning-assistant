"""免费大模型服务商配置（全部 OpenAI 兼容接口）。"""
from __future__ import annotations
import json, os, re, urllib.request, urllib.error
from dataclasses import dataclass, field

@dataclass
class Provider:
    id: str; name: str; base_url: str; models: list; env_key: str = ""
    key_url: str = ""; free_note: str = ""; needs_key: bool = True

PROVIDERS = {
 "gemini": Provider("gemini","Google Gemini（免费额度）",
   "https://generativelanguage.googleapis.com/v1beta/openai",
   ["gemini-2.0-flash","gemini-2.0-flash-lite","gemini-2.5-flash"],
   "GEMINI_API_KEY","https://aistudio.google.com/apikey","AI Studio 免费申请，有每日免费额度"),
 "groq": Provider("groq","Groq（免费额度，速度快）",
   "https://api.groq.com/openai/v1",
   ["llama-3.3-70b-versatile","llama-3.1-8b-instant","qwen-qwq-32b"],
   "GROQ_API_KEY","https://console.groq.com/keys","注册即有免费额度"),
 "openrouter": Provider("openrouter","OpenRouter（免费模型）",
   "https://openrouter.ai/api/v1",
   ["meta-llama/llama-3.3-70b-instruct:free","deepseek/deepseek-r1:free","google/gemma-3-27b-it:free"],
   "OPENROUTER_API_KEY","https://openrouter.ai/keys","带 :free 后缀的模型免费（有速率限制）"),
 "siliconflow": Provider("siliconflow","硅基流动 SiliconFlow（免费模型）",
   "https://api.siliconflow.cn/v1",
   ["Qwen/Qwen2.5-7B-Instruct","THUDM/glm-4-9b-chat","deepseek-ai/DeepSeek-R1-Distill-Qwen-7B"],
   "SILICONFLOW_API_KEY","https://cloud.siliconflow.cn/account/ak","小参数模型免费，国内直连"),
 "ollama": Provider("ollama","Ollama 本地模型（完全免费）",
   "http://localhost:11434/v1",
   ["llama3.2","qwen2.5:7b","deepseek-r1:7b"],
   "","","本机运行，无需 Key，先 ollama pull 模型", needs_key=False),
 "mock": Provider("mock","演示模式（离线模拟）","",["demo"],
   "","","不联网，验证流程用", needs_key=False),
}

class ChatClient:
    """统一聊天客户端：给定服务商+模型+Key 即可对话。"""
    def __init__(self, provider_id, model, api_key=None, base_url=None, timeout=120):
        self.provider = PROVIDERS[provider_id]
        self.model = model
        self.api_key = api_key or os.environ.get(self.provider.env_key, "")
        self.base_url = (base_url or self.provider.base_url).rstrip("/")
        self.timeout = timeout

    def chat(self, messages):
        if self.provider.id == "mock":
            last = messages[-1]["content"] if messages else ""
            if "【工具结果】" in last:
                result = last.split("【工具结果】",1)[1].strip()
                return f"查到了：{result}\n\n（演示模式）配置免费 Key 后即可获得智能回答。\n[[OPTIONS: 再查一个 | 换个话题]]"
            if "标题|一句话描述" in last:
                return ("晨间摄影练习|每天黄金时段拍一组，挑最好的3张复盘\n"
                        "章丘泉水地图|把百脉泉周边机位整理成一张打卡地图\n"
                        "一周文案计划|用协作项目一次写好一周小红书文案\n"
                        "伙伴分工表|给每位伙伴定职责，复杂任务自动组队")
            if "伙伴互联群聊" in last or "项目任务" in last:
                return ("（演示模式）我先说：先把目标和约束说清楚，再分工推进，最后汇总检查。"
                        "配置免费 Key 后，我会用自己的模型真正思考，并和其他伙伴互相讨论。")
            if "晨间简报" in last:
                return "🌅 晨间简报（演示）\n🌤 天气：见上方数据。\n📰 关注领域：建议关注今日 AI 与教育动态（演示模式，非实时新闻）。\n🎯 今日建议：先完成目标里最小的一步。"
            if any(k in last for k in ("几点","时间","日期")):
                return '[[TOOL: time {}]]'
            m = re.search(r"[0-9]+\s*[-+*/x×]\s*[0-9]+", last)
            if m:
                expr = re.sub(r"[^0-9+\-*/(). ]","",last).strip()
                return '[[TOOL: calc {"expr":"%s"}]]' % expr
            if "天气" in last:
                m = re.search(r"(北京|上海|广州|深圳|济南|章丘|杭州|成都|西安|武汉)", last)
                return '[[TOOL: weather {"city":"%s"}]]' % (m.group(1) if m else "北京")
            return (f"（演示回复）已收到：{last[:80]}。试试问「现在几点」「123*456」「章丘天气」，"
                    "或说「记住我喜欢喝茶」。配置真实免费 Key 后即可获得智能回答。"
                    "\n[[OPTIONS: 现在几点 | 章丘天气怎么样]]")
        if self.provider.needs_key and not self.api_key:
            raise RuntimeError(f"缺少 {self.provider.name} 的 API Key，请到 {self.provider.key_url} 免费申请后填入设置。")
        body = json.dumps({"model": self.model, "messages": messages}).encode()
        req = urllib.request.Request(self.base_url + "/chat/completions", data=body,
            headers={"Content-Type":"application/json",
                     "Authorization": f"Bearer {self.api_key or 'ollama'}"})
        try:
            with urllib.request.urlopen(req, timeout=self.timeout) as r:
                data = json.loads(r.read().decode())
        except urllib.error.HTTPError as e:
            raise RuntimeError(f"{self.provider.name} 请求失败 HTTP {e.code}: {e.read().decode(errors='ignore')[:300]}")
        return data["choices"][0]["message"]["content"]

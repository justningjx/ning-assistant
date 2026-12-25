"""云端语音转文字（与安卓 SttClient 一致）：无系统语音识别时，
录音后用已配置的免费服务商 Key 转写。录音只发给所选服务商。"""
from __future__ import annotations
import base64, json, urllib.request, urllib.error
from .providers import PROVIDERS, clean_key, friendly_error

ORDER = ("siliconflow", "groq", "gemini")
STT_MODELS = {
    "siliconflow": "FunAudioLLM/SenseVoiceSmall",   # 免费、国内直连
    "groq": "whisper-large-v3-turbo",
}

def pick_provider(current_id, keys):
    """优先当前服务商，其次硅基流动→Groq→Gemini 找已填 Key 的。keys: {id: key}"""
    keys = {k: clean_key(v) for k, v in (keys or {}).items()}
    if current_id in ORDER and keys.get(current_id):
        return current_id
    for pid in ORDER:
        if keys.get(pid):
            return pid
    return None

def endpoint(provider_id):
    return PROVIDERS[provider_id].base_url.rstrip("/") + "/audio/transcriptions"

def build_multipart(provider_id, audio_bytes, boundary="----xiaobai"):
    """构造 OpenAI 兼容转录请求的 multipart body，返回 (body, content_type)。"""
    parts = []
    def field(name, value):
        parts.append(
            f"--{boundary}\r\nContent-Disposition: form-data; "
            f"name=\"{name}\"\r\n\r\n{value}\r\n".encode())
    field("model", STT_MODELS[provider_id])
    if provider_id == "groq":
        field("language", "zh")
        field("response_format", "json")
    parts.append(
        (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; "
         f"filename=\"voice.m4a\"\r\nContent-Type: audio/mp4\r\n\r\n").encode())
    parts.append(audio_bytes)
    parts.append(f"\r\n--{boundary}--\r\n".encode())
    return b"".join(parts), f"multipart/form-data; boundary={boundary}"

def gemini_body(audio_bytes):
    return {
        "contents": [{"parts": [
            {"text": "把这段录音逐字转写成中文文本，只输出转写结果，不要解释、不要加引号。"},
            {"inline_data": {"mime_type": "audio/mp4",
                             "data": base64.b64encode(audio_bytes).decode()}},
        ]}]
    }

def parse_transcript(provider_id, payload):
    if provider_id == "gemini":
        try:
            parts = payload["candidates"][0]["content"]["parts"]
            return "".join((p.get("text") or "") if p.get("text") != "null" else "" for p in parts).strip()
        except (KeyError, IndexError, TypeError):
            return ""
    t = payload.get("text") or ""
    return "" if t == "null" else t.strip()

def transcribe(current_id, keys, audio_bytes, chat_model="gemini-2.0-flash", timeout=120):
    pid = pick_provider(current_id, keys)
    if pid is None:
        raise ValueError("还没填能转语音的 Key。填硅基流动（免费、国内直连）"
                         "或 Groq 的 Key 后再试，或先打字。")
    if not audio_bytes or len(audio_bytes) < 1024:
        raise ValueError("录音太短了，没听清。说完整一句话再试。")
    prov = PROVIDERS[pid]
    key = clean_key(keys[pid])
    if pid == "gemini":
        model = chat_model if current_id == "gemini" else "gemini-2.0-flash"
        url = ("https://generativelanguage.googleapis.com/v1beta/models/"
               f"{model}:generateContent")
        req = urllib.request.Request(
            url, data=json.dumps(gemini_body(audio_bytes)).encode(),
            headers={"Content-Type": "application/json", "x-goog-api-key": key},
            method="POST")
    else:
        body, ctype = build_multipart(pid, audio_bytes)
        req = urllib.request.Request(
            endpoint(pid), data=body,
            headers={"Content-Type": ctype,
                     "Authorization": "Bearer " + key},
            method="POST")
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            payload = json.loads(resp.read().decode())
    except urllib.error.HTTPError as e:
        raise ValueError(friendly_error(prov.name, e.code,
                                        e.read().decode(errors="ignore")))
    except urllib.error.URLError:
        raise ValueError(f"连不上 {prov.name}（网络问题）。"
                         "Gemini/Groq 在国内可能需要代理，硅基流动可直连。")
    text = parse_transcript(pid, payload)
    if not text:
        raise ValueError("没听清这段话。再试一次，离手机近一点、说慢一点。")
    return text

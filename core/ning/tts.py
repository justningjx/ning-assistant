"""云端语音合成镜像（与安卓 TtsClient/VoiceSpeaker 一致）。

华为等手机常没有可用中文系统朗读，旧版静默不出声。
现在优先手机自带语音引擎（各品牌安卓/iOS 系统 TTS），自带不可用时硅基流动 CosyVoice2 云端兜底，
两条都不可用时给出人话错误，永不静默挂死。
"""
import re

MODEL = "FunAudioLLM/CosyVoice2-0.5B"
VOICES = ["claire", "diana", "anna", "bella", "alex", "benjamin", "charles", "david"]
DEFAULT_VOICE = "claire"
ENDPOINT = "https://api.siliconflow.cn/v1/audio/speech"


def clean_for_speech(text):
    if not text:
        return ""
    t = re.sub(r"https?://\S+", "链接", str(text))
    t = re.sub(r"[#>*`_~|\\\[\]{}]", "", t)
    t = re.sub(r"[\u2600-\u27bf\ufe0f]", "", t)
    t = re.sub(r"[\U0001f000-\U0001faff]", "", t)
    t = re.sub(r"\s+", " ", t).strip()
    return "" if t in ("null", "undefined") else t


def split_sentences(text):
    """切成适合逐句朗读的短句，过长按逗号切，保证第一句尽快出声。"""
    t = clean_for_speech(text)
    out, cur = [], ""
    for ch in t:
        cur += ch
        end = ch in "。！？!?；;\n"
        soft = ch in "，,、：:" and len(cur) >= 42
        if end or soft or len(cur) >= 90:
            if cur.strip():
                out.append(cur.strip())
            cur = ""
    if cur.strip():
        out.append(cur.strip())
    return out


def build_request(sentence, voice=DEFAULT_VOICE, speed=1.0):
    if voice not in VOICES:
        voice = DEFAULT_VOICE
    return {
        "model": MODEL,
        "input": sentence,
        "voice": f"{MODEL}:{voice}",
        "response_format": "mp3",
        "speed": max(0.5, min(2.0, speed)),
    }


def pick_channel(has_cloud_key, system_chinese_ok):
    """语音通道选择：手机自带引擎优先，云端兜底，都没有则引导装中文语音包/填 Key。"""
    if system_chinese_ok:
        return "system"
    if has_cloud_key:
        return "cloud"
    return "none"


def diagnostic(has_cloud_key, system_chinese_ok, voice=DEFAULT_VOICE):
    ch = pick_channel(has_cloud_key, system_chinese_ok)
    if ch == "system":
        return "小白的声音：手机自带语音引擎，中文语音可用。各品牌安卓与苹果都优先用系统声音。"
    if ch == "cloud":
        return (f"小白的声音：这台手机没有可用的中文系统朗读，已自动改用云端语音"
                f"（硅基流动 CosyVoice，音色 {voice}）兜底。")
    return ("小白暂时没声音：这台手机没有可用的中文系统朗读，也还没填硅基流动 Key。"
            "先在系统设置里启用语音合成并下载中文语音包；或者填硅基流动免费 Key 用云端声音兜底。")


class VoiceLoop:
    """语音通话状态机镜像：聆听→思考→说话→聆听，任何失败都回到聆听，永不挂死。"""

    STATES = ("listening", "thinking", "speaking")

    def __init__(self):
        self.state = "listening"
        self.history = ["listening"]

    def _go(self, state):
        self.state = state
        self.history.append(state)

    def on_heard(self, text):
        self._go("thinking")
        return text

    def reply_or_fallback(self, heard, reply):
        """模型回复为空/出错时，用人话兜底，绝不沉默。"""
        if reply and reply.strip():
            return reply.strip()
        return f"我听到了，你说的是：{heard}。"

    def speak(self, text, speak_fn):
        """speak_fn(text)->bool 是否出声；无论成败都回到聆听。"""
        self._go("speaking")
        try:
            spoke = bool(speak_fn(text))
        except Exception:
            spoke = False
        self._go("listening")
        return spoke

    def barge_in(self):
        self._go("listening")

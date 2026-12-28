import Foundation

// v0.7.22 iOS 源码同步（未编译验证：本机无 Xcode；未签名 IPA 说明保留）。
// OpenClaw 能力手机等价 + 硅基流动全功能的 iOS 常量与说明，与安卓 ClawHub/SiliconFlow 对应，
// 逐项映射见 docs/openclaw-capability-map.md。iOS 平台限制：无读屏点按、无后台常驻语音唤醒、
// 无 24 小时通道挂机；通道发送/技能导入/心跳/子任务/Canvas/浏览器与安卓同思路，用户自备 Token。
enum ClawSiliconFlow {
    static let siliconFlowBase = "https://api.siliconflow.cn/v1" // 国内基址，pk-/sk- Key 均 Bearer
    static let chatModel = "Qwen/Qwen2.5-7B-Instruct"
    static let visionModel = "PaddlePaddle/PaddleOCR-VL-1.5" // 视觉理解/OCR
    static let imageModel = "Kwai-Kolors/Kolors"
    static let videoModel = "Wan-AI/Wan2.1-T2V-14B" // 付费：花费上限 0 时拦截不调用
    static let ttsModel = "FunAudioLLM/CosyVoice2-0.5B"
    static let asrModel = "FunAudioLLM/SenseVoiceSmall"
    static let embedModel = "BAAI/bge-m3"
    static let rerankModel = "BAAI/bge-reranker-v2-m3"
    static let channels = ["telegram", "discord", "slack", "feishu", "dingtalk", "whatsapp", "webhook"]
    static let capabilityText = """
    OpenClaw 式能力（手机等价）：多通道发送（自备 Token/Webhook）、本机节点状态、\
    SKILL.md 技能导入开关、心跳检查、定时任务、多会话/子任务队列、浏览器读网页、Canvas 卡片。\
    硅基流动全功能：对话/视觉/OCR/生图/视频/TTS/ASR/embedding/rerank/模型列表，\
    填自己的 Key 即可用，付费模型花费上限 0 时自动拦截。零花费，手机独立运行。
    """
}

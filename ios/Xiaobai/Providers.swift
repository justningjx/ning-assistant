import Foundation

/// 免费模型服务商（与安卓版 Providers.java 保持一致，全部 OpenAI 兼容接口）。
struct Provider: Identifiable, Hashable {
    let id: String
    let name: String
    let base: String
    let keyURL: String
    let note: String
    let models: [String]
    var needsKey: Bool { id != "ollama" && id != "mock" }
}

enum Providers {
    static let all: [Provider] = [
        Provider(id: "zhipu", name: "智谱 BigModel（免费模型·国内直连）",
                 base: "https://open.bigmodel.cn/api/paas/v4",
                 keyURL: "https://bigmodel.cn/usercenter/proj-mgmt/apikeys",
                 note: "GLM-4.7-Flash 等输入输出均免费，需实名。速度推荐：国内直连首字快",
                 models: ["glm-4.7-flash", "glm-4-flash-250414", "glm-4.6v-flash"]),
        Provider(id: "siliconflow", name: "硅基流动（免费模型·国内直连）",
                 base: "https://api.siliconflow.cn/v1",
                 keyURL: "https://cloud.siliconflow.cn/account/ak",
                 note: "小参数模型免费，国内可直连。速度推荐：选 Qwen2.5-7B 首字最快",
                 models: ["Qwen/Qwen2.5-7B-Instruct", "Qwen/Qwen3-8B", "THUDM/glm-4-9b-chat",
                          "deepseek-ai/DeepSeek-R1-Distill-Qwen-7B", "Qwen/Qwen2.5-Coder-7B-Instruct"]),
        Provider(id: "amd", name: "AMD Token Factory（免费·国内直连）",
                 base: "https://developer.amd.com.cn/radeon/api/v1",
                 keyURL: "https://developer.amd.com.cn/radeon/tokenfactory",
                 note: "免费基础档每天1.0点、约20次/分钟、零点重置；千万别开积分兑换/翻倍档开关（开了当天首请求扣1积分）；新账号送100积分，建Key前只兑1分拿优惠码再到控制台兑换，其余保留；Beta服务禁止转售，模型以接口列表为准；不绑卡不付费。Key为rc-开头",
                 models: ["DeepSeek-V4-Flash", "DeepSeek-V4.1-Flash", "GLM-5.3-Flash", "Qwen3.8-27B", "Qwen3.8-Flash-Next", "Qwen4-35B-A3B", "Gemma-4-31B-IT", "MiMo-V2.6-Flash", "Hy4-flash", "MiniCPM-V-4.7-35B-A3B", "MiniCPM5-2B"]),
        Provider(id: "modelscope", name: "魔搭 ModelScope（免费额度·国内直连）",
                 base: "https://api-inference.modelscope.cn/v1",
                 keyURL: "https://modelscope.cn/my/myaccesstoken",
                 note: "每日免费调用额度（约2000次/天），需绑阿里云实名",
                 models: ["Qwen/Qwen3-8B", "Qwen/Qwen3-32B", "Qwen/Qwen3-Coder-480B-A35B-Instruct"]),
        Provider(id: "dashscope", name: "阿里云百炼（新人额度·国内直连）",
                 base: "https://dashscope.aliyuncs.com/compatible-mode/v1",
                 keyURL: "https://bailian.console.aliyun.com/",
                 note: "新人每模型约100万免费Token（90天）；额度用完会转付费，注意余额",
                 models: ["qwen-turbo", "qwen-plus", "qwen-max"]),
        Provider(id: "ark", name: "火山方舟·豆包（免费额度·国内直连）",
                 base: "https://ark.cn-beijing.volces.com/api/v3",
                 keyURL: "https://console.volcengine.com/ark/region:ark+cn-beijing/apiKey",
                 note: "每模型50万免费Token，需逐个开通；务必开「用完即停」防转付费",
                 models: ["doubao-seed-2.0-lite", "doubao-seed-2.0-mini", "doubao-1-5-lite-32k-250115"]),
        Provider(id: "qianfan", name: "百度千帆·文心（免费模型·国内直连）",
                 base: "https://qianfan.baidubce.com/v2",
                 keyURL: "https://console.bce.baidu.com/qianfan/",
                 note: "ERNIE Speed/Lite 系列长期免费，需实名并开通服务",
                 models: ["ernie-speed-8k", "ernie-speed-128k", "ernie-lite-8k", "ernie-lite-128k"]),
        Provider(id: "hunyuan", name: "腾讯混元（免费模型·国内直连）",
                 base: "https://api.hunyuan.cloud.tencent.com/v1",
                 keyURL: "https://cloud.tencent.com/product/hunyuan",
                 note: "hunyuan-lite 永久免费，需腾讯云实名并开通混元",
                 models: ["hunyuan-lite"]),
        Provider(id: "gemini", name: "Google Gemini（免费额度）",
                 base: "https://generativelanguage.googleapis.com/v1beta/openai",
                 keyURL: "https://aistudio.google.com/apikey",
                 note: "AI Studio 免费申请 Key，每日有免费额度，国内通常需代理",
                 models: ["gemini-2.0-flash", "gemini-2.0-flash-lite", "gemini-2.5-flash", "gemini-2.5-flash-lite"]),
        Provider(id: "groq", name: "Groq（免费额度·极速）",
                 base: "https://api.groq.com/openai/v1",
                 keyURL: "https://console.groq.com/keys",
                 note: "注册即有免费额度。速度推荐：极速，适合闲聊",
                 models: ["llama-3.3-70b-versatile", "openai/gpt-oss-120b", "llama-3.1-8b-instant", "qwen/qwen3-32b"]),
        Provider(id: "openrouter", name: "OpenRouter（免费模型）",
                 base: "https://openrouter.ai/api/v1",
                 keyURL: "https://openrouter.ai/keys",
                 note: "带 :free 后缀的模型免费",
                 models: ["meta-llama/llama-3.3-70b-instruct:free", "deepseek/deepseek-r1:free",
                          "google/gemma-3-27b-it:free", "qwen/qwen3-8b:free"]),
        Provider(id: "ollama", name: "Ollama 本地模型（完全免费）",
                 base: "http://127.0.0.1:11434/v1", keyURL: "",
                 note: "电脑上运行 Ollama，手机填电脑局域网地址（设置里可改）",
                 models: ["llama3.2", "qwen2.5:7b", "qwen3:8b", "deepseek-r1:7b"]),
        Provider(id: "mock", name: "演示模式（离线模拟）",
                 base: "", keyURL: "",
                 note: "不联网，先体验全部流程", models: ["demo"]),
    ]
    static func byId(_ id: String) -> Provider { all.first { $0.id == id } ?? all[0] }
}

/// 连接器平台（与安卓版一致；图标为品牌色块兜底，真图标见 ios/README 说明）。
struct Connector: Identifiable {
    let id: String; let name: String; let desc: String; let url: String; let colorHex: UInt32
}

enum Connectors {
    static let all: [Connector] = [
        Connector(id: "wechat", name: "微信", desc: "打开微信、分享内容到微信", url: "weixin://", colorHex: 0x07C160),
        Connector(id: "taobao", name: "淘宝", desc: "搜商品、看订单", url: "taobao://", colorHex: 0xFF6A00),
        Connector(id: "jd", name: "京东", desc: "搜商品、查价格", url: "openjd://", colorHex: 0xE1251B),
        Connector(id: "meituan", name: "美团", desc: "外卖、团购、订酒店", url: "imeituan://", colorHex: 0xFFC300),
        Connector(id: "alipay", name: "支付宝", desc: "付款、查账单", url: "alipay://", colorHex: 0x1677FF),
        Connector(id: "xiaohongshu", name: "小红书", desc: "看笔记、发笔记", url: "xhsdiscover://", colorHex: 0xFF2442),
        Connector(id: "douyin", name: "抖音", desc: "刷视频、发作品", url: "snssdk1128://", colorHex: 0x161823),
        Connector(id: "kuaishou", name: "快手", desc: "刷视频、发作品", url: "kwai://", colorHex: 0xFF4906),
        Connector(id: "weibo", name: "微博", desc: "看热搜、发微博", url: "sinaweibo://", colorHex: 0xE6162D),
        Connector(id: "qishui", name: "汽水音乐", desc: "听歌、看歌单", url: "qishui://", colorHex: 0x00C853),
    ]
}

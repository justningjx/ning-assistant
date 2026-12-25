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

/// 连接器（v0.7.3 分类版，与安卓一致：来自你的设备置顶/精选/效率/购物/旅行/社交/健康/
/// 商业/美食/创意/开发者/财务/家居/办事/娱乐；图标品牌色块兜底，真图标见 ios/README）。
struct Connector: Identifiable {
    let id: String; let name: String; let category: String; let desc: String
    let url: String; let colorHex: UInt32; let featured: Bool
}

enum Connectors {
    static let categories = ["来自你的设备", "精选", "效率", "购物", "旅行", "社交", "健康", "商业", "美食", "创意", "开发者", "财务", "家居", "办事", "娱乐"]
    static let all: [Connector] = [
        Connector(id: "calendar", name: "日历", category: "来自你的设备", desc: "查看日程、生日提醒（只在本机读）", url: "calshow://", colorHex: 0xE8442E, featured: false),
        Connector(id: "contacts", name: "联系人", category: "来自你的设备", desc: "查看联系人、生日（只在本机读）", url: "contacts://", colorHex: 0x3B82F6, featured: false),
        Connector(id: "messages", name: "消息", category: "来自你的设备", desc: "打开短信（发送由你确认）", url: "sms://", colorHex: 0x34C759, featured: false),
        Connector(id: "phone", name: "电话号码", category: "来自你的设备", desc: "打开拨号（拨出由你确认）", url: "tel://", colorHex: 0x30B0C7, featured: false),
        Connector(id: "notifications", name: "通知", category: "来自你的设备", desc: "小白的通知设置", url: "app-settings:", colorHex: 0xFF9500, featured: false),
        Connector(id: "feishu", name: "飞书", category: "效率", desc: "消息、文档、会议", url: "https://www.feishu.cn/", colorHex: 0x3370FF, featured: false),
        Connector(id: "dingtalk", name: "钉钉", category: "效率", desc: "消息、考勤、会议", url: "https://www.dingtalk.com/", colorHex: 0x1677FF, featured: false),
        Connector(id: "wecom", name: "企业微信", category: "效率", desc: "工作消息、客户联系", url: "https://work.weixin.qq.com/", colorHex: 0x2E7CF6, featured: false),
        Connector(id: "tencent_meeting", name: "腾讯会议", category: "效率", desc: "开会、入会", url: "https://meeting.tencent.com/", colorHex: 0x0066FF, featured: false),
        Connector(id: "wps", name: "WPS Office", category: "效率", desc: "看文档、改表格", url: "https://www.wps.cn/", colorHex: 0xE60012, featured: false),
        Connector(id: "baidu_netdisk", name: "百度网盘", category: "效率", desc: "文件、照片备份", url: "https://pan.baidu.com/", colorHex: 0x06A7FF, featured: false),
        Connector(id: "taobao", name: "淘宝", category: "购物", desc: "搜商品、看订单（下单付款在淘宝内确认）", url: "https://www.taobao.com/", colorHex: 0xFF6A00, featured: true),
        Connector(id: "jd", name: "京东", category: "购物", desc: "搜商品、比价、看订单（下单付款在京东内确认）", url: "https://www.jd.com/", colorHex: 0xE1251B, featured: true),
        Connector(id: "pinduoduo", name: "拼多多", category: "购物", desc: "搜商品、拼单（下单付款在拼多多内确认）", url: "https://www.pinduoduo.com/", colorHex: 0xE02E24, featured: false),
        Connector(id: "xianyu", name: "闲鱼", category: "购物", desc: "二手买卖（交易在闲鱼内确认）", url: "https://www.goofish.com/", colorHex: 0xFFDA44, featured: false),
        Connector(id: "vipshop", name: "唯品会", category: "购物", desc: "品牌特卖（下单付款在唯品会内确认）", url: "https://www.vip.com/", colorHex: 0xE4007F, featured: false),
        Connector(id: "suning", name: "苏宁易购", category: "购物", desc: "家电数码（下单付款在苏宁内确认）", url: "https://www.suning.com/", colorHex: 0xFF6600, featured: false),
        Connector(id: "amap", name: "高德地图", category: "旅行", desc: "导航、查路线、找地点", url: "https://www.amap.com/", colorHex: 0x00B0F0, featured: true),
        Connector(id: "baidu_map", name: "百度地图", category: "旅行", desc: "导航、查路线", url: "https://map.baidu.com/", colorHex: 0x3385FF, featured: false),
        Connector(id: "rail12306", name: "铁路12306", category: "旅行", desc: "查火车票（购票付款在12306内确认）", url: "https://www.12306.cn/", colorHex: 0x2E6BE6, featured: true),
        Connector(id: "ctrip", name: "携程旅行", category: "旅行", desc: "机票酒店火车票（预订付款在携程内确认）", url: "https://www.ctrip.com/", colorHex: 0x2577E3, featured: false),
        Connector(id: "qunar", name: "去哪儿旅行", category: "旅行", desc: "机票酒店比价", url: "https://www.qunar.com/", colorHex: 0x00AFC7, featured: false),
        Connector(id: "fliggy", name: "飞猪旅行", category: "旅行", desc: "机票酒店门票", url: "https://www.fliggy.com/", colorHex: 0xFFC900, featured: false),
        Connector(id: "didi", name: "滴滴出行", category: "旅行", desc: "打车（叫车付款在滴滴内确认）", url: "https://www.didiglobal.com/", colorHex: 0xFF7A45, featured: false),
        Connector(id: "hellobike", name: "哈啰出行", category: "旅行", desc: "共享单车、电动车", url: "https://www.hellobike.com/", colorHex: 0x00C2FF, featured: false),
        Connector(id: "wechat", name: "微信", category: "社交", desc: "打开微信、分享内容到微信", url: "https://mp.weixin.qq.com/", colorHex: 0x07C160, featured: true),
        Connector(id: "qq", name: "QQ", category: "社交", desc: "聊天、QQ空间", url: "https://im.qq.com/", colorHex: 0x12B7F5, featured: false),
        Connector(id: "xiaohongshu", name: "小红书", category: "社交", desc: "看笔记、发笔记（创作平台）", url: "https://www.xiaohongshu.com/", colorHex: 0xFF2442, featured: true),
        Connector(id: "douyin", name: "抖音", category: "社交", desc: "看视频、搜内容（发布在抖音内确认）", url: "https://www.douyin.com/", colorHex: 0x161823, featured: true),
        Connector(id: "kuaishou", name: "快手", category: "社交", desc: "看视频、搜内容（发布在快手内确认）", url: "https://www.kuaishou.com/", colorHex: 0xFF4906, featured: false),
        Connector(id: "weibo", name: "微博", category: "社交", desc: "看热搜、发微博", url: "https://weibo.com/", colorHex: 0xE6162D, featured: false),
        Connector(id: "zhihu", name: "知乎", category: "社交", desc: "看回答、搜问题", url: "https://www.zhihu.com/", colorHex: 0x0066FF, featured: false),
        Connector(id: "douban", name: "豆瓣", category: "社交", desc: "电影书评、小组", url: "https://www.douban.com/", colorHex: 0x00B51D, featured: false),
        Connector(id: "keep", name: "Keep", category: "健康", desc: "健身课程、跑步记录", url: "https://www.gotokeep.com/", colorHex: 0x24C789, featured: false),
        Connector(id: "boohee", name: "薄荷健康", category: "健康", desc: "查食物热量、减重记录", url: "https://www.boohee.com/", colorHex: 0x00C853, featured: false),
        Connector(id: "haodf", name: "好大夫在线", category: "健康", desc: "查医生、问诊（就医请遵医嘱）", url: "https://www.haodf.com/", colorHex: 0xFF8A00, featured: false),
        Connector(id: "alibaba1688", name: "1688", category: "商业", desc: "批发进货（下单付款在1688内确认）", url: "https://www.1688.com/", colorHex: 0xFF6A00, featured: false),
        Connector(id: "boss", name: "BOSS直聘", category: "商业", desc: "找工作、招人", url: "https://www.zhipin.com/", colorHex: 0x00BEBD, featured: false),
        Connector(id: "qichacha", name: "企查查", category: "商业", desc: "查企业信息", url: "https://www.qcc.com/", colorHex: 0x0066FF, featured: false),
        Connector(id: "meituan", name: "美团", category: "美食", desc: "搜美食/外卖/团购（下单付款在美团内确认）", url: "https://www.meituan.com/", colorHex: 0xFFC300, featured: true),
        Connector(id: "eleme", name: "饿了么", category: "美食", desc: "点外卖（下单付款在饿了么内确认）", url: "https://www.ele.me/", colorHex: 0x0097FF, featured: false),
        Connector(id: "dianping", name: "大众点评", category: "美食", desc: "找餐厅、看评价", url: "https://www.dianping.com/", colorHex: 0xFF6633, featured: false),
        Connector(id: "xiachufang", name: "下厨房", category: "美食", desc: "搜菜谱、学做菜", url: "https://www.xiachufang.com/", colorHex: 0xE94F37, featured: false),
        Connector(id: "jianying", name: "剪映", category: "创意", desc: "剪视频、做字幕", url: "https://www.capcut.cn/", colorHex: 0x111111, featured: false),
        Connector(id: "xingtu", name: "醒图", category: "创意", desc: "修图、滤镜", url: "https://www.xingtu.com/", colorHex: 0xFF5C8A, featured: false),
        Connector(id: "meitu", name: "美图秀秀", category: "创意", desc: "修图、拼图", url: "https://www.meitu.com/", colorHex: 0xFF4D8D, featured: false),
        Connector(id: "gaoding", name: "稿定设计", category: "创意", desc: "做海报、封面图", url: "https://www.gaoding.com/", colorHex: 0x6C5CE7, featured: false),
        Connector(id: "github", name: "GitHub", category: "开发者", desc: "看代码、仓库", url: "https://github.com/", colorHex: 0x24292F, featured: false),
        Connector(id: "gitee", name: "Gitee码云", category: "开发者", desc: "国内代码托管", url: "https://gitee.com/", colorHex: 0xC71D23, featured: false),
        Connector(id: "csdn", name: "CSDN", category: "开发者", desc: "技术博客、问答", url: "https://www.csdn.net/", colorHex: 0xFC5531, featured: false),
        Connector(id: "juejin", name: "掘金", category: "开发者", desc: "技术文章", url: "https://juejin.cn/", colorHex: 0x1E80FF, featured: false),
        Connector(id: "alipay", name: "支付宝", category: "财务", desc: "打开支付宝（付款永远由你本人确认）", url: "https://www.alipay.com/", colorHex: 0x1677FF, featured: true),
        Connector(id: "unionpay", name: "云闪付", category: "财务", desc: "银行卡、支付（付款由你本人确认）", url: "https://www.unionpay.com/", colorHex: 0xE60012, featured: false),
        Connector(id: "tonghuashun", name: "同花顺", category: "财务", desc: "看行情（交易在券商内确认）", url: "https://www.10jqka.com.cn/", colorHex: 0xE60012, featured: false),
        Connector(id: "eastmoney", name: "东方财富", category: "财务", desc: "财经资讯、行情", url: "https://www.eastmoney.com/", colorHex: 0xF26522, featured: false),
        Connector(id: "mijia", name: "米家", category: "家居", desc: "小米智能家居", url: "https://home.mi.com/", colorHex: 0xFF6900, featured: false),
        Connector(id: "huawei_smartlife", name: "华为智慧生活", category: "家居", desc: "华为智能家居", url: "https://consumer.huawei.com/cn/", colorHex: 0xCF0A2C, featured: false),
        Connector(id: "tmall_genie", name: "天猫精灵", category: "家居", desc: "智能音箱、家居控制", url: "https://www.tmall.com/", colorHex: 0xFF0036, featured: false),
        Connector(id: "gov", name: "国家政务服务平台", category: "办事", desc: "政务办事、证件", url: "https://gjzwfw.www.gov.cn/", colorHex: 0xC0392B, featured: false),
        Connector(id: "traffic12123", name: "交管12123", category: "办事", desc: "查违章、驾照", url: "https://www.122.gov.cn/", colorHex: 0x1B4F9C, featured: false),
        Connector(id: "tax", name: "个人所得税", category: "办事", desc: "个税申报、退税", url: "https://etax.chinatax.gov.cn/", colorHex: 0x2E7D32, featured: false),
        Connector(id: "china_mobile", name: "中国移动", category: "办事", desc: "查话费、办业务", url: "https://www.10086.cn/", colorHex: 0x0085D0, featured: false),
        Connector(id: "bilibili", name: "哔哩哔哩", category: "娱乐", desc: "看视频、追番", url: "https://www.bilibili.com/", colorHex: 0xFB7299, featured: true),
        Connector(id: "qishui", name: "汽水音乐", category: "娱乐", desc: "听歌、搜歌", url: "https://www.qishui.com/", colorHex: 0x00C2A8, featured: false),
        Connector(id: "netease_music", name: "网易云音乐", category: "娱乐", desc: "听歌、歌单", url: "https://music.163.com/", colorHex: 0xE60026, featured: false),
        Connector(id: "qqmusic", name: "QQ音乐", category: "娱乐", desc: "听歌、歌单", url: "https://y.qq.com/", colorHex: 0x31C27C, featured: false),
        Connector(id: "tencent_video", name: "腾讯视频", category: "娱乐", desc: "看剧、看电影", url: "https://v.qq.com/", colorHex: 0xFF7A00, featured: false),
        Connector(id: "iqiyi", name: "爱奇艺", category: "娱乐", desc: "看剧、看电影", url: "https://www.iqiyi.com/", colorHex: 0x00BE06, featured: false),
        Connector(id: "youku", name: "优酷", category: "娱乐", desc: "看剧、看电影", url: "https://www.youku.com/", colorHex: 0x00A0E9, featured: false),
        Connector(id: "mgtv", name: "芒果TV", category: "娱乐", desc: "综艺、电视剧", url: "https://www.mgtv.com/", colorHex: 0xFF6A00, featured: false),
    ]
    static func inCategory(_ cat: String) -> [Connector] {
        cat == "精选" ? all.filter { $0.featured } : all.filter { $0.category == cat }
    }
}

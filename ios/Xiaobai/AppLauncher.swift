import Foundation
import UIKit

/// v0.7.23 iOS 同步：口语打开应用（剥「我的/帮我/一下/吧」+别名容错）→ URL scheme 直达，
/// 打不开（没装）明说听懂了但没装，并给网页版。未编译验证（无苹果开发者账号，零花费）。
/// 需在 Info.plist 的 LSApplicationQueriesSchemes 里声明下列 scheme 才能探测是否安装。
enum AppLauncher {
    static let apps: [String: (scheme: String, web: String?)] = [
        "微信": ("weixin://", nil), "淘宝": ("taobao://", "https://www.taobao.com/"),
        "京东": ("openapp.jdmobile://", "https://www.jd.com/"),
        "美团": ("imeituan://", "https://www.meituan.com/"),
        "支付宝": ("alipay://", "https://www.alipay.com/"),
        "小红书": ("xhsdiscover://", "https://www.xiaohongshu.com/"),
        "抖音": ("snssdk1128://", "https://www.douyin.com/"),
        "快手": ("kwai://", "https://www.kuaishou.com/"),
        "微博": ("sinaweibo://", "https://weibo.com/"),
        "高德地图": ("iosamap://", "https://www.amap.com/"),
        "拼多多": ("pinduoduo://", "https://mobile.yangkeduo.com/"),
        "QQ": ("mqq://", nil), "哔哩哔哩": ("bilibili://", "https://www.bilibili.com/"),
        "今日头条": ("snssdk141://", "https://www.toutiao.com/"),
        "饿了么": ("eleme://", "https://www.ele.me/"),
        "滴滴": ("diditaxi://", nil), "12306": ("cn.12306://", "https://www.12306.cn/"),
        "携程": ("ctrip://", "https://www.ctrip.com/"),
        "知乎": ("zhihu://", "https://www.zhihu.com/"),
        "飞书": ("feishu://", nil), "钉钉": ("dingtalk://", nil),
        "网易云音乐": ("orpheus://", "https://music.163.com/"),
        "汽水音乐": ("qishui://", "https://www.qishui.com/"),
    ]
    static let aliases: [String: String] = [
        "没团": "美团", "淘保": "淘宝", "微心": "微信", "小红薯": "小红书",
        "抖银": "抖音", "高德": "高德地图", "b站": "哔哩哔哩", "头条": "今日头条",
        "饿了吗": "饿了么", "拼夕夕": "拼多多", "支付保": "支付宝",
    ]
    static func clean(_ s: String) -> String {
        var t = s.trimmingCharacters(in: .whitespaces)
        for p in ["我的", "我", "这个", "那个", "一下"] where t.hasPrefix(p) { t = String(t.dropFirst(p.count)) }
        for p in ["看看", "一下", "吧", "呀", "应用", "App"] where t.hasSuffix(p) { t = String(t.dropLast(p.count)) }
        return t
    }
    /// 「打开我的淘宝」→淘宝；「我想用微信」→微信；「去抖音看看」→抖音
    static func parseOpenApp(_ text: String) -> String? {
        let pattern = "^(?:帮我|给我|请|麻烦|我想|我要|想)?(打开|启动|进入|去|用|看)(?:一下)?(.+)$"
        guard let re = try? NSRegularExpression(pattern: pattern),
              let m = re.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)),
              let r = Range(m.range(at: 2), in: text) else { return nil }
        let target = clean(String(text[r]))
        return aliases[target] ?? (apps[target] != nil ? target : nil)
    }
    static func open(_ name: String) -> String {
        guard let info = apps[name], let url = URL(string: info.scheme) else {
            return "听懂了，你想打开「\(name)」，但 iOS 这边还没给它配跳转方式。"
        }
        if UIApplication.shared.canOpenURL(url) {
            UIApplication.shared.open(url)
            return "已打开\(name)。登录/付款请主人自己确认。"
        }
        var msg = "听懂了，你想打开\(name)。这台 iPhone 上没装\(name) App，所以打不开，不是没听懂。"
        if let web = info.web { msg += "要打开网页版就说「打开\(name)网页版」（\(web)）；" }
        msg += "想装就去 App Store 搜「\(name)」。"
        return msg
    }
}

import Foundation
import UserNotifications
import EventKit
import Contacts

struct ToolCall { let name: String; let args: [String: String] }

/// 宽容工具解析：认各种模型吐出的格式，内部语法永不显示给用户（与安卓版同规则）。
enum ToolParser {
    static let known = ["time", "weather", "calc", "search", "remember", "recall", "note", "notes", "remind", "goal"]
    static let aliases = ["get_weather": "weather", "current_time": "time", "get_time": "time",
                          "web_search": "search", "calculator": "calc", "save_memory": "remember"]

    static func parse(_ text: String) -> ToolCall? {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        // [[TOOL: name {json}]]
        if let r = t.range(of: "\\[\\[TOOL:\\s*(\\w+)\\s*(\\{.*\\})?\\s*\\]\\]", options: .regularExpression) {
            return make(String(t[r]))
        }
        // <tool_call>{...}</tool_call> 或 {"tool":..,"args":..}
        if t.contains("\"tool\"") || t.contains("\"name\""), let json = firstJSON(t),
           let obj = try? JSONSerialization.jsonObject(with: Data(json.utf8)) as? [String: Any] {
            let name = TextGuard.jsonText(obj["tool"] ?? obj["name"])
            var args: [String: String] = [:]
            if let a = (obj["args"] ?? obj["arguments"] ?? obj["parameters"]) as? [String: Any] {
                for (k, v) in a { args[k] = TextGuard.jsonText(v) }
            }
            if let n = normalize(name) { return ToolCall(name: n, args: args) }
        }
        // 裸一行：weather {"city":"章丘"} / time {}
        let lines = t.components(separatedBy: "\n").map { $0.trimmingCharacters(in: .whitespaces) }
        for line in lines where !line.isEmpty {
            let parts = line.split(separator: " ", maxSplits: 1).map(String.init)
            guard let head = parts.first, let name = normalize(head) else { continue }
            let rest = parts.count > 1 ? parts[1] : "{}"
            if rest.hasPrefix("{") { return ToolCall(name: name, args: parseArgs(rest)) }
            if name == "weather" { return ToolCall(name: name, args: ["city": rest]) }
            if name == "search" { return ToolCall(name: name, args: ["query": rest]) }
            if name == "calc" { return ToolCall(name: name, args: ["expr": rest]) }
        }
        // 函数式：weather("章丘") / calc(123*456)
        if let r = t.range(of: "^(\\w+)\\((.*)\\)$", options: .regularExpression) {
            let inner = String(t[r])
            let name = String(inner.prefix { $0 != "(" })
            if let n = normalize(name) {
                let arg = inner.dropFirst(name.count + 1).dropLast()
                    .trimmingCharacters(in: CharacterSet(charactersIn: "\"' "))
                let key = n == "weather" ? "city" : (n == "search" ? "query" : "expr")
                return ToolCall(name: n, args: [key: arg])
            }
        }
        return nil
    }

    private static func normalize(_ name: String) -> String? {
        let n = aliases[name.lowercased()] ?? name.lowercased()
        return known.contains(n) ? n : nil
    }

    private static func make(_ s: String) -> ToolCall? {
        let body = s.replacingOccurrences(of: "[[TOOL:", with: "")
            .replacingOccurrences(of: "]]", with: "")
            .trimmingCharacters(in: .whitespaces)
        let parts = body.split(separator: " ", maxSplits: 1).map(String.init)
        guard let head = parts.first, let name = normalize(head) else { return nil }
        return ToolCall(name: name, args: parseArgs(parts.count > 1 ? parts[1] : "{}"))
    }

    private static func parseArgs(_ json: String) -> [String: String] {
        // 脏 JSON 修复：中文引号、单引号、尾逗号
        var j = json.replacingOccurrences(of: "“", with: "\"").replacingOccurrences(of: "”", with: "\"")
            .replacingOccurrences(of: "'", with: "\"")
            .replacingOccurrences(of: ",}", with: "}")
        if !j.hasPrefix("{") { j = "{" + j }
        if !j.hasSuffix("}") { j += "}" }
        guard let obj = try? JSONSerialization.jsonObject(with: Data(j.utf8)) as? [String: Any] else { return [:] }
        var args: [String: String] = [:]
        for (k, v) in obj {
            if let s = v as? String { args[k] = s }
            else if let n = v as? NSNumber { args[k] = n.stringValue }
        }
        return args
    }

    private static func firstJSON(_ t: String) -> String? {
        guard let start = t.firstIndex(of: "{"), let end = t.lastIndex(of: "}") else { return nil }
        return String(t[start...end])
    }

    /// 选项按钮：[[OPTIONS: 甲 | 乙]]，解析成可点的选项。
    static func parseOptions(_ text: String) -> [String] {
        guard let r = text.range(of: "\\[\\[OPTIONS:\\s*(.+?)\\s*\\]\\]",
                                 options: .regularExpression) else { return [] }
        let body = String(text[r])
            .replacingOccurrences(of: "[[OPTIONS:", with: "")
            .replacingOccurrences(of: "]]", with: "")
        return body.split(separator: "|")
            .map { $0.trimmingCharacters(in: .whitespaces) }
            .filter { !$0.isEmpty }
    }

    /// 流式半截工具语法也藏住，不闪给用户看。
    static func stripProtocol(_ text: String) -> String {
        var s = TextGuard.clean(text)
        // v0.6.2 输出守卫：内部标记绝不显示
        for marker in ["【工具结果】", "【系统】", "[工具结果]", "工具结果：", "工具结果:", "（已查到：", "请用大白话告诉用户。"] {
            s = s.replacingOccurrences(of: marker, with: "")
        }
        if let r = s.range(of: "[[OPT") { s = String(s[..<r.lowerBound]) }
        for name in known + Array(aliases.keys) {
            if s == name || s.hasPrefix(name + " {") || s.hasPrefix(name + "{") { return "" }
        }
        if s.hasPrefix("[[TO") || s.hasPrefix("<tool") { return "" }
        s = s.replacingOccurrences(of: "(?m)^(time|weather|calc|search|remember|recall)\\s*\\{[^}]*\\}\\s*$",
                                   with: "", options: .regularExpression)
        return s.trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

/// 工具执行：时间 / 天气（Open-Meteo 免 Key）/ 计算 / 记忆。
enum Tools {
    static func statusText(_ call: ToolCall) -> String {
        switch call.name {
        case "weather": return "正在查\(call.args["city"] ?? "章丘")天气"
        case "search": return "正在联网搜索"
        case "time": return "正在看时间"
        case "calc": return "正在算一下"
        case "remember": return "正在记下来"
        case "recall": return "正在翻记忆"
        default: return "正在处理"
        }
    }

    @MainActor
    static func run(_ call: ToolCall, store: Store) async -> String {
        switch call.name {
        case "time":
            let f = DateFormatter()
            f.locale = Locale(identifier: "zh_CN")
            f.dateFormat = "M月d日EEEE H点mm分" // v0.7.1 一句短答
            return "现在是\(f.string(from: Date()))"
        case "weather":
            return await weather(city: call.args["city"] ?? "章丘", store: store)
        case "calc":
            return calc(call.args["expr"] ?? "")
        case "remember":
            let text = call.args["text"] ?? ""
            if !text.isEmpty { store.memories.append(text) }
            return "已记住：\(text)"
        case "recall":
            return store.memories.isEmpty ? "还没有记过什么" : store.memories.joined(separator: "；")
        case "notes":
            return store.notes.isEmpty ? "笔记还是空的"
                : store.notes.enumerated().map { "\($0.offset + 1). \($0.element)" }.joined(separator: "\n")
        case "note":
            let text = call.args["text"] ?? ""
            if !text.isEmpty { store.notes.append(text) }
            return "已记下：\(text)"
        case "goal":
            let title = call.args["title"] ?? call.args["text"] ?? ""
            if !title.isEmpty && !store.goals.contains(title) { store.goals.append(title) }
            return "已创建目标：\(title)"
        case "remind":
            let text = call.args["text"] ?? ""
            let minutes = Double(call.args["minutes"] ?? "") ?? 0
            if minutes > 0 && !text.isEmpty {
                let due = Date().addingTimeInterval(minutes * 60)
                store.addReminder(text: text, due: due)
                LocalBrain.scheduleNotification(text: text, due: due)
                return "好，\(Int(minutes))分钟后提醒你\(text)。"
            }
            return "提醒没设成，告诉我几分钟后提醒你什么。"
        case "search":
            return "联网搜索暂时不可用，请换个问法或稍后再试。"
        default:
            return "这个我还不会。"
        }
    }

    private static func calc(_ expr: String) -> String {
        let allowed = CharacterSet(charactersIn: "0123456789.+-*/() %")
        guard !expr.isEmpty, expr.unicodeScalars.allSatisfy({ allowed.contains($0) }) else {
            return "这个算式我算不了。"
        }
        let e = NSExpression(format: expr.replacingOccurrences(of: "%", with: "/100.0"))
        if let v = e.expressionValue(with: nil, context: nil) as? NSNumber {
            return "\(expr) = \(v.stringValue)"
        }
        return "这个算式我算不了。"
    }

    private static func weather(city: String, store: Store) async -> String {
        // Open-Meteo 地理编码 + 预报，免 Key
        // v0.7.1 选城校验：同查「城市/城市市」，市级名+人口优先（海口≠云南海口镇）
        var best: [String: Any]? = nil; var bestScore = -1.0
        for query in (city.hasSuffix("市") || city.hasSuffix("区") ? [city] : [city, city + "市"]) {
            let q = query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? query
            guard let geoURL = URL(string: "https://geocoding-api.open-meteo.com/v1/search?name=\(q)&count=10&language=zh"),
                  let (geoData, _) = try? await URLSession.shared.data(from: geoURL),
                  let geo = try? JSONSerialization.jsonObject(with: geoData) as? [String: Any],
                  let results = geo["results"] as? [[String: Any]] else { continue }
            for r in results {
                let name = r["name"] as? String ?? ""
                guard name == city || name == city + "市" else { continue }
                var score = log10(Double((r["population"] as? NSNumber)?.intValue ?? 0) + 1)
                if name == city + "市" { score += 100 }
                if (r["country"] as? String) == "中国" { score += 10 }
                if score > bestScore { bestScore = score; best = r }
            }
        }
        guard let first = best,
              let lat = first["latitude"] as? Double, let lon = first["longitude"] as? Double
        else { return "没查到\(city)的天气，换个城市名试试。" }
        let url = "https://api.open-meteo.com/v1/forecast?latitude=\(lat)&longitude=\(lon)"
            + "&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m"
            + "&daily=temperature_2m_max,temperature_2m_min&timezone=Asia%2FShanghai&forecast_days=1"
        guard let fURL = URL(string: url),
              let (data, _) = try? await URLSession.shared.data(from: fURL),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let cur = obj["current"] as? [String: Any]
        else { return "天气服务暂时连不上，稍后再问我。" }
        let temp = (cur["temperature_2m"] as? NSNumber)?.stringValue ?? "?"
        let hum = (cur["relative_humidity_2m"] as? NSNumber)?.stringValue ?? "?"
        let code = (cur["weather_code"] as? NSNumber)?.intValue ?? -1
        let desc: String
        switch code {
        case 0: desc = "晴"
        case 1, 2: desc = "多云"
        case 3: desc = "阴"
        case 45, 48: desc = "有雾"
        case 51...67, 80...82: desc = "有雨"
        case 71...77, 85, 86: desc = "有雪"
        case 95...99: desc = "雷阵雨"
        default: desc = "天气平稳"
        }
        var range = ""
        if let daily = obj["daily"] as? [String: Any],
           let maxs = daily["temperature_2m_max"] as? [NSNumber],
           let mins = daily["temperature_2m_min"] as? [NSNumber],
           let mx = maxs.first, let mn = mins.first {
            range = "，今天\(mn.stringValue)到\(mx.stringValue)度"
        }
        let text = "\(city)现在\(desc)，\(temp)度，湿度\(hum)%\(range)。"
        // v0.6.9 天气缓存：30 分钟内再问同城，本机小脑直接答，不联网
        await MainActor.run {
            store.weatherCache[city + "|v2"] = "\(Int(Date().timeIntervalSince1970))|\(text)"
        }
        return text
    }
}

/// 本机小脑 LocalBrain（v0.6.9）：短句明确意图本地直答，不绕云端模型。
/// 覆盖：闲聊问候 / 身份 / 时间日期 / 计算 / 单位换算 / 提醒闹钟 / 笔记 /
/// 记忆 / 目标 / 生日（记住+当天问候+提前一天提醒）/ 天气缓存 / 记忆搜索。
/// 防误答：只认短句明确意图，匹配不上返回 nil 走云端。与 Python
/// core/ning/local_brain.py、鸿蒙 Tools.ets localBrainReply 同规则同步。
enum LocalBrain {
    static func reply(to rawText: String, store: Store) -> String? {
        let raw = rawText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !raw.isEmpty, !raw.contains("\n") else { return nil }
        var stripped = raw
        while let last = stripped.last, "。！？!?~～… ".contains(last) {
            stripped.removeLast()
        }
        let compact = stripped.filter { !$0.isWhitespace }.lowercased()
        guard !compact.isEmpty, compact.count <= 120 else { return nil }
        let now = Date()
        if let r = birthdayCommand(stripped, compact: compact, store: store, now: now) { return r }
        if let r = storeCommands(stripped, compact: compact, store: store) { return r }
        if let r = reminder(compact, store: store, now: now) { return r }
        guard compact.count <= 40 else { return nil }
        if let r = weatherCacheReply(compact, store: store, now: now) { return r }
        let complex = ["为什么", "怎么", "如何", "帮我写", "写一", "分析", "解释",
                       "推荐", "天气", "新闻", "搜索", "查一下", "讲个", "故事",
                       "笑话", "翻译", "评价", "觉得"]
        if complex.contains(where: { compact.contains($0) }) { return nil }
        return greeting(compact, now: now) ?? timeReply(compact, now: now)
            ?? convert(compact) ?? calcReply(compact)
    }

    // MARK: - 基础工具
    private static func match(_ pattern: String, _ s: String) -> [String]? {
        guard let re = try? NSRegularExpression(pattern: "^(?:\(pattern))$"),
              let m = re.firstMatch(in: s, range: NSRange(s.startIndex..., in: s))
        else { return nil }
        return (0..<m.numberOfRanges).map { i in
            guard let r = Range(m.range(at: i), in: s) else { return "" }
            return String(s[r])
        }
    }
    private static func fmt(_ v: Double) -> String? {
        guard v.isFinite else { return nil }
        let r = (v * 100_000_000).rounded() / 100_000_000
        if r == r.rounded() && abs(r) < 1e15 { return String(Int(r)) }
        var s = String(format: "%.8f", r)
        while s.hasSuffix("0") { s.removeLast() }
        if s.hasSuffix(".") { s.removeLast() }
        return s
    }
    private static func cnNumber(_ s: String) -> Int? {
        if let n = Int(s) { return n }
        let digits: [Character: Int] = ["零": 0, "一": 1, "二": 2, "两": 2, "三": 3,
                                        "四": 4, "五": 5, "六": 6, "七": 7, "八": 8, "九": 9]
        let units: [Character: Int] = ["十": 10, "百": 100, "千": 1000]
        var section = 0, num: Int? = nil
        for ch in s {
            if let d = digits[ch] { num = d }
            else if let u = units[ch] { section += (num ?? 1) * u; num = nil }
            else { return nil }
        }
        let total = section + (num ?? 0)
        return total > 0 ? total : nil
    }
    private static let week = ["一", "二", "三", "四", "五", "六", "日"]
    private static func weekdayText(_ d: Date) -> String {
        // Calendar weekday: 1=周日 ... 7=周六
        let wd = Calendar.current.component(.weekday, from: d)
        return "星期" + ["日", "一", "二", "三", "四", "五", "六"][wd - 1]
    }
    private static func dateText(_ d: Date) -> String {
        let c = Calendar.current.dateComponents([.year, .month, .day], from: d)
        return "\(c.year ?? 0)年\(c.month ?? 0)月\(c.day ?? 0)日，\(weekdayText(d))"
    }

    // MARK: - 问候 / 身份
    private static func greeting(_ compact: String, now: Date) -> String? {
        let fixed: [String: String] = [
            "在吗": "在呢，我是小白，有什么事交给我？",
            "在不在": "在呢，我是小白，有什么事交给我？",
            "你在吗": "在呢，我是小白，有什么事交给我？",
            "谢谢": "不客气，应该的。还有什么想让我做的？",
            "谢谢你": "不客气，应该的。还有什么想让我做的？",
            "多谢": "不客气，应该的。还有什么想让我做的？",
            "辛苦了": "不辛苦，能帮上你就好。",
            "再见": "再见啦，想我了随时喊我。",
            "拜拜": "拜拜，回头见。",
            "回头见": "好，回头见。",
            "晚安": "晚安，好好休息，明天见。",
            "你好吗": "我挺好的，谢谢你惦记。你呢，今天怎么样？",
            "最近怎么样": "我挺好的，天天陪着你。你最近怎么样？",
            "吃了吗": "我不用吃饭，倒是你，吃了没？别饿着。",
            "你吃饭了吗": "我不用吃饭，倒是你，吃了没？别饿着。",
            "哈哈": "哈哈，什么事这么开心，说来听听？",
            "哈哈哈": "哈哈，什么事这么开心，说来听听？",
            "好的": "嗯，我在。还有什么事交给我？",
            "知道了": "嗯，我在。还有什么事交给我？",
            "嗯嗯": "嗯，我在。还有什么事交给我？",
            "ok": "嗯，我在。还有什么事交给我？",
            "你是谁": "我是小白，你的个人 AI 助手。能陪你聊天、查天气、算数、记事、设提醒、记目标，填上免费模型 Key 后还能聊得更聪明。",
            "你叫什么": "我叫小白。",
            "你叫什么名字": "我叫小白。",
            "你是什么": "我是小白，你的个人 AI 助手，住在你这台设备里。",
            "介绍一下你自己": "我是小白，你的个人 AI 助手。能陪你聊天、查天气、算数、记事、设提醒、记目标，填上免费模型 Key 后还能聊得更聪明。",
            "自我介绍一下": "我是小白，你的个人 AI 助手。能陪你聊天、查天气、算数、记事、设提醒、记目标，填上免费模型 Key 后还能聊得更聪明。",
            "你是小白吗": "对呀，我就是小白。",
            "你是机器人吗": "我是小白，一个 AI 助手，算半个机器人吧，不过我更想当你的朋友。",
            "你是ai吗": "对，我是 AI 助手小白，不过聊天办事都尽量像朋友一样自然。",
            "你多大了": "我刚出生没多久，还是个小宝宝，不过干活不含糊。",
            "你住在哪": "我就住在你这台设备里，你喊我我就出来。",
            "你住在哪里": "我就住在你这台设备里，你喊我我就出来。",
            "你能干什么": "我能陪你聊天、查天气、联网搜索、算数和单位换算、记笔记、设提醒和闹钟、记住你说的话和生日、帮你记目标，还能打开微信淘宝这些 App。你直接说事就行。",
            "你会什么": "我能陪你聊天、查天气、联网搜索、算数和单位换算、记笔记、设提醒和闹钟、记住你说的话和生日、帮你记目标，还能打开微信淘宝这些 App。你直接说事就行。",
            "你有什么功能": "我能陪你聊天、查天气、联网搜索、算数和单位换算、记笔记、设提醒和闹钟、记住你说的话和生日、帮你记目标，还能打开微信淘宝这些 App。你直接说事就行。",
            "你能做什么": "我能陪你聊天、查天气、联网搜索、算数和单位换算、记笔记、设提醒和闹钟、记住你说的话和生日、帮你记目标，还能打开微信淘宝这些 App。你直接说事就行。",
            "你会干什么": "我能陪你聊天、查天气、联网搜索、算数和单位换算、记笔记、设提醒和闹钟、记住你说的话和生日、帮你记目标，还能打开微信淘宝这些 App。你直接说事就行。",
        ]
        if let r = fixed[compact] { return r }
        if ["你好", "您好", "你好呀", "你好啊", "hi", "hello", "hey", "嗨", "哈喽"].contains(compact) {
            let h = Calendar.current.component(.hour, from: now)
            let when = (5..<11).contains(h) ? "早上好" : h < 14 ? "中午好"
                : h < 18 ? "下午好" : h < 23 ? "晚上好" : "夜深了"
            return "\(when)，我是小白。有什么事交给我？"
        }
        if ["早上好", "上午好", "中午好", "下午好", "晚上好"].contains(compact) {
            return "\(compact)，我是小白。有什么事交给我？"
        }
        return nil
    }

    // MARK: - 时间日期
    private static func timeReply(_ compact: String, now: Date) -> String? {
        if ["现在几点", "几点了", "现在几点了", "现在几点钟", "几点钟", "现在什么时间",
            "现在的时间", "告诉我时间", "请问现在几点", "现在是几点"].contains(compact) {
            let c = Calendar.current.dateComponents([.hour, .minute], from: now)
            return String(format: "现在是%d点%02d分，%@。", c.hour ?? 0, c.minute ?? 0, dateText(now))
        }
        if let m = match("(今天|明天|后天|昨天)(?:是)?(几号|几月几号|星期几|周几|礼拜几|日期)", compact) {
            let offset = ["今天": 0, "明天": 1, "后天": 2, "昨天": -1][m[1]] ?? 0
            let d = Calendar.current.date(byAdding: .day, value: offset, to: now) ?? now
            let c = Calendar.current.dateComponents([.month, .day], from: d)
            if ["星期几", "周几", "礼拜几"].contains(m[2]) {
                return "\(m[1])是\(weekdayText(d))（\(c.month ?? 0)月\(c.day ?? 0)日）。"
            }
            return "\(m[1])是\(dateText(d))。"
        }
        return nil
    }

    // MARK: - 计算
    private struct Evaluator {
        let s: [Character]
        var pos = 0
        var div0 = false
        mutating func parse() -> Double? {
            guard let v = expr(), pos == s.count else { return nil }
            return v
        }
        private func peek() -> Character? { pos < s.count ? s[pos] : nil }
        private mutating func expr() -> Double? {
            guard var v = term() else { return nil }
            while let p = peek(), p == "+" || p == "-" {
                pos += 1
                guard let r = term() else { return nil }
                v = p == "+" ? v + r : v - r
            }
            return v
        }
        private mutating func term() -> Double? {
            guard var v = factor() else { return nil }
            while let p = peek(), p == "*" || p == "/" || p == "%" {
                pos += 1
                guard let r = factor() else { return nil }
                if p == "*" { v *= r }
                else if r == 0 { div0 = true; return nil }
                else { v = p == "/" ? v / r : v.truncatingRemainder(dividingBy: r) }
            }
            return v
        }
        private mutating func factor() -> Double? {
            guard var v = unary() else { return nil }
            if peek() == "^" {
                pos += 1
                guard let e = factor(), abs(e) <= 64, abs(v) <= 1e6 else { return nil }
                v = pow(v, e)
            }
            return v
        }
        private mutating func unary() -> Double? {
            if peek() == "-" { pos += 1; return unary().map { -$0 } }
            if peek() == "+" { pos += 1; return unary() }
            return postfix()
        }
        private mutating func postfix() -> Double? {
            guard var v = atom() else { return nil }
            while peek() == "%" { pos += 1; v /= 100 }
            return v
        }
        private mutating func atom() -> Double? {
            if peek() == "(" {
                pos += 1
                guard let v = expr(), peek() == ")" else { return nil }
                pos += 1
                return v
            }
            let start = pos
            while let p = peek(), p.isNumber || p == "." { pos += 1 }
            guard start < pos else { return nil }
            return Double(String(s[start..<pos]))
        }
    }
    private static func calcReply(_ compact: String) -> String? {
        if let m = match("(\\d+(?:\\.\\d+)?)的百分之(\\d+(?:\\.\\d+)?)(?:是多少)?", compact),
           let a = Double(m[1]), let b = Double(m[2]), let v = fmt(a * b / 100) {
            return "\(m[1])的百分之\(m[2])是\(v)"
        }
        if let m = match("(\\d+(?:\\.\\d+)?)的(平方|立方)(?:是多少)?", compact),
           let a = Double(m[1]), let v = fmt(pow(a, m[2] == "平方" ? 2 : 3)) {
            return "\(m[1])的\(m[2])是\(v)"
        }
        var exprText: String? = nil
        if let m = match("(?:帮我)?(?:算一下|算算|计算)[:：]?(.+)", compact) {
            exprText = m[1]
        } else if let m = match("(.+?)(?:等于多少|是多少|等于几)", compact) {
            exprText = m[1]
        } else if match("[0-9.+\\-*/()×÷%^]+", compact) != nil,
                  compact.contains(where: { "+-*/×÷^%".contains($0) }),
                  compact.contains(where: { $0.isNumber }) {
            exprText = compact
        }
        guard var e = exprText else { return nil }
        for (from, to) in [("乘以", "*"), ("除以", "/"), ("加上", "+"), ("减去", "-"),
                           ("乘", "*"), ("除", "/"), ("加", "+"), ("减", "-"),
                           ("×", "*"), ("÷", "/")] {
            e = e.replacingOccurrences(of: from, with: to)
        }
        guard match("[0-9.+\\-*/()%^]+", e) != nil,
              e.contains(where: { $0.isNumber }),
              e.dropFirst().contains(where: { "+-*/^%".contains($0) }),
              match("\\d{4}-\\d{1,2}-\\d{1,2}", e) == nil else { return nil }
        var ev = Evaluator(s: Array(e))
        guard let v = ev.parse(), let shown = fmt(v) else {
            return ev.div0 ? "除数不能是 0 哦，换个数我再帮你算。" : nil
        }
        let pretty = e.replacingOccurrences(of: "*", with: " × ")
            .replacingOccurrences(of: "/", with: " ÷ ")
            .replacingOccurrences(of: "+", with: " + ")
            .replacingOccurrences(of: "-", with: " - ")
            .trimmingCharacters(in: .whitespaces)
        return "\(pretty) = \(shown)"
    }

    // MARK: - 单位换算
    private static let units: [String: (cat: String, factor: Double)] = [
        "公里": ("length", 1000), "千米": ("length", 1000), "km": ("length", 1000),
        "米": ("length", 1), "m": ("length", 1), "厘米": ("length", 0.01),
        "cm": ("length", 0.01), "毫米": ("length", 0.001), "mm": ("length", 0.001),
        "英里": ("length", 1609.344), "英尺": ("length", 0.3048),
        "英寸": ("length", 0.0254), "丈": ("length", 10.0 / 3),
        "尺": ("length", 1.0 / 3), "寸": ("length", 1.0 / 30),
        "公斤": ("weight", 1), "千克": ("weight", 1), "kg": ("weight", 1),
        "克": ("weight", 0.001), "g": ("weight", 0.001), "斤": ("weight", 0.5),
        "两": ("weight", 0.05), "磅": ("weight", 0.45359237),
        "吨": ("weight", 1000), "t": ("weight", 1000),
        "升": ("volume", 1), "l": ("volume", 1), "毫升": ("volume", 0.001),
        "ml": ("volume", 0.001), "立方米": ("volume", 1000),
        "平方米": ("area", 1), "平方公里": ("area", 1e6), "平方千米": ("area", 1e6),
        "亩": ("area", 2000.0 / 3), "公顷": ("area", 10000),
        "平方厘米": ("area", 0.0001),
        "小时": ("time", 3600), "h": ("time", 3600), "分钟": ("time", 60),
        "min": ("time", 60), "秒": ("time", 1), "s": ("time", 1), "天": ("time", 86400),
    ]
    private static func convert(_ compact: String) -> String? {
        let alt = units.keys.sorted { $0.count > $1.count }.joined(separator: "|")
        if let m = match("(?:把)?(-?\\d+(?:\\.\\d+)?|[一二两三四五六七八九十百]+)(\(alt))"
                         + "(?:等于|是|换算成|换成|转成|合)?(?:多少)?(\(alt))(?:呢)?", compact) {
            let amount = Double(m[1]) ?? cnNumber(m[1]).map(Double.init)
            guard let a = amount, let src = units[m[2]], let dst = units[m[3]],
                  src.cat == dst.cat, let v = fmt(a * src.factor / dst.factor),
                  let aText = fmt(a) else { return nil }
            return "\(aText)\(m[2]) = \(v)\(m[3])"
        }
        if let m = match("(-?\\d+(?:\\.\\d+)?)(摄氏度|华氏度|℃|℉)"
                         + "(?:等于|是|换算成|换成)?(?:多少)?(摄氏度|华氏度|℃|℉)(?:呢)?", compact),
           let a = Double(m[1]) {
            let srcC = m[2] == "摄氏度" || m[2] == "℃"
            let dstC = m[3] == "摄氏度" || m[3] == "℃"
            guard srcC != dstC, let v = fmt(srcC ? a * 9 / 5 + 32 : (a - 32) * 5 / 9),
                  let aText = fmt(a) else { return nil }
            return "\(aText)\(m[2]) = \(v)\(m[3])"
        }
        return nil
    }

    /// v0.7.1 通话回应语本机预置（纯本地规则，不走大模型）：办事先应一句，
    /// 时间/计算/闲聊秒答不加。返回 nil 表示直接回复即可。
    static func callAck(_ text: String) -> String? {
        let s = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if s.isEmpty { return nil }
        if s.contains("天气") { return "好嘞，我这就查天气。" }
        if ["新闻","搜索","查一下","查查","搜一下","联网"].contains(where: { s.contains($0) }) { return "好嘞，我这就查。" }
        if ["提醒","闹钟","记一下","记笔记","记住","目标","生日"].contains(where: { s.contains($0) }) { return "好嘞，我这就办。" }
        if ["打开","淘宝","京东","微信","美团","支付宝","抖音","快手","小红书","微博"].contains(where: { s.contains($0) }) { return "好嘞，我这就打开。" }
        if ["几点","时间","几号","星期","日期","算一下","计算","等于多少"].contains(where: { s.contains($0) }) { return nil }
        if s.count <= 8 && ["你好","谢谢","再见","拜拜","笑话","你是谁","在吗"].contains(where: { s.contains($0) }) { return nil }
        if s.count >= 10 || ["为什么","怎么","如何","帮我","写","做","分析","推荐","介绍"].contains(where: { s.contains($0) }) {
            return "好嘞，我想想，马上回你。"
        }
        return nil
    }

    // MARK: - 天气缓存（30 分钟内本机直答，过期走云端工具刷新）
    private static func weatherCacheReply(_ compact: String, store: Store, now: Date) -> String? {
        var city: String? = nil
        if ["天气怎么样", "今天天气怎么样", "天气如何"].contains(compact) {
            city = "章丘"
        } else if let m = match("([\\u4e00-\\u9fa5]{2,6})(?:的)?天气(?:怎么样|如何)?", compact) {
            city = m[1]
        }
        guard let c = city, let raw = store.weatherCache[c + "|v2"] else { return nil } // v0.7.1
        let parts = raw.split(separator: "|", maxSplits: 1).map(String.init)
        guard parts.count == 2, let ts = Double(parts[0]) else { return nil }
        let age = now.timeIntervalSince1970 - ts
        guard age >= 0, age < 1800 else { return nil }
        return parts[1] + "（\(max(1, Int(age / 60)))分钟前刚查过）"
    }

    // MARK: - 提醒 / 闹钟（本机通知，权限按需申请）
    static func scheduleNotification(text: String, due: Date) {
        let center = UNUserNotificationCenter.current()
        center.requestAuthorization(options: [.alert, .sound]) { granted, _ in
            guard granted else { return }
            let content = UNMutableNotificationContent()
            content.title = "小白提醒"
            content.body = text
            content.sound = .default
            let trigger = UNTimeIntervalNotificationTrigger(
                timeInterval: max(1, due.timeIntervalSinceNow), repeats: false)
            center.add(UNNotificationRequest(
                identifier: UUID().uuidString, content: content, trigger: trigger))
        }
    }
    private static func reminder(_ compact: String, store: Store, now: Date) -> String? {
        var due: Date? = nil
        var content = ""
        let num = "(\\d+|[一二两三四五六七八九十百]+)"
        if let m = match("\(num)(分钟|小时|秒)后提醒我(.+)", compact)
            ?? match("提醒我\(num)(分钟|小时|秒)后(.+)", compact) {
            guard let n = cnNumber(m[1]), n > 0 else { return nil }
            let secs = n * ["秒": 1, "分钟": 60, "小时": 3600][m[2]]!
            guard secs <= 7 * 86400 else { return nil }
            due = now.addingTimeInterval(Double(secs))
            content = m[3]
        } else {
            let pat = "(今天|明天|后天)?(早上|上午|中午|下午|晚上)?(\\d{1,2})点(?:(\\d{1,2})分?|(半))?"
            var m = match("\(pat)提醒我(.+)", compact)
                ?? match("提醒我\(pat)(.+)", compact)
                ?? match("\(pat)叫(?:我|醒我)(.*)", compact)
            if m == nil, let a = match("(?:定个|设个|定|设)?闹钟(?:定在|设在)?\(pat)", compact) {
                m = a + ["起床"]   // 闹钟默认叫起床
            }
            guard let g = m, g.count >= 7, var hour = Int(g[3]) else { return nil }
            let minute = g[5] == "半" ? 30 : (Int(g[4]) ?? 0)
            content = g[6].isEmpty ? "起床" : g[6]
            guard hour <= 23, minute <= 59 else { return nil }
            if (g[2] == "下午" || g[2] == "晚上") && hour < 12 { hour += 12 }
            if g[2] == "中午" && hour < 11 { hour += 12 }
            let offset = ["今天": 0, "明天": 1, "后天": 2][g[1]] ?? 0
            let base = Calendar.current.date(byAdding: .day, value: offset, to: now) ?? now
            var d = Calendar.current.date(bySettingHour: hour, minute: minute,
                                          second: 0, of: base) ?? base
            if d <= now {
                if !g[1].isEmpty { return "这个时间已经过了，你是说明天这个点吗？" }
                d = Calendar.current.date(byAdding: .day, value: 1, to: d) ?? d
            }
            due = d
        }
        content = content.trimmingCharacters(in: CharacterSet(charactersIn: "：:，, "))
        guard let d = due, !content.isEmpty, content.count <= 60 else { return nil }
        store.addReminder(text: content, due: d)
        scheduleNotification(text: content, due: d)
        let c = Calendar.current.dateComponents([.month, .day, .hour, .minute], from: d)
        let sameDay = Calendar.current.isDate(d, inSameDayAs: now)
        let when = sameDay
            ? String(format: "今天%d点%02d分", c.hour ?? 0, c.minute ?? 0)
            : String(format: "%d月%d日%d点%02d分", c.month ?? 0, c.day ?? 0, c.hour ?? 0, c.minute ?? 0)
        return "好，\(when)提醒你\(content)。"
    }

    // MARK: - 笔记 / 记忆 / 目标 / 记忆搜索
    private static func storeCommands(_ text: String, compact: String, store: Store) -> String? {
        switch compact {
        case "我的笔记", "查看笔记", "看一下笔记", "看看我的笔记", "笔记列表", "我记了什么笔记":
            if store.notes.isEmpty { return "笔记还是空的。你说「记一下……」我就会记下来。" }
            return "你的笔记：\n" + store.notes.suffix(10).enumerated()
                .map { "\($0.offset + 1). \($0.element)" }.joined(separator: "\n")
        case "你记得什么", "你记住了什么", "我让你记过什么", "查看记忆", "我的记忆", "你都记得什么":
            if store.memories.isEmpty { return "我还没记住什么。你说「记住……」我就会记下来。" }
            return "我记得这些：\n" + store.memories.suffix(10).map { "- \($0)" }.joined(separator: "\n")
        case "我的目标", "我的目标是什么", "查看目标", "看看我的目标", "我有什么目标", "目标列表":
            if store.goals.isEmpty { return "还没定目标。你说「新建目标……」我就帮你记下来盯着。" }
            return "你的目标：\n" + store.goals.map { "- \($0)" }.joined(separator: "\n")
        case "我的提醒", "查看提醒", "看看我的提醒", "提醒列表", "我设了什么提醒":
            let rs = store.upcomingReminders()
            if rs.isEmpty { return "现在没有待提醒的事。你说「10分钟后提醒我……」就行。" }
            return "待提醒：\n" + rs.map { r in
                let c = Calendar.current.dateComponents([.month, .day, .hour, .minute], from: r.due)
                return String(format: "- %d月%d日%d点%02d分：%@", c.month ?? 0, c.day ?? 0,
                              c.hour ?? 0, c.minute ?? 0, r.text)
            }.joined(separator: "\n")
        default:
            break
        }
        // 记忆搜索（本机搜记忆/笔记/目标，不联网）
        if let m = match("(?:搜一下|找一下|查一下)(?:我的)?(?:记忆|笔记)(?:里)?(?:关于)?(.+)", compact)
            ?? match("我记过关于(.+)的吗", compact) {
            let kw = m[1]
            guard kw.count >= 1, kw.count <= 20 else { return nil }
            let hits = (store.memories + store.notes + store.goals)
                .filter { $0.contains(kw) }
            if hits.isEmpty { return "我翻了翻本机记忆，没找到和「\(kw)」有关的。" }
            return "找到了：\n" + hits.prefix(10).map { "- \($0)" }.joined(separator: "\n")
        }
        if compact.hasSuffix("吗") || compact.hasSuffix("么") || compact.contains("刚才") {
            return nil
        }
        if let m = match("(?:请|帮我)?记住[:：，,]?\\s*(.+)", text), !m[1].isEmpty {
            if !store.memories.contains(m[1]) { store.memories.append(m[1]) }
            return "好，记下了：\(m[1])。以后聊到这事，我会想起来的。"
        }
        if let m = match("(?:帮我)?(?:记一下|记个笔记|记笔记|写个笔记)[:：，,]?\\s*(.+)", text),
           !m[1].isEmpty {
            store.notes.append(m[1])
            return "记到笔记里了：\(m[1])"
        }
        if let m = match("(?:新建目标|设定目标|定个目标|我的目标是)[:：，,]?\\s*(.+)", text),
           !m[1].isEmpty, !m[1].contains("什么") {
            if !store.goals.contains(m[1]) { store.goals.append(m[1]) }
            return "好，目标记下了：\(m[1])。我会陪你盯着进展。"
        }
        return nil
    }

    // MARK: - 生日（记住 / 当天问候 / 提前一天提醒，全部本机）
    struct Birthday { let name: String; let month: Int; let day: Int; let source: String }
    static func birthdays(_ store: Store) -> [Birthday] {
        store.birthdays.compactMap { raw in
            let p = raw.split(separator: "|").map(String.init)
            guard p.count == 4, let m = Int(p[1]), let d = Int(p[2]) else { return nil }
            return Birthday(name: p[0], month: m, day: d, source: p[3])
        }
    }
    static func saveBirthday(_ b: Birthday, store: Store) {
        let key = "\(b.name)|\(b.month)|\(b.day)"
        store.birthdays.removeAll { $0.hasPrefix(key + "|") }
        store.birthdays.append("\(key)|\(b.source)")
        scheduleBirthdayNotifications(b)
    }
    /// 每年循环通知：提前一天 9 点提醒主人，当天 9 点问候（自己）/提醒。
    static func scheduleBirthdayNotifications(_ b: Birthday) {
        let center = UNUserNotificationCenter.current()
        center.requestAuthorization(options: [.alert, .sound]) { granted, _ in
            guard granted else { return }
            // 提前一天（1月1日生日 -> 12月31日；3月1日 -> 2月28日，闰年差一天可接受）
            var eve = DateComponents()
            let ref = Calendar.current.date(from: DateComponents(
                year: 2025, month: b.month, day: b.day)) ?? Date()
            let eveDate = Calendar.current.date(byAdding: .day, value: -1, to: ref) ?? ref
            let ec = Calendar.current.dateComponents([.month, .day], from: eveDate)
            eve.month = ec.month; eve.day = ec.day; eve.hour = 9; eve.minute = 0
            let eveContent = UNMutableNotificationContent()
            eveContent.title = "小白提醒"
            eveContent.body = b.name == "我"
                ? "明天是你的生日，别忘了犒劳自己。"
                : "明天是\(b.name)的生日，记得送上祝福。"
            eveContent.sound = .default
            center.add(UNNotificationRequest(
                identifier: "birthday-eve-\(b.name)-\(b.month)-\(b.day)",
                content: eveContent,
                trigger: UNCalendarNotificationTrigger(dateMatching: eve, repeats: true)))
            var day = DateComponents()
            day.month = b.month; day.day = b.day; day.hour = 9; day.minute = 0
            let dayContent = UNMutableNotificationContent()
            dayContent.title = "小白"
            dayContent.body = b.name == "我"
                ? "生日快乐！今天是你的生日，愿你新的一岁顺顺利利。"
                : "今天是\(b.name)的生日，别忘了祝福一下。"
            dayContent.sound = .default
            center.add(UNNotificationRequest(
                identifier: "birthday-day-\(b.name)-\(b.month)-\(b.day)",
                content: dayContent,
                trigger: UNCalendarNotificationTrigger(dateMatching: day, repeats: true)))
        }
    }
    private static func birthdayCommand(_ text: String, compact: String,
                                        store: Store, now: Date) -> String? {
        if let m = match("(?:记住)?(.{1,6}?)的?生日是(\\d{1,2})月(\\d{1,2})[日号]", compact),
           let month = Int(m[2]), let day = Int(m[3]),
           (1...12).contains(month), (1...31).contains(day) {
            var name = m[1]
            if name.hasPrefix("记住") { name = String(name.dropFirst(2)) }
            if name == "我" || name == "我的" || name.isEmpty { name = "我" }
            guard !name.contains("谁"), !name.contains("什么") else { return nil }
            saveBirthday(Birthday(name: name, month: month, day: day, source: "manual"),
                         store: store)
            return name == "我"
                ? "记住了，你的生日是\(month)月\(day)日。当天我会主动向你问候，提前一天也会提醒你。"
                : "记住了，\(name)的生日是\(month)月\(day)日。我会提前一天提醒你，当天也会再提醒一次。"
        }
        let all = birthdays(store)
        if ["我的生日是什么时候", "我生日几号", "我的生日是几号", "我生日是什么时候"].contains(compact) {
            if let me = all.first(where: { $0.name == "我" }) {
                return "你的生日是\(me.month)月\(me.day)日，我记着呢。"
            }
            return "你还没告诉我你的生日。说「记住我的生日是X月X日」我就记下来，当天向你问候。"
        }
        let cal = Calendar.current
        func on(_ offset: Int) -> [Birthday] {
            let d = cal.date(byAdding: .day, value: offset, to: now) ?? now
            let c = cal.dateComponents([.month, .day], from: d)
            return all.filter { $0.month == c.month && $0.day == c.day }
        }
        if ["今天谁生日", "谁今天过生日", "今天谁过生日"].contains(compact) {
            let list = on(0)
            if list.isEmpty { return "今天没有人生日。" }
            return "今天过生日的是：" + list.map {
                $0.name == "我" ? "你自己，生日快乐！" : $0.name
            }.joined(separator: "、") + "。"
        }
        if ["明天谁生日", "谁明天过生日", "明天谁过生日"].contains(compact) {
            let list = on(1)
            if list.isEmpty { return "明天没有人生日。" }
            return "明天过生日的是：" + list.map {
                $0.name == "我" ? "你自己" : $0.name
            }.joined(separator: "、") + "，记得提前准备祝福。"
        }
        if ["最近谁过生日", "谁快过生日了", "最近谁生日"].contains(compact) {
            let today = cal.startOfDay(for: now)
            let upcoming: [(Birthday, Int)] = all.compactMap { b in
                for add in 0...30 {
                    let d = cal.date(byAdding: .day, value: add, to: today) ?? today
                    let c = cal.dateComponents([.month, .day], from: d)
                    if c.month == b.month && c.day == b.day { return (b, add) }
                }
                return nil
            }.sorted { $0.1 < $1.1 }
            if upcoming.isEmpty { return "最近一个月没有人生日。" }
            return "最近的生日：\n" + upcoming.map {
                "- \($0.0.name == "我" ? "你" : $0.0.name)：\($0.0.month)月\($0.0.day)日"
                    + ($0.1 == 0 ? "（就是今天）" : "（还有\($0.1)天）")
            }.joined(separator: "\n")
        }
        return nil
    }
    /// 打开聊天时主动问候：今天有人生日就说一句（每天只说一次，本机判断）。
    static func todayBirthdayGreeting(store: Store) -> String? {
        let now = Date()
        let cal = Calendar.current
        let c = cal.dateComponents([.year, .month, .day], from: now)
        let stamp = "\(c.year ?? 0)-\(c.month ?? 0)-\(c.day ?? 0)"
        guard store.lastBirthdayGreet != stamp else { return nil }
        let today = birthdays(store).filter { $0.month == c.month && $0.day == c.day }
        let tomorrowDate = cal.date(byAdding: .day, value: 1, to: now) ?? now
        let tc = cal.dateComponents([.month, .day], from: tomorrowDate)
        let tomorrow = birthdays(store).filter { $0.month == tc.month && $0.day == tc.day }
        guard !today.isEmpty || !tomorrow.isEmpty else { return nil }
        store.lastBirthdayGreet = stamp
        var parts: [String] = []
        for b in today {
            parts.append(b.name == "我"
                ? "生日快乐！今天是你的生日，愿你新的一岁顺顺利利，有什么愿望说给我听。"
                : "今天是\(b.name)的生日，别忘了送上祝福。")
        }
        for b in tomorrow {
            parts.append(b.name == "我"
                ? "提醒一下，明天是你的生日。"
                : "提醒一下，明天是\(b.name)的生日，记得提前准备祝福。")
        }
        return parts.joined(separator: "\n")
    }
    static func isBirthdaySyncCommand(_ text: String) -> Bool {
        let c = text.filter { !$0.isWhitespace }
        return ["同步生日", "读取联系人生日", "读取日历生日", "开启生日提醒",
                "同步联系人生日", "同步日历生日", "导入生日"].contains(c)
    }
    static func isTodayScheduleCommand(_ text: String) -> Bool {
        let c = text.filter { !$0.isWhitespace }
        return ["今天有什么安排", "看看今天的日历", "今天的日程", "查看今天日程",
                "我今天有什么事"].contains(c)
    }
    /// 按需申请权限后读联系人 + 日历生日，存本机并排提前一天通知。不走云端。
    @MainActor
    static func syncBirthdays(store: Store) async -> String {
        var found: [Birthday] = []
        var notes: [String] = []
        // 联系人
        let contactStore = CNContactStore()
        let contactGranted = await withCheckedContinuation { cont in
            contactStore.requestAccess(for: .contacts) { ok, _ in cont.resume(returning: ok) }
        }
        if contactGranted {
            let keys = [CNContactGivenNameKey, CNContactFamilyNameKey,
                        CNContactBirthdayKey] as [CNKeyDescriptor]
            let request = CNContactFetchRequest(keysToFetch: keys)
            try? contactStore.enumerateContacts(with: request) { contact, _ in
                if let b = contact.birthday, let m = b.month, let d = b.day {
                    let name = contact.familyName + contact.givenName
                    if !name.isEmpty {
                        found.append(Birthday(name: name, month: m, day: d, source: "contact"))
                    }
                }
            }
        } else {
            notes.append("联系人权限没开")
        }
        // 日历（标题含「生日」的事件）
        let eventStore = EKEventStore()
        let eventGranted = await withCheckedContinuation { cont in
            eventStore.requestAccess(to: .event) { ok, _ in cont.resume(returning: ok) }
        }
        if eventGranted {
            let cal = Calendar.current
            let start = cal.date(byAdding: .year, value: -1, to: Date()) ?? Date()
            let end = cal.date(byAdding: .year, value: 1, to: Date()) ?? Date()
            let predicate = eventStore.predicateForEvents(
                withStart: start, end: end, calendars: nil)
            for event in eventStore.events(matching: predicate)
            where event.title.contains("生日") {
                var name = event.title
                    .replacingOccurrences(of: "的生日", with: "")
                    .replacingOccurrences(of: "生日", with: "")
                    .trimmingCharacters(in: .whitespaces)
                if name.isEmpty { name = "家人" }
                let c = cal.dateComponents([.month, .day], from: event.startDate)
                if let m = c.month, let d = c.day {
                    found.append(Birthday(name: name, month: m, day: d, source: "calendar"))
                }
            }
        } else {
            notes.append("日历权限没开")
        }
        // 去重后存本机 + 排通知
        var seen = Set<String>()
        var saved = 0
        for b in found where seen.insert("\(b.name)|\(b.month)|\(b.day)").inserted {
            saveBirthday(b, store: store)
            saved += 1
        }
        if saved == 0 {
            return "没读到生日" + (notes.isEmpty
                ? "。联系人或日历里先填上生日，或者直接说「记住妈妈的生日是X月X日」。"
                : "（\(notes.joined(separator: "、"))）。去系统设置里允许小白读取，或者直接说「记住妈妈的生日是X月X日」。")
        }
        return "同步好了，从手机里读到\(saved)个生日，已存本机。我会提前一天提醒你，当天也会再提醒一次。"
            + (notes.isEmpty ? "" : "（\(notes.joined(separator: "、"))，那部分没读到。）")
    }
    /// 按需申请日历权限，读今天日程本机直答。
    @MainActor
    static func todaySchedule() async -> String {
        let eventStore = EKEventStore()
        let granted = await withCheckedContinuation { cont in
            eventStore.requestAccess(to: .event) { ok, _ in cont.resume(returning: ok) }
        }
        guard granted else {
            return "日历权限没开，我看不到你的日程。去系统设置里允许小白读取日历，我就能帮你盯着安排了。"
        }
        let cal = Calendar.current
        let start = cal.startOfDay(for: Date())
        let end = cal.date(byAdding: .day, value: 1, to: start) ?? start
        let predicate = eventStore.predicateForEvents(
            withStart: start, end: end, calendars: nil)
        let events = eventStore.events(matching: predicate)
            .sorted { $0.startDate < $1.startDate }
        if events.isEmpty { return "今天日历上没有安排，可以轻松一点。" }
        let f = DateFormatter()
        f.dateFormat = "HH:mm"
        return "今天的安排：\n" + events.map {
            $0.isAllDay ? "- 全天：\($0.title)" : "- \(f.string(from: $0.startDate)) \($0.title)"
        }.joined(separator: "\n")
    }
}

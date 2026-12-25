import Foundation

struct ToolCall { let name: String; let args: [String: String] }

/// 宽容工具解析：认各种模型吐出的格式，内部语法永不显示给用户（与安卓版同规则）。
enum ToolParser {
    static let known = ["time", "weather", "calc", "search", "remember", "recall", "note", "notes"]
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
            f.dateFormat = "yyyy年M月d日 EEEE HH:mm:ss"
            return "现在是\(f.string(from: Date()))"
        case "weather":
            return await weather(city: call.args["city"] ?? "章丘")
        case "calc":
            return calc(call.args["expr"] ?? "")
        case "remember":
            let text = call.args["text"] ?? ""
            if !text.isEmpty { store.memories.append(text) }
            return "已记住：\(text)"
        case "recall", "notes":
            return store.memories.isEmpty ? "还没有记过什么" : store.memories.joined(separator: "；")
        case "note":
            let text = call.args["text"] ?? ""
            if !text.isEmpty { store.memories.append(text) }
            return "已记下：\(text)"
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

    private static func weather(city: String) async -> String {
        // Open-Meteo 地理编码 + 预报，免 Key
        let q = city.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? city
        guard let geoURL = URL(string: "https://geocoding-api.open-meteo.com/v1/search?name=\(q)&count=1&language=zh"),
              let (geoData, _) = try? await URLSession.shared.data(from: geoURL),
              let geo = try? JSONSerialization.jsonObject(with: geoData) as? [String: Any],
              let results = geo["results"] as? [[String: Any]], let first = results.first,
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
        return "\(city)现在\(desc)，\(temp)度，湿度\(hum)%\(range)。"
    }
}

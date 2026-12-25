import Foundation
import Security

struct Message: Identifiable, Codable {
    var id = UUID()
    var role: String          // user / assistant
    var text: String
}

/// 全局状态：配置单一数据源，改了立刻落盘（选择即保存，与安卓版一致）。
/// API Key 存 Keychain，不进 UserDefaults 明文。
final class Store: ObservableObject {
    @Published var providerId: String { didSet { defaults.set(providerId, forKey: "providerId") } }
    @Published var model: String { didSet { defaults.set(model, forKey: "model") } }
    @Published var customBase: String { didSet { defaults.set(customBase, forKey: "customBase") } }
    @Published var messages: [Message] = []
    @Published var memories: [String] { didSet { defaults.set(memories, forKey: "memories") } }
    // v0.6.9 本机小脑：笔记 / 目标 / 提醒（提醒存 "到期时间戳|内容"）
    @Published var notes: [String] { didSet { defaults.set(notes, forKey: "notes") } }
    @Published var goals: [String] { didSet { defaults.set(goals, forKey: "goals") } }
    @Published var reminders: [String] { didSet { defaults.set(reminders, forKey: "reminders") } }
    // 生日 "名字|月|日|来源(manual/contact/calendar)"；天气缓存 城市->"时间戳|文本"
    @Published var birthdays: [String] { didSet { defaults.set(birthdays, forKey: "birthdays") } }
    @Published var weatherCache: [String: String] { didSet { defaults.set(weatherCache, forKey: "weatherCache") } }
    @Published var lastBirthdayGreet: String { didSet { defaults.set(lastBirthdayGreet, forKey: "lastBirthdayGreet") } }
    @Published var lastTest: String { didSet { defaults.set(lastTest, forKey: "lastTest") } }
    // v0.7.8 人生大事记：往事 "话题|阶段|原话" 只存本机；习惯判定不想被打扰绝不话唠
    @Published var lifeStories: [String] { didSet { defaults.set(lifeStories, forKey: "lifeStories") } }
    @Published var bioNoDisturb: Bool { didSet { defaults.set(bioNoDisturb, forKey: "bioNoDisturb") } }
    @Published var bioHabitScore: Int { didSet { defaults.set(bioHabitScore, forKey: "bioHabitScore") } }
    @Published var bioLastPrompt: Double { didSet { defaults.set(bioLastPrompt, forKey: "bioLastPrompt") } }

    private let defaults = UserDefaults.standard

    init() {
        providerId = defaults.string(forKey: "providerId") ?? "zhipu"
        model = defaults.string(forKey: "model") ?? "glm-4.7-flash"
        customBase = defaults.string(forKey: "customBase") ?? ""
        memories = defaults.stringArray(forKey: "memories") ?? []
        notes = defaults.stringArray(forKey: "notes") ?? []
        goals = defaults.stringArray(forKey: "goals") ?? []
        reminders = defaults.stringArray(forKey: "reminders") ?? []
        birthdays = defaults.stringArray(forKey: "birthdays") ?? []
        weatherCache = defaults.dictionary(forKey: "weatherCache") as? [String: String] ?? [:]
        lastBirthdayGreet = defaults.string(forKey: "lastBirthdayGreet") ?? ""
        lastTest = defaults.string(forKey: "lastTest") ?? "还没测过"
        lifeStories = defaults.stringArray(forKey: "lifeStories") ?? []
        bioNoDisturb = defaults.bool(forKey: "bioNoDisturb")
        bioHabitScore = defaults.object(forKey: "bioHabitScore") as? Int ?? 0
        bioLastPrompt = defaults.double(forKey: "bioLastPrompt")
        if let data = defaults.data(forKey: "messages"),
           let decoded = try? JSONDecoder().decode([Message].self, from: data) {
            messages = decoded.map { Message(id: $0.id, role: $0.role, text: TextGuard.clean($0.text)) }
        }
    }

    func setBioNoDisturb(_ v: Bool) { bioNoDisturb = v; bioHabitScore = v ? -10 : 3 }
    func bumpHabit(_ d: Int) { bioHabitScore = max(-10, min(10, bioHabitScore + d)) }
    func addLifeStory(topic: String, text: String) {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if !t.isEmpty { lifeStories.append("\(topic)||\(t)") }
    }
    func addReminder(text: String, due: Date) {
        reminders.append("\(Int(due.timeIntervalSince1970))|\(text)")
    }
    /// 未到期的提醒（按时间排序），供本机小脑「我的提醒」直答。
    func upcomingReminders() -> [(due: Date, text: String)] {
        let now = Date().addingTimeInterval(-60)
        return reminders.compactMap { raw -> (due: Date, text: String)? in
            let parts = raw.split(separator: "|", maxSplits: 1).map(String.init)
            guard parts.count == 2, let ts = Double(parts[0]) else { return nil }
            let due = Date(timeIntervalSince1970: ts)
            return due > now ? (due: due, text: parts[1]) : nil
        }.sorted { $0.due < $1.due }
    }

    var provider: Provider { Providers.byId(providerId) }
    var baseURL: String { customBase.isEmpty ? provider.base : customBase }

    func saveMessages() {
        if let data = try? JSONEncoder().encode(Array(messages.suffix(200))) {
            defaults.set(data, forKey: "messages")
        }
    }

    // MARK: - Keychain（每个服务商一把 Key）
    func apiKey(for providerId: String) -> String {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrAccount as String: "key-\(providerId)",
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne,
        ]
        var item: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess,
              let data = item as? Data else { return "" }
        return String(data: data, encoding: .utf8) ?? ""
    }

    func setApiKey(_ key: String, for providerId: String) {
        let clean = key.trimmingCharacters(in: .whitespacesAndNewlines)
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrAccount as String: "key-\(providerId)",
        ]
        SecItemDelete(query as CFDictionary)
        guard !clean.isEmpty else { return }
        var add = query
        add[kSecValueData as String] = Data(clean.utf8)
        add[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlock
        SecItemAdd(add as CFDictionary, nil)
    }

    var currentKey: String { apiKey(for: providerId) }
    var keyTail: String {
        let k = currentKey
        return k.isEmpty ? "未填写" : "••••\(k.suffix(4))"
    }
}

/// 输出守卫：说人话。清掉 null 刷屏、工具语法、JSON 示例等内部痕迹。
enum TextGuard {
    static func clean(_ raw: String) -> String {
        var s = raw
        // 连续 null / undefined 刷屏
        s = s.replacingOccurrences(of: "(null){2,}", with: "", options: .regularExpression)
        s = s.replacingOccurrences(of: "(undefined){2,}", with: "", options: .regularExpression)
        // 首尾孤立 null
        s = s.replacingOccurrences(of: "^(\\s*null\\s*)+", with: "", options: .regularExpression)
        s = s.replacingOccurrences(of: "(\\s*null\\s*)+$", with: "", options: .regularExpression)
        // 工具协议残留 [[TOOL: ...]]
        s = s.replacingOccurrences(of: "\\[\\[TOOL:[^\\]]*\\]\\]", with: "", options: .regularExpression)
        // 选项协议残留 [[OPTIONS: ...]]（选项单独渲染成按钮，正文不显示）
        s = s.replacingOccurrences(of: "\\[\\[OPTIONS:[^\\]]*\\]\\]", with: "", options: .regularExpression)
        // （调用 xxx {...}）类说明
        s = s.replacingOccurrences(of: "[（(]调用[^）)]*[）)]", with: "", options: .regularExpression)
        return s.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    /// JSON 值取字符串：null / 缺失 / 字面 "null" 一律空串，永不拼出 "null"。
    static func jsonText(_ value: Any?) -> String {
        guard let value, !(value is NSNull) else { return "" }
        if let s = value as? String { return s == "null" ? "" : s }
        return ""
    }
}

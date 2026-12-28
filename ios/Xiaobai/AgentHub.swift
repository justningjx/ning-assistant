import SwiftUI
import UserNotifications

// v0.7.18 iOS 源码同步（未编译验证：本机无 Xcode，见 ios/README 未签名 IPA 说明）。
// 与安卓版同思路：手机独立运行、配好模型 Key 就能用、不依赖电脑/服务器；
// 任务/例行/记忆/审批/审计/摘要全本机；没配置模型本机兜底+友好引导。
// iOS 没有安卓无障碍读屏能力，读屏/点按不做（系统限制，诚实标注）。

// MARK: - 动作逐帧帧表（与安卓 XiaobaiView 同参数，帧间 smootherstep 插值）
enum MascotState { case idle, listening, speaking, thinking, working, happy, wave, sleepy }

struct MascotKeyframe {
    let t, eyeOpen, eyeCurve, lookX, lookY, mouth, headTilt, headNod: Double
    let armL, armR, liftL, liftR, wave, legL, legR, breath, hop, squash: Double
}
struct MascotPose {
    var eyeOpen = 1.0, eyeCurve = 0.0, lookX = 0.0, lookY = 0.0, mouth = 0.0
    var headTilt = 0.0, headNod = 0.0, armL = 0.0, armR = 0.0
    var liftL = 0.0, liftR = 0.0, wave = 0.0, legL = 0.0, legR = 0.0
    var breath = 0.0, hop = 0.0, squash = 0.0
    var earL = 0.0, earR = 0.0, tail = 0.0, tailLift = 0.0 // v0.7.19 小猫耳/尾
}

enum MascotFrames {
    private static func kf(_ v: [Double]) -> MascotKeyframe {
        MascotKeyframe(t: v[0], eyeOpen: v[1], eyeCurve: v[2], lookX: v[3], lookY: v[4],
                       mouth: v[5], headTilt: v[6], headNod: v[7], armL: v[8], armR: v[9],
                       liftL: v[10], liftR: v[11], wave: v[12], legL: v[13], legR: v[14],
                       breath: v[15], hop: v[16], squash: v[17])
    }
    // 每行: t,eyeOpen,eyeCurve,lookX,lookY,mouth,headTilt,headNod,armL,armR,liftL,liftR,wave,legL,legR,breath,hop,squash
    static let idle = [
        [0,1,0,0,0,0.06,0,0,0.25,-0.25,0,0,0,0.18,0,0,0,0],
        [1,1,0,0.45,0.1,0.08,0.3,0,-0.1,0.1,0,0,0,0,0.1,0.7,0,0],
        [2,1,0,0.1,-0.1,0.06,0.1,0.15,-0.3,0.3,0,0,0,0,0.3,1,0,-0.2],
        [3,1,0,-0.45,0.15,0.08,-0.3,0,0.1,-0.1,0,0,0,0.25,0,0.2,0,0],
        [4,1,0,0,0,0.06,0,0,0.25,-0.25,0,0,0,0.18,0,0,0,0]].map(kf)
    static let listening = [
        [0,1,0,0.5,0,0.05,0.75,0,0.1,-0.1,0,0,0,0.1,0,0,0,0],
        [0.6,1,0,0.65,-0.1,0.05,0.85,0.5,0.1,-0.1,0,0,0,0.1,0,0.4,0,0],
        [1.2,1,0,0.4,0.15,0.07,0.7,0,0.15,-0.15,0,0,0,0,0.1,0.8,0,0],
        [1.8,1,0,0.6,0,0.05,0.8,0.45,0.1,-0.1,0,0,0,0.1,0,0.3,0,0],
        [2.4,1,0,0.5,0,0.05,0.75,0,0.1,-0.1,0,0,0,0.1,0,0,0,0]].map(kf)
    static let speaking = [
        [0,1,0.15,0,0,0.15,0,0,0.3,0.3,0,0,0,0.1,0.1,0,0,0],
        [0.15,1,0.2,0.2,0,0.85,0.35,0.2,0.95,-0.2,0.15,0,0,0.15,0,0.3,0,0.2],
        [0.3,1,0.15,-0.1,0.1,0.3,0,0,0.2,0.2,0,0,0,0,0.15,0.5,0,0],
        [0.45,1,0.2,-0.25,0,0.95,-0.35,0.2,-0.2,0.95,0,0.15,0,0,0.15,0.7,0,0.2],
        [0.6,1,0.15,0,-0.1,0.35,0,0,0.3,0.3,0,0,0,0.1,0.1,0.9,0,0],
        [0.9,1,0.15,-0.15,0.1,0.25,-0.2,0,0.15,0.15,0,0,0,0,0.12,0.3,0,0],
        [1.2,1,0.15,0,0,0.15,0,0,0.3,0.3,0,0,0,0.1,0.1,0,0,0]].map(kf)
    static let thinking = [
        [0,0.92,0,-0.3,-0.55,0.08,-0.8,0,0.1,0.4,0,0.75,0,0.08,0,0,0,0],
        [0.9,0.88,0,0.35,-0.7,0.1,-0.95,0.15,0.1,0.45,0,0.85,0,0.08,0,0.6,0,0],
        [1.8,0.95,0,0.55,-0.4,0.06,-0.7,0,0.15,0.4,0,0.8,0,0,0.08,1,0,-0.15],
        [3,0.92,0,-0.3,-0.55,0.08,-0.8,0,0.1,0.4,0,0.75,0,0.08,0,0,0,0]].map(kf)
    static let working = [
        [0,0.95,0,-0.25,0.65,0.08,-0.15,0,0.5,0.5,0.2,0.2,0,0,0,0,0,0],
        [0.25,0.95,0,-0.3,0.6,0.1,0.15,0,0.5,0.5,0.2,0.2,0,0,0,0.4,0,0],
        [0.5,0.95,0,-0.25,0.65,0.08,-0.15,0,0.5,0.5,0.2,0.2,0,0,0,0.8,0,0],
        [0.75,0.95,0,-0.2,0.7,0.08,0.12,0,0.5,0.5,0.2,0.2,0,0,0,0.4,0,0],
        [1,0.95,0,-0.25,0.65,0.08,-0.15,0,0.5,0.5,0.2,0.2,0,0,0,0,0,0]].map(kf)
    static let happy = [
        [0,0.55,0.9,0,0,0.5,0,0,-1.2,1.2,0.85,0.85,0,0,0,0,0,0.7],
        [0.25,0.5,1,0,-0.1,0.6,0.3,0,-1.5,1.5,1,1,0,0.7,0,0.5,1,-0.4],
        [0.5,0.55,0.9,0,0,0.5,0,0.2,-1.2,1.2,0.85,0.85,0,0,0,0.8,0,0.7],
        [0.75,0.5,1,0,-0.1,0.6,-0.3,0,-1.5,1.5,1,1,0,0,0.7,0.5,1,-0.4],
        [1,0.55,0.9,0,0,0.5,0,0,-1.2,1.2,0.85,0.85,0,0,0,0,0,0.7]].map(kf)
    static let wave = [
        [0,0.9,0.5,0.3,0,0.4,0.45,0,0.2,0.6,0,0.55,0.4,0.1,0,0,0,0],
        [0.2,0.85,0.65,0.4,-0.1,0.5,0.55,0.1,0.2,1.1,0,0.9,0.85,0.15,0,0.3,0.25,0],
        [0.4,0.9,0.5,0.3,0,0.45,0.45,0,0.2,0.2,0,0.9,1,0.1,0,0.5,0,0.1],
        [0.8,0.9,0.5,0.3,0,0.45,0.45,0,0.2,0.2,0,0.9,1,0.1,0,0.9,0,0.1],
        [1.2,0.9,0.5,0.3,0,0.45,0.45,0,0.2,0.2,0,0.9,1,0.1,0,0.5,0,0.1],
        [1.6,0.95,0.3,0.2,0,0.35,0.3,0,0.2,0.4,0,0.4,0.25,0.1,0,0,0,0]].map(kf)
    static let sleepy = [
        [0,0.3,0,0,0.35,0.05,0.55,0.3,0.1,-0.1,0,0,0,0.05,0,0,0,0.15],
        [1.4,0.18,0,-0.1,0.45,0.04,0.75,0.85,0.1,-0.1,0,0,0,0.05,0,0.8,0,0.3],
        [2.2,0.5,0,0,0.2,0.08,0.35,0.1,0.12,-0.12,0,0,0,0,0.05,1,0,0],
        [5,0.3,0,0,0.35,0.05,0.55,0.3,0.1,-0.1,0,0,0,0.05,0,0,0,0.15]].map(kf)

    static func frames(for state: MascotState) -> [MascotKeyframe] {
        switch state {
        case .listening: return listening
        case .speaking: return speaking
        case .thinking: return thinking
        case .working: return working
        case .happy: return happy
        case .wave: return wave
        case .sleepy: return sleepy
        case .idle: return idle
        }
    }
    static func sample(_ state: MascotState, time: Double) -> MascotPose {
        let f = frames(for: state)
        guard let last = f.last, last.t > 0 else { return MascotPose() }
        var tt = time.truncatingRemainder(dividingBy: last.t)
        if tt < 0 { tt += last.t }
        var i = 0
        while i < f.count - 2 && tt > f[i + 1].t { i += 1 }
        let a = f[i], b = f[i + 1]
        let raw = max(0, min(1, (tt - a.t) / max(0.0001, b.t - a.t)))
        let k = raw * raw * raw * (raw * (raw * 6 - 15) + 10) // smootherstep
        func l(_ x: Double, _ y: Double) -> Double { x + (y - x) * k }
        var p = MascotPose()
        p.eyeOpen = l(a.eyeOpen, b.eyeOpen); p.eyeCurve = l(a.eyeCurve, b.eyeCurve)
        p.lookX = l(a.lookX, b.lookX); p.lookY = l(a.lookY, b.lookY)
        p.mouth = l(a.mouth, b.mouth); p.headTilt = l(a.headTilt, b.headTilt)
        p.headNod = l(a.headNod, b.headNod); p.armL = l(a.armL, b.armL)
        p.armR = l(a.armR, b.armR); p.liftL = l(a.liftL, b.liftL)
        p.liftR = l(a.liftR, b.liftR); p.wave = l(a.wave, b.wave)
        p.legL = l(a.legL, b.legL); p.legR = l(a.legR, b.legR)
        p.breath = l(a.breath, b.breath); p.hop = l(a.hop, b.hop)
        p.squash = l(a.squash, b.squash)
        // v0.7.19 小猫耳/尾逐帧派生（与安卓同表）：状态一一对应
        let ph = tt * 6.28318 / last.t
        switch state {
        case .listening: p.earL = 0.85 + sin(ph*2)*0.12; p.earR = 0.95 + sin(ph*2+0.7)*0.12
            p.tail = sin(ph*3)*0.45; p.tailLift = 0.25
        case .speaking: p.earL = 0.35 + p.mouth*0.35; p.earR = 0.35 + (1-p.mouth)*0.3
            p.tail = sin(ph*4)*0.6; p.tailLift = 0.35 + p.mouth*0.2
        case .thinking: p.earL = -0.35; p.earR = 0.8 + sin(ph)*0.15
            p.tail = sin(ph)*0.7; p.tailLift = 0.1
        case .working: p.earL = 0.7; p.earR = 0.7; p.tail = sin(ph*8)*0.35; p.tailLift = 0.3
        case .happy: p.earL = 1; p.earR = 1; p.tail = sin(ph*6)*0.95; p.tailLift = 1
        case .wave: p.earL = 0.9; p.earR = 0.9; p.tail = sin(ph*5)*0.85; p.tailLift = 0.85
        case .sleepy: p.earL = -0.85; p.earR = -0.85; p.tail = sin(ph)*0.25; p.tailLift = -0.5
        case .idle: p.earL = 0.25 + sin(ph*2+1)*0.18; p.earR = 0.25 + sin(ph*2+2.4)*0.18
            p.tail = sin(ph*1.5)*0.55; p.tailLift = 0.2
        }
        return p
    }
}

// MARK: - 小白管家数据（全本机 UserDefaults）
extension Store {
    var agentTasks: [String] { // "status|title"
        get { UserDefaults.standard.stringArray(forKey: "agentTasks") ?? [] }
        set { UserDefaults.standard.set(newValue, forKey: "agentTasks"); objectWillChange.send() }
    }
    var agentRoutines: [String] { // "hour:minute|action|title|enabled"
        get { UserDefaults.standard.stringArray(forKey: "agentRoutines") ?? [] }
        set { UserDefaults.standard.set(newValue, forKey: "agentRoutines"); objectWillChange.send() }
    }
    var auditLog: [String] {
        get { UserDefaults.standard.stringArray(forKey: "auditLog") ?? [] }
        set { UserDefaults.standard.set(Array(newValue.prefix(300)), forKey: "auditLog") }
    }
    var approvalMode: String { // ask / auto_safe / never_danger
        get { UserDefaults.standard.string(forKey: "approvalMode") ?? "ask" }
        set { UserDefaults.standard.set(newValue, forKey: "approvalMode"); objectWillChange.send() }
    }
    var agentBlacklist: String {
        get { UserDefaults.standard.string(forKey: "agentBlacklist") ?? "" }
        set { UserDefaults.standard.set(newValue, forKey: "agentBlacklist") }
    }
    var spendCapYuan: Int {
        get { UserDefaults.standard.integer(forKey: "spendCapYuan") }
        set { UserDefaults.standard.set(max(0, newValue), forKey: "spendCapYuan") }
    }
    var conversationSummary: String {
        get { UserDefaults.standard.string(forKey: "conversationSummary") ?? "" }
        set { UserDefaults.standard.set(newValue, forKey: "conversationSummary") }
    }
    func addAudit(_ action: String, _ detail: String, _ result: String) {
        let f = DateFormatter(); f.dateFormat = "MM-dd HH:mm"
        auditLog = ["\(f.string(from: Date())) · \(action)：\(result)（\(detail)）"] + auditLog
    }
    /// 是否已配置可用模型（演示模式/没填 Key = 没配置，走本机兜底+引导）
    var hasUsableModel: Bool {
        if provider.id == "mock" { return false }
        if !provider.needsKey { return true }
        return !currentKey.isEmpty || !apiKey(for: "siliconflow").isEmpty
    }
    /// 相关记忆召回：中文二元组重叠打分取最相关 8 条（与安卓一致）
    func relevantMemories(query: String, limit: Int = 8) -> [String] {
        if memories.count <= limit || query.isEmpty { return Array(memories.suffix(limit)) }
        var grams = Set<String>()
        let chars = Array(query)
        if chars.count >= 2 { for i in 0..<(chars.count - 1) { grams.insert(String(chars[i...i + 1])) } }
        let scored = memories.map { m in (m, grams.filter { m.contains($0) }.count) }
            .sorted { $0.1 > $1.1 }
        let hit = scored.filter { $0.1 > 0 }.prefix(limit).map { $0.0 }
        return hit.isEmpty ? Array(memories.suffix(limit)) : hit
    }
    /// 长对话摘要压缩：旧消息压成摘要存本机，只留最近 24 条
    @discardableResult
    func compressConversation(keep: Int = 24) -> Int {
        guard messages.count > keep + 10 else { return 0 }
        let cut = messages.count - keep
        var lines = conversationSummary.isEmpty ? [] : [conversationSummary]
        for m in messages.prefix(cut) where !m.text.isEmpty {
            lines.append((m.role == "user" ? "主人：" : "小白：") + String(m.text.prefix(90)))
        }
        var summary = lines.suffix(40).joined(separator: "\n")
        if summary.count > 2400 { summary = "…" + String(summary.suffix(2400)) }
        conversationSummary = summary
        messages = Array(messages.suffix(keep))
        saveMessages()
        addAudit("对话压缩", "压缩 \(cut) 条", "摘要已保存")
        return cut
    }
    /// 例行任务本地通知（UNUserNotificationCenter 每天重复，无服务器推送）
    func scheduleRoutineNotifications() {
        let center = UNUserNotificationCenter.current()
        center.requestAuthorization(options: [.alert, .sound]) { _, _ in }
        for (idx, raw) in agentRoutines.enumerated() {
            let parts = raw.split(separator: "|").map(String.init)
            guard parts.count >= 4, parts[3] == "1" else { continue }
            let hm = parts[0].split(separator: ":").compactMap { Int($0) }
            guard hm.count == 2 else { continue }
            var dc = DateComponents(); dc.hour = hm[0]; dc.minute = hm[1]
            let content = UNMutableNotificationContent()
            content.title = parts[2]
            content.body = parts[1] == "checklist" ? "看看任务清单还有什么没做完。" : "例行提醒到点啦。"
            let trigger = UNCalendarNotificationTrigger(dateMatching: dc, repeats: true)
            center.add(UNNotificationRequest(identifier: "routine-\(idx)", content: content, trigger: trigger))
        }
    }
}

/// 没配置模型时的友好引导（不报错、不装死）
enum NoModelGuide {
    static func text(store: Store) -> String {
        """
        这件事需要大模型想一想，我还没配置好，所以先不装懂。
        配一下很简单（免费，手机上就能弄，不用电脑不用服务器）：去「设置 → 模型配置」选硅基流动或智谱，免费申请一个 Key 粘贴保存，回来再跟我说这件事，我立刻接着办。
        没配之前我也能本机办事：删聊天记录、提醒/闹钟、记笔记/任务/记忆、计算换算、时间日期、天气（带缓存），直接说就行。
        当前选择：\(store.provider.name)（还没填 Key）
        """
    }
    /// 确定性直达意图：任务/例行/审计（零模型往返）
    static func agentIntent(_ text: String, store: Store) -> String? {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if t.contains("任务清单") || t.contains("我的任务") {
            if store.agentTasks.isEmpty { return "任务清单是空的。说「记个任务：…」就能加，或在设置里打开小白管家。" }
            return "任务清单：\n" + store.agentTasks.map { raw in
                let p = raw.split(separator: "|", maxSplits: 1).map(String.init)
                return (p.first == "done" ? "✅ " : "⬜ ") + (p.count > 1 ? p[1] : raw)
            }.joined(separator: "\n")
        }
        for prefix in ["记个任务", "添加任务", "新建任务"] where t.hasPrefix(prefix) {
            let title = t.dropFirst(prefix.count)
                .trimmingCharacters(in: CharacterSet(charactersIn: "：: "))
            if !title.isEmpty {
                store.agentTasks = ["todo|\(title)"] + store.agentTasks
                store.addAudit("新建任务", title, "成功")
                return "已加入任务清单：\(title)"
            }
        }
        if t.contains("例行任务") || t.contains("我的例行") {
            if store.agentRoutines.isEmpty { return "还没有例行任务。在「设置 → 小白管家」里添加，比如每天 8 点提醒。" }
            return "例行任务：\n" + store.agentRoutines.map { "· " + $0.replacingOccurrences(of: "|", with: " ") }
                .joined(separator: "\n")
        }
        if t.contains("操作记录") || t.contains("审计") {
            if store.auditLog.isEmpty { return "审计日志还是空的。" }
            return "最近的操作记录：\n" + store.auditLog.prefix(15).map { "· " + $0 }.joined(separator: "\n")
        }
        return nil
    }
}

// MARK: - 小白管家页面
struct AgentHubView: View {
    @EnvironmentObject var store: Store
    @State private var newTask = ""
    @State private var blacklist = ""
    var body: some View {
        Form {
            Section("小白管家") {
                Text("手机独立运行，配好模型 Key 就能用；不依赖电脑/服务器，云端只走模型 API 和免费接口。iOS 系统不开放读屏点按，读屏操作只有安卓版有。")
                    .font(.caption).foregroundColor(.secondary)
            }
            Section("任务清单") {
                ForEach(Array(store.agentTasks.enumerated()), id: \.offset) { idx, raw in
                    let parts = raw.split(separator: "|", maxSplits: 1).map(String.init)
                    HStack {
                        Text((parts.first == "done" ? "✅ " : "⬜ ") + (parts.count > 1 ? parts[1] : raw))
                        Spacer()
                        Button(parts.first == "done" ? "恢复" : "完成") {
                            var all = store.agentTasks
                            all[idx] = (parts.first == "done" ? "todo|" : "done|") + (parts.count > 1 ? parts[1] : raw)
                            store.agentTasks = all
                        }.font(.caption)
                    }
                }
                .onDelete { store.agentTasks.remove(atOffsets: $0) }
                HStack {
                    TextField("新任务", text: $newTask)
                    Button("添加") {
                        let t = newTask.trimmingCharacters(in: .whitespaces)
                        if !t.isEmpty { store.agentTasks = ["todo|\(t)"] + store.agentTasks; newTask = "" }
                    }
                }
            }
            Section("例行任务") {
                if store.agentRoutines.isEmpty {
                    Text("还没有例行。例行用本机本地通知每天提醒，不靠服务器。")
                        .font(.caption).foregroundColor(.secondary)
                }
                ForEach(Array(store.agentRoutines.enumerated()), id: \.offset) { _, raw in
                    Text(raw.replacingOccurrences(of: "|", with: " · "))
                }
                .onDelete { store.agentRoutines.remove(atOffsets: $0); store.scheduleRoutineNotifications() }
                Button("添加每天 8:00 看任务清单") {
                    store.agentRoutines.append("8:0|checklist|晨间清单|1")
                    store.scheduleRoutineNotifications()
                }
                Button("添加每天 21:00 提醒") {
                    store.agentRoutines.append("21:0|remind|晚间提醒|1")
                    store.scheduleRoutineNotifications()
                }
            }
            Section("长期记忆") {
                if store.memories.isEmpty {
                    Text("还没有记忆。聊天里说「记住…」就能添加。").font(.caption).foregroundColor(.secondary)
                }
                ForEach(Array(store.memories.enumerated()), id: \.offset) { _, m in Text(m) }
                    .onDelete { store.memories.remove(atOffsets: $0) }
            }
            Section("审批与安全") {
                Picker("审批模式", selection: Binding(
                    get: { store.approvalMode }, set: { store.approvalMode = $0 })) {
                    Text("问我").tag("ask")
                    Text("自动安全").tag("auto_safe")
                    Text("禁止危险").tag("never_danger")
                }
                Text("铁律：付款/支付/转账/下单、代登录/输密码/验证码，小白永远不代办。花费上限默认 0 元。")
                    .font(.caption).foregroundColor(.secondary)
                HStack {
                    TextField("黑名单（逗号分隔）", text: $blacklist)
                    Button("保存") { store.agentBlacklist = blacklist }
                }
            }
            Section("长对话摘要") {
                Text(store.conversationSummary.isEmpty ? "当前会话还没有摘要。"
                     : String(store.conversationSummary.prefix(400)))
                    .font(.caption).foregroundColor(.secondary)
                Button("立即压缩当前会话") { _ = store.compressConversation() }
            }
            Section("操作审计") {
                if store.auditLog.isEmpty {
                    Text("还没有记录。").font(.caption).foregroundColor(.secondary)
                }
                ForEach(Array(store.auditLog.prefix(30).enumerated()), id: \.offset) { _, a in
                    Text(a).font(.caption)
                }
                Button("清空审计", role: .destructive) { store.auditLog = [] }
            }
            Section("本机优先，诚实说明") {
                Text("2.6GB 端侧大模型不塞安装包，可选下载还没做；没有托管电脑/终端；多端同一 agent、飞书/钉钉渠道需要服务器，本机版不做。")
                    .font(.caption).foregroundColor(.secondary)
            }
        }
        .navigationTitle("小白管家")
        .onAppear { blacklist = store.agentBlacklist }
    }
}

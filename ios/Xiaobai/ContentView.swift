import SwiftUI
import PhotosUI
import UIKit

// v0.7.24 主人要求：工作细节隐藏——图片 markdown/裸图片链接直接显示图片，
// 超长/签名 URL 不显示原文；工作中只显示「工作中」+特效。
enum DisplaySanitize {
    static func imageURLs(in text: String) -> [URL] {
        var urls: [URL] = []
        let patterns = [#"!\[[^\]]*\]\(\s*(https?://[^)\s]+)\s*\)"#,
                        #"(?<![\w(])https?://[^\s)\]<>]+?\.(?:png|jpe?g|webp|gif)(?:\?[^\s)\]<>]*)?"#]
        for pat in patterns {
            if let re = try? NSRegularExpression(pattern: pat, options: [.caseInsensitive]) {
                for m in re.matches(in: text, range: NSRange(text.startIndex..., in: text)) {
                    let r = m.numberOfRanges > 1 ? m.range(at: 1) : m.range
                    if let range = Range(r, in: text), let u = URL(string: String(text[range])),
                       !urls.contains(u) { urls.append(u) }
                }
            }
        }
        return urls
    }
    /// v0.7.25 文件卡路径提取（[[FILE:path]] 只转卡片，不显示路径原文）
    static func filePaths(in text: String) -> [String] {
        var paths: [String] = []
        if let re = try? NSRegularExpression(pattern: #"\[\[FILE:([^\]]+)\]\]"#) {
            for m in re.matches(in: text, range: NSRange(text.startIndex..., in: text)) {
                if let r = Range(m.range(at: 1), in: text) { paths.append(String(text[r])) }
            }
        }
        return paths
    }
    static func text(_ raw: String) -> String {
        var t = raw
        t = t.replacingOccurrences(of: #"\[\[(FILE|VIDEO|AUDIO):[^\]]+\]\]"#,
                                   with: "", options: .regularExpression)
        t = t.replacingOccurrences(of: #"!\[[^\]]*\]\(https?://[^)\s]+\)"#,
                                   with: "", options: .regularExpression)
        t = t.replacingOccurrences(of: #"!\[[^\]]*\]\([^)]*$"#,
                                   with: "", options: .regularExpression)
        if let re = try? NSRegularExpression(pattern: #"https?://[^\s)\]<>]+"#) {
            var out = ""; var last = t.startIndex
            for m in re.matches(in: t, range: NSRange(t.startIndex..., in: t)) {
                guard let r = Range(m.range, in: t) else { continue }
                out += t[last..<r.lowerBound]
                let url = String(t[r])
                let low = url.lowercased()
                let hidden = url.count > 80 || low.contains("x-amz-") || low.contains("signature=")
                    || low.contains("security-token") || low.contains("token=")
                out += hidden ? "[链接已隐藏]" : url
                last = r.upperBound
            }
            out += t[last...]
            t = out
        }
        return t.trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

struct ContentView: View {
    var body: some View {
        TabView {
            ChatView()
                .tabItem { Label("聊天", systemImage: "bubble.left.and.bubble.right") }
            ConnectorsView()
                .tabItem { Label("连接器", systemImage: "link") }
            SettingsView()
                .tabItem { Label("设置", systemImage: "gearshape") }
        }
    }
}

// MARK: - 聊天
struct ChatView: View {
    @EnvironmentObject var store: Store
    @StateObject private var voice = Voice()
    @State private var input = ""
    @State private var busy = false
    @State private var status = ""
    @State private var streamingText = ""
    @State private var options: [String] = []
    @State private var inCall = false
    @State private var pickerItem: PhotosPickerItem?
    @State private var pendingImage: UIImage?

    // 气泡配色（对齐 Muse 截图）：用户浅蓝右、小白浅灰左，大圆角
    static let userBubble = Color(red: 0.85, green: 0.92, blue: 1.00)
    static let assistantBubble = Color(red: 0.95, green: 0.95, blue: 0.96)

    /// 通话状态：聆听中 / 思考中 / 说话中（不显示转写文字）
    private var callStatus: String {
        if voice.speaking { return "说话中" }
        if busy { return "工作中" }
        return "聆听中"
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                headerBar // v0.6.3 全身形象+名字状态胶囊顶栏
                ScrollViewReader { proxy in
                    ScrollView {
                        LazyVStack(alignment: .leading, spacing: 12) {
                            if store.messages.isEmpty && !busy {
                                // v0.6.2 整洁空状态：无大头像，只留问候（建议胶囊在输入栏上方）
                                VStack(spacing: 10) {
                                    Text("你好，我是小白").font(.title3.bold())
                                    Text("有什么事交给我？")
                                        .foregroundColor(.secondary).font(.subheadline)
                                    Text("\(store.provider.name.components(separatedBy: "（").first ?? store.provider.name) · \(store.model.components(separatedBy: "/").last ?? store.model)")
                                        .foregroundColor(.secondary).font(.caption)
                                    HStack(spacing: 8) {
                                        ForEach(["现在几点", "章丘天气怎么样", "帮我列个今日计划"], id: \.self) { s in
                                            Button(s) { send(s) }
                                                .font(.subheadline)
                                                .padding(.horizontal, 14).padding(.vertical, 8)
                                                .background(Self.userBubble)
                                                .foregroundColor(.primary)
                                                .clipShape(Capsule())
                                        }
                                    }.padding(.top, 8)
                                }
                                .frame(maxWidth: .infinity).padding(.top, 90)
                            }
                            ForEach(store.messages.filter { !$0.text.hasPrefix("【工具结果】") && !$0.text.hasPrefix("【系统】") }) { m in bubble(m) }
                            if busy {
                                // v0.7.24 只显示「工作中」+特效，不显示步骤/流式半截内容
                                HStack(alignment: .top, spacing: 8) {
                                    WorkingBubble()
                                    Spacer(minLength: 48)
                                }
                                .id("streaming")
                            }
                        }
                        .padding()
                    }
                    .onChange(of: store.messages.count) { _ in
                        withAnimation { proxy.scrollTo("streaming", anchor: .bottom) }
                    }
                    .onChange(of: streamingText) { _ in
                        proxy.scrollTo("streaming", anchor: .bottom)
                    }
                }
                if !options.isEmpty && !busy {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(options, id: \.self) { option in
                                Button(option) {
                                    options = []
                                    send(option)
                                }
                                .font(.subheadline)
                                .padding(.horizontal, 14).padding(.vertical, 8)
                                .background(Self.userBubble)
                                .foregroundColor(.primary)
                                .clipShape(Capsule())
                            }
                        }
                        .padding(.horizontal)
                    }
                    .padding(.vertical, 6)
                }
                inputBar
            }
            .navigationBarHidden(true)
            .overlay {
                // v0.6.3 通话层叠在聊天上，背景气泡可见
                if inCall { CallView(voice: voice, busy: $busy) { endCall() } }
            }
            .onAppear {
                // v0.6.9 生日当天主动问候 / 提前一天提醒（本机判断，每天一次）
                if let greet = LocalBrain.todayBirthdayGreeting(store: store) {
                    store.messages.append(Message(role: "assistant", text: greet))
                    store.saveMessages()
                }
                // 云端预热：提前建好 DNS/TLS 连接，首字更快
                Task { await ChatClient.prewarm(store: store) }
            }
            .onChange(of: voice.speaking) { speaking in
                // 通话中：小白说完自动接着听
                if inCall && !speaking && !busy {
                    voice.startListening()
                }
            }
        }
    }

    /// v0.6.3 顶栏（按 Muse 参考图）：左菜单圆钮 / 中央全身站立吉祥物+
    /// 下方白色胶囊「小白」+状态行 / 右电话+礼物胶囊。进通话同一形象放大。
    private var headerStatus: String? {
        if busy { return "工作中" } // v0.7.24 不显示具体步骤
        if !options.isEmpty { return "需要批准" }
        if voice.listening { return "聆听中" }
        return nil
    }
    private var headerBar: some View {
        HStack(alignment: .top) {
            Image(systemName: "line.3.horizontal")
                .frame(width: 46, height: 46)
                .background(Color.gray.opacity(0.10)).clipShape(Circle())
            Spacer()
            VStack(spacing: -10) {
                MascotView(size: 48, working: busy, fullBody: true)
                VStack(spacing: 1) {
                    Text("小白").font(.headline)
                    if let st = headerStatus {
                        Text(st).font(.caption)
                            .foregroundColor(st == "需要批准" ? .blue : .secondary)
                    }
                }
                .padding(.horizontal, 26).padding(.vertical, 6)
                .background(Color.white).clipShape(Capsule())
                .shadow(color: .black.opacity(0.08), radius: 4, y: 2)
            }
            Spacer()
            HStack(spacing: 4) {
                Button { startCall() } label: {
                    Image(systemName: "phone").foregroundColor(.primary)
                        .frame(width: 40, height: 40)
                }
                Image(systemName: "gift").frame(width: 40, height: 40)
            }
            .padding(2).background(Color.white).clipShape(Capsule())
            .shadow(color: .black.opacity(0.08), radius: 4, y: 2)
        }
        .padding(.horizontal, 14).padding(.top, 8)
    }

    private func startCall() {
        voice.onFinalText = { text in send(text) }
        inCall = true
        voice.startListening()
    }

    private func endCall() {
        inCall = false
        voice.stopListening()
        voice.stopSpeaking()
    }

    @ViewBuilder
    private func bubble(_ m: Message) -> some View {
        if m.role == "user" {
            HStack {
                Spacer(minLength: 48)
                VStack(alignment: .trailing, spacing: 6) {
                    if let b64 = m.imageBase64, let data = Data(base64Encoded: b64),
                       let ui = UIImage(data: data) {
                        Image(uiImage: ui).resizable().scaledToFit()
                            .frame(maxWidth: 220, maxHeight: 260)
                            .clipShape(RoundedRectangle(cornerRadius: 18))
                    }
                    Text(m.text)
                        .padding(.horizontal, 14).padding(.vertical, 10)
                        .background(Self.userBubble)
                        .clipShape(RoundedRectangle(cornerRadius: 22))
                }
            }
        } else {
            HStack(alignment: .top, spacing: 8) {
                VStack(alignment: .leading, spacing: 6) {
                    let clean = DisplaySanitize.text(ToolParser.stripProtocol(m.text))
                    if !clean.isEmpty {
                        Text(clean)
                            .padding(.horizontal, 14).padding(.vertical, 10)
                            .background(Self.assistantBubble)
                            .clipShape(RoundedRectangle(cornerRadius: 22))
                            .onTapGesture { voice.speak(clean) }
                    }
                    ForEach(DisplaySanitize.imageURLs(in: m.text), id: \.absoluteString) { url in
                        AsyncImage(url: url) { phase in
                            switch phase {
                            case .success(let img):
                                img.resizable().scaledToFit()
                            case .failure:
                                Text("图片没加载出来").font(.caption).foregroundColor(.secondary)
                                    .frame(width: 200, height: 120)
                            default:
                                ProgressView().frame(width: 200, height: 120)
                            }
                        }
                        .frame(maxWidth: 240, maxHeight: 300)
                        .clipShape(RoundedRectangle(cornerRadius: 18))
                    }
                    // v0.7.25 真文件卡：文件名+大小，点按分享/打开，不显示路径链接
                    ForEach(DisplaySanitize.filePaths(in: m.text), id: \.self) { path in
                        let url = URL(fileURLWithPath: path)
                        let exists = FileManager.default.fileExists(atPath: path)
                        let size = (try? FileManager.default.attributesOfItem(atPath: path)[.size] as? Int) ?? nil
                        HStack(spacing: 12) {
                            Text(FileMaker.icon(url.lastPathComponent)).font(.title2)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(url.lastPathComponent).font(.subheadline).bold()
                                Text(exists
                                     ? "\(ByteCountFormatter.string(fromByteCount: Int64(size ?? 0), countStyle: .file)) · 点按打开/分享"
                                     : "文件不在了，再让我生成一次")
                                    .font(.caption).foregroundColor(.secondary)
                            }
                            Spacer()
                            Text("›").foregroundColor(.secondary)
                        }
                        .padding(12)
                        .background(Color.white)
                        .clipShape(RoundedRectangle(cornerRadius: 18))
                        .shadow(color: .black.opacity(0.06), radius: 3, y: 1)
                        .overlay {
                            if exists {
                                ShareLink(item: url) { Color.clear }
                            }
                        }
                    }
                }
                Spacer(minLength: 48)
            }
        }
    }

    private var inputBar: some View {
        VStack(spacing: 0) {
            Divider()
            if let pendingImage {
                HStack {
                    ZStack(alignment: .topTrailing) {
                        Image(uiImage: pendingImage).resizable().scaledToFill()
                            .frame(width: 72, height: 72)
                            .clipShape(RoundedRectangle(cornerRadius: 14))
                        Button { self.pendingImage = nil } label: {
                            Image(systemName: "xmark.circle.fill")
                                .foregroundColor(.gray)
                                .background(Circle().fill(Color.white))
                        }
                        .offset(x: 8, y: -8)
                    }
                    Spacer()
                }
                .padding(.horizontal).padding(.top, 10)
            }
            HStack(spacing: 10) {
                PhotosPicker(selection: $pickerItem, matching: .images) {
                    Image(systemName: "plus")
                        .foregroundColor(.secondary)
                        .frame(width: 36, height: 36)
                        .background(Color.gray.opacity(0.10)).clipShape(Circle())
                }
                .onChange(of: pickerItem) { item in
                    Task {
                        if let data = try? await item?.loadTransferable(type: Data.self),
                           let img = UIImage(data: data) {
                            pendingImage = img
                        }
                    }
                }
                Button {
                    voice.onFinalText = { text in input = text }
                    if voice.listening { voice.stopListening() } else { voice.startListening() }
                } label: {
                    Image(systemName: voice.listening ? "mic.fill" : "mic")
                        .foregroundColor(voice.listening ? .red : .secondary)
                        .frame(width: 36, height: 36)
                        .background(Color.gray.opacity(0.10)).clipShape(Circle())
                }
                TextField(voice.listening ? "正在听，你说吧…" : "跟小白说点什么", text: $input, axis: .vertical)
                    .lineLimit(1...4)
                    .padding(.horizontal, 16).padding(.vertical, 10)
                    .background(Color.gray.opacity(0.08)).clipShape(Capsule())
                Button {
                    send(input)
                    input = ""
                } label: {
                    Image(systemName: "arrow.up")
                        .font(.body.bold()).foregroundColor(.white)
                        .frame(width: 36, height: 36)
                        .background((input.trimmingCharacters(in: .whitespaces).isEmpty && pendingImage == nil) || busy
                                    ? Color.gray.opacity(0.35) : Color.blue)
                        .clipShape(Circle())
                }
                .disabled(busy || (input.trimmingCharacters(in: .whitespaces).isEmpty && pendingImage == nil))
            }
            .padding(.horizontal).padding(.vertical, 8)
        }
    }

    /// 图片压到最长边 1280 再转 JPEG base64，省流量也防超限。
    private func jpegBase64(_ img: UIImage) -> String? {
        let maxSide: CGFloat = 1280
        let scale = min(1, maxSide / max(img.size.width, img.size.height))
        let size = CGSize(width: img.size.width * scale, height: img.size.height * scale)
        let resized = UIGraphicsImageRenderer(size: size).image { _ in
            img.draw(in: CGRect(origin: .zero, size: size))
        }
        return resized.jpegData(compressionQuality: 0.8)?.base64EncodedString()
    }

    private func send(_ raw: String) {
        var text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        let image = pendingImage
        guard (!text.isEmpty || image != nil), !busy else { return }
        if text.isEmpty { text = "看看这张图，里面是什么？" }
        pendingImage = nil
        let imageB64 = image.flatMap { jpegBase64($0) }
        store.messages.append(Message(role: "user", text: text, imageBase64: imageB64))
        options = []
        // v0.6.9 按需权限的本机命令：同步生日（读联系人/日历）/ 看今天日程
        if image == nil && (LocalBrain.isBirthdaySyncCommand(text) || LocalBrain.isTodayScheduleCommand(text)) {
            store.saveMessages()
            busy = true
            status = "工作中"
            Task { @MainActor in
                let reply = LocalBrain.isBirthdaySyncCommand(text)
                    ? await LocalBrain.syncBirthdays(store: store)
                    : await LocalBrain.todaySchedule()
                store.messages.append(Message(role: "assistant", text: reply))
                store.saveMessages()
                busy = false
                status = ""
                if inCall { voice.speak(reply) }
            }
            return
        }
        // v0.7.25 生成文件直达：本机真文件交付，不给链接（工作中只显示特效）
        if image == nil, text.range(of: #"(可以|能|会不会|能不能).*(生成|做).*(?i:ppt|word|excel|pdf|文档|表格|文件)"#,
                      options: .regularExpression) != nil, text.count <= 22 {
            let reply = "能，我本机直接做成真文件发你，点卡片就能打开，不用下载链接。支持 PPT、Word、Excel、PDF、文本/Markdown。比如说「生成一个包含佛汝德数实验内容的PPT」。"
            store.messages.append(Message(role: "assistant", text: reply))
            store.saveMessages()
            if inCall { voice.speak(reply) }
            return
        }
        if image == nil, let fileIntent = FileMaker.parseIntent(text) {
            store.saveMessages()
            busy = true
            status = "工作中"
            Task { @MainActor in
                let reply = await Task.detached {
                    FileMaker.generate(type: fileIntent.type, topic: fileIntent.topic)
                }.value
                store.messages.append(Message(role: "assistant", text: reply))
                store.saveMessages()
                busy = false
                status = ""
                if inCall { voice.speak("文件做好了，点卡片就能打开。") }
            }
            return
        }
        // v0.7.18 确定性直达：任务/例行/审计本机直办（零模型往返）
        if image == nil, let agent = NoModelGuide.agentIntent(text, store: store) {
            store.messages.append(Message(role: "assistant", text: agent))
            store.saveMessages()
            if inCall { voice.speak(agent) }
            return
        }
        // v0.6.9 本机小脑：短句明确意图本地直答（问候/时间/计算/换算/
        // 提醒/笔记/记忆/目标），匹配不上返回 nil 走云端，防误答。
        if image == nil, let local = LocalBrain.reply(to: text, store: store) {
            store.messages.append(Message(role: "assistant", text: local))
            store.saveMessages()
            if inCall { voice.speak(local) }
            return
        }
        // v0.7.18 没配置模型：友好引导配置，不报错不装死（本机能办的上面已办完）
        if !store.hasUsableModel {
            let guide = image == nil ? NoModelGuide.text(store: store)
                : "图我收到了，但还没配模型，我现在看不了图。去设置里选硅基流动或智谱、填上免费 Key，再发一次我就看得见了。"
            store.messages.append(Message(role: "assistant", text: guide))
            store.saveMessages()
            if inCall { voice.speak("我还没配置大模型，去设置里配一下免费 Key 就能接着办。") }
            return
        }
        if store.messages.count > 60 { store.compressConversation() } // 长对话自动摘要压缩
        store.saveMessages()
        busy = true
        status = ""
        streamingText = ""
        // v0.7.1 通话先应一句（本机预置不走大模型）再工作，结果随后汇报
        if inCall, let ack = LocalBrain.callAck(text) { voice.speakQueued(ack) }
        Task { @MainActor in
            var history = store.messages
            var final = ""
            var spokenPrefix = ""   // v0.7.0 通话逐句早播已说部分
            var pendingB64 = imageB64 // 图片只随第一轮发送，当次切视觉模型
            for _ in 0..<3 {   // 工具循环最多 3 轮
                do {
                    let reply = try await ChatClient.stream(store: store, history: history,
                                                            imageBase64: pendingB64) { delta in
                        streamingText = delta
                        if inCall {
                            let clean = ToolParser.stripProtocol(delta)
                            if clean.hasPrefix(spokenPrefix) {
                                let rest = String(clean.dropFirst(spokenPrefix.count))
                                if let cut = rest.lastIndex(where: { "。！？\n".contains($0) })
                                    ?? (spokenPrefix.isEmpty && rest.count >= 12
                                        ? rest.lastIndex(where: { "，、；：".contains($0) }) : nil) {
                                    let clause = String(rest[...cut])
                                    spokenPrefix += clause
                                    voice.speakQueued(clause)
                                }
                            }
                        }
                    }
                    pendingB64 = nil
                    if let call = ToolParser.parse(reply) {
                        status = "工作中" // 只显示工作中，不显示工具步骤
                        streamingText = ""
                        let result = await Tools.run(call, store: store)
                        history.append(Message(role: "assistant", text: "（已查到：\(result)）请用大白话告诉用户。"))
                        continue
                    }
                    options = ToolParser.parseOptions(reply)
                    final = TextGuard.clean(ToolParser.stripProtocol(reply)) // 守卫：内部标记/JSON 不进聊天记录
                    break
                } catch {
                    final = (error as? ChatClient.ClientError)?.errorDescription
                        ?? "网络好像断了，检查一下网络，再重新发一次。"
                    break
                }
            }
            if final.isEmpty { final = "我查了一下，但没整理出结果，你换个说法再问我一次好吗？" }
            store.messages.append(Message(role: "assistant", text: final))
            store.saveMessages()
            busy = false
            status = ""
            streamingText = ""
            if inCall {
                // 只补说早播没说完的剩余部分
                let rest = final.hasPrefix(spokenPrefix)
                    ? String(final.dropFirst(spokenPrefix.count)) : (spokenPrefix.isEmpty ? final : "")
                if !rest.isEmpty { voice.speakQueued(rest) }
            }
        }
    }
}

// MARK: - 三点打字
/// v0.7.24 工作中气泡：「工作中」+ 跳动圆点 + 流光条，不显示具体工作内容。
struct WorkingBubble: View {
    @State private var sweep = false
    var body: some View {
        VStack(alignment: .leading, spacing: 9) {
            HStack(spacing: 8) {
                Text("工作中").font(.subheadline).foregroundColor(.secondary)
                TypingDots()
            }
            ZStack(alignment: .leading) {
                Capsule().fill(Color.gray.opacity(0.18)).frame(width: 118, height: 4)
                Capsule()
                    .fill(LinearGradient(colors: [.blue.opacity(0), .blue, .blue.opacity(0)],
                                         startPoint: .leading, endPoint: .trailing))
                    .frame(width: 46, height: 4)
                    .offset(x: sweep ? 72 : 0)
                    .animation(.easeInOut(duration: 1.1).repeatForever(autoreverses: true), value: sweep)
            }
        }
        .padding(.horizontal, 18).padding(.vertical, 13)
        .background(ChatView.assistantBubble)
        .clipShape(RoundedRectangle(cornerRadius: 24))
        .onAppear { sweep = true }
    }
}

struct TypingDots: View {
    @State private var animating = false

    var body: some View {
        HStack(spacing: 5) {
            ForEach(0..<3, id: \.self) { i in
                Circle()
                    .fill(Color.gray.opacity(0.55))
                    .frame(width: 7, height: 7)
                    .offset(y: animating ? -3 : 3)
                    .animation(.easeInOut(duration: 0.45)
                        .repeatForever(autoreverses: true)
                        .delay(Double(i) * 0.16), value: animating)
            }
        }
        .onAppear { animating = true }
    }
}

// MARK: - 通话状态（大头像 + 状态胶囊，不显示转写）
struct CallView: View {
    @ObservedObject var voice: Voice
    @Binding var busy: Bool
    let onHangup: () -> Void
    @State private var expanded = true
    @State private var muted = false

    private var status: String {
        if voice.speaking { return "说话中" }
        if busy { return "工作中" }
        return "聆听中"
    }

    var body: some View {
        // v0.6.3 通话参考图：中间大圆头像（白色圆底半身）+下方名字状态胶囊，
        // 右侧竖排白色胶囊（红色挂断/麦克风/展开收起），背景气泡可见
        ZStack(alignment: .topTrailing) {
            Color.white.opacity(expanded ? 0.10 : 0) // v0.6.4 半透明覆盖，气泡可见
            VStack(spacing: expanded ? -24 : 8) { // v0.6.4 胶囊与头像底部重叠相连
                MascotView(size: expanded ? min(UIScreen.main.bounds.width * 0.46, 184) : 72, working: false, whiteCircle: true) // v0.7.1 缩小居中不遮气泡
                    .shadow(color: .black.opacity(0.10), radius: 8, y: 3)
                VStack(spacing: 2) {
                    Text("小白").font(.title3.bold())
                    Text(status).font(.subheadline).foregroundColor(.secondary)
                }
                .padding(.horizontal, 30).padding(.vertical, 9)
                .background(Color.white).clipShape(Capsule())
                .shadow(color: .black.opacity(0.10), radius: 5, y: 2)
            }
            .frame(maxWidth: .infinity)
            .padding(.top, expanded ? 48 : 16)
            VStack(spacing: 30) {
                Button(action: onHangup) {
                    Image(systemName: "phone.down.fill").foregroundColor(.red).font(.title3)
                }
                Button {
                    muted.toggle()
                    if muted { voice.stopListening() } else { voice.startListening() }
                } label: {
                    Image(systemName: muted ? "mic.slash" : "mic").foregroundColor(.primary).font(.title3)
                }
                Button { withAnimation { expanded.toggle() } } label: {
                    Image(systemName: expanded ? "arrow.down.right.and.arrow.up.left"
                                               : "arrow.up.left.and.arrow.down.right")
                        .foregroundColor(.primary).font(.title3)
                }
            }
            .padding(.horizontal, 16).padding(.vertical, 20)
            .background(Color.white).clipShape(Capsule())
            .shadow(color: .black.opacity(0.10), radius: 5, y: 2)
            .padding(.top, expanded ? 48 : 16).padding(.trailing, 10)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
    }
}

// MARK: - 声音设置卡片（试听与启用分开）
struct VoiceCardView: View {
    @ObservedObject var voice: Voice
    @State private var candidateId = "warm"

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 4) {
                Text("小白的声音").font(.headline)
                Text("点播放先试听，喜欢了再点「使用这个声音」。试听不会改变当前声音。")
                    .font(.caption).foregroundColor(.secondary)
            }
            ForEach(VoiceOption.all) { option in
                HStack(spacing: 12) {
                    Button {
                        candidateId = option.id
                        voice.preview(option)
                    } label: {
                        Image(systemName: "play.fill")
                            .font(.body.bold()).foregroundColor(.primary)
                            .frame(width: 44, height: 44)
                            .background(Color.white).clipShape(Circle())
                            .shadow(color: .black.opacity(0.08), radius: 3, y: 1)
                    }
                    .buttonStyle(.plain)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(option.name).font(.body)
                        Text(option.desc).font(.caption).foregroundColor(.secondary)
                    }
                    Spacer()
                    if candidateId == option.id {
                        Image(systemName: "checkmark.circle.fill").foregroundColor(.blue)
                    }
                }
                .contentShape(Rectangle())
                .onTapGesture { candidateId = option.id }
            }
            Button {
                voice.apply(VoiceOption.byId(candidateId))
            } label: {
                Text(candidateId == voice.selectedVoiceId ? "正在使用这个声音" : "使用这个声音")
                    .font(.body.bold()).foregroundColor(.white)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 14)
                    .background(candidateId == voice.selectedVoiceId
                                ? Color.gray.opacity(0.45) : Color.blue)
                    .clipShape(RoundedRectangle(cornerRadius: 16))
            }
            .buttonStyle(.plain)
            .disabled(candidateId == voice.selectedVoiceId)
        }
        .padding(18)
        .background(Color.gray.opacity(0.08))
        .clipShape(RoundedRectangle(cornerRadius: 24))
        .onAppear { candidateId = voice.selectedVoiceId }
    }
}

// MARK: - 连接器
struct ConnectorsView: View {
    var body: some View {
        NavigationStack {
            List(Connectors.all) { c in
                Button {
                    if let url = URL(string: c.url) { UIApplication.shared.open(url) }
                } label: {
                    HStack(spacing: 12) {
                        connectorIcon(c)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(c.name).foregroundColor(.primary)
                            Text(c.desc).font(.caption).foregroundColor(.secondary)
                        }
                    }
                }
            }
            .navigationTitle("连接器")
        }
    }

    @ViewBuilder
    private func connectorIcon(_ c: Connector) -> some View {
        if let img = UIImage(named: "connector_\(c.id)") {
            Image(uiImage: img).resizable().frame(width: 44, height: 44)
                .clipShape(RoundedRectangle(cornerRadius: 10))
        } else {
            RoundedRectangle(cornerRadius: 10)
                .fill(Color(hex: c.colorHex))
                .frame(width: 44, height: 44)
                .overlay(Text(String(c.name.prefix(1))).foregroundColor(.white).bold())
        }
    }
}

// MARK: - 设置分组白卡片（v0.7.50 与安卓统一：白卡片+左侧图标+标题/灰说明+右箭头折叠行）
struct SettingsCard<Content: View>: View {
    let icon: String
    let title: String
    let desc: String
    @State private var expanded: Bool
    let content: Content

    init(icon: String, title: String, desc: String, initiallyExpanded: Bool = false,
         @ViewBuilder content: () -> Content) {
        self.icon = icon
        self.title = title
        self.desc = desc
        _expanded = State(initialValue: initiallyExpanded)
        self.content = content()
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Button {
                withAnimation(.easeInOut(duration: 0.2)) { expanded.toggle() }
            } label: {
                HStack(spacing: 14) {
                    Image(systemName: icon)
                        .font(.system(size: 20))
                        .foregroundColor(.primary)
                        .frame(width: 28)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(title).font(.system(size: 17)).foregroundColor(.primary)
                        Text(desc).font(.system(size: 13)).foregroundColor(.secondary)
                    }
                    Spacer()
                    Image(systemName: "chevron.right")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundColor(.secondary)
                        .rotationEffect(.degrees(expanded ? 90 : 0))
                }
                .padding(.horizontal, 18).padding(.vertical, 15)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            if expanded {
                Divider().padding(.leading, 60)
                VStack(alignment: .leading, spacing: 14) { content }
                    .padding(.horizontal, 18).padding(.vertical, 14)
            }
        }
        .background(Color.white)
        .clipShape(RoundedRectangle(cornerRadius: 20))
        .overlay(RoundedRectangle(cornerRadius: 20)
            .stroke(Color.black.opacity(0.06), lineWidth: 1))
        // 白卡片固定浅色，深色模式下文字也不会白底白字
        .environment(\.colorScheme, .light)
    }
}

// MARK: - 设置 / 模型配置
struct SettingsView: View {
    @EnvironmentObject var store: Store
    @StateObject private var voice = Voice()
    @State private var keyInput = ""
    @AppStorage("mascot_skin") private var mascotSkin = "xiaopang"
    @State private var testing = false
    @State private var testResult = ""

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    SettingsCard(icon: "gearshape", title: "模型配置",
                                 desc: "小白的大脑：服务商 / 模型 / Key / 测试连接",
                                 initiallyExpanded: true) {
                        HStack {
                            Text("服务商")
                            Spacer()
                            Picker("服务商", selection: $store.providerId) {
                                ForEach(Providers.all) { p in Text(p.name).tag(p.id) }
                            }
                            .labelsHidden()
                            .pickerStyle(.menu)
                        }
                        .onChange(of: store.providerId) { _ in
                            // 换服务商不破坏已配置模型：恢复该服务商上次选过的模型，
                            // 没选过才用第一个；绝不冲掉用户配置
                            if let saved = store.rememberedModel(for: store.providerId),
                               store.provider.models.contains(saved) {
                                store.model = saved
                            } else if !store.provider.models.contains(store.model) {
                                store.model = store.provider.models.first ?? ""
                            }
                            keyInput = store.currentKey
                        }
                        HStack {
                            Text("模型")
                            Spacer()
                            Picker("模型", selection: $store.model) {
                                ForEach(store.provider.models, id: \.self) { Text($0).tag($0) }
                            }
                            .labelsHidden()
                            .pickerStyle(.menu)
                        }
                        .onChange(of: store.model) { _ in
                            store.rememberModel(store.model, for: store.providerId)
                        }
                        Text(store.provider.note).font(.caption).foregroundColor(.secondary)
                        if store.provider.needsKey {
                            SecureField("粘贴 API Key", text: $keyInput)
                                .padding(10)
                                .background(Color.gray.opacity(0.08))
                                .clipShape(RoundedRectangle(cornerRadius: 10))
                                .onSubmit { saveKey() }
                            HStack {
                                Button("保存 Key") { saveKey() }
                                Spacer()
                                Text("已保存：\(store.keyTail)")
                                    .font(.caption).foregroundColor(.secondary)
                            }
                            if let url = URL(string: store.provider.keyURL),
                               !store.provider.keyURL.isEmpty {
                                Link("去申请免费 Key", destination: url)
                            }
                        }
                        Button(testing ? "正在测试…" : "测试连接") {
                            saveKey()
                            testing = true
                            Task { @MainActor in
                                testResult = await ChatClient.test(store: store)
                                store.lastTest = testResult
                                testing = false
                            }
                        }
                        .disabled(testing)
                        if !testResult.isEmpty {
                            Text(testResult).font(.caption)
                        }
                    }
                    SettingsCard(icon: "sun.max", title: "形象",
                                 desc: "小胖（默认）/ 小白猫 / 小羊切换") {
                        HStack {
                            Text("形象")
                            Spacer()
                            Picker("形象", selection: $mascotSkin) {
                                Text("小胖（默认）").tag("xiaopang")
                                Text("小白猫").tag("xiaocat")
                                Text("小羊").tag("xiaosheep")
                            }
                            .labelsHidden()
                            .pickerStyle(.menu)
                        }
                    }
                    SettingsCard(icon: "speaker.wave.2", title: "声音",
                                 desc: "试听并选择小白的声音") {
                        VoiceCardView(voice: voice)
                    }
                    SettingsCard(icon: "waveform.path.ecg", title: "连接诊断",
                                 desc: "当前服务商 / 模型 / Key 状态") {
                        diagRow("当前服务商", store.provider.name)
                        diagRow("当前模型", store.model)
                        diagRow("Key", store.keyTail)
                        diagRow("上次测试", store.lastTest)
                    }
                    SettingsCard(icon: "target", title: "小白管家",
                                 desc: "任务/例行/记忆/审批/审计（全本机）") {
                        NavigationLink {
                            AgentHubView()
                        } label: {
                            HStack {
                                Text("任务/例行/记忆/审批/审计").foregroundColor(.primary)
                                Spacer()
                                Image(systemName: "chevron.right")
                                    .font(.system(size: 14, weight: .semibold))
                                    .foregroundColor(.secondary)
                            }
                            .contentShape(Rectangle())
                        }
                        Text("全本机：手机独立运行，不依赖电脑/服务器。")
                            .font(.caption).foregroundColor(.secondary)
                    }
                    SettingsCard(icon: "note.text", title: "记忆",
                                 desc: "小白记住的事，可删除") {
                        if store.memories.isEmpty {
                            Text("还没记住什么。在聊天里说「记住……」就行。")
                                .font(.caption).foregroundColor(.secondary)
                        } else {
                            ForEach(Array(store.memories.enumerated()), id: \.offset) { idx, m in
                                HStack {
                                    Text(m)
                                    Spacer()
                                    Button {
                                        store.memories.remove(at: idx)
                                    } label: {
                                        Image(systemName: "trash").foregroundColor(.red)
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                        }
                    }
                    // iOS 版没有官方公告/管理员功能（安卓独有），这里只放本地账户说明，不造假入口
                    SettingsCard(icon: "person.crop.circle", title: "我的账户",
                                 desc: "本地版 · 数据只存在这台手机上") {
                        Text("小白本地版 · 数据只存在这台手机上，没有云端账户。")
                            .font(.subheadline).foregroundColor(.secondary)
                    }
                    SettingsCard(icon: "info.circle", title: "关于",
                                 desc: "版本与说明") {
                        diagRow("版本", "0.7.50 iOS（未签名，自签安装）")
                        Text("小白是开源免费的 AI 助手，Key 只存在你手机的钥匙串里，不经过任何服务器。")
                            .font(.caption).foregroundColor(.secondary)
                    }
                    Text("小白 v0.7.50 · 小胖形象（默认，可换小白猫）· 手机独立运行，配好模型 Key 就能用，不依赖电脑/服务器")
                        .font(.caption).foregroundColor(.secondary)
                        .multilineTextAlignment(.center)
                }
                .padding(16)
            }
            .background(Color(UIColor.systemGroupedBackground))
            .navigationTitle("设置")
            .onAppear {
                keyInput = store.currentKey
                if mascotSkin != "xiaopang" && mascotSkin != "xiaocat" && mascotSkin != "xiaosheep" { mascotSkin = "xiaopang" }
            }
        }
    }

    private func diagRow(_ title: String, _ value: String) -> some View {
        HStack {
            Text(title)
            Spacer()
            Text(value).foregroundColor(.secondary)
        }
    }

    private func saveKey() {
        // 空输入不覆盖已保存的 Key（更新/保存不破坏已配置模型）
        if !keyInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            store.setApiKey(keyInput, for: store.providerId)
        }
        keyInput = store.currentKey
    }
}

extension Color {
    init(hex: UInt32) {
        self.init(red: Double((hex >> 16) & 0xFF) / 255,
                  green: Double((hex >> 8) & 0xFF) / 255,
                  blue: Double(hex & 0xFF) / 255)
    }
}

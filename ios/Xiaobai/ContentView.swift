import SwiftUI

struct ContentView: View {
    var body: some View {
        TabView {
            ChatView()
                .tabItem { Label("聊天", systemImage: "bubble.left.and.bubble.right") }
            AutobiographyTab()
                .tabItem { Label("人生大事记", systemImage: "book") }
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
    @State private var showActivity = false // v0.7.6 点头像出活动页
    // v0.7.8 自传回忆 + 习惯判定
    @State private var bioActive = false
    @State private var bioAwaitingConsent = false
    @State private var bioTopic = "童年记忆"
    @State private var bioTurn = 0
    @State private var lastCallActivity = Date()
    @State private var bioPromptedThisCall = false

    // 气泡配色（对齐 Muse 截图）：用户浅蓝右、小白浅灰左，大圆角
    static let userBubble = Color(red: 0.85, green: 0.92, blue: 1.00)
    static let assistantBubble = Color(red: 0.95, green: 0.95, blue: 0.96)

    /// 通话状态：聆听中 / 思考中 / 说话中（不显示转写文字）
    private var callStatus: String {
        if voice.speaking { return "说话中" }
        if busy { return "思考中" }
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
                                HStack(alignment: .top, spacing: 8) {
                                    VStack(alignment: .leading, spacing: 6) {
                                        if streamingText.isEmpty {
                                            // 思考中：三点打字气泡
                                            TypingDots()
                                                .padding(.horizontal, 14).padding(.vertical, 12)
                                                .background(Self.assistantBubble)
                                                .clipShape(RoundedRectangle(cornerRadius: 22))
                                            if !status.isEmpty {
                                                Text(status).font(.caption).foregroundColor(.secondary)
                                            }
                                        } else {
                                            Text(streamingText)
                                                .padding(.horizontal, 14).padding(.vertical, 10)
                                                .background(Self.assistantBubble)
                                                .clipShape(RoundedRectangle(cornerRadius: 22))
                                        }
                                    }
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
            .sheet(isPresented: $showActivity) {
                ActivityView(busy: busy, status: status)
                    .environmentObject(store)
            }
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
                if store.messages.last?.text.contains("整理成书") == true { bioActive = true }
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
        if busy { return status.isEmpty ? "正在思考" : status }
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
            VStack(spacing: -2) { // v0.7.7 胶囊只轻压圆底，脚完整露在上方像 Ning
                MascotView(size: 84, working: busy, fullBody: true, talking: voice.speaking) // v0.7.7 比例/背景照 Ning，除身体颜色外同款
                VStack(spacing: 1) {
                    Text("小白").font(.headline)
                    if let st = headerStatus {
                        Text(st).font(.caption)
                            .foregroundColor(st == "需要批准" ? .blue : .secondary)
                    }
                }
                .padding(.horizontal, 15).padding(.vertical, 8) // v0.7.7 胶囊照 Ning 更窄更圆
                .background(Color.white).clipShape(Capsule())
                .shadow(color: .black.opacity(0.08), radius: 4, y: 2)
            }
            .contentShape(Rectangle())
            .onTapGesture { tapAvatarToTalk() } // v0.7.14 点头像跟小白说话：先问想干什么，不再出菜单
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

    /// v0.7.14 点头像改成跟小白说话：进通话先问用户想干什么，说完自动聆听
    private func tapAvatarToTalk() {
        let asks = ["在呢，你想干什么？直接说就行。", "嗯，我在。想让我帮你干点什么？",
                    "来啦，今天想聊点什么，或者有什么事交给我？"]
        let ask = asks[Int.random(in: 0..<asks.count)]
        if inCall { voice.stopListening(); voice.speak(ask); return }
        startCall(greeting: ask)
    }
    private func startCall(greeting: String? = nil) {
        voice.onFinalText = { text in send(text) }
        inCall = true
        bioPromptedThisCall = false
        lastCallActivity = Date()
        if let greeting { voice.speak(greeting) } else { voice.startListening() } // 说完由 onChange 自动接着听
        scheduleBioIdleCheck() // v0.7.8 久不聊且喜欢聊才主动问自传
    }
    /// 判定习惯：不想被打扰绝不话唠；喜欢聊才在闲置60秒后轻轻问一次，不催不重复。
    private func scheduleBioIdleCheck() {
        DispatchQueue.main.asyncAfter(deadline: .now() + 5) {
            guard inCall, !bioPromptedThisCall, !bioActive else { return }
            if Date().timeIntervalSince(lastCallActivity) >= 60, !voice.speaking, !busy,
               Autobiography.canPromptIdle(noDisturb: store.bioNoDisturb, score: store.bioHabitScore,
                                           lastPrompt: store.bioLastPrompt,
                                           now: Date().timeIntervalSince1970) {
                bioPromptedThisCall = true
                bioAwaitingConsent = true
                store.bioLastPrompt = Date().timeIntervalSince1970
                voice.stopListening()
                voice.speak(Autobiography.idlePrompt)
                lastCallActivity = Date()
            } else {
                scheduleBioIdleCheck()
            }
        }
    }
    /// 自传对话拦截：返回回复则不走模型；nil=正常陪聊（想聊其他话题也陪聊）。
    private func bioReply(_ text: String) -> String? {
        if Autobiography.wantsNoDisturb(text) {
            store.setBioNoDisturb(true); bioActive = false; bioAwaitingConsent = false
            return "好，我安静陪着你，不打扰了。想说话的时候喊我就行。"
        }
        if Autobiography.wantsChatty(text) { store.setBioNoDisturb(false); store.bumpHabit(5) }
        if text.count >= 30 { store.bumpHabit(1) }
        if bioAwaitingConsent {
            bioAwaitingConsent = false
            if Autobiography.declines(text) {
                store.bumpHabit(-5)
                store.bioLastPrompt = Date().timeIntervalSince1970 + 27 * 24 * 3600
                return "好，不写也没关系。咱们随便聊聊，或者就这样安安静静待着都行。"
            }
            if let t = Autobiography.topicOf(text) { bioTopic = t }
            if ["好", "好啊", "行", "可以", "嗯", "聊聊", "写吧"].contains(text) || Autobiography.topicOf(text) != nil {
                bioActive = true; bioTurn = 0; store.bumpHabit(2)
                return "好，那咱们慢慢聊，想到哪儿说到哪儿，我帮你记下来，最后整理成书。" + Autobiography.opener(bioTopic)
            }
            return nil // 聊别的就陪聊，不硬拉回自传
        }
        if !bioActive {
            if Autobiography.wantsBio(text) {
                bioActive = true; bioTurn = 0
                if let t = Autobiography.topicOf(text) { bioTopic = t }
                return Autobiography.intro + "\n\n" + Autobiography.opener(bioTopic)
            }
            return nil
        }
        if Autobiography.declines(text) || text.contains("先不聊了") {
            bioActive = false
            return "好，先聊到这儿。刚才讲的我都记好了，什么时候想接着讲，喊我就行。想聊点别的也可以。"
        }
        if text.contains("换个话题") || text.contains("聊聊别的") || text.contains("天气")
            || text.contains("新闻") || text.contains("笑话") || text.contains("几点") {
            bioActive = false; return nil // 想聊其他话题也陪聊
        }
        if text.count <= 12, let t = Autobiography.topicOf(text), t != bioTopic {
            bioTopic = t; bioTurn = 0
            return "好，换到\(t)。" + Autobiography.opener(t)
        }
        store.addLifeStory(topic: bioTopic, text: text)
        defer { bioTurn += 1 }
        return Autobiography.gentleReply(turn: bioTurn, story: text)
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
                Text(m.text)
                    .padding(.horizontal, 14).padding(.vertical, 10)
                    .background(Self.userBubble)
                    .clipShape(RoundedRectangle(cornerRadius: 22))
            }
        } else {
            HStack(alignment: .top, spacing: 8) {
                Text(ToolParser.stripProtocol(m.text))
                    .padding(.horizontal, 14).padding(.vertical, 10)
                    .background(Self.assistantBubble)
                    .clipShape(RoundedRectangle(cornerRadius: 22))
                    .onTapGesture { voice.speak(m.text) }
                Spacer(minLength: 48)
            }
        }
    }

    private var inputBar: some View {
        VStack(spacing: 0) {
            Divider()
            HStack(spacing: 10) {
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
                        .background(input.trimmingCharacters(in: .whitespaces).isEmpty || busy
                                    ? Color.gray.opacity(0.35) : Color.blue)
                        .clipShape(Circle())
                }
                .disabled(busy || input.trimmingCharacters(in: .whitespaces).isEmpty)
            }
            .padding(.horizontal).padding(.vertical, 8)
        }
    }

    private func send(_ raw: String) {
        let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty, !busy else { return }
        store.messages.append(Message(role: "user", text: text))
        options = []
        lastCallActivity = Date()
        // v0.7.8 自传回忆（想聊别的返回 nil 正常陪聊）
        if let bio = bioReply(text) {
            store.messages.append(Message(role: "assistant", text: bio))
            store.saveMessages()
            if bioActive { options = Autobiography.topics + ["聊聊别的", "先整理成书"] }
            if inCall { voice.speak(bio) }
            return
        }
        // v0.6.9 按需权限的本机命令：同步生日（读联系人/日历）/ 看今天日程
        if LocalBrain.isBirthdaySyncCommand(text) || LocalBrain.isTodayScheduleCommand(text) {
            store.saveMessages()
            busy = true
            status = "正在读取本机数据"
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
        // v0.6.9 本机小脑：短句明确意图本地直答（问候/时间/计算/换算/
        // 提醒/笔记/记忆/目标），匹配不上返回 nil 走云端，防误答。
        if let local = LocalBrain.reply(to: text, store: store) {
            store.messages.append(Message(role: "assistant", text: local))
            store.saveMessages()
            if inCall { voice.speak(local) }
            return
        }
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
            for _ in 0..<3 {   // 工具循环最多 3 轮
                do {
                    let reply = try await ChatClient.stream(store: store, history: history) { delta in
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
                    if let call = ToolParser.parse(reply) {
                        status = Tools.statusText(call)
                        streamingText = ""
                        let result = await Tools.run(call, store: store)
                        history.append(Message(role: "assistant", text: "（已查到：\(result)）请用大白话告诉用户。"))
                        continue
                    }
                    options = ToolParser.parseOptions(reply)
                    final = ToolParser.stripProtocol(reply) // v0.6.2 守卫拦截内部标记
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


// MARK: - 活动页（v0.7.6 照 Ning 截图：点头像出活动菜单）
struct ActivityView: View {
    @EnvironmentObject var store: Store
    @Environment(\.dismiss) private var dismiss
    var busy: Bool
    var status: String
    private var tasks: [String] {
        Array(store.messages.filter { $0.role == "user" }.map { $0.text }.reversed().prefix(20))
    }
    private var timeText: String {
        let f = DateFormatter(); f.locale = Locale(identifier: "zh_CN"); f.dateFormat = "ah:mm"
        return f.string(from: Date()).replacingOccurrences(of: "AM", with: "上午")
            .replacingOccurrences(of: "PM", with: "下午")
    }
    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                HStack {
                    Button { dismiss() } label: {
                        Image(systemName: "xmark").foregroundColor(.primary)
                            .frame(width: 52, height: 52)
                            .overlay(Circle().stroke(Color.gray.opacity(0.25)))
                    }
                    Spacer()
                    ShareLink(item: "小白：不用注册、不用登录的免费 AI 助手 https://justningjx.github.io/ning-assistant/") {
                        Image(systemName: "square.and.arrow.up").foregroundColor(.primary)
                            .frame(width: 52, height: 52)
                            .overlay(Circle().stroke(Color.gray.opacity(0.25)))
                    }
                }
                ZStack(alignment: .bottomTrailing) {
                    MascotView(size: 118, working: busy)
                    Image(systemName: "pencil").font(.caption)
                        .frame(width: 32, height: 32).background(Color.white).clipShape(Circle())
                        .overlay(Circle().stroke(Color.gray.opacity(0.25)))
                        .offset(x: -6, y: -2)
                }.padding(.top, 2)
                Text("小白").font(.system(size: 28, weight: .bold)).padding(.top, 10)
                Text(busy ? "努力工作中" : "在线陪你").foregroundColor(.secondary).padding(.top, 2)
                HStack(spacing: 0) {
                    ForEach(Array(["list.bullet", "checkmark.shield", "desktopcomputer", "clock", "touchid"].enumerated()), id: \.offset) { i, icon in
                        Image(systemName: icon).font(.system(size: 22))
                            .frame(maxWidth: .infinity).frame(height: 56)
                            .background(i == 0 ? Color.gray.opacity(0.12) : Color.clear)
                            .clipShape(RoundedRectangle(cornerRadius: 28))
                    }
                }
                .padding(6)
                .overlay(RoundedRectangle(cornerRadius: 36).stroke(Color.gray.opacity(0.25)))
                .padding(.top, 22)
                HStack { Text("今天").font(.title3.bold()); Spacer() }.padding(.top, 26)
                if tasks.isEmpty && !busy {
                    HStack { Text("今天还没有任务。跟小白说一句话，这里就会记下它在忙什么。")
                        .foregroundColor(.secondary); Spacer() }.padding(.top, 12)
                }
                ForEach(Array(tasks.enumerated()), id: \.offset) { i, title in
                    HStack(alignment: .top, spacing: 14) {
                        if busy && i == 0 {
                            ProgressView().frame(width: 48, height: 48)
                        } else {
                            Image(systemName: "circle.hexagongrid.fill").foregroundColor(.white)
                                .frame(width: 48, height: 48)
                                .background(Color(red: 0.49, green: 0.49, blue: 0.59)).clipShape(Circle())
                        }
                        VStack(alignment: .leading, spacing: 2) {
                            Text(title).font(.headline).lineLimit(1)
                            Text(busy && i == 0 ? (status.isEmpty ? "正在思考" : status) : "已完成")
                                .foregroundColor(.secondary).font(.subheadline).lineLimit(2)
                            Text(timeText).foregroundColor(.secondary).font(.footnote)
                        }
                        Spacer()
                    }.padding(.top, 20)
                }
            }.padding(.horizontal, 20).padding(.top, 12).padding(.bottom, 32)
        }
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
        if busy { return "努力工作中" }
        return "聆听中"
    }

    var body: some View {
        // v0.6.3 通话参考图：中间大圆头像（白色圆底半身）+下方名字状态胶囊，
        // 右侧竖排白色胶囊（红色挂断/麦克风/展开收起），背景气泡可见
        ZStack(alignment: .topTrailing) {
            Color.white.opacity(expanded ? 0.72 : 0) // v0.7.12 照 Ning 半透明白背景聊天可见
            VStack(spacing: expanded ? -24 : 8) { // v0.6.4 胶囊与头像底部重叠相连
                MascotView(size: expanded ? min(UIScreen.main.bounds.width * 0.52, 200) : 72, working: false, whiteCircle: true, talking: voice.speaking) // v0.7.1 缩小居中不遮气泡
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
            VStack(spacing: 38) { // v0.7.5 照Ning截图右侧高白胶囊
                Button(action: onHangup) {
                    Image(systemName: "phone.down.fill").foregroundColor(.red).font(.system(size: 30, weight: .semibold))
                }
                Button {
                    muted.toggle()
                    if muted { voice.stopListening() } else { voice.startListening() }
                } label: {
                    Image(systemName: muted ? "mic.slash" : "mic").foregroundColor(.primary).font(.system(size: 30))
                }
                Button { withAnimation { expanded.toggle() } } label: {
                    Image(systemName: expanded ? "arrow.down.left.and.arrow.up.right"
                                               : "arrow.up.right.and.arrow.down.left") // v0.7.6 照Ning右上/左下对角
                        .foregroundColor(.primary).font(.system(size: 28, weight: .semibold))
                }
            }
            .frame(width: 68)
            .padding(.vertical, 24)
            .background(Color.white).clipShape(Capsule())
            .shadow(color: .black.opacity(0.10), radius: 5, y: 2)
            .padding(.top, expanded ? 18 : 16).padding(.trailing, 8)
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
            List {
                ForEach(Connectors.categories, id: \.self) { cat in
                    Section(cat) {
                        ForEach(Connectors.inCategory(cat)) { c in
                            Button {
                                if c.id == "notifications" {
                                    if let url = URL(string: UIApplication.openSettingsURLString) {
                                        UIApplication.shared.open(url)
                                    }
                                } else if let url = URL(string: c.url) {
                                    UIApplication.shared.open(url)
                                }
                            } label: {
                                HStack(spacing: 12) {
                                    connectorIcon(c)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(c.name).foregroundColor(.primary)
                                        Text(c.desc).font(.caption).foregroundColor(.secondary)
                                    }
                                    Spacer()
                                    Text(c.category == "来自你的设备" ? "查看" : "连接")
                                        .font(.caption).foregroundColor(.secondary)
                                }
                            }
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

// MARK: - 设置 / 模型配置
struct SettingsView: View {
    @EnvironmentObject var store: Store
    @StateObject private var voice = Voice()
    @State private var keyInput = ""
    @State private var testing = false
    @State private var testResult = ""

    var body: some View {
        NavigationStack {
            Form {
                Section("模型配置") {
                    Picker("服务商", selection: $store.providerId) {
                        ForEach(Providers.all) { p in Text(p.name).tag(p.id) }
                    }
                    .onChange(of: store.providerId) { _ in
                        // 换服务商立刻保存，并把模型切到该服务商第一个
                        store.model = store.provider.models.first ?? ""
                        keyInput = store.currentKey
                    }
                    Picker("模型", selection: $store.model) {
                        ForEach(store.provider.models, id: \.self) { Text($0).tag($0) }
                    }
                    Text(store.provider.note).font(.caption).foregroundColor(.secondary)
                    if store.provider.needsKey {
                        SecureField("粘贴 API Key", text: $keyInput)
                            .onSubmit { saveKey() }
                        HStack {
                            Button("保存 Key") { saveKey() }
                            Spacer()
                            Text("已保存：\(store.keyTail)").font(.caption).foregroundColor(.secondary)
                        }
                        if let url = URL(string: store.provider.keyURL), !store.provider.keyURL.isEmpty {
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
                Section("声音") {
                    VoiceCardView(voice: voice)
                        .listRowInsets(EdgeInsets())
                        .listRowBackground(Color.clear)
                }
                Section("连接诊断") {
                    LabeledContent("当前服务商", value: store.provider.name)
                    LabeledContent("当前模型", value: store.model)
                    LabeledContent("Key", value: store.keyTail)
                    LabeledContent("上次测试", value: store.lastTest)
                }
                Section("记忆") {
                    if store.memories.isEmpty {
                        Text("还没记住什么。在聊天里说「记住……」就行。")
                            .font(.caption).foregroundColor(.secondary)
                    } else {
                        ForEach(Array(store.memories.enumerated()), id: \.offset) { _, m in Text(m) }
                            .onDelete { store.memories.remove(atOffsets: $0) }
                    }
                }
                Section("关于") {
                    LabeledContent("版本", value: "0.6.9 iOS")
                    Text("小白是开源免费的 AI 助手，Key 只存在你手机的钥匙串里，不经过任何服务器。")
                        .font(.caption).foregroundColor(.secondary)
                }
            }
            .navigationTitle("设置")
            .onAppear { keyInput = store.currentKey }
        }
    }

    private func saveKey() {
        store.setApiKey(keyInput, for: store.providerId)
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

/// 人生大事记页签：点话题回聊天慢慢讲（与安卓同步）。
struct AutobiographyTab: View {
    @EnvironmentObject var store: Store
    var body: some View {
        AutobiographyView { topic in
            store.messages.append(Message(role: "assistant",
                text: Autobiography.intro + "\n\n" + Autobiography.opener(topic)))
            store.saveMessages()
        }
    }
}

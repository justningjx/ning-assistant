import SwiftUI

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

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                ScrollViewReader { proxy in
                    ScrollView {
                        LazyVStack(alignment: .leading, spacing: 12) {
                            if store.messages.isEmpty && !busy {
                                VStack(spacing: 12) {
                                    MascotView(size: 110)
                                    Text("我是小白").font(.title3.bold())
                                    Text("问我天气、时间，或者让我记住一件事。")
                                        .foregroundColor(.secondary).font(.subheadline)
                                }
                                .frame(maxWidth: .infinity).padding(.top, 60)
                            }
                            ForEach(store.messages) { m in bubble(m) }
                            if busy {
                                HStack(alignment: .top, spacing: 8) {
                                    MascotView(size: 34, working: true)
                                    VStack(alignment: .leading, spacing: 6) {
                                        if !status.isEmpty {
                                            Text(status).font(.caption).foregroundColor(.secondary)
                                                .padding(.horizontal, 10).padding(.vertical, 4)
                                                .background(Color.gray.opacity(0.12)).clipShape(Capsule())
                                        }
                                        if !streamingText.isEmpty {
                                            Text(streamingText)
                                                .padding(12)
                                                .background(Color.gray.opacity(0.12))
                                                .clipShape(RoundedRectangle(cornerRadius: 18))
                                        }
                                    }
                                    Spacer()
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
                inputBar
            }
            .navigationTitle("小白")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button {
                        voice.onFinalText = { text in send(text) }
                        if voice.listening { voice.stopListening() } else { voice.startListening() }
                    } label: {
                        Image(systemName: voice.listening ? "stop.circle.fill" : "phone")
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func bubble(_ m: Message) -> some View {
        if m.role == "user" {
            HStack {
                Spacer()
                Text(m.text).padding(12)
                    .background(Color.gray.opacity(0.18))
                    .clipShape(RoundedRectangle(cornerRadius: 18))
            }
        } else {
            HStack(alignment: .top, spacing: 8) {
                MascotView(size: 34)
                Text(m.text).padding(12)
                    .background(Color.gray.opacity(0.10))
                    .clipShape(RoundedRectangle(cornerRadius: 18))
                    .onTapGesture { voice.speak(m.text) }
                Spacer()
            }
        }
    }

    private var inputBar: some View {
        HStack(spacing: 10) {
            Button {
                voice.onFinalText = { text in input = text }
                if voice.listening { voice.stopListening() } else { voice.startListening() }
            } label: {
                Image(systemName: voice.listening ? "mic.fill" : "mic")
                    .foregroundColor(voice.listening ? .red : .primary)
            }
            TextField(voice.listening ? "正在听…\(voice.partialText)" : "跟小白说点什么", text: $input, axis: .vertical)
                .lineLimit(1...4)
                .padding(.horizontal, 14).padding(.vertical, 10)
                .background(Color.gray.opacity(0.10)).clipShape(Capsule())
            Button {
                send(input)
                input = ""
            } label: {
                Image(systemName: "arrow.up.circle.fill").font(.title2)
            }
            .disabled(busy || input.trimmingCharacters(in: .whitespaces).isEmpty)
        }
        .padding(.horizontal).padding(.vertical, 8)
    }

    private func send(_ raw: String) {
        let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty, !busy else { return }
        store.messages.append(Message(role: "user", text: text))
        store.saveMessages()
        busy = true
        status = "小白在想"
        streamingText = ""
        Task { @MainActor in
            var history = store.messages
            var final = ""
            for _ in 0..<3 {   // 工具循环最多 3 轮
                do {
                    let reply = try await ChatClient.stream(store: store, history: history) { delta in
                        streamingText = delta
                    }
                    if let call = ToolParser.parse(reply) {
                        status = Tools.statusText(call)
                        streamingText = ""
                        let result = await Tools.run(call, store: store)
                        history.append(Message(role: "assistant", text: "（已查到：\(result)）请用大白话告诉用户。"))
                        continue
                    }
                    final = TextGuard.clean(reply)
                    break
                } catch {
                    final = (error as? ChatClient.ClientError)?.errorDescription ?? "网络好像断了，稍后再试。"
                    break
                }
            }
            if final.isEmpty { final = "我查到了，但没组织好语言，你再问一次试试。" }
            store.messages.append(Message(role: "assistant", text: final))
            store.saveMessages()
            busy = false
            status = ""
            streamingText = ""
        }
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

// MARK: - 设置 / 模型配置
struct SettingsView: View {
    @EnvironmentObject var store: Store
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
                    LabeledContent("版本", value: "0.4.9 iOS")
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

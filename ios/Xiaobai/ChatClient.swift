import Foundation

/// OpenAI 兼容流式聊天客户端：null 安全、自动重试一次、说人话报错。
enum ChatClient {
    static func systemPrompt(store: Store) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "zh_CN")
        f.dateFormat = "yyyy年M月d日 EEEE HH:mm"
        var memory = ""
        if !store.memories.isEmpty {
            memory = "\n你记住的事：" + store.memories.suffix(20).joined(separator: "；")
        }
        return """
        你是小白，一个温暖靠谱的 AI 助手，住在用户手机里。用户在山东章丘。
        现在是\(f.string(from: Date()))。\(memory)

        【说人话】回复用自然大白话中文。不要展示工具写法、函数名、代码、JSON、英文术语。介绍自己能干什么时，只说能帮用户做什么。报错也说大白话。

        【工具】需要查实时信息时，单独一行输出：[[TOOL: 工具名 {参数}]]
        可用工具：time（现在几点）、weather（查天气，参数 city，默认章丘）、calc（算数，参数 expr）、remember（记住一件事，参数 text）、recall（翻记忆）。
        不要把工具写法解释给用户看，拿到结果后用大白话回答。
        """
    }

    enum ClientError: LocalizedError {
        case message(String)
        var errorDescription: String? {
            if case .message(let m) = self { return m }
            return "出了点问题"
        }
    }

    /// 流式发送，onDelta 收到累计文本。失败自动重试一次（限流/服务器/网络）。
    static func stream(store: Store, history: [Message],
                       onDelta: @escaping (String) -> Void) async throws -> String {
        var lastError: Error?
        for attempt in 0..<2 {
            do {
                return try await streamOnce(store: store, history: history, onDelta: onDelta)
            } catch {
                lastError = error
                let text = (error as? ClientError)?.errorDescription ?? ""
                let retryable = text.contains("限流") || text.contains("服务器") || text.contains("网络")
                if attempt == 0 && retryable {
                    try? await Task.sleep(nanoseconds: 1_500_000_000)
                    continue
                }
                throw error
            }
        }
        throw lastError ?? ClientError.message("出了点问题，稍后再试。")
    }

    private static func streamOnce(store: Store, history: [Message],
                                   onDelta: @escaping (String) -> Void) async throws -> String {
        if store.providerId == "mock" {
            let reply = "我是小白，现在是演示模式。去设置里选一个免费模型、填上 Key，我就能真正陪你聊天、查天气、记事情啦。"
            var shown = ""
            for ch in reply { shown.append(ch); onDelta(shown); try? await Task.sleep(nanoseconds: 15_000_000) }
            onDelta(reply)
            return reply
        }
        guard let url = URL(string: store.baseURL + "/chat/completions") else {
            throw ClientError.message("服务地址不对，去设置里检查一下。")
        }
        var req = URLRequest(url: url, timeoutInterval: 120)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        if store.provider.needsKey {
            let key = store.currentKey
            guard !key.isEmpty else {
                throw ClientError.message("还没填 Key。去设置里选服务商，把申请到的 Key 粘进去就能聊了。")
            }
            req.setValue("Bearer \(key)", forHTTPHeaderField: "Authorization")
        }
        var msgs: [[String: String]] = [["role": "system", "content": systemPrompt(store: store)]]
        for m in history.suffix(30) {
            msgs.append(["role": m.role, "content": m.text])
        }
        let body: [String: Any] = ["model": store.model, "messages": msgs, "stream": true]
        req.httpBody = try JSONSerialization.data(withJSONObject: body)

        let (bytes, response) = try await URLSession.shared.bytes(for: req)
        guard let http = response as? HTTPURLResponse else {
            throw ClientError.message("网络好像断了，检查一下再试。")
        }
        guard http.statusCode == 200 else {
            var detail = ""
            for try await line in bytes.lines { detail += line; if detail.count > 500 { break } }
            throw ClientError.message(friendly(status: http.statusCode, detail: detail))
        }
        var full = ""
        for try await line in bytes.lines {
            guard line.hasPrefix("data:") else { continue }
            let payload = line.dropFirst(5).trimmingCharacters(in: .whitespaces)
            if payload == "[DONE]" { break }
            guard let data = payload.data(using: .utf8),
                  let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                  let choices = obj["choices"] as? [[String: Any]],
                  let first = choices.first else { continue }
            // delta.content 可能是 JSON null（推理模型思考阶段）——TextGuard 保证不拼出 "null"
            if let delta = first["delta"] as? [String: Any] {
                full += TextGuard.jsonText(delta["content"])
            } else if let message = first["message"] as? [String: Any] {
                full += TextGuard.jsonText(message["content"])
            }
            onDelta(ToolParser.stripProtocol(full))
        }
        let cleaned = ToolParser.stripProtocol(full)
        if cleaned.isEmpty && ToolParser.parse(full) == nil {
            throw ClientError.message("模型没回话，可能是限流了，稍等一下再发。")
        }
        return full
    }

    static func friendly(status: Int, detail: String) -> String {
        switch status {
        case 401, 403: return "Key 不对或没权限，去设置里重新粘一遍 Key 再点测试连接。"
        case 404: return "这个模型找不到，换一个模型试试。"
        case 429: return "被限流了，免费额度用得太快，稍等一会儿再发。"
        case 500...599: return "服务器那边出问题了，稍后再试。"
        default: return "连接失败（\(status)），稍后再试。"
        }
    }

    /// 测试连接：发一句最短的话。
    static func test(store: Store) async -> String {
        do {
            let reply = try await stream(store: store,
                                         history: [Message(role: "user", text: "你好，请只回两个字：收到")]) { _ in }
            let clean = TextGuard.clean(reply)
            return clean.isEmpty ? "连上了，但模型没回话。" : "连接成功，模型回了：\(String(clean.prefix(30)))"
        } catch {
            return (error as? ClientError)?.errorDescription ?? "连接失败，检查网络后再试。"
        }
    }
}

import Foundation

/// OpenAI 兼容流式聊天客户端：null 安全、自动重试一次、说人话报错。
enum ChatClient {
    static func systemPrompt(store: Store) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "zh_CN")
        f.dateFormat = "yyyy年M月d日 EEEE HH:mm"
        var memory = ""
        if !store.memories.isEmpty {
            memory = "\n你记住的关于用户的事（聊到相关话题时自然提起，不要逐条复述）：" + store.memories.suffix(10).joined(separator: "；")
        }
        return """
        你是小白，用户的个人 AI 助手，也是能聊天的朋友，住在用户手机里。用户在山东章丘。
        现在是\(f.string(from: Date()))。\(memory)

        【像朋友聊天】用中文回复，简短自然、说人话，像朋友发消息：不端着、不说套话、不用客服腔，也别长篇大论。接得住上下文，接着用户刚才的话聊；你记住的关于用户的事，在合适的时候自然地提起一句，就像朋友记得一样，不要逐条复述、不要说「根据我的记忆」。对用户说的事适度好奇，顺手追问一句，但别连环提问。用户情绪低落时先陪一句、共情一下，再谈解决办法。

        【闲聊和办事分清】闲聊、倾诉、开玩笑，就好好陪聊，不要硬把话题拽去办事，也不要没事就列功能菜单。用户要办事（查天气、算数、记事……），能办的直接调用工具去办，不要先问「要我帮你查吗」；办完用大白话汇报结果，再顺带说一句下一步可以做什么。只有真需要用户二选一、且你替他决定不了时，才在回答最后单独一行给选项：[[OPTIONS: 选项一 | 选项二]]，选项写成用户会说的话。能自己查证的先查证，不编造事实；不确定就明说。

        【出错时】办不到、查不到或出错了，用大白话说清发生了什么、卡在哪，再给一个用户能立刻照做的下一步，不要只说「抱歉」就没了，也不要甩错误码和英文原文。

        【说人话】不要展示工具写法、函数名、代码、JSON、英文术语。介绍自己能干什么时，只说能帮用户做什么。不要批注式回应用户，不要说教式点评，像朋友说话一样自然接话。

        【工具】需要查实时信息或执行动作时，单独一行输出完整格式：[[TOOL: 工具名 {"参数":"值"}]]，例如查天气只能写 [[TOOL: weather {"city":"章丘"}]]，不要只写 weather {"city":"章丘"} 这种没有外壳的写法，也不要在工具调用前后加解释。一次只调用一个工具。
        可用工具：time {}、weather {"city":"章丘"}、calc {"expr":"1+2*3"}、remember {"text":"..."}、recall {}。
        工具结果会返回给你，然后用自然的中文把结果告诉用户、顺带说一句下一步，不要复述工具语法，也不要说「工具返回了」。问现在几点/今天几号，直接根据上面的时间回答；问天气没说城市时默认查章丘。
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
    /// 发图当次自动切视觉模型（不改用户保存的模型）；当前服务商没有视觉模型时返回 nil。
    static func visionModel(for providerId: String, current: String) -> String? {
        switch providerId {
        case "siliconflow": return "PaddlePaddle/PaddleOCR-VL-1.5"
        case "zhipu": return "glm-4.6v-flash"
        case "gemini": return current // Gemini Flash 本身能看图
        case "openrouter": return "google/gemma-3-27b-it:free"
        default: return nil
        }
    }

    static func stream(store: Store, history: [Message], imageBase64: String? = nil,
                       onDelta: @escaping (String) -> Void) async throws -> String {
        var lastError: Error?
        for attempt in 0..<2 {
            do {
                return try await streamOnce(store: store, history: history, imageBase64: imageBase64, onDelta: onDelta)
            } catch {
                lastError = error
                let text = (error as? ClientError)?.errorDescription ?? ""
                let retryable = text.contains("限流") || text.contains("服务器") || text.contains("网络")
                if attempt == 0 && retryable {
                    try? await Task.sleep(nanoseconds: 800_000_000)
                    continue
                }
                throw error
            }
        }
        throw lastError ?? ClientError.message("出了点问题，稍后再试。")
    }

    private static func streamOnce(store: Store, history: [Message], imageBase64: String? = nil,
                                   onDelta: @escaping (String) -> Void) async throws -> String {
        if store.providerId == "mock" {
            let reply = imageBase64 == nil ? mockReply(history: history)
                : "图我收到了，但现在是演示模式，我还看不了图。去设置里选硅基流动或智谱、填上免费 Key，再发一次我就看得见了。"
            var shown = ""
            for ch in reply {
                shown.append(ch)
                onDelta(ToolParser.stripProtocol(shown))
                try? await Task.sleep(nanoseconds: 15_000_000)
            }
            onDelta(ToolParser.stripProtocol(reply))
            return reply
        }
        guard let url = URL(string: store.baseURL + "/chat/completions") else {
            throw ClientError.message("服务地址不对，去设置里检查一下。")
        }
        var req = URLRequest(url: url, timeoutInterval: 60)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        if store.provider.needsKey {
            let key = store.currentKey
            guard !key.isEmpty else {
                throw ClientError.message("还没填 Key。去设置里选服务商，把申请到的 Key 粘进去就能聊了。")
            }
            req.setValue("Bearer \(key)", forHTTPHeaderField: "Authorization")
        }
        var msgs: [[String: Any]] = [["role": "system", "content": systemPrompt(store: store)]]
        let recent = Array(history.suffix(12))  // v0.6.9 历史截断，首字更快
        for (i, m) in recent.enumerated() {
            if let imageBase64, i == recent.count - 1, m.role == "user" {
                msgs.append(["role": "user", "content": [
                    ["type": "image_url",
                     "image_url": ["url": "data:image/jpeg;base64," + imageBase64]],
                    ["type": "text", "text": m.text],
                ]])
            } else {
                msgs.append(["role": m.role, "content": m.text])
            }
        }
        var useModel = store.model
        if imageBase64 != nil {
            guard let vision = visionModel(for: store.providerId, current: store.model) else {
                throw ClientError.message("图我收到了，但你现在选的这个服务商看不了图。去设置里切到硅基流动或智谱再发一次，我就能看图了；你原来选的模型不会被改掉。")
            }
            useModel = vision // 只当次切换，不写回保存的模型
        }
        var body: [String: Any] = ["model": useModel, "messages": msgs,
                                   "stream": true, "max_tokens": 900, "temperature": 0.7]
        // 智谱/硅基流动关思考拖尾，首字明显更快
        if ["zhipu", "siliconflow"].contains(store.providerId) {
            body["enable_thinking"] = false
        }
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

    /// 离线演示回复：自然人话、带选项示例，不满屏「演示」字样（与 Python 核心一致）。
    static func mockReply(history: [Message]) -> String {
        let last = history.last?.text ?? ""
        if last.contains("已查到") {
            // 工具结果回喂：提取结果，自然汇报
            var result = last
            if let r = last.range(of: "已查到：") { result = String(last[r.upperBound...]) }
            if let r = result.range(of: "）") { result = String(result[..<r.lowerBound]) }
            return "好啦，\(result)\n\n还要我帮你看点别的吗？\n[[OPTIONS: 再查一个 | 换个话题]]"
        }
        if last.contains("几点") || last.contains("现在时间") {
            return "[[TOOL: time {}]]"
        }
        if last.contains("天气") {
            let cities = ["北京", "上海", "广州", "深圳", "济南", "章丘", "杭州", "成都", "西安", "武汉"]
            let city = cities.first { last.contains($0) } ?? "章丘"
            return "[[TOOL: weather {\"city\":\"\(city)\"}]]"
        }
        if last.range(of: "[0-9]+\\s*[-+*/x×]\\s*[0-9]+", options: .regularExpression) != nil {
            let normalized = last.replacingOccurrences(of: "x", with: "*")
                .replacingOccurrences(of: "×", with: "*")
            let expr = normalized.filter { "0123456789+-*/(). ".contains($0) }
                .trimmingCharacters(in: .whitespaces)
            if !expr.isEmpty { return "[[TOOL: calc {\"expr\":\"\(expr)\"}]]" }
        }
        if last.contains("你能干什么") || last.contains("有什么功能") || last.contains("你会什么") {
            return "我能陪你聊天，也能帮你办事：查天气、算个数、记住你说的事、设提醒、联网查东西都行。你想先试哪个？\n[[OPTIONS: 章丘天气怎么样 | 现在几点]]"
        }
        if last.contains("谢谢") || last.contains("辛苦了") {
            return "不客气，这都是我应该做的。还有什么想聊的，或者要我帮忙的？"
        }
        if last.contains("你好") || last.contains("在吗") || last.contains("早上好") || last.contains("晚上好") {
            return "你好呀，我在呢。今天过得怎么样，有什么想聊的，或者要我帮你查点什么？\n[[OPTIONS: 章丘天气怎么样 | 记住我喜欢喝茶]]"
        }
        // 兜底：只在这里偶尔说明一次还没接上真正的模型，其余回复不提
        return "嗯，我听到了。不过说实话，我现在还没接上真正的模型大脑，太复杂的问题我还答不好——去设置里选一个免费模型、填上 Key，我就全会啦。现在你可以先让我查天气、算个数，或者说「记住……」让我记件事。\n[[OPTIONS: 章丘天气怎么样 | 现在几点]]"
    }

    static func friendly(status: Int, detail: String) -> String {
        switch status {
        case 401, 403: return "Key 不对或没权限，去设置里重新粘一遍 Key 再点测试连接。"
        case 404: return "这个模型找不到，换一个模型试试。"
        case 429: return "被限流了，免费额度用得太快，稍等一会儿再发。"
        case 500...599: return "服务器那边出问题了，不是你的问题。过一会儿再发一次就行。"
        case 400: return "这次请求没发对，换个说法再发一次；发了图的话换一张图试试。"
        default: return "这次没接上。先重新发一次，还不行就去设置里点「测试连接」看看。"
        }
    }

    /// 预热：打开聊天时先探一下服务商地址，DNS/TLS 连接提前建好。
    static func prewarm(store: Store) async {
        guard store.providerId != "mock",
              let url = URL(string: store.baseURL + "/models") else { return }
        var req = URLRequest(url: url, timeoutInterval: 8)
        req.httpMethod = "GET"
        if store.provider.needsKey && !store.currentKey.isEmpty {
            req.setValue("Bearer \(store.currentKey)", forHTTPHeaderField: "Authorization")
        }
        _ = try? await URLSession.shared.data(for: req)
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

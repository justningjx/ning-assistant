import Foundation
import AVFoundation
import Speech

/// 小白的声音选项：同一系统中文嗓音，用音调/语速区分风格。试听不等于启用。
struct VoiceOption: Identifiable {
    let id: String
    let name: String
    let desc: String
    let pitch: Float
    let rate: Float

    static let all: [VoiceOption] = [
        VoiceOption(id: "warm", name: "温暖", desc: "像朋友聊天，亲切自然", pitch: 1.15, rate: 0.50),
        VoiceOption(id: "bright", name: "清亮", desc: "明快一点，精神头足", pitch: 1.30, rate: 0.54),
        VoiceOption(id: "calm", name: "沉稳", desc: "慢一点，听着踏实", pitch: 0.85, rate: 0.46),
    ]
    static func byId(_ id: String) -> VoiceOption {
        all.first { $0.id == id } ?? all[0]
    }
}

/// 语音：中文朗读（AVSpeechSynthesizer）+ 语音识别（SFSpeechRecognizer，系统支持时）。
final class Voice: NSObject, ObservableObject, AVSpeechSynthesizerDelegate {
    @Published var speaking = false
    @Published var listening = false
    @Published var partialText = ""
    /// 已启用的声音（落盘保存；试听不会改它）
    @Published var selectedVoiceId = "warm"

    private let synthesizer = AVSpeechSynthesizer()
    private let recognizer = SFSpeechRecognizer(locale: Locale(identifier: "zh-CN"))
    private var audioEngine: AVAudioEngine?
    private var recognitionTask: SFSpeechRecognitionTask?
    var onFinalText: ((String) -> Void)?

    override init() {
        super.init()
        synthesizer.delegate = self
        selectedVoiceId = UserDefaults.standard.string(forKey: "voiceOptionId") ?? "warm"
    }

    var currentOption: VoiceOption {
        // 现读落盘值：设置页改了声音，聊天页的 Voice 实例也能立刻用上
        VoiceOption.byId(UserDefaults.standard.string(forKey: "voiceOptionId") ?? selectedVoiceId)
    }

    /// 试听：只播一句示例，不改变已启用的声音。
    func preview(_ option: VoiceOption) {
        speak("你好呀，我是小白，以后就用这个声音陪你聊天啦。", option: option)
    }

    /// 启用：点「使用这个声音」才调用，保存选择，之后朗读都用它。
    func apply(_ option: VoiceOption) {
        selectedVoiceId = option.id
        UserDefaults.standard.set(option.id, forKey: "voiceOptionId")
    }

    func speak(_ text: String) {
        speak(text, option: currentOption)
    }

    /// v0.7.0 通话逐句早播：排队朗读不打断前一句，流式出分句就先开口。
    func speakQueued(_ text: String) {
        let clean = TextGuard.clean(text)
        guard !clean.isEmpty else { return }
        let utterance = AVSpeechUtterance(string: clean)
        utterance.voice = AVSpeechSynthesisVoice(language: "zh-CN")
        utterance.pitchMultiplier = currentOption.pitch
        utterance.rate = currentOption.rate
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .default)
        try? AVAudioSession.sharedInstance().setActive(true)
        speaking = true
        synthesizer.speak(utterance)
    }

    private func speak(_ text: String, option: VoiceOption) {
        let clean = TextGuard.clean(text)
        guard !clean.isEmpty else { return }
        stopSpeaking()
        let utterance = AVSpeechUtterance(string: clean)
        utterance.voice = AVSpeechSynthesisVoice(language: "zh-CN")
        utterance.pitchMultiplier = option.pitch
        utterance.rate = option.rate
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .default)
        try? AVAudioSession.sharedInstance().setActive(true)
        speaking = true
        synthesizer.speak(utterance)
    }

    func stopSpeaking() {
        if synthesizer.isSpeaking { synthesizer.stopSpeaking(at: .immediate) }
        speaking = false
    }

    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        DispatchQueue.main.async { self.speaking = false }
    }

    /// 开始听写；识别结果实时回调 partialText，停顿时回调 onFinalText。
    func startListening() {
        SFSpeechRecognizer.requestAuthorization { [weak self] status in
            guard status == .authorized else { return }
            DispatchQueue.main.async { self?.beginRecognition() }
        }
    }

    private func beginRecognition() {
        guard let recognizer, recognizer.isAvailable else { return }
        stopSpeaking()
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.record, mode: .measurement)
        try? session.setActive(true, options: .notifyOthersOnDeactivation)

        let request = SFSpeechAudioBufferRecognitionRequest()
        request.shouldReportPartialResults = true
        let engine = AVAudioEngine()
        let input = engine.inputNode
        let format = input.outputFormat(forBus: 0)
        input.installTap(onBus: 0, bufferSize: 1024, format: format) { buffer, _ in
            request.append(buffer)
        }
        engine.prepare()
        do { try engine.start() } catch { return }
        audioEngine = engine
        listening = true
        partialText = ""
        recognitionTask = recognizer.recognitionTask(with: request) { [weak self] result, error in
            guard let self else { return }
            if let result {
                DispatchQueue.main.async { self.partialText = result.bestTranscription.formattedString }
                if result.isFinal {
                    let text = result.bestTranscription.formattedString
                    DispatchQueue.main.async {
                        self.stopListening()
                        if !text.isEmpty { self.onFinalText?(text) }
                    }
                }
            }
            if error != nil {
                DispatchQueue.main.async { self.stopListening() }
            }
        }
    }

    func stopListening() {
        recognitionTask?.cancel()
        recognitionTask = nil
        audioEngine?.inputNode.removeTap(onBus: 0)
        audioEngine?.stop()
        audioEngine = nil
        listening = false
    }
}

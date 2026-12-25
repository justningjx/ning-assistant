import { textToSpeech, speechRecognizer } from '@kit.CoreSpeechKit';
import { hilog } from '@kit.PerformanceAnalysisKit';

/**
 * 语音：鸿蒙系统语音引擎优先（与安卓「自带引擎优先」同一原则）。
 * TTS 用 CoreSpeechKit 系统合成；识别用系统 speechRecognizer。
 * 说明：此文件按 HarmonyOS NEXT CoreSpeechKit 公开 API 编写，未经真机验证；
 * 引擎不可用时静默降级为文字聊天并在界面提示，不假装能说话。
 */
export class VoiceSpeaker {
  private engine: textToSpeech.TextToSpeechEngine | null = null;
  private requestId: number = 0;
  available: boolean = false;
  async init(): Promise<boolean> {
    try {
      const extra: Record<string, Object> = { 'locate': 'CN', 'language': 'zh-CN', 'person': 0 };
      this.engine = await textToSpeech.createEngine({
        language: 'zh-CN', person: 0, online: 1, extraParams: extra
      });
      this.available = true;
      return true;
    } catch (e) {
      hilog.warn(0x0000, 'Xiaobai', 'TTS engine unavailable');
      this.available = false;
      return false;
    }
  }
  private pending: number = 0;
  private queueDone: (() => void) | null = null;
  /** v0.7.0 通话逐句早播：分句排队朗读，全部说完才回调（再恢复聆听）。 */
  speakQueued(text: string, onAllDone: () => void): void {
    this.queueDone = onAllDone;
    this.pending++;
    this.speak(text, () => {
      this.pending--;
      if (this.pending <= 0 && this.queueDone) { const cb = this.queueDone; this.queueDone = null; cb(); }
    });
  }
  speak(text: string, onDone: () => void): void {
    if (!this.engine) { onDone(); return; }
    const clean: string = text.replace(/[*#`>\[\]]/g, '').trim();
    if (clean.length === 0) { onDone(); return; }
    this.requestId++;
    const id: string = `${this.requestId}`;
    try {
      this.engine.speak({
        text: clean, requestId: id,
        onComplete: (requestId: string, response: textToSpeech.SpeakResponse) => { onDone(); },
        onError: (requestId: string, errorCode: number, errorMessage: string) => { onDone(); }
      });
    } catch (e) { onDone(); }
  }
  stop(): void {
    if (this.engine) { try { this.engine.stop(); } catch (e) { /* ignore */ } }
  }
}
export const speaker: VoiceSpeaker = new VoiceSpeaker();

/** 系统语音识别一轮：成功回调文本，失败回调空串（界面降级提示打字）。 */
export async function recognizeOnce(onText: (text: string) => void): Promise<void> {
  let engine: speechRecognizer.SpeechRecognitionEngine | null = null;
  try {
    engine = await speechRecognizer.createEngine({
      language: 'zh-CN', online: 1,
      extraParams: { 'recognitionMode': 0, 'vadBegin': 1000, 'vadEnd': 800 }
    });
    engine.setListener({
      onStart: (sessionId: string, eventMessage: string) => {},
      onEvent: (sessionId: string, eventCode: number, eventMessage: string) => {},
      onResult: (sessionId: string, result: speechRecognizer.SpeechRecognitionResult) => {
        if (result.isFinal) { onText(result.result ?? ''); }
      },
      onComplete: (sessionId: string, eventMessage: string) => {},
      onError: (sessionId: string, errorCode: number, errorMessage: string) => { onText(''); }
    });
    engine.startListening({
      sessionId: `${Date.now()}`, audioInfo: { audioType: 'pcm', sampleRate: 16000, soundChannel: 1, sampleBit: 16 }
    });
  } catch (e) {
    hilog.warn(0x0000, 'Xiaobai', 'ASR unavailable');
    onText('');
  }
}

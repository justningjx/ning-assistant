import { http } from '@kit.NetworkKit';
import { common } from '@kit.AbilityKit';
import { Provider } from './Providers';
import { jsonText, guardOutput } from './JsonText';
import { parseTool, stripToolSyntax, looksLikeToolCall, parseOptions, ToolCall } from './ToolParse';
import { systemPrompt } from './Persona';
import { runTool, toolStepLabel, OpenLinkFn, localBrainReply } from './Tools';
import { store } from './Store';

export interface ChatMessage { role: string; content: string; }
export interface ChatResult { reply: string; options: string[]; }
export type StepFn = (label: string) => void;
export type DeltaFn = (partial: string) => void;

/**
 * OpenAI 兼容流式聊天 + 工具循环（与安卓 ChatClient 对齐）：
 * SSE 流式、delta.content 为 JSON null 时安全跳过（防 null 刷屏）、
 * 宽容工具解析永不泄漏、停止 = 断连接 + 代次失效防重试、演示模式离线人话回复。
 */
export class ChatClient {
  private req: http.HttpRequest | null = null;
  private generation: number = 0;
  private providerId: string = '';
  cancelActive(): void {
    this.generation++;
    if (this.req) { try { this.req.destroy(); } catch (e) { /* 已断开 */ } this.req = null; }
  }
  /** 预热：打开聊天时先探一下服务商地址，DNS/TLS 连接提前建好，首字更快。 */
  async prewarm(provider: Provider, baseOverride: string, apiKey: string): Promise<void> {
    if (provider.id === 'mock') { return; }
    const base: string = (baseOverride.length > 0 ? baseOverride : provider.base)
      .replace(/\/$/, '');
    const req: http.HttpRequest = http.createHttp();
    try {
      await req.request(`${base}/models`, {
        method: http.RequestMethod.GET, connectTimeout: 8000, readTimeout: 8000,
        header: { 'Authorization': `Bearer ${apiKey}` }
      });
    } catch (e) { /* 预热失败忽略，正式请求照常 */ } finally { req.destroy(); }
  }
  async chat(provider: Provider, model: string, apiKey: string, baseOverride: string,
             history: ChatMessage[], openLink: OpenLinkFn,
             onStep: StepFn, onDelta: DeltaFn,
             context: common.UIAbilityContext | null = null): Promise<ChatResult> {
    const gen: number = this.generation;
    this.providerId = provider.id;
    // v0.6.9 本机小脑：短句明确意图本地直答（问候/时间/计算/换算/提醒/
    // 笔记/记忆/目标/生日/天气缓存），匹配不上返回空走云端，防误答。
    const lastMsg: ChatMessage | null =
      history.length > 0 ? history[history.length - 1] : null;
    if (lastMsg && lastMsg.role === 'user') {
      const local: string = await localBrainReply(lastMsg.content, context);
      if (local.length > 0) { return { reply: local, options: [] }; }
    }
    if (provider.id === 'mock') {
      return this.demoReply(history, openLink, onStep, onDelta, gen);
    }
    if (provider.needsKey && apiKey.length === 0) {
      return { reply: `还没填${provider.name}的 Key。去「设置 → 模型配置」填上免费申请的 Key 就能聊了，` +
        '或者先切到演示模式体验一下。', options: ['去填 Key', '先用演示模式'] };
    }
    const base: string = (baseOverride.length > 0 ? baseOverride : provider.base).replace(/\/$/, '');
    // v0.6.9 历史截断 12 条 + 短提示，首字更快
    const msgs: ChatMessage[] = [{ role: 'system', content: systemPrompt(store.memoryFacts()) }]
      .concat(history.slice(-12));
    for (let step: number = 0; step < 4; step++) {
      onStep(step === 0 ? '正在思考' : '正在整理结果');
      let out: string = '';
      try {
        out = await this.streamOnce(base, model, apiKey, msgs, gen,
          (partial: string) => { onDelta(stripToolSyntax(partial)); });
      } catch (e) {
        if (gen !== this.generation) { return { reply: '已停止。', options: [] }; }
        return { reply: this.friendlyError(e as Error), options: ['再试一次', '换个模型'] };
      }
      if (gen !== this.generation) { return { reply: '已停止。', options: [] }; }
      const call: ToolCall | null = parseTool(out);
      if (!call) {
        if (looksLikeToolCall(out) && step < 3) {
          msgs.push({ role: 'assistant', content: out });
          msgs.push({ role: 'user', content: '刚才的工具调用格式不对，请按 [[TOOL: 工具名 {"参数":"值"}]] 完整格式重发，不要加解释。' });
          continue;
        }
        const options: string[] = parseOptions(out);
        const reply: string = guardOutput(stripToolSyntax(out));
        return { reply: reply.length > 0 ? reply : '我听到了，不过刚才没组织好语言，你再说一遍？', options: options };
      }
      onStep(toolStepLabel(call.name));
      const result: string = await runTool(call.name, call.argsJson, openLink);
      if (gen !== this.generation) { return { reply: '已停止。', options: [] }; }
      msgs.push({ role: 'assistant', content: out });
      msgs.push({ role: 'user', content: `【工具结果】${result}\n请用自然的中文把结果告诉用户，顺带说一句下一步，不要复述工具语法。` });
    }
    return { reply: '这事有点绕，我先停一下，你换个说法再让我试试。', options: [] };
  }
  private friendlyError(e: Error): string {
    const msg: string = e.message ?? '';
    if (msg.indexOf('401') >= 0) { return 'Key 好像不对，服务商不认。去设置里检查一下 Key 有没有复制全。'; }
    if (msg.indexOf('404') >= 0) { return '这个模型在服务商那边找不到，换一个模型试试。'; }
    if (msg.indexOf('429') >= 0) { return '免费额度被限流了，等一会儿再聊，或者换个服务商。'; }
    return '连不上模型，可能是网络问题。检查一下网络，再试一次。';
  }
  private streamOnce(base: string, model: string, apiKey: string, msgs: ChatMessage[],
                     gen: number, onDelta: DeltaFn): Promise<string> {
    return new Promise<string>((resolve: (v: string) => void, reject: (e: Error) => void) => {
      const req: http.HttpRequest = http.createHttp();
      this.req = req;
      let buffer: string = '';
      let full: string = '';
      let settled: boolean = false;
      const finish = (value: string): void => {
        if (settled) { return; } settled = true;
        try { req.destroy(); } catch (e) { /* ignore */ }
        if (this.req === req) { this.req = null; }
        resolve(value);
      };
      const fail = (err: Error): void => {
        if (settled) { return; } settled = true;
        try { req.destroy(); } catch (e) { /* ignore */ }
        if (this.req === req) { this.req = null; }
        reject(err);
      };
      req.on('dataReceive', (data: ArrayBuffer) => {
        if (gen !== this.generation) { fail(new Error('cancelled')); return; }
        buffer += this.decodeUtf8(data);
        let idx: number = buffer.indexOf('\n');
        while (idx >= 0) {
          const line: string = buffer.substring(0, idx).trim();
          buffer = buffer.substring(idx + 1);
          if (line.startsWith('data:')) {
            const payload: string = line.substring(5).trim();
            if (payload === '[DONE]') { finish(full); return; }
            try {
              const obj: ESObject = JSON.parse(payload) as ESObject;
              const choices: ESObject[] = (obj['choices'] ?? []) as ESObject[];
              if (choices.length > 0) {
                const delta: ESObject = (choices[0]['delta'] ?? {}) as ESObject;
                const piece: string = jsonText(delta['content'] as Object);
                if (piece.length > 0) { full += piece; onDelta(full); }
              }
            } catch (e) { /* 半截 JSON 等下一块 */ }
          }
          idx = buffer.indexOf('\n');
        }
      });
      req.on('dataEnd', () => { finish(full); });
      const payload: ESObject = {
        model: model, messages: msgs, stream: true, temperature: 0.7, max_tokens: 900
      };
      // 智谱/硅基流动关思考拖尾，首字明显更快
      if (this.providerId === 'zhipu' || this.providerId === 'siliconflow') {
        payload['enable_thinking'] = false;
      }
      const body: string = JSON.stringify(payload);
      req.requestInStream(`${base}/chat/completions`, {
        method: http.RequestMethod.POST,
        header: { 'Content-Type': 'application/json', 'Authorization': `Bearer ${apiKey}` },
        extraData: body, connectTimeout: 10000, readTimeout: 60000
      }).then((code: number) => {
        if (code >= 400) { fail(new Error(`HTTP ${code}`)); }
      }).catch((err: Error) => { fail(err); });
    });
  }
  private decodeUtf8(data: ArrayBuffer): string {
    const bytes: Uint8Array = new Uint8Array(data);
    let out: string = '';
    let i: number = 0;
    while (i < bytes.length) {
      const b: number = bytes[i];
      if (b < 0x80) { out += String.fromCharCode(b); i += 1; }
      else if (b >= 0xC0 && b < 0xE0 && i + 1 < bytes.length) {
        out += String.fromCharCode(((b & 0x1F) << 6) | (bytes[i + 1] & 0x3F)); i += 2;
      } else if (b >= 0xE0 && b < 0xF0 && i + 2 < bytes.length) {
        out += String.fromCharCode(((b & 0x0F) << 12) | ((bytes[i + 1] & 0x3F) << 6) | (bytes[i + 2] & 0x3F)); i += 3;
      } else if (i + 3 < bytes.length) {
        const cp: number = ((b & 0x07) << 18) | ((bytes[i + 1] & 0x3F) << 12) |
          ((bytes[i + 2] & 0x3F) << 6) | (bytes[i + 3] & 0x3F);
        const v: number = cp - 0x10000;
        out += String.fromCharCode(0xD800 + (v >> 10), 0xDC00 + (v & 0x3FF)); i += 4;
      } else { i += 1; }
    }
    return out;
  }
  /** 演示模式：离线人话回复 + 工具/选项示例（与安卓 v0.6.0 同步）。 */
  private async demoReply(history: ChatMessage[], openLink: OpenLinkFn,
                          onStep: StepFn, onDelta: DeltaFn, gen: number): Promise<ChatResult> {
    const last: string = history.length > 0 ? history[history.length - 1].content : '';
    const call: ToolCall | null = this.demoToolGuess(last);
    let reply: string = '';
    let options: string[] = [];
    if (call) {
      onStep(toolStepLabel(call.name));
      reply = await runTool(call.name, call.argsJson, openLink);
      options = ['再查点别的', '陪我聊聊天'];
    } else if (/你好|嗨|在吗/.test(last)) {
      reply = '在呢，我是小白。现在是演示模式，没连真模型也能陪你聊、帮你查天气算数。' +
        '想让我更聪明，去设置里填个免费 Key 就行。';
      options = ['查一下章丘天气', '你能干什么'];
    } else if (/能干什么|有什么功能|会什么/.test(last)) {
      reply = '我能陪你聊天、查天气、联网搜索、算数、记事、记住你说的话，' +
        '还能帮你打开微信淘宝这些 App。填上免费模型 Key 之后，聊天会更聪明。';
      options = ['查一下章丘天气', '记住我喜欢喝茶'];
    } else if (/谢谢/.test(last)) {
      reply = '不客气，应该的。还有什么想让我做的？';
    } else {
      reply = `听到了，你说的是「${last}」。演示模式下我脑子有限，` +
        '填个免费 Key 我就能好好接话了。要不先试试让我查天气或者算个数？';
      options = ['查一下章丘天气', '算一下 128*36'];
    }
    // 模拟流式打字
    let shown: string = '';
    for (const ch of reply) {
      if (gen !== this.generation) { return { reply: '已停止。', options: [] }; }
      shown += ch;
      onDelta(shown);
      await new Promise<void>((r: () => void) => { setTimeout(r, 12); });
    }
    return { reply: reply, options: options };
  }
  private demoToolGuess(text: string): ToolCall | null {
    if (/天气/.test(text)) {
      const m: RegExpExecArray | null = /([\u4e00-\u9fa5]{2,4})天气/.exec(text);
      return { name: 'weather', argsJson: JSON.stringify({ city: m ? m[1] : '章丘' }) };
    }
    if (/几点|时间|几号|星期/.test(text)) { return { name: 'time', argsJson: '{}' }; }
    const calc: RegExpExecArray | null = /(?:算一下|计算)?\s*([0-9+\-*/().%×÷\s]{3,})/.exec(text);
    if (calc && /[+\-*/×÷]/.test(calc[1])) {
      return { name: 'calc', argsJson: JSON.stringify({ expr: calc[1].trim() }) };
    }
    if (text.startsWith('记住')) {
      return { name: 'remember', argsJson: JSON.stringify({ text: text.substring(2).replace(/^[：:,，\s]+/, '') }) };
    }
    return null;
  }
}
export const chatClient: ChatClient = new ChatClient();

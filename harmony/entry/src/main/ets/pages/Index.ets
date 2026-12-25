import { common, Want } from '@kit.AbilityKit';
import { PROVIDERS, Provider, providerById } from '../common/Providers';
import { CONNECTORS, CONNECTOR_CATEGORIES, connectorsInCategory, ConnectorService } from '../common/Connectors';
import { store } from '../common/Store';
import { chatClient, ChatMessage, ChatResult } from '../common/ChatClient';
import { speaker, recognizeOnce } from '../common/Voice';
import { todayBirthdayGreeting, callAckFor } from '../common/Tools';
import { Mascot } from '../common/Mascot';
import { guardOutput } from '../common/JsonText';

/**
 * 小白鸿蒙版主界面（对齐安卓 v0.6.3 / Muse 现在的界面）：
 * 顶栏汉堡圆钮 + 中央头像名字胶囊 + 电话胶囊；浅蓝/浅灰大圆角气泡；
 * 三点打字气泡；白色浮动任务卡带「停止」；语音通话悬浮层（大圆头像+
 * 状态胶囊+右侧竖排挂断/静音/展开，不出转写字）；连接器 10 平台；
 * 设置：模型配置（选择即保存）+ 声音卡片（试听/使用分离）。
 */
interface UiMessage { role: string; content: string; options: string[]; }

@Entry
@Component
struct Index {
  @State messages: UiMessage[] = [];
  @State input: string = '';
  @State busy: boolean = false;
  @State stepLabel: string = '';
  @State streaming: string = '';
  @State tab: number = 0; // 0 聊天 1 连接器 2 设置
  @State providerId: string = 'zhipu';
  @State model: string = 'glm-4.7-flash';
  @State keyInput: string = '';
  @State savedKeyTail: string = '';
  @State callOn: boolean = false;
  @State callState: string = '聆听中';
  @State callExpanded: boolean = true;
  @State muted: boolean = false;
  @State voiceReady: boolean = false;
  @State soundChoice: string = '系统中文音色';
  @State soundUsing: string = '系统中文音色';
  private scroller: Scroller = new Scroller();

  async aboutToAppear(): Promise<void> {
    const ctx: common.UIAbilityContext = getContext(this) as common.UIAbilityContext;
    await store.init(ctx);
    this.providerId = store.providerId();
    this.model = store.model();
    this.refreshKeyTail();
    this.voiceReady = await speaker.init();
    // v0.6.9 生日当天主动问候 / 提前一天提醒（本机判断，每天一次）
    const greet: string = await todayBirthdayGreeting();
    if (greet.length > 0) {
      this.messages = this.messages.concat([
        { role: 'assistant', content: greet, options: [] }]);
    }
    // 云端预热：提前建好 DNS/TLS 连接，首字更快
    chatClient.prewarm(this.provider(), store.baseOverride(this.providerId),
      store.apiKey(this.providerId));
    if (this.messages.length === 0) {
      this.messages = [{
        role: 'assistant',
        content: '你好呀，我是小白。鸿蒙版刚装好，先陪你聊聊，或者让我查个天气、算个数都行。',
        options: ['查一下章丘天气', '你能干什么']
      }];
    }
  }
  refreshKeyTail(): void {
    const key: string = store.apiKey(this.providerId);
    this.savedKeyTail = key.length > 4 ? `已保存 ••••${key.substring(key.length - 4)}` :
      (key.length > 0 ? '已保存' : '未填写');
  }
  provider(): Provider { return providerById(this.providerId); }

  /** 打开连接器：先 Want 跳鸿蒙原生 App，失败打开官方网页（官方登录，会话本地）。 */
  async openLink(url: string, bundleName: string): Promise<boolean> {
    const ctx: common.UIAbilityContext = getContext(this) as common.UIAbilityContext;
    if (bundleName.length > 0) {
      try {
        const want: Want = { bundleName: bundleName, abilityName: 'EntryAbility' };
        await ctx.startAbility(want);
        return true;
      } catch (e) { /* 未装该 App，走网页 */ }
    }
    try {
      await ctx.openLink(url);
      return true;
    } catch (e) { return false; }
  }

  async send(textRaw: string): Promise<void> {
    const text: string = textRaw.trim();
    if (text.length === 0 || this.busy) { return; }
    this.input = '';
    const history: ChatMessage[] = this.messages.map((m: UiMessage) =>
      ({ role: m.role, content: m.content } as ChatMessage));
    history.push({ role: 'user', content: text });
    this.messages = this.messages.concat([{ role: 'user', content: text, options: [] }]);
    this.busy = true;
    this.streaming = '';
    this.stepLabel = '正在思考';
    let spokenPrefix: string = ''; // v0.7.0 通话逐句早播
    // v0.7.1 通话先应一句（本机预置不走大模型）再工作，结果随后汇报
    if (this.callOn && !this.muted) {
      const ack: string = callAckFor(text);
      if (ack.length > 0) { this.callState = '说话中'; speaker.speakQueued(ack, () => {}); }
    }
    this.scrollBottom();
    const result: ChatResult = await chatClient.chat(
      this.provider(), this.model, store.apiKey(this.providerId),
      store.baseOverride(this.providerId), history,
      (url: string, bundle: string) => this.openLink(url, bundle),
      (label: string) => { this.stepLabel = label; },
      (partial: string) => {
        this.streaming = guardOutput(partial); this.scrollBottom();
        if (this.callOn && !this.muted && this.streaming.startsWith(spokenPrefix)) {
          const rest: string = this.streaming.substring(spokenPrefix.length);
          let cut: number = -1;
          for (let i = 0; i < rest.length; i++) {
            const ch: string = rest.charAt(i);
            if (ch === '。' || ch === '！' || ch === '？' || ch === '\n') { cut = i; }
          }
          if (cut < 0 && spokenPrefix.length === 0 && rest.length >= 12) {
            for (let i = 8; i < rest.length; i++) {
              const ch: string = rest.charAt(i);
              if (ch === '，' || ch === '、' || ch === '；' || ch === '：') { cut = i; }
            }
          }
          if (cut >= 0) {
            const clause: string = rest.substring(0, cut + 1);
            spokenPrefix += clause;
            this.callState = '说话中';
            speaker.speakQueued(clause, () => {});
          }
        }
      },
      getContext(this) as common.UIAbilityContext);
    this.busy = false;
    this.streaming = '';
    this.stepLabel = '';
    this.messages = this.messages.concat([
      { role: 'assistant', content: result.reply, options: result.options }]);
    this.scrollBottom();
    if (this.callOn && !this.muted) {
      this.callState = '说话中';
      const rest: string = result.reply.startsWith(spokenPrefix)
        ? result.reply.substring(spokenPrefix.length)
        : (spokenPrefix.length === 0 ? result.reply : '');
      speaker.speakQueued(rest.length > 0 ? rest : '。', () => {
        if (this.callOn) { this.callState = '聆听中'; this.listenOnce(); }
      });
    }
  }
  stopTask(): void {
    chatClient.cancelActive();
    speaker.stop();
    this.busy = false;
    this.stepLabel = '';
    if (this.streaming.length > 0) {
      this.messages = this.messages.concat([
        { role: 'assistant', content: this.streaming, options: [] }]);
      this.streaming = '';
    }
  }
  scrollBottom(): void {
    setTimeout(() => { this.scroller.scrollEdge(Edge.Bottom); }, 60);
  }

  // ---------- 语音通话悬浮层 ----------
  startCall(): void {
    this.callOn = true;
    this.callExpanded = true;
    this.muted = false;
    this.callState = '说话中';
    speaker.speak('你好呀，我是小白，你说吧，我听着呢。', () => {
      if (this.callOn) { this.callState = '聆听中'; this.listenOnce(); }
    });
  }
  endCall(): void {
    this.callOn = false;
    speaker.stop();
    chatClient.cancelActive();
    this.busy = false;
    this.stepLabel = '';
  }
  listenOnce(): void {
    if (!this.callOn || this.muted) { return; }
    this.callState = '聆听中';
    recognizeOnce((text: string) => {
      if (!this.callOn) { return; }
      if (text.trim().length > 0) {
        this.callState = '思考中';
        this.send(text);
      } else {
        // 没听清：不出转写字，只更新状态，稍等再听
        this.callState = '聆听中';
        setTimeout(() => { this.listenOnce(); }, 1200);
      }
    });
  }

  build() {
    Stack({ alignContent: Alignment.Top }) {
      Column() {
        this.TopBar()
        if (this.tab === 3) { this.ActivityPage() }
        else if (this.tab === 0) { this.ChatPage() }
        else if (this.tab === 1) { this.ConnectorsPage() }
        else { this.SettingsPage() }
        this.BottomTabs()
      }.width('100%').height('100%').backgroundColor('#FFFFFF')
      // 白色浮动任务卡（任务名+当前步骤+停止）
      if (this.busy) {
        Row() {
          Column() {
            Text('小白').fontSize(15).fontWeight(FontWeight.Bold).fontColor('#111111')
            Text(this.stepLabel.length > 0 ? this.stepLabel : '正在思考')
              .fontSize(13).fontColor('#777777')
          }.alignItems(HorizontalAlign.Start)
          Blank()
          Button('停止').fontSize(14).fontColor('#111111')
            .backgroundColor('#F1F1F3').borderRadius(16).height(36)
            .onClick(() => { this.stopTask(); })
        }
        .width('92%').padding(12).backgroundColor('#FFFFFF').borderRadius(22)
        .shadow({ radius: 16, color: '#22000000', offsetY: 4 })
        .margin({ top: 76 })
      }
      // 语音通话悬浮层
      if (this.callOn) { this.CallOverlay() }
    }.width('100%').height('100%')
  }

  @Builder TopBar() {
    Row() {
      // 左上圆形汉堡钮
      Button() { Text('☰').fontSize(18).fontColor('#111111') }
        .width(44).height(44).borderRadius(22).backgroundColor('#F1F1F3')
        .onClick(() => { this.tab = 2; })
      Blank()
      // v0.6.3 顶栏中央（Muse 参考图）：全身站立吉祥物+下方白色胶囊名字/状态行
      if (!this.callOn || !this.callExpanded) {
        Column() {
          Mascot({ size: 84, working: this.busy, fullBody: true }) // v0.7.7 比例/背景照 Ning，除身体颜色外同款
          Column() {
            Text('小白').fontSize(16).fontWeight(FontWeight.Bold).fontColor('#111111')
            if (this.busy) {
              Text(this.stepLabel.length > 0 ? this.stepLabel : '正在思考')
                .fontSize(12).fontColor('#777777')
            }
          }
          .padding({ left: 15, right: 15, top: 7, bottom: 9 }) // v0.7.7 胶囊照 Ning 更窄更圆
          .backgroundColor('#FFFFFF').borderRadius(28)
          .shadow({ radius: 10, color: '#18000000', offsetY: 2 })
          .margin({ top: -2 }) // v0.7.7 胶囊只轻压圆底，脚完整露在上方
        }.alignItems(HorizontalAlign.Center)
        .onClick(() => { this.tab = 3; }) // v0.7.6 点小白头像出活动菜单页
      }
      Blank()
      // 右上电话+礼物胶囊
      Row({ space: 2 }) {
        Text('📞').fontSize(17).width(40).height(40).textAlign(TextAlign.Center)
          .onClick(() => { this.startCall(); })
        Text('🎁').fontSize(17).width(40).height(40).textAlign(TextAlign.Center)
      }
      .padding(2).backgroundColor('#FFFFFF').borderRadius(24)
      .shadow({ radius: 10, color: '#18000000', offsetY: 2 })
    }.width('100%').padding({ left: 14, right: 14, top: 10, bottom: 6 })
  }


  // v0.7.6 活动页（照 Ning 截图：点头像出活动菜单）
  @Builder ActivityPage() {
    Scroll() {
      Column() {
        Row() {
          Button() { Text('✕').fontSize(18).fontColor('#111111') }
            .width(52).height(52).borderRadius(26).backgroundColor('#FFFFFF')
            .border({ width: 1, color: '#E8E8EA' })
            .onClick(() => { this.tab = 0; })
          Blank()
          Button() { Text('⇪').fontSize(18).fontColor('#111111') }
            .width(52).height(52).borderRadius(26).backgroundColor('#FFFFFF')
            .border({ width: 1, color: '#E8E8EA' })
        }.width('100%')
        Mascot({ size: 118, working: this.busy })
        Text('小白').fontSize(28).fontWeight(FontWeight.Bold).fontColor('#111111').margin({ top: 10 })
        Text(this.busy ? '努力工作中' : '在线陪你').fontSize(16).fontColor('#8A8A8E').margin({ top: 2 })
        Row() {
          Text('☰').fontSize(22).layoutWeight(1).height(56).textAlign(TextAlign.Center)
            .backgroundColor('#EDEEF0').borderRadius(28)
          Text('🛡').fontSize(22).layoutWeight(1).height(56).textAlign(TextAlign.Center)
            .onClick(() => { this.tab = 2; })
          Text('🖥').fontSize(22).layoutWeight(1).height(56).textAlign(TextAlign.Center)
            .onClick(() => { this.tab = 1; })
          Text('🕐').fontSize(22).layoutWeight(1).height(56).textAlign(TextAlign.Center)
          Text('◎').fontSize(22).layoutWeight(1).height(56).textAlign(TextAlign.Center)
            .onClick(() => { this.tab = 2; })
        }.width('100%').padding(6).border({ width: 1, color: '#E8E8EA' }).borderRadius(36)
        .margin({ top: 22 })
        Row() { Text('今天').fontSize(20).fontWeight(FontWeight.Bold).fontColor('#111111'); Blank() }
          .width('100%').margin({ top: 26 })
        if (this.messages.filter((m: UiMessage) => m.role === 'user').length === 0 && !this.busy) {
          Row() {
            Text('今天还没有任务。跟小白说一句话，这里就会记下它在忙什么。')
              .fontSize(15).fontColor('#8A8A8E')
            Blank()
          }.width('100%').margin({ top: 12 })
        }
        ForEach(this.messages.filter((m: UiMessage) => m.role === 'user').reverse(),
          (m: UiMessage) => {
            Row() {
              Text(this.busy ? '◌' : '⬢').fontSize(24)
                .fontColor(this.busy ? '#8A8A8E' : '#FFFFFF')
                .width(48).height(48).textAlign(TextAlign.Center)
                .backgroundColor(this.busy ? '#FFFFFF' : '#7C7C96').borderRadius(24)
              Column() {
                Text(m.content).fontSize(18).fontWeight(FontWeight.Bold).fontColor('#111111')
                  .maxLines(1).textOverflow({ overflow: TextOverflow.Ellipsis })
                Text(this.busy ? (this.stepLabel.length > 0 ? this.stepLabel : '正在思考') : '已完成')
                  .fontSize(15).fontColor('#8A8A8E').margin({ top: 2 })
              }.alignItems(HorizontalAlign.Start).margin({ left: 14 })
              Blank()
            }.width('100%').margin({ top: 20 }).alignItems(VerticalAlign.Top)
          }, (m: UiMessage, i: number) => `act-${i}-${m.content.substring(0, 12)}`)
      }.width('100%').padding({ left: 20, right: 20, top: 12, bottom: 32 })
    }.layoutWeight(1).width('100%')
  }

  @Builder ChatPage() {
    Column() {
      List({ scroller: this.scroller }) {
        ForEach(this.messages, (m: UiMessage) => {
          ListItem() {
            Column() {
              Row() {
                if (m.role === 'user') { Blank() }
                Text(guardOutput(m.content)).fontSize(16).fontColor('#111111').lineHeight(23)
                  .padding({ left: 16, right: 16, top: 11, bottom: 11 })
                  .backgroundColor(m.role === 'user' ? '#CFE6FB' : '#ECECEC')
                  .borderRadius(24)
                  .constraintSize({ maxWidth: '82%' })
                if (m.role !== 'user') { Blank() }
              }.width('100%')
              if (m.options.length > 0) {
                Row({ space: 8 }) {
                  ForEach(m.options, (opt: string) => {
                    Button(opt).fontSize(14).fontColor('#111111')
                      .backgroundColor('#FFFFFF').border({ width: 1, color: '#DDDDDD' })
                      .borderRadius(18).height(36)
                      .onClick(() => { this.send(opt); })
                  }, (opt: string) => opt)
                }.margin({ top: 8 }).justifyContent(FlexAlign.Start)
              }
            }.width('100%').padding({ left: 14, right: 14, top: 5, bottom: 5 })
          }
        }, (m: UiMessage, i: number) => `${i}-${m.content.substring(0, 12)}`)
        // 流式气泡 / 三点打字气泡
        if (this.busy) {
          ListItem() {
            Row() {
              if (this.streaming.length > 0) {
                Text(this.streaming).fontSize(16).fontColor('#111111').lineHeight(23)
                  .padding({ left: 16, right: 16, top: 11, bottom: 11 })
                  .backgroundColor('#ECECEC').borderRadius(24)
                  .constraintSize({ maxWidth: '82%' })
              } else {
                Text('···').fontSize(20).fontColor('#888888')
                  .padding({ left: 18, right: 18, top: 8, bottom: 8 })
                  .backgroundColor('#ECECEC').borderRadius(24)
              }
              Blank()
            }.width('100%').padding({ left: 14, right: 14, top: 5, bottom: 5 })
          }
        }
      }
      .layoutWeight(1).width('100%')
      // 底部输入胶囊
      Row() {
        Button() { Text('＋').fontSize(20).fontColor('#111111') }
          .width(40).height(40).borderRadius(20).backgroundColor(Color.Transparent)
          .onClick(() => { this.tab = 1; })
        TextInput({ placeholder: '跟小白说点什么…', text: this.input })
          .layoutWeight(1).height(44).fontSize(16)
          .backgroundColor(Color.Transparent)
          .onChange((v: string) => { this.input = v; })
          .onSubmit(() => { this.send(this.input); })
        Button() { Text('🎙').fontSize(17) }
          .width(40).height(40).borderRadius(20).backgroundColor(Color.Transparent)
          .onClick(() => {
            recognizeOnce((text: string) => {
              if (text.trim().length > 0) { this.send(text); }
            });
          })
        Button() { Text('↑').fontSize(19).fontColor('#FFFFFF').fontWeight(FontWeight.Bold) }
          .width(40).height(40).borderRadius(20).backgroundColor('#111111')
          .onClick(() => { this.send(this.input); })
      }
      .margin({ left: 12, right: 12, top: 6, bottom: 8 })
      .padding({ left: 6, right: 6, top: 4, bottom: 4 })
      .backgroundColor('#F1F1F3').borderRadius(28)
    }.layoutWeight(1).width('100%')
  }

  @Builder ConnectorsPage() {
    Column() {
      Text('连接器').fontSize(22).fontWeight(FontWeight.Bold).fontColor('#111111')
        .width('100%').padding({ left: 18, top: 8, bottom: 4 })
      Text('日历/联系人/消息/电话/通知在最前面；分类直连国内常用软件，登录在平台自己的页面完成，会话只存本机；下单付款由你确认。')
        .fontSize(13).fontColor('#777777').width('100%').padding({ left: 18, right: 18, bottom: 10 })
      List() {
        ForEach(CONNECTOR_CATEGORIES, (cat: string) => {
          ListItem() {
            Text(cat).fontSize(16).fontWeight(FontWeight.Bold).fontColor('#111111')
              .width('100%').padding({ left: 18, top: 14, bottom: 4 })
          }
          ForEach(connectorsInCategory(cat), (svc: ConnectorService) => {
            ListItem() {
              Row() {
                // 品牌色块+首字（真实图标 PNG 二进制未入仓，真机可替换）
                Text(svc.name.substring(0, 1)).fontSize(19).fontColor('#FFFFFF')
                  .fontWeight(FontWeight.Bold).textAlign(TextAlign.Center)
                  .width(46).height(46).backgroundColor(svc.color).borderRadius(13)
                Column() {
                  Text(svc.name).fontSize(16).fontWeight(FontWeight.Medium).fontColor('#111111')
                  Text(svc.desc).fontSize(13).fontColor('#888888')
                }.alignItems(HorizontalAlign.Start).margin({ left: 12 })
                Blank()
                Text(svc.category === '来自你的设备' ? '查看' : '连接').fontSize(13).fontColor('#888888')
              }
              .width('100%').padding({ left: 18, right: 18, top: 10, bottom: 10 })
              .onClick(() => { if (svc.homeUrl.length > 0) { this.openLink(svc.homeUrl, svc.bundleName); } })
            }
          }, (svc: ConnectorService) => cat + ':' + svc.id)
        }, (cat: string) => cat)
      }.layoutWeight(1).width('100%')
    }.layoutWeight(1).width('100%')
  }

  @Builder SettingsPage() {
    Scroll() {
      Column() {
        Text('设置').fontSize(22).fontWeight(FontWeight.Bold).fontColor('#111111')
          .width('100%').padding({ left: 18, top: 8, bottom: 10 })
        // 模型配置卡片
        Column() {
          Text('模型配置').fontSize(16).fontWeight(FontWeight.Bold).fontColor('#111111')
          Text('选择即保存；Key 只存本机。免费额度以各服务商官网为准。')
            .fontSize(12).fontColor('#888888').margin({ top: 4, bottom: 10 })
          ForEach(PROVIDERS, (prov: Provider) => {
            Row() {
              Column() {
                Text(prov.name).fontSize(14).fontColor('#111111')
                Text(prov.note).fontSize(11).fontColor('#999999')
              }.alignItems(HorizontalAlign.Start).layoutWeight(1)
              if (this.providerId === prov.id) {
                Text('使用中').fontSize(12).fontColor('#1677FF')
              }
            }
            .width('100%').padding({ top: 8, bottom: 8 })
            .onClick(async () => {
              this.providerId = prov.id;
              this.model = prov.models[0];
              await store.saveSelection(prov.id, prov.models[0]);
              this.refreshKeyTail();
            })
          }, (prov: Provider) => prov.id)
          Text('模型').fontSize(14).fontWeight(FontWeight.Medium).fontColor('#111111')
            .margin({ top: 12, bottom: 6 })
          ForEach(this.provider().models, (name: string) => {
            Row() {
              Text(name).fontSize(14).fontColor('#333333').layoutWeight(1)
              if (this.model === name) { Text('✓').fontSize(15).fontColor('#1677FF') }
            }
            .width('100%').padding({ top: 7, bottom: 7 })
            .onClick(async () => {
              this.model = name;
              await store.saveSelection(this.providerId, name);
            })
          }, (name: string) => name)
          if (this.provider().needsKey) {
            Text(`API Key（${this.savedKeyTail}）`).fontSize(14)
              .fontWeight(FontWeight.Medium).fontColor('#111111')
              .margin({ top: 12, bottom: 6 })
            TextInput({ placeholder: '粘贴免费申请的 Key，失焦自动保存', text: this.keyInput })
              .width('100%').height(44).fontSize(14).type(InputType.Password)
              .backgroundColor('#F7F7F8').borderRadius(14)
              .onChange((v: string) => { this.keyInput = v; })
              .onBlur(async () => {
                if (this.keyInput.trim().length > 0) {
                  await store.saveKey(this.providerId, this.keyInput);
                  this.keyInput = '';
                  this.refreshKeyTail();
                }
              })
            Text(`申请地址：${this.provider().keyUrl}`).fontSize(11).fontColor('#1677FF')
              .margin({ top: 6 })
              .onClick(() => { this.openLink(this.provider().keyUrl, ''); })
          }
        }
        .width('92%').padding(16).backgroundColor('#F7F7F8').borderRadius(22)
        .alignItems(HorizontalAlign.Start)
        // 声音卡片（截图式：浅灰大圆角+圆形试听+整宽使用按钮，试听/启用分离）
        Column() {
          Text('声音和虚拟形象').fontSize(16).fontWeight(FontWeight.Bold).fontColor('#111111')
          Text(this.voiceReady ? '系统中文语音可用，小白优先用手机自带引擎说话。' :
            '系统中文语音暂不可用，通话会降级为文字；可在系统设置里装中文语音包。')
            .fontSize(12).fontColor('#888888').margin({ top: 4, bottom: 12 })
          Row() {
            Button() { Text('▶').fontSize(22).fontColor('#111111') }
              .width(64).height(64).borderRadius(32).backgroundColor('#FFFFFF')
              .border({ width: 2, color: '#111111' })
              .onClick(() => {
                speaker.speak('你好呀，我是小白，这个声音你喜欢吗？', () => {});
              })
            Column() {
              Text(this.soundChoice).fontSize(15).fontColor('#111111')
              Text(this.soundUsing === this.soundChoice ? '使用中' : '点播放试听，不会立刻切换')
                .fontSize(12).fontColor('#888888')
            }.alignItems(HorizontalAlign.Start).margin({ left: 14 })
          }.width('100%')
          Button('使用这个声音').width('100%').height(46).fontSize(15)
            .fontColor('#111111').backgroundColor('#FFFFFF').borderRadius(16)
            .margin({ top: 14 })
            .onClick(() => { this.soundUsing = this.soundChoice; })
          Text('声音来自鸿蒙系统音色，不能任意生成新声音。')
            .fontSize(11).fontColor('#999999').margin({ top: 8 })
        }
        .width('92%').padding(16).backgroundColor('#ECECEC').borderRadius(22)
        .alignItems(HorizontalAlign.Start).margin({ top: 14 })
        Text('小白鸿蒙版 v0.6.9（源码）· 大脑是你自选的免费模型')
          .fontSize(12).fontColor('#AAAAAA').margin({ top: 18, bottom: 24 })
      }.width('100%').alignItems(HorizontalAlign.Center)
    }.layoutWeight(1).width('100%')
  }

  @Builder BottomTabs() {
    Row() {
      this.TabItem('💬', '主聊天', 0)
      this.TabItem('🧩', '连接器', 1)
      this.TabItem('⚙', '设置', 2)
    }
    .width('100%').height(58).backgroundColor('#FFFFFF')
    .border({ width: { top: 1 }, color: '#EEEEEE' })
  }
  @Builder TabItem(icon: string, label: string, index: number) {
    Column() {
      Text(icon).fontSize(20)
      Text(label).fontSize(11)
        .fontColor(this.tab === index ? '#111111' : '#999999')
        .fontWeight(this.tab === index ? FontWeight.Bold : FontWeight.Normal)
    }
    .layoutWeight(1).height('100%').justifyContent(FlexAlign.Center)
    .onClick(() => { this.tab = index; })
  }

  /** 语音通话悬浮层：大圆头像+状态胶囊+右侧竖排胶囊，不出转写字。 */
  @Builder CallOverlay() {
    Stack({ alignContent: Alignment.TopEnd }) {
      Column() {
        // 点小白打断
        Mascot({ size: this.callExpanded ? 184 : 72, working: false, whiteCircle: true }) // v0.7.1 缩小居中不遮气泡
          .onClick(() => {
            speaker.stop();
            if (this.callOn) { this.callState = '聆听中'; this.listenOnce(); }
          })
        Column() {
          Text('小白').fontSize(17).fontWeight(FontWeight.Bold).fontColor('#111111')
          Text(this.busy ? '努力工作中' : this.callState).fontSize(13).fontColor('#777777')
        }
        .padding({ left: 22, right: 22, top: 8, bottom: 8 })
        .backgroundColor('#FFFFFF').borderRadius(22)
        .shadow({ radius: 12, color: '#1A000000', offsetY: 3 })
        .margin({ top: -24 })
      }.width('100%').alignItems(HorizontalAlign.Center).margin({ top: 48 })
      // 右侧竖排白色胶囊：红色挂断 / 静音 / 展开收起
      Column({ space: 38 }) { // v0.7.5 照Ning截图右侧高白胶囊
        Text('📞').fontSize(28).fontColor('#D92D20')
          .rotate({ angle: 135 })
          .onClick(() => { this.endCall(); })
        Text(this.muted ? '🔇' : '🎙').fontSize(28)
          .onClick(() => {
            this.muted = !this.muted;
            if (this.muted) { speaker.stop(); this.callState = '已静音'; }
            else { this.callState = '聆听中'; this.listenOnce(); }
          })
        Text(this.callExpanded ? '↙↗' : '↗↙') // v0.7.6 照Ning右上/左下对角，展开向外收起向内.fontSize(28).fontColor('#111111')
          .onClick(() => { this.callExpanded = !this.callExpanded; })
      }
      .width(68).padding({ top: 24, bottom: 24 })
      .backgroundColor('#FFFFFF').borderRadius(34)
      .shadow({ radius: 12, color: '#1A000000', offsetY: 3 })
      .margin({ top: 18, right: 8 })
    }.width('100%').height('100%')
    .backgroundColor('rgba(255,255,255,0.10)') // v0.7.1 更透明，气泡可见
  }
}

/** 吉祥物小白 v0.7.4 互动精细化：扫视眼神、连眨、微笑、手势次级律动；原 v0.7.2：真实毛茸茸全身图样子不变，按状态像真人来回变。
 *  闲时全身无道具、工作(working)小圆圈戴耳机抱电脑打字；平滑交叉淡入。
 *  v0.6.7 真图切片分层：眼/嘴/胳膊裁自同一张真图灵活活动，绝不手绘，静止拼回原图。 */
@Component
export struct Mascot {
  @Prop size: number = 120;
  @Prop working: boolean = false;
  @Prop fullBody: boolean = false;
  @Prop whiteCircle: boolean = false;
  @Prop talking: boolean = false; // v0.7.6 说话嘴巴张合+摇头晃脑+胳膊动
  @State phase: number = 0;
  @State workMix: number = 0; // 0全身 1工作圆圈
  private timer: number = -1;

  aboutToAppear() {
    this.timer = setInterval(() => { this.phase += 0.016; const target = this.working ? 1 : 0; this.workMix += (target - this.workMix) * 0.16; if (Math.abs(target - this.workMix) < 0.01) this.workMix = target; }, 16);
  }
  aboutToDisappear() {
    if (this.timer >= 0) clearInterval(this.timer);
  }

  smoother(x: number): number {
    const c = Math.max(0, Math.min(1, x));
    return c * c * c * (c * (c * 6 - 15) + 10);
  }
  breath(t: number): number { // 吸气慢呼气稍快，周期约3.9s
    const p = (t / 3.9) % 1;
    const eio = (x: number) => 0.5 - 0.5 * Math.cos(Math.PI * Math.max(0, Math.min(1, x)));
    return p < 0.42 ? eio(p / 0.42) * 2 - 1 : 1 - eio((p - 0.42) / 0.58) * 2;
  }
  hash(n: number): number {
    const v = Math.sin(n * 127.1) * 43758.5453;
    return v - Math.floor(v);
  }

  // 真图切片层：容器裁出归一化区域，内图与原图对齐，静止严丝合缝
  @Builder patch(x: number, y: number, w: number, h: number, rotDeg: number, scaleY: number, anchorX: string, anchorY: string) {
    const fw = this.fullBody ? this.size * 0.68 : this.size * 1.05; // v0.7.7 全身占圆宽约68%
    const fh = this.fullBody ? this.size * 0.92 : this.size * 1.05; // 占圆高约92%像 Ning
    Stack({ alignContent: Alignment.TopStart }) {
      Image($r('app.media.mascot'))
        .width(fw).height(fh)
        .objectFit(ImageFit.Contain)
        .offset({ x: -x * fw, y: -y * fh })
    }
    .width(fw * w).height(fh * h)
    .clip(true)
    .offset({ x: x * fw + (this.fullBody ? (this.size - fw) / 2 : -(this.size - fw) / 2), y: y * fh + (this.fullBody ? (this.size - fh) / 2 : -(this.size - fh) / 2) }) // v0.7.7 切片居中对齐全身占位
    .opacity(1 - this.workMix)
    .rotate({ angle: rotDeg, centerX: anchorX, centerY: anchorY })
    .scale({ x: 1, y: scaleY, centerX: anchorX, centerY: anchorY })
  }

  build() {
    const t = this.phase;
    const br = this.breath(t);
    let rot = Math.sin(t * 0.83 + 1.3) * 2.6 + Math.sin(t * 0.37) * 1.1; // v0.7.9 像真人有生命
    let tx = Math.sin(t * 0.83 + 0.55) * this.size * 0.022; const yaw: number = Math.sin(t*0.53)*0.55+Math.sin(t*1.31)*0.22+(this.talking?Math.sin(t*1.63)*0.45:this.working?-0.3:0); const sx: number = 1-Math.abs(yaw)*0.10; // v0.7.9 伪3D转身透视压缩 // 重心滞后于倾斜
    let ty = -br * this.size * 0.010 + Math.sin(t*1.7)*this.size*0.004;
    let sy = 1 + br * 0.018;
    if (this.working) { // 工作打字律动+歪头看屏幕
      const typeAmp = 0.6 + 0.4 * Math.sin(t * 2.3 + 1.0);
      ty += Math.abs(Math.sin(t * 10.5)) * this.size * 0.0045 * typeAmp;
      rot += -1.8 + Math.sin(t * 5.25) * 0.55 * typeAmp;
    } else { // 伪随机小动作
      const cycle = Math.floor(t / 7.0);
      const local = t - cycle * 7.0;
      const startAt = 2.0 + this.hash(cycle) * 2.5;
      const dur = 1.4 + this.hash(cycle + 9) * 1.1;
      const gp = (local - startAt) / dur;
      if (gp > 0 && gp < 1) {
        const env = Math.sin(this.smoother(gp) * Math.PI);
        const dir = this.hash(cycle + 3) > 0.5 ? 1 : -1;
        const kind = Math.floor(this.hash(cycle + 5) * 5);
        if (kind === 0) { rot += dir * 3.2 * env; tx += dir * this.size * 0.012 * env; }
        else if (kind === 1) { ty -= this.size * 0.022 * env * env; sy += 0.02 * env; }
        else if (kind === 2) { sy += 0.025 * env; ty -= this.size * 0.008 * env; }
        else if (kind === 3) { ty += this.size * 0.016 * Math.sin(gp * Math.PI * 4) * env; }
        else { rot += dir * (2.4 + Math.sin(t * 9) * 1.3) * env; ty -= this.size * 0.015 * env; }
      }
    }
    if (this.talking) { // v0.7.6 说话摇头晃脑像 Ning
      rot += Math.sin(t * 1.63 + 0.7) * 2.6 + Math.sin(t * 3.9) * 0.9;
      tx += Math.sin(t * 1.63 + 0.2) * this.size * 0.014;
      ty += Math.sin(t * 5.1) * this.size * 0.006;
    }
    const blinkCycle = t % 3.7;
    const blinkP = blinkCycle / 0.22;
    const blink2P = (blinkCycle - 0.31) / 0.22;
    const blink = Math.max(blinkP < 1 ? Math.sin(blinkP * Math.PI) : 0,
      this.hash(Math.floor(t / 3.7)) < 0.18 && blink2P > 0 && blink2P < 1 ? Math.sin(blink2P * Math.PI) * 0.9 : 0);
    const mouth = this.talking ? 0.15 + 0.85 * Math.abs(Math.sin(t * 9.3 + Math.sin(t * 3.1) * 1.6)) : 0.08; // v0.7.6 说话嘴巴明显张合
    const armSwing = Math.sin(t * 1.9 + 0.9) * 9.0 // v0.7.15 抬胳膊幅度加大照图，胳膊切片收窄分清分界 + Math.sin(t * 3.4 + 1.0) * (this.talking ? 3.0 : 0.5); // v0.7.14 手势收自然像Ning，不露腰 // v0.7.6 说话胳膊手势明显 // 手势次级律动 // v0.7.2 小幅绕肩摆，不黏肚子
    Stack({ alignContent: Alignment.TopStart }) {
      // v0.7.7 背景照 Ning：顶栏浅灰圆底固定不动，只有小白动
      if (true) { // v0.7.12 照 Ning 白色圆头像
        Circle().width(this.size).height(this.size)
          .fill(this.whiteCircle ? '#FFFFFF' : this.fullBody ? '#F2F2F3' : '#E8E9EB')
      }
      Image($r('app.media.mascot'))
        .width(this.fullBody ? this.size * 0.68 : this.size * 1.05)
        .height(this.fullBody ? this.size * 0.92 : this.size * 1.05)
        .margin({ left: this.fullBody ? this.size * 0.16 : 0, top: this.fullBody ? this.size * 0.04 : 0 })
        .objectFit(ImageFit.Contain)
        .opacity(1 - this.workMix)
        .offset({ x: tx, y: ty + (this.fullBody ? 0 : this.size * 0.06) })
        .rotate({ angle: rot, centerX: '50%', centerY: '92%' })
        .scale({ x: sx, y: sy, centerX: '50%', centerY: '92%' })
      // v0.7.6 背后圆圈背景固定不动，只有小白在圆圈里动
      if (this.working) {
        Circle().width(this.size).height(this.size).fill('#E8E9EB')
      }
      // 工作状态：小圆圈戴耳机抱电脑打字（同一形象只加道具），平滑淡入
      Image($r('app.media.mascot_working'))
        .width(this.fullBody ? this.size * 0.92 : this.size).height(this.fullBody ? this.size * 0.92 : this.size)
        .margin({ left: this.fullBody ? this.size * 0.04 : 0, top: this.fullBody ? this.size * 0.04 : 0 })
        .objectFit(ImageFit.Contain)
        .borderRadius(this.size / 2)
        .opacity(this.workMix)
        .offset({ x: tx, y: ty })
        .rotate({ angle: rot, centerX: '50%', centerY: '92%' })
        .scale({ x: 1.04*sx, y: 1.04, centerX: '50%', centerY: '92%' })
      // 眼睛切片眨眼 / 嘴巴切片张合 / 双臂切片摆动（裁自真图）
      this.patch(0.30, this.fullBody ? 0.17 : 0.28, 0.40, 0.11, 0, 1 - blink * 0.8, '50%', '50%')
      this.patch(0.42, this.fullBody ? 0.235 : 0.38, 0.16, 0.06, 0, 1 + mouth * 1.1, '50%', '30%') // v0.7.6 嘴巴张合明显
      this.patch(0.0, this.fullBody ? 0.44 : 0.58, 0.17, 0.34, armSwing, 1, '85%', '5%')
      this.patch(0.83, this.fullBody ? 0.44 : 0.58, 0.17, 0.34, -armSwing, 1, '15%', '5%')
    }
    .width(this.size).height(this.size) // v0.7.7 fullBody=顶栏方形圆底占位照 Ning
    .clip(!this.fullBody)
    .borderRadius(this.fullBody ? 0 : this.size / 2)
  }
}

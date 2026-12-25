/** 吉祥物小白 v0.6.5：分层绘制，像人一样自然动（与安卓/iOS 同逻辑）。
 *  图层：脚 → 手臂（肩关节旋转摆动/挥手/说话手势）→ 身体（呼吸+重心转移）
 *  → 头（头身分离律动）→ 脸（眨眼/微笑）。 */
@Component
export struct Mascot {
  @Prop size: number = 120;
  @Prop working: boolean = false;
  @Prop fullBody: boolean = false;
  @Prop whiteCircle: boolean = false;
  @State phase: number = 0;
  private timer: number = -1;

  aboutToAppear() {
    this.timer = setInterval(() => { this.phase += 0.033; }, 33);
  }
  aboutToDisappear() {
    if (this.timer >= 0) clearInterval(this.timer);
  }

  build() {
    const t = this.phase;
    const breathe = Math.sin(t * 1.7);
    const shiftX = Math.sin(t * 0.55) * this.size * 0.022;
    const bodyTilt = Math.sin(t * 0.55) * 2.2;
    let headTilt = Math.sin(t * 0.55 + 0.7) * 3.4;
    let armL = 8 + Math.sin(t * 1.7) * 4;
    let armR = 8 + Math.sin(t * 1.7 + 0.4) * 4;
    if (this.working) {
      armL = 26 + Math.sin(t * 4.4) * 20;
      armR = 26 + Math.sin(t * 4.4 + Math.PI) * 20;
      headTilt = Math.sin(t * 1.8 + 0.8) * 4.2 - 3;
    } else {
      const wave = t % 8.0;
      if (wave > 6.2) {
        const lift = Math.sin(Math.min(1, (wave - 6.2) / 1.8) * Math.PI);
        armR = 8 + lift * 128 + Math.sin(t * 14) * 16 * lift;
        headTilt += lift * 4;
      }
    }
    const blink = t % 3.4;
    const eyeH = this.size * 0.045 * (blink < 0.12 ? 0.12 : 1);
    const u = this.size;
    Stack() {
      if (!this.fullBody) {
        Circle().width(u).height(u).fill(this.whiteCircle ? '#FFFFFF' : '#E8E9EB')
      }
      Stack() {
        // 脚
        Row({ space: u * 0.09 }) {
          Ellipse({ width: u * 0.21, height: u * 0.13 }).fill('#FFFFFF')
          Ellipse({ width: u * 0.21, height: u * 0.13 }).fill('#FFFFFF')
        }.offset({ y: u * 0.52 })
        // 手臂（肩关节旋转）
        Capsule().width(u * 0.20).height(u * 0.38).fill('#FFFFFF')
          .offset({ x: -u * 0.30, y: u * 0.10 })
          .rotate({ angle: -armL, centerX: '50%', centerY: '8%' })
        Capsule().width(u * 0.20).height(u * 0.38).fill('#FFFFFF')
          .offset({ x: u * 0.30, y: u * 0.10 })
          .rotate({ angle: armR, centerX: '50%', centerY: '8%' })
        // 身体（呼吸）
        Ellipse({ width: u * 0.67 * (1 + breathe * 0.012), height: u * 0.80 * (1 + breathe * 0.016) })
          .fill('#FFFFFF').offset({ y: u * 0.15 })
        // 头（分离律动）
        Stack() {
          Ellipse({ width: u * 0.53, height: u * 0.48 }).fill('#FFFFFF')
          Ellipse({ width: u * 0.39, height: u * 0.35 }).fill('#FFE9D2').offset({ y: u * 0.02 })
          Row({ space: u * 0.30 }) {
            Ellipse({ width: u * 0.09, height: u * 0.06 }).fill('#F7A8B8')
            Ellipse({ width: u * 0.09, height: u * 0.06 }).fill('#F7A8B8')
          }.offset({ y: u * 0.055 })
          Row({ space: u * 0.13 }) {
            Ellipse({ width: u * 0.045, height: eyeH }).fill('#26262B')
            Ellipse({ width: u * 0.045, height: eyeH }).fill('#26262B')
          }.offset({ y: -u * 0.02 })
          Text('‿').fontSize(u * 0.18).fontColor('#6B4A3A').offset({ y: u * 0.09 })
          if (this.working && !this.whiteCircle) {
            Circle().width(u * 0.54).height(u * 0.54)
              .fill(Color.Transparent).stroke('#9AA0A6').strokeWidth(u * 0.035)
              .offset({ y: -u * 0.04 })
          }
        }
        .offset({ x: Math.sin(t * 0.55 + 0.7) * u * 0.014, y: -u * 0.25 })
        .rotate({ angle: headTilt, centerX: '50%', centerY: '72%' })
      }
      .offset({ x: shiftX, y: this.fullBody ? 0 : u * 0.10 })
      .rotate({ angle: bodyTilt, centerX: '50%', centerY: '80%' })
    }
    .width(u).height(this.fullBody ? u * 1.22 : u)
    .clip(!this.fullBody)
    .borderRadius(this.fullBody ? 0 : u / 2)
  }
}

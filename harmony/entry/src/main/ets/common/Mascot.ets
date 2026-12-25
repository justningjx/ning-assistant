/** 吉祥物小白 v0.6.6：恢复真实毛茸茸全身图（media/mascot.png），样子不变，只让它能动。
 *  动画只做整图变换：呼吸摇摆、点头、弹跳、挥手感倾斜、说话律动，不再分层手绘。 */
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
    let rot = Math.sin(t * 0.55) * 2.4;
    const tx = Math.sin(t * 0.55) * this.size * 0.02;
    let ty = 0;
    let sy = 1 + Math.sin(t * 1.7) * 0.015;
    if (this.working) {
      ty = -Math.abs(Math.sin(t * 3.6)) * this.size * 0.02;
      rot = Math.sin(t * 1.8) * 3 - 2;
      sy = 1 + Math.sin(t * 6.5) * 0.012;
    } else {
      const wave = t % 8.0;
      if (wave > 6.2) {
        const lift = Math.sin(Math.min(1, (wave - 6.2) / 1.8) * Math.PI);
        rot += lift * (6 + Math.sin(t * 14) * 3);
        ty = -lift * this.size * 0.02;
      }
    }
    Stack() {
      if (!this.fullBody) {
        Circle().width(this.size).height(this.size)
          .fill(this.whiteCircle ? '#FFFFFF' : '#E8E9EB')
      }
      Image($r('app.media.mascot'))
        .width(this.fullBody ? this.size : this.size * 1.05)
        .height(this.fullBody ? this.size * 1.22 : this.size * 1.05)
        .objectFit(ImageFit.Contain)
        .offset({ x: tx, y: ty + (this.fullBody ? 0 : this.size * 0.06) })
        .rotate({ angle: rot, centerX: '50%', centerY: '92%' })
        .scale({ x: 1, y: sy, centerX: '50%', centerY: '92%' })
    }
    .width(this.size).height(this.fullBody ? this.size * 1.22 : this.size)
    .clip(!this.fullBody)
    .borderRadius(this.fullBody ? 0 : this.size / 2)
  }
}

/** 吉祥物小白：白色胖圆脸（ArkUI 兜底形象）。
 *  真形象图是二进制 PNG，GitHub 连接器传不了、未入仓（安卓 APK 内含）；
 *  鸿蒙版先用 ArkUI 图形画同款白圆脸+奶油脸+粉腮红，真机可把 PNG 放进
 *  entry/src/main/resources/base/media/ 后换成 Image($r('app.media.xiaobai'))。 */
@Component
export struct Mascot {
  @Prop size: number = 120;
  @Prop working: boolean = false;
  @Prop fullBody: boolean = false; // v0.6.3 全身站立（非圆圈裁切）
  @Prop whiteCircle: boolean = false; // 通话大圆头像白色圆底
  build() {
    Stack() {
      // 浅灰圆圈底（全身模式不画圆圈）
      if (!this.fullBody) { Circle().width(this.size).height(this.size).fill(this.whiteCircle ? '#FFFFFF' : '#E8E9EB') }
      // 白色胖身体
      Ellipse({ width: this.size * 0.72, height: this.size * (this.fullBody ? 0.95 : 0.66) })
        .fill('#FFFFFF').offset({ y: this.size * 0.08 })
      // 奶油脸
      Ellipse({ width: this.size * 0.5, height: this.size * 0.42 })
        .fill('#FFF3E2').offset({ y: this.size * 0.02 })
      // 眼睛
      Row({ space: this.size * 0.16 }) {
        Circle().width(this.size * 0.045).height(this.size * 0.045).fill('#222222')
        Circle().width(this.size * 0.045).height(this.size * 0.045).fill('#222222')
      }.offset({ y: -this.size * 0.03 })
      // 腮红
      Row({ space: this.size * 0.34 }) {
        Ellipse({ width: this.size * 0.11, height: this.size * 0.07 }).fill('#FFC7C7')
        Ellipse({ width: this.size * 0.11, height: this.size * 0.07 }).fill('#FFC7C7')
      }.offset({ y: this.size * 0.07 })
      // 嘴
      Text('‿').fontSize(this.size * 0.16).fontColor('#222222')
        .offset({ y: this.size * 0.09 })
      if (this.fullBody) {
        Row({ space: this.size * 0.22 }) {
          Ellipse({ width: this.size * 0.2, height: this.size * 0.1 }).fill('#FFFFFF')
          Ellipse({ width: this.size * 0.2, height: this.size * 0.1 }).fill('#FFFFFF')
        }.offset({ y: this.size * 0.52 })
      }
      if (this.working && !this.whiteCircle) { // v0.6.4 通话头像无耳机
        // 工作状态：灰色耳机弧（示意戴耳机敲笔记本的工作形象）
        Circle().width(this.size * 0.62).height(this.size * 0.62)
          .fill(Color.Transparent).stroke('#9AA0A6').strokeWidth(this.size * 0.05)
          .offset({ y: -this.size * 0.1 })
      }
    }
    .width(this.size).height(this.fullBody ? this.size * 1.35 : this.size)
  }
}

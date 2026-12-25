import SwiftUI

/// 小白形象 v0.7.4 互动精细化：扫视眼神、连眨、微笑、呼吸深浅、手臂滞后；原 v0.7.2：真实毛茸茸全身图样子不变，按状态像真人来回变。
/// 闲时全身无道具、说话张嘴手势、工作(working)小圆圈戴耳机抱电脑打字、开心蹦跳；平滑交叉淡入。
/// 动画只做整图变换，样子不变；v0.6.7 动作自然化：非对称呼吸、相位错开、
/// 伪随机小动作（歪头/小跳/伸懒腰/点头/挥手感）、说话音节包络，缓入缓出不生硬。
struct MascotView: View {
    var size: CGFloat = 44
    var working: Bool = false
    var fullBody: Bool = false
    var whiteCircle: Bool = false
    var talking: Bool = false // v0.7.6 说话嘴巴张合+摇头晃脑+胳膊动
    @State private var start = Date()

    var body: some View {
        TimelineView(.periodic(from: start, by: 1.0 / 60.0)) { ctx in
            let t = ctx.date.timeIntervalSince(start)
            content(t: t)
        }
        .frame(width: size, height: size) // v0.7.7 fullBody=顶栏照 Ning：方形圆底占位
    }

    private func smoother(_ x: Double) -> Double {
        let c = max(0, min(1, x)); return c * c * c * (c * (c * 6 - 15) + 10)
    }
    private func breath(_ t: Double) -> Double { // 吸气慢呼气稍快，周期约3.9s
        let p = (t / 3.9).truncatingRemainder(dividingBy: 1)
        func eio(_ x: Double) -> Double { 0.5 - 0.5 * cos(.pi * max(0, min(1, x))) }
        return p < 0.42 ? eio(p / 0.42) * 2 - 1 : 1 - eio((p - 0.42) / 0.58) * 2
    }
    private func hash(_ n: Double) -> Double { // 确定性伪随机
        let v = sin(n * 127.1) * 43758.5453; return v - floor(v)
    }

    private func content(t: Double) -> some View {
        let br = breath(t)
        var rot = sin(t * 0.83 + 1.3) * 2.6 + sin(t * 0.37) * 1.1 // v0.7.9 像真人有生命：明显摇头晃脑
        var tx = sin(t * 0.83 + 0.55) * size * 0.022 // 重心滞后于倾斜
        var ty = -br * size * 0.010 + sin(t*1.7)*size*0.004
        var sy = 1 + br * 0.018
        let yaw = sin(t*0.53)*14 + sin(t*1.31)*6 + (talking ? sin(t*1.63)*10 : working ? -7 : 0) // v0.7.9 伪3D转身像Ning
        let pitch = sin(t*0.71+1)*7 + (working ? 9 : 0)
        if working { // 工作打字律动：细碎上下+头轻点，不机械等幅
            let typeAmp = 0.6 + 0.4 * sin(t * 2.3 + 1.0)
            ty += abs(sin(t * 10.5)) * size * 0.0045 * typeAmp
            rot += -1.8 + sin(t * 5.25) * 0.55 * typeAmp // 歪头看屏幕
        } else { // 伪随机小动作：每轮时长/种类/方向都不同
            let cycle = floor(t / 7.0)
            let local = t - cycle * 7.0
            let startAt = 2.0 + hash(cycle) * 2.5
            let dur = 1.4 + hash(cycle + 9) * 1.1
            let gp = (local - startAt) / dur
            if gp > 0 && gp < 1 {
                let env = sin(smoother(gp) * .pi)
                let dir = hash(cycle + 3) > 0.5 ? 1.0 : -1.0
                switch Int(hash(cycle + 5) * 5) {
                case 0: rot += dir * 3.2 * env; tx += dir * size * 0.012 * env
                case 1: ty -= size * 0.022 * env * env; sy += 0.02 * env
                case 2: sy += 0.025 * env; ty -= size * 0.008 * env
                case 3: ty += size * 0.016 * sin(gp * .pi * 4) * env
                default: rot += dir * (2.4 + sin(t * 9) * 1.3) * env; ty -= size * 0.015 * env
                }
            }
        }
        if talking { // v0.7.6 说话摇头晃脑像 Ning
            rot += sin(t * 1.63 + 0.7) * 2.6 + sin(t * 3.9) * 0.9
            tx += sin(t * 1.63 + 0.2) * size * 0.014
            ty += sin(t * 5.1) * size * 0.006
        }
        // 真图切片层参数：眨眼/嘴巴/手臂，全部裁自同一张真图，绝不重绘
        let blinkCycle = t.truncatingRemainder(dividingBy: 3.7)
        let blinkP = blinkCycle / 0.22
        let blink2P = (blinkCycle - 0.31) / 0.22 // 偶尔连眨
        let blink = max(blinkP < 1 ? sin(blinkP * .pi) : 0.0, hash(floor(t / 3.7)) < 0.18 && blink2P > 0 && blink2P < 1 ? sin(blink2P * .pi) * 0.9 : 0.0)
        let gaze = sin(t * 0.37) * size * 0.016 // v0.7.6 眼神移动明显 // 眼神缓漂扫视
        let smile = 0.3 + 0.2 * sin(t * 0.23) // 微表情笑意缓变
        let mouth = talking ? 0.15 + 0.85 * abs(sin(t * 9.3 + sin(t * 3.1) * 1.6)) : 0.08 // v0.7.6 说话嘴巴明显张合
        let armSwing = sin(t * 1.9 + 0.9) * 9.0 // v0.7.15 抬胳膊幅度加大照图，胳膊切片收窄分清分界 + sin(t * 3.4 + 1.0) * (talking ? 3.0 : 0.5) // v0.7.14 手势收自然像Ning，不露腰 // v0.7.6 说话胳膊手势明显 // 手势次级律动，胳膊独立不黏肚子 // v0.7.2 小幅绕肩摆，不黏肚子不拉变形
        return ZStack {
          Group {
            // v0.7.7 背景照 Ning：顶栏浅灰圆底固定不动，只有小白动
            if true { // v0.7.12 照 Ning 白色圆头像
                Circle().fill(whiteCircle ? Color.white : fullBody ? Color(red: 0.949, green: 0.949, blue: 0.953)
                                       : Color(red: 0.91, green: 0.91, blue: 0.92))
                    .frame(width: size, height: size)
            }
            mascotImage
                .resizable()
                .scaledToFit()
                .frame(width: fullBody ? size * 0.68 : size * 1.05, // v0.7.7 全身占圆宽约68%、圆高约92%像 Ning
                       height: fullBody ? size * 0.92 : size * 1.05)
                .offset(x: tx, y: ty + (fullBody ? 0 : size * 0.06))
                .rotationEffect(.degrees(rot), anchor: UnitPoint(x: 0.5, y: 0.92))
                .scaleEffect(x: 1 - abs(yaw)*0.002, y: sy, anchor: UnitPoint(x: 0.5, y: 0.92))
                .rotation3DEffect(.degrees(yaw), axis: (x: 0, y: 1, z: 0), perspective: 0.6)
                .rotation3DEffect(.degrees(pitch), axis: (x: 1, y: 0, z: 0), perspective: 0.6) // v0.7.9 转身俯仰体积感
            // 眼睛切片：眨眼压扁（裁自真图）
            patch(x: 0.30, y: fullBody ? 0.17 : 0.28, w: 0.40, h: 0.11)
                .scaleEffect(x: 1, y: 1 - blink * 0.8, anchor: UnitPoint(x: 0.5, y: 0.5))
                .offset(x: tx + gaze, y: ty + (fullBody ? 0 : size * 0.06))
                .rotationEffect(.degrees(rot), anchor: UnitPoint(x: 0.5, y: 0.92))
            // 嘴巴切片：说话张合
            patch(x: 0.42, y: fullBody ? 0.235 : 0.38, w: 0.16, h: 0.06)
                .scaleEffect(x: 1.06 - mouth * 0.10 + smile * 0.06, y: 1 + mouth * 1.1, anchor: UnitPoint(x: 0.5, y: 0.3)) // v0.7.6 嘴巴张合明显 // 微笑嘴角
                .offset(x: tx, y: ty + (fullBody ? 0 : size * 0.06))
            // 左臂切片：肩部为轴摆动
            patch(x: 0.0, y: fullBody ? 0.44 : 0.58, w: 0.17, h: 0.34)
                .rotationEffect(.degrees(armSwing), anchor: UnitPoint(x: 0.85, y: 0.05))
                .offset(x: tx, y: ty + (fullBody ? 0 : size * 0.06))
            // 右臂切片：反相摆动
            patch(x: 0.83, y: fullBody ? 0.44 : 0.58, w: 0.17, h: 0.34)
                .rotationEffect(.degrees(-armSwing), anchor: UnitPoint(x: 0.15, y: 0.05))
                .offset(x: tx, y: ty + (fullBody ? 0 : size * 0.06))
          }
          .opacity(working ? 0 : 1)
          // 工作状态：小圆圈里戴耳机抱电脑打字（同一毛茸茸形象，只加道具）
          // v0.7.6 背后圆圈背景固定不动，只有小白在圆圈里动
          if working {
              Circle().fill(Color(red: 0.91, green: 0.91, blue: 0.92))
                  .frame(width: size, height: size)
          }
          workingImage
            .resizable().scaledToFit()
            .frame(width: fullBody ? size * 0.92 : size * 1.04, height: fullBody ? size * 0.92 : size * 1.04)
            .offset(x: tx, y: ty)
            .rotationEffect(.degrees(rot), anchor: UnitPoint(x: 0.5, y: 0.92))
            .frame(width: size, height: size)
            .clipShape(Circle())
            .opacity(working ? 1 : 0)
        }
        .animation(.easeInOut(duration: 0.35), value: working)
        .frame(width: size, height: size)
        .clipShape(fullBody ? AnyShape(Rectangle()) : AnyShape(Circle()))
    }

    /// 从真图裁一层切片（归一化区域），静止时与原图严丝合缝。
    private func patch(x: Double, y: Double, w: Double, h: Double) -> some View {
        let fw = fullBody ? size * 0.68 : size * 1.05 // v0.7.7 切片与全身同占位比例
        let fh = fullBody ? size * 0.92 : size * 1.05
        return mascotImage
            .resizable()
            .scaledToFit()
            .frame(width: fw, height: fh)
            .mask(
                Rectangle()
                    .frame(width: fw * w, height: fh * h)
                    .offset(x: fw * (x + w / 2 - 0.5), y: fh * (y + h / 2 - 0.5))
            )
            .frame(width: fw, height: fh)
    }

    private var workingImage: Image {
        if let path = Bundle.main.path(forResource: "mascot_working", ofType: "png"),
           let ui = UIImage(contentsOfFile: path) {
            return Image(uiImage: ui)
        }
        return mascotImage
    }

    private var mascotImage: Image {
        if let path = Bundle.main.path(forResource: "mascot", ofType: "png"),
           let ui = UIImage(contentsOfFile: path) {
            return Image(uiImage: ui)
        }
        return Image(systemName: "person.crop.circle.fill")
    }
}

private struct AnyShape: Shape {
    private let pathFn: (CGRect) -> Path
    init<S: Shape>(_ shape: S) { pathFn = { shape.path(in: $0) } }
    func path(in rect: CGRect) -> Path { pathFn(rect) }
}

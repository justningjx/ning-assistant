import SwiftUI

/// 小白形象 v0.6.7：恢复真实毛茸茸全身图（Resources/mascot.png），样子不变，只让它能动。
/// 动画只做整图变换，样子不变；v0.6.7 动作自然化：非对称呼吸、相位错开、
/// 伪随机小动作（歪头/小跳/伸懒腰/点头/挥手感）、说话音节包络，缓入缓出不生硬。
struct MascotView: View {
    var size: CGFloat = 44
    var working: Bool = false
    var fullBody: Bool = false
    var whiteCircle: Bool = false
    @State private var start = Date()

    var body: some View {
        TimelineView(.periodic(from: start, by: 1.0 / 30.0)) { ctx in
            let t = ctx.date.timeIntervalSince(start)
            content(t: t)
        }
        .frame(width: size, height: fullBody ? size * 1.22 : size)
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
        var rot = sin(t * 0.83 + 1.3) * 1.6 + sin(t * 0.47) * 1.1
        var tx = sin(t * 0.83 + 0.55) * size * 0.014 // 重心滞后于倾斜
        var ty = -br * size * 0.004
        var sy = 1 + br * 0.014
        if working { // 说话音节包络：互质频率叠加，强弱不机械
            let syl = 0.45 + 0.55 * abs(sin(t * 5.1) * 0.6 + sin(t * 8.3 + 1.7) * 0.4)
            ty -= syl * size * 0.012
            rot += sin(t * 1.63 + 0.7) * 2.4
            sy += sin(t * 7.7) * 0.008 * (0.4 + syl)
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
                case 0: rot += dir * 5.5 * env; tx += dir * size * 0.02 * env
                case 1: ty -= size * 0.035 * env * env; sy += 0.02 * env
                case 2: sy += 0.045 * env; ty -= size * 0.012 * env
                case 3: ty += size * 0.016 * sin(gp * .pi * 4) * env
                default: rot += dir * (4 + sin(t * 9) * 2.2) * env; ty -= size * 0.015 * env
                }
            }
        }
        // 真图切片层参数：眨眼/嘴巴/手臂，全部裁自同一张真图，绝不重绘
        let blinkP = (t.truncatingRemainder(dividingBy: 3.7)) / 0.22
        let blink = blinkP < 1 ? sin(blinkP * .pi) : 0.0
        let mouth = working ? 0.35 + 0.4 * abs(sin(t * 6.1)) : 0.08
        let armSwing = sin(t * 1.55 + 0.9) * 4.0
        return ZStack {
            if !fullBody {
                Circle().fill(whiteCircle ? Color.white : Color(red: 0.91, green: 0.91, blue: 0.92))
                    .frame(width: size, height: size)
            }
            mascotImage
                .resizable()
                .scaledToFit()
                .frame(width: fullBody ? size : size * 1.05,
                       height: fullBody ? size * 1.22 : size * 1.05)
                .offset(x: tx, y: ty + (fullBody ? 0 : size * 0.06))
                .rotationEffect(.degrees(rot), anchor: UnitPoint(x: 0.5, y: 0.92))
                .scaleEffect(x: 1, y: sy, anchor: UnitPoint(x: 0.5, y: 0.92))
            // 眼睛切片：眨眼压扁（裁自真图）
            patch(x: 0.30, y: fullBody ? 0.17 : 0.28, w: 0.40, h: 0.11)
                .scaleEffect(x: 1, y: 1 - blink * 0.8, anchor: UnitPoint(x: 0.5, y: 0.5))
                .offset(x: tx, y: ty + (fullBody ? 0 : size * 0.06))
            // 嘴巴切片：说话张合
            patch(x: 0.42, y: fullBody ? 0.235 : 0.38, w: 0.16, h: 0.06)
                .scaleEffect(x: 1 + mouth * 0.08, y: 1 + mouth * 0.5, anchor: UnitPoint(x: 0.5, y: 0.3))
                .offset(x: tx, y: ty + (fullBody ? 0 : size * 0.06))
            // 左臂切片：肩部为轴摆动
            patch(x: 0.0, y: fullBody ? 0.44 : 0.58, w: 0.20, h: 0.36)
                .rotationEffect(.degrees(armSwing), anchor: UnitPoint(x: 0.85, y: 0.05))
                .offset(x: tx, y: ty + (fullBody ? 0 : size * 0.06))
            // 右臂切片：反相摆动
            patch(x: 0.80, y: fullBody ? 0.44 : 0.58, w: 0.20, h: 0.36)
                .rotationEffect(.degrees(-armSwing), anchor: UnitPoint(x: 0.15, y: 0.05))
                .offset(x: tx, y: ty + (fullBody ? 0 : size * 0.06))
        }
        .frame(width: size, height: fullBody ? size * 1.22 : size)
        .clipShape(fullBody ? AnyShape(Rectangle()) : AnyShape(Circle()))
    }

    /// 从真图裁一层切片（归一化区域），静止时与原图严丝合缝。
    private func patch(x: Double, y: Double, w: Double, h: Double) -> some View {
        let fw = fullBody ? size : size * 1.05
        let fh = fullBody ? size * 1.22 : size * 1.05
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

import SwiftUI

/// 小白形象 v0.6.5：分层绘制，像人一样自然动（与安卓 XiaobaiView 同逻辑）。
/// 图层：脚 → 手臂（肩关节旋转摆动/挥手/说话手势）→ 身体（呼吸+重心转移）
/// → 头（头身分离律动/歪头/点头）→ 脸（眨眼/微笑/张嘴）。
struct MascotView: View {
    var size: CGFloat = 44
    var working: Bool = false
    var fullBody: Bool = false
    var whiteCircle: Bool = false
    @State private var start = Date()

    var body: some View {
        TimelineView(.periodic(from: start, by: 1.0 / 30.0)) { ctx in
            let t = ctx.date.timeIntervalSince(start)
            layered(t: t)
        }
        .frame(width: size, height: fullBody ? size * 1.22 : size)
    }

    private func layered(t: Double) -> some View {
        // 姿态参数
        let breathe = sin(t * 1.7)
        let shiftX = sin(t * 0.55) * 0.022
        let bodyTilt = sin(t * 0.55) * 2.2
        var headTilt = sin(t * 0.55 + 0.7) * 3.4
        var armL = 8 + sin(t * 1.7) * 4
        var armR = 8 + sin(t * 1.7 + 0.4) * 4
        var smile = 0.5
        var mouthOpen = 0.0
        if working { // 说话/思考：双手交替手势+张嘴+歪头
            armL = 26 + sin(t * 4.4) * 20
            armR = 26 + sin(t * 4.4 + .pi) * 20
            headTilt = sin(t * 1.8 + 0.8) * 4.2 - 3
            mouthOpen = 0.35 + 0.65 * abs(sin(t * 6.5))
            smile = 0.8
        } else {
            let wave = t.truncatingRemainder(dividingBy: 8.0) // 每8秒挥手
            if wave > 6.2 {
                let lift = sin(min(1, (wave - 6.2) / 1.8) * .pi)
                armR = 8 + lift * 128 + sin(t * 14) * 16 * lift
                headTilt += lift * 4
                smile = 0.5 + lift * 0.5
            }
        }
        let blink = t.truncatingRemainder(dividingBy: 3.4)
        let eyeOpen: CGFloat = blink < 0.12 ? 0.12 : 1
        let u = fullBody ? size : size * 0.95
        return ZStack {
            if !fullBody {
                Circle().fill(whiteCircle ? Color.white : Color(red: 0.91, green: 0.91, blue: 0.92))
                    .frame(width: size, height: size)
            }
            ZStack {
                // 脚
                HStack(spacing: u * 0.09) {
                    Ellipse().fill(Color.white).frame(width: u * 0.21, height: u * 0.13)
                    Ellipse().fill(Color.white).frame(width: u * 0.21, height: u * 0.13)
                }.offset(y: u * 0.52)
                // 手臂（肩关节旋转）
                arm(side: -1, lift: armL, u: u)
                arm(side: 1, lift: armR, u: u)
                // 身体
                Ellipse().fill(Color.white)
                    .frame(width: u * 0.67 * (1 + breathe * 0.012), height: u * 0.80 * (1 + breathe * 0.016))
                    .shadow(color: .black.opacity(0.08), radius: u * 0.03, y: u * 0.012)
                    .offset(y: u * 0.15)
                // 头（分离律动）
                head(u: u, eyeOpen: eyeOpen, smile: smile, mouthOpen: mouthOpen)
                    .offset(x: sin(t * 0.55 + 0.7) * u * 0.014, y: -u * 0.25)
                    .rotationEffect(.degrees(headTilt), anchor: UnitPoint(x: 0.5, y: 0.72))
            }
            .offset(x: shiftX * u, y: fullBody ? 0 : u * 0.10)
            .rotationEffect(.degrees(bodyTilt), anchor: UnitPoint(x: 0.5, y: 0.8))
        }
        .frame(width: size, height: fullBody ? size * 1.22 : size)
        .clipShape(fullBody ? AnyShape(Rectangle()) : AnyShape(Circle()))
    }

    private func arm(side: CGFloat, lift: Double, u: CGFloat) -> some View {
        Capsule().fill(Color.white)
            .frame(width: u * 0.20, height: u * 0.38)
            .shadow(color: .black.opacity(0.06), radius: u * 0.02, y: u * 0.008)
            .overlay(alignment: .bottom) {
                Circle().fill(Color(red: 1, green: 0.91, blue: 0.82))
                    .frame(width: u * 0.085, height: u * 0.085)
            }
            .offset(x: side * u * 0.30, y: u * 0.10)
            .rotationEffect(.degrees(side * lift), anchor: UnitPoint(x: 0.5, y: 0.08))
    }

    private func head(u: CGFloat, eyeOpen: CGFloat, smile: Double, mouthOpen: Double) -> some View {
        ZStack {
            Ellipse().fill(Color.white).frame(width: u * 0.53, height: u * 0.48)
                .shadow(color: .black.opacity(0.06), radius: u * 0.025, y: u * 0.01)
            Ellipse().fill(Color(red: 1, green: 0.91, blue: 0.82))
                .frame(width: u * 0.39, height: u * 0.35).offset(y: u * 0.02)
            HStack(spacing: u * 0.30) { // 腮红
                Ellipse().fill(Color.pink.opacity(0.4)).frame(width: u * 0.09, height: u * 0.06)
                Ellipse().fill(Color.pink.opacity(0.4)).frame(width: u * 0.09, height: u * 0.06)
            }.offset(y: u * 0.055)
            HStack(spacing: u * 0.13) { // 眼睛（眨眼）
                Ellipse().fill(Color.black.opacity(0.85)).frame(width: u * 0.045, height: u * 0.045 * eyeOpen)
                Ellipse().fill(Color.black.opacity(0.85)).frame(width: u * 0.045, height: u * 0.045 * eyeOpen)
            }.offset(y: -u * 0.02)
            if mouthOpen > 0.08 { // 张嘴说话
                Ellipse().fill(Color(red: 0.54, green: 0.35, blue: 0.29))
                    .frame(width: u * 0.075, height: u * 0.09 * mouthOpen)
                    .offset(y: u * 0.085)
            } else { // 微笑
                Path { p in
                    let w = u * (0.035 + smile * 0.035)
                    p.move(to: CGPoint(x: -w, y: 0))
                    p.addQuadCurve(to: CGPoint(x: w, y: 0),
                                   control: CGPoint(x: 0, y: u * (0.03 + smile * 0.05)))
                }
                .stroke(Color(red: 0.42, green: 0.29, blue: 0.23),
                        style: StrokeStyle(lineWidth: u * 0.014, lineCap: .round))
                .frame(width: u * 0.2, height: u * 0.1)
                .offset(y: u * 0.065)
            }
            if working && !whiteCircle { // 工作耳机
                Circle().stroke(Color.gray.opacity(0.7), lineWidth: u * 0.035)
                    .frame(width: u * 0.54, height: u * 0.54).offset(y: -u * 0.04)
            }
        }
    }
}

private struct AnyShape: Shape {
    private let pathFn: (CGRect) -> Path
    init<S: Shape>(_ shape: S) { pathFn = { shape.path(in: $0) } }
    func path(in rect: CGRect) -> Path { pathFn(rect) }
}

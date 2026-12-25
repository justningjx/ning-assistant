import SwiftUI

/// 小白形象 v0.6.6：恢复真实毛茸茸全身图（Resources/mascot.png），样子不变，只让它能动。
/// 动画只做整图变换：呼吸摇摆、点头、弹跳、挥手感倾斜、说话律动，不再分层手绘。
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

    private func content(t: Double) -> some View {
        var rot = sin(t * 0.55) * 2.4
        var tx = sin(t * 0.55) * size * 0.02
        var ty = 0.0
        var sy = 1 + sin(t * 1.7) * 0.015
        if working { // 说话/思考律动
            ty = -abs(sin(t * 3.6)) * size * 0.02
            rot = sin(t * 1.8) * 3 - 2
            sy = 1 + sin(t * 6.5) * 0.012
        } else {
            let wave = t.truncatingRemainder(dividingBy: 8.0) // 每8秒挥手感倾斜
            if wave > 6.2 {
                let lift = sin(min(1, (wave - 6.2) / 1.8) * .pi)
                rot += lift * (6 + sin(t * 14) * 3)
                ty = -lift * size * 0.02
            }
        }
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
        }
        .frame(width: size, height: fullBody ? size * 1.22 : size)
        .clipShape(fullBody ? AnyShape(Rectangle()) : AnyShape(Circle()))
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

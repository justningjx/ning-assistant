import SwiftUI

/// 小白形象：优先用打包的图片资源（mascot），没有时用 SwiftUI 画的白色圆脸兜底。
/// 图片二进制无法经连接器入仓时，CI 构建走兜底形象；本地放图方法见 ios/README.md。
struct MascotView: View {
    var size: CGFloat = 44
    var working: Bool = false
    var fullBody: Bool = false // v0.6.3 全身站立形象（非圆圈裁切）
    var whiteCircle: Bool = false // 通话大圆头像白色圆底
    @State private var bob = false

    var body: some View {
        ZStack {
            if !fullBody { Circle().fill(whiteCircle ? Color.white : Color(red: 0.91, green: 0.91, blue: 0.92)) }
            if let img = UIImage(named: working && !fullBody && !whiteCircle ? "mascot_working" : "mascot") // v0.6.4 通话头像不切工作图 {
                if fullBody {
                    Image(uiImage: img).resizable().scaledToFit()
                } else {
                    Image(uiImage: img).resizable().scaledToFill().clipShape(Circle())
                }
            } else {
                drawnMascot
            }
        }
        .frame(width: size, height: fullBody ? size * 1.35 : size)
        .offset(y: bob ? -2 : 2)
        .rotationEffect(.degrees(bob ? (working ? -5 : 3) : (working ? -2 : -3))) // v0.6.4 摇头晃脑/歪头思考
        .animation(.easeInOut(duration: 1.6).repeatForever(autoreverses: true), value: bob)
        .onAppear { bob = true }
    }

    private var drawnMascot: some View {
        GeometryReader { geo in
            let w = geo.size.width
            ZStack {
                // 胖胖的白色身体
                Ellipse().fill(Color.white)
                    .frame(width: w * 0.72, height: w * 0.82)
                    .shadow(color: .black.opacity(0.08), radius: w * 0.03, y: w * 0.02)
                // 脸
                Ellipse().fill(Color(red: 1.0, green: 0.92, blue: 0.85))
                    .frame(width: w * 0.44, height: w * 0.36)
                    .offset(y: -w * 0.16)
                // 眼睛
                HStack(spacing: w * 0.16) {
                    Circle().fill(Color.black.opacity(0.8)).frame(width: w * 0.055, height: w * 0.055)
                    Circle().fill(Color.black.opacity(0.8)).frame(width: w * 0.055, height: w * 0.055)
                }
                .offset(y: -w * 0.18)
                // 腮红
                HStack(spacing: w * 0.30) {
                    Ellipse().fill(Color.pink.opacity(0.45)).frame(width: w * 0.10, height: w * 0.06)
                    Ellipse().fill(Color.pink.opacity(0.45)).frame(width: w * 0.10, height: w * 0.06)
                }
                .offset(y: -w * 0.10)
                // 小嘴
                Capsule().fill(Color.black.opacity(0.55))
                    .frame(width: w * 0.07, height: w * 0.018)
                    .offset(y: -w * 0.11)
                if working && !whiteCircle {
                    // 工作时：小笔记本
                    RoundedRectangle(cornerRadius: w * 0.03)
                        .fill(Color.gray.opacity(0.75))
                        .frame(width: w * 0.42, height: w * 0.28)
                        .offset(y: w * 0.22)
                }
            }
            .frame(width: w, height: w)
        }
    }
}

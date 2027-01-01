import SwiftUI

/// 小白形象：默认小胖（mascot_pang，纯白绒毛、原脸粉腮红），第二形象小白猫（mascot_cat）
/// 设置里可切换（UserDefaults mascot_skin=xiaopang 默认 / xiaocat；旧值 xiaobai=原小白保留）。
/// 闲时全身无道具、说话张嘴手势、工作(working)小圆圈戴耳机抱电脑打字、开心蹦跳；平滑交叉淡入。
/// 动画只做整图变换，样子不变；v0.6.7 动作自然化：非对称呼吸、相位错开、
/// 伪随机小动作（歪头/小跳/伸懒腰/点头/挥手感）、说话音节包络，缓入缓出不生硬。
struct MascotView: View {
    var size: CGFloat = 44
    var working: Bool = false
    // v0.7.18 逐帧状态机（与安卓同帧表）：idle/listening/speaking/thinking/working/happy/wave/sleepy
    var state: MascotState = .idle
    var fullBody: Bool = false
    var whiteCircle: Bool = false
    @State private var start = Date()
    private var skin: String { UserDefaults.standard.string(forKey: "mascot_skin") ?? "xiaopang" }
    private var catSkin: Bool { skin == "xiaocat" }
    private var sheepSkin: Bool { skin == "xiaosheep" }
    private var pangSkin: Bool { skin != "xiaocat" && skin != "xiaobai" && skin != "xiaosheep" }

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
        if working { // 工作打字律动：细碎上下+头轻点，不机械等幅
            let typeAmp = 0.6 + 0.4 * sin(t * 2.3 + 1.0)
            ty += abs(sin(t * 10.5)) * size * 0.0045 * typeAmp
            rot += -2.6 + sin(t * 5.25) * 0.55 * typeAmp // 歪头看屏幕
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
        // v0.7.18 逐帧姿态采样（帧表见 AgentHub.swift MascotFrames），圆圈背景不动
        let pose = MascotFrames.sample(working ? .working : state, time: t)
        // 真图切片层参数：眨眼/弯眼/嘴巴/双臂，全部裁自同一张真图，绝不重绘
        let blinkP = (t.truncatingRemainder(dividingBy: 3.7)) / 0.22
        let blink = max(blinkP < 1 ? sin(blinkP * .pi) : 0.0, 1 - pose.eyeOpen)
        let mouth = pose.mouth
        let armSwing = pose.armL * 8.0
        let armSwingR = pose.armR * 8.0
        return ZStack {
          Group {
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
            patch(x: catSkin ? 0.20 : 0.30, y: fullBody ? (catSkin ? 0.255 : 0.17) : 0.28,
                  w: catSkin ? 0.34 : 0.40, h: 0.11)
                .scaleEffect(x: 1, y: 1 - blink * 0.8, anchor: UnitPoint(x: 0.5, y: 0.5))
                .offset(x: tx, y: ty + (fullBody ? 0 : size * 0.06))
            // 嘴巴切片：说话张合
            patch(x: catSkin ? 0.30 : 0.42, y: fullBody ? (catSkin ? 0.37 : 0.235) : 0.38,
                  w: catSkin ? 0.15 : 0.16, h: 0.06)
                .scaleEffect(x: 1 + mouth * 0.08, y: 1 + mouth * 0.5, anchor: UnitPoint(x: 0.5, y: 0.3))
                .offset(x: tx, y: ty + (fullBody ? 0 : size * 0.06))
            // 小猫双耳切片：竖起/耷拉独立（原小白无此层，catSkin 才显示）
            if catSkin {
                patch(x: 0.06, y: fullBody ? 0.03 : 0.10, w: 0.22, h: 0.20)
                    .rotationEffect(.degrees(-pose.earL * 7), anchor: UnitPoint(x: 0.7, y: 0.95))
                    .offset(x: tx, y: ty - pose.earL * size * 0.012 + (fullBody ? 0 : size * 0.06))
                patch(x: 0.47, y: fullBody ? 0.03 : 0.10, w: 0.22, h: 0.20)
                    .rotationEffect(.degrees(pose.earR * 7), anchor: UnitPoint(x: 0.3, y: 0.95))
                    .offset(x: tx, y: ty - pose.earR * size * 0.012 + (fullBody ? 0 : size * 0.06))
                // 小猫尾巴切片：摆动/抬起（全身才有尾）
                if fullBody {
                    patch(x: 0.68, y: 0.68, w: 0.32, h: 0.30)
                        .rotationEffect(.degrees(pose.tail * 9), anchor: UnitPoint(x: 0.05, y: 0.75))
                        .offset(x: tx, y: ty - pose.tailLift * size * 0.02)
                }
            }
            // 左臂/左前爪切片：肩部为轴摆动
            patch(x: catSkin ? 0.13 : 0.0, y: fullBody ? (catSkin ? 0.66 : 0.44) : 0.58,
                  w: catSkin ? 0.20 : 0.20, h: catSkin ? 0.32 : 0.36)
                .rotationEffect(.degrees(armSwing), anchor: UnitPoint(x: 0.85, y: 0.05))
                .offset(x: tx, y: ty + (fullBody ? 0 : size * 0.06))
            // 右臂切片：反相摆动
            patch(x: catSkin ? 0.38 : 0.80, y: fullBody ? (catSkin ? 0.66 : 0.44) : 0.58,
                  w: 0.20, h: catSkin ? 0.32 : 0.36)
                .rotationEffect(.degrees(armSwingR - pose.wave * sin(t * 9) * 10), anchor: UnitPoint(x: 0.15, y: 0.05))
                .offset(x: tx, y: ty + (fullBody ? 0 : size * 0.06))
          }
          .opacity(working ? 0 : 1)
          // 工作状态：小圆圈里戴耳机抱电脑打字（同一毛茸茸形象，只加道具）
          workingImage
            .resizable().scaledToFit()
            .frame(width: size, height: size)
            .clipShape(Circle())
            .offset(x: tx, y: ty)
            .rotationEffect(.degrees(rot), anchor: UnitPoint(x: 0.5, y: 0.92))
            .scaleEffect(working ? 1 : 0.92, anchor: UnitPoint(x: 0.5, y: 0.92))
            .opacity(working ? 1 : 0)
        }
        .animation(.easeInOut(duration: 0.35), value: working)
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

    private var workingImage: Image {
        if let path = Bundle.main.path(forResource: catSkin ? "mascot_cat_working" : (sheepSkin ? "mascot_sheep_working" : (pangSkin ? "mascot_pang_working" : "mascot_working")), ofType: "png"),
           let ui = UIImage(contentsOfFile: path) {
            return Image(uiImage: ui)
        }
        return mascotImage
    }

    private var mascotImage: Image {
        if let path = Bundle.main.path(forResource: catSkin ? "mascot_cat" : (sheepSkin ? "mascot_sheep" : (pangSkin ? "mascot_pang" : "mascot")), ofType: "png"),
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

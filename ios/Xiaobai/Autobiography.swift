import SwiftUI

/// 人生大事记 / 自传回忆（v0.7.8，照截图，与安卓同步）：
/// 通话久不聊且判定喜欢聊才主动问要不要写自传；不想被打扰绝不话唠；
/// 话题童年/求学/工作/家人/转折，温和追问，往事只存本机，整理成书导出；
/// 想聊其他话题也陪聊，不困在自传里。
enum Autobiography {
    static let topics = ["童年记忆", "求学岁月", "工作与选择", "家人与朋友", "人生的转折"]
    static let openers = [
        "从童年说起吧。小时候，家里是什么模样？有没有一件到现在还记得很清楚的小事？",
        "聊聊求学岁月吧。那时的课堂与伙伴，还记得吗？哪位老师或同学让你印象最深？",
        "说说工作与选择吧。初入社会时，有哪些难忘的事？第一份工作是怎样开始的？",
        "聊聊家人与朋友吧。这一路走来，有哪些珍重的相遇？谁对你的影响最大？",
        "说说人生的转折吧。有没有一个决定或一次变故，让后来的路不一样了？",
    ]
    static let stages: [(String, String)] = [
        ("我的童年", "小时候，家里是什么模样？"), ("10", "那时的课堂与伙伴，还记得吗？"),
        ("20", "初入社会时，有哪些难忘的事？"), ("30", "三十岁之后，哪些经历仍记得？"),
        ("40", "在陌生的城市，怎样安下了家？"), ("50", "那时有哪些重要的转折？"),
        ("60", "这些年，有哪些难忘的人和事？"), ("70", "一路走来，有哪些珍重的相遇？"),
        ("80", "有哪些故事，还想讲给家人听？"), ("90", "这些年，什么让您最感欣慰？"),
        ("100", "这一生，最想留下哪段回忆？"), ("未知年岁", "用法说明：怎样留下人生…"),
    ]
    static let idlePrompt = "咱们就这样安安静静待着也挺好。要不，我陪你聊聊从前？把你的故事一段段讲给我听，我帮你整理成一本属于你自己的自传。想从童年说起，还是先聊聊家人？不想聊也没关系，咱们接着随便说话。"
    static let intro = "从一段往事说起，或聊聊人生感悟，我们整理成书。\n不用想好怎么说，想到哪儿说到哪儿就行；我会慢慢问，你慢慢讲。每一段都只存在这台手机上，攒多了就能导出成一本书。"

    static func wantsBio(_ s: String) -> Bool {
        ["写自传", "自传", "人生大事记", "回忆过往", "整理成书", "人生故事"].contains { s.contains($0) }
    }
    static func declines(_ s: String) -> Bool {
        ["不用了", "不想聊", "先不聊", "算了", "不写", "没兴趣"].contains(s) || s.contains("不想写自传")
    }
    static func wantsNoDisturb(_ s: String) -> Bool {
        ["别打扰", "不要打扰", "不想被打扰", "不要主动", "安静点", "话太多了", "太话唠"].contains { s.contains($0) }
    }
    static func wantsChatty(_ s: String) -> Bool {
        ["喜欢聊天", "多陪我聊", "陪我聊聊", "主动找我聊", "爱聊天"].contains { s.contains($0) }
    }
    static func topicOf(_ s: String) -> String? {
        if let t = topics.first(where: { s.contains($0) }) { return t }
        if s.contains("童年") || s.contains("小时候") { return topics[0] }
        if s.contains("求学") || s.contains("上学") || s.contains("老师") { return topics[1] }
        if s.contains("工作") || s.contains("上班") { return topics[2] }
        if s.contains("家人") || s.contains("朋友") || s.contains("奶奶") { return topics[3] }
        if s.contains("转折") || s.contains("决定") { return topics[4] }
        return nil
    }
    static func opener(_ topic: String) -> String {
        openers[topics.firstIndex(of: topic) ?? 0]
    }
    static func gentleReply(turn: Int, story: String) -> String {
        let head = turn <= 0 ? "谢谢你愿意把这一段讲给我听。" : "嗯，我听着呢，这一段我记下来了。"
        if story.count <= 6 { return head + "你慢慢说，那时候是什么情景？身边都有谁？" }
        let qs = ["我想先问一句：这段大概是你多大年纪、什么阶段的事？",
                  "后来呢？这件事之后，家里人有没有再提起过，还是就这么过去了，只有你自己一直记着？",
                  "那时候你心里是什么感受？现在再想起这一段，想法和当年一样吗？",
                  "这一段里，有没有哪句话、哪个人，到现在还留在你心里？"]
        return head + qs[turn % qs.count]
    }
    /// 判定习惯：喜欢聊（分>=2）才主动；不想被打扰/未知/冷却期绝不话唠。
    static func canPromptIdle(noDisturb: Bool, score: Int, lastPrompt: Double, now: Double) -> Bool {
        !noDisturb && score >= 2 && (lastPrompt == 0 || now - lastPrompt >= 3 * 24 * 3600)
    }
    static func bookText(stories: [String]) -> String {
        var sb = "# 人生大事记\n\n——一段段往事，慢慢讲，慢慢记。\n\n共 \(stories.count) 段往事。\n"
        if stories.isEmpty { return sb + "\n（还没有记下往事。和小白聊聊童年、求学、工作、家人或人生的转折，这里就会慢慢长成一本书。）\n" }
        for topic in topics {
            let inTopic = stories.filter { $0.hasPrefix(topic + "|") }
            if inTopic.isEmpty { continue }
            sb += "\n## \(topic)\n"
            for raw in inTopic {
                let parts = raw.split(separator: "|", maxSplits: 2).map(String.init)
                sb += "\n" + (parts.count > 2 ? parts[2] : raw) + "\n"
            }
        }
        return sb + "\n---\n（由小白陪聊整理，故事只存在你的手机上。）\n"
    }
}

/// 人生大事记页（照截图：宣纸底、红印、话题胶囊、时间线）。
struct AutobiographyView: View {
    @EnvironmentObject var store: Store
    var onStart: (String) -> Void
    private let paper = Color(red: 0.95, green: 0.93, blue: 0.89)
    private let ink = Color(red: 0.17, green: 0.15, blue: 0.13)
    private let chip = Color(red: 0.89, green: 0.82, blue: 0.75)
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    Text("人生大事记").font(.largeTitle.bold()).foregroundColor(ink)
                    Spacer()
                    Text("记").font(.headline).foregroundColor(.white)
                        .padding(8).background(Color(red: 0.69, green: 0.23, blue: 0.18))
                        .clipShape(RoundedRectangle(cornerRadius: 6))
                }
                Text("点击故事卡片，翻阅往事").foregroundColor(.secondary)
                Text("从一段往事说起，或聊聊人生感悟，我们整理成书。")
                    .font(.title3.bold()).foregroundColor(ink).padding(.top, 10)
                ForEach(Autobiography.topics, id: \.self) { topic in
                    Button(topic) { onStart(topic) }
                        .font(.body).foregroundColor(ink)
                        .padding(.horizontal, 20).padding(.vertical, 13)
                        .background(chip).clipShape(Capsule())
                }
                Toggle("主动陪聊（通话久不聊、且你喜欢聊时才轻轻问一句；关掉绝不打扰）",
                       isOn: Binding(get: { !store.bioNoDisturb },
                                     set: { store.setBioNoDisturb(!$0) }))
                    .font(.footnote).padding(.top, 8)
                Text("人生时间线 · 已记 \(store.lifeStories.count) 段")
                    .font(.headline).foregroundColor(ink).padding(.top, 16)
                ForEach(Array(Autobiography.stages.enumerated()), id: \.offset) { _, stage in
                    HStack(alignment: .top, spacing: 14) {
                        VStack(alignment: .leading) {
                            Text(stage.0).font(stage.0.allSatisfy(\.isNumber) ? .largeTitle : .headline)
                                .foregroundColor(ink)
                            if stage.0.allSatisfy(\.isNumber) {
                                Text("岁之后").font(.caption).foregroundColor(.secondary)
                            }
                        }.frame(width: 92, alignment: .leading)
                        VStack(spacing: 0) {
                            Circle().fill(Color(red: 0.69, green: 0.23, blue: 0.18)).frame(width: 9, height: 9)
                            Rectangle().fill(Color(red: 0.79, green: 0.73, blue: 0.65)).frame(width: 1, height: 44)
                        }
                        Text(stage.1).foregroundColor(ink)
                        Spacer()
                    }
                    .contentShape(Rectangle())
                    .onTapGesture { if stage.0 != "未知年岁" { onStart(Autobiography.topicOf(stage.1) ?? "童年记忆") } }
                }
                ShareLink(item: Autobiography.bookText(stories: store.lifeStories)) {
                    Text(store.lifeStories.isEmpty ? "先聊一段往事" : "整理成书并导出")
                        .frame(maxWidth: .infinity).padding()
                        .background(ink).foregroundColor(.white)
                        .clipShape(RoundedRectangle(cornerRadius: 14))
                }.padding(.top, 16)
                Text("往事只存在这台手机上。不想聊自传也没关系，想聊什么小白都陪你聊。")
                    .font(.caption).foregroundColor(.secondary)
            }.padding(22)
        }.background(paper)
    }
}

import Foundation
import UIKit

/// v0.7.25 真文件交付（iOS 同步安卓逻辑，未编译验证）：
/// PPT/Word/PDF/Excel/文本本机真生成，聊天里直接给文件卡，不给链接、不空口承诺。
/// PPTX/DOCX/XLSX 用手写 stored-zip + OpenXML（与安卓同一套 XML 结构），PDF 用 UIGraphicsPDFRenderer。
enum FileMaker {
    struct Intent { let type: String; let topic: String }
    struct Section { let head: String; var lines: [String] }
    struct Doc { var title: String; var subtitle: String; var sections: [Section] }

    // MARK: 意图解析（与安卓 FileMaker.parseIntent 同规则）
    static func parseIntent(_ q: String) -> Intent? {
        let t = q.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !t.isEmpty, t.count <= 120 else { return nil }
        let low = t.lowercased()
        if t.range(of: #"(能不能|可以吗|会不会|你会|是什么|怎么(做|生成|打开))"#,
                   options: .regularExpression) != nil { return nil }
        if t.range(of: #"(能|会).{0,12}吗[？?]?$"#,
                   options: .regularExpression) != nil { return nil }
        let typeKeys: [(String, String)] = [
            ("pptx", "pptx|ppt|幻灯片|演示文稿|课件"),
            ("xlsx", "xlsx|excel|电子表格|表格文件|表格"),
            ("docx", "docx|word|文档"),
            ("pdf", "pdf"),
            ("md", "markdown|md文件|\\.md"),
            ("txt", "txt|文本文件|记事本"),
        ]
        var type: String? = nil
        for (ty, pat) in typeKeys where low.range(of: pat, options: .regularExpression) != nil {
            type = ty; break
        }
        guard let fileType = type else { return nil }
        let hasVerb = t.range(of: "(生成|制作|做|写|导出|整理|弄|来|给我|帮我)",
                              options: .regularExpression) != nil
        let bare = t.count <= 40 && !t.contains("？") && !t.contains("?")
        guard hasVerb || bare else { return nil }
        return Intent(type: fileType, topic: extractTopic(t))
    }

    static func extractTopic(_ t: String) -> String {
        let pats = [#"包含(.+?)内容"#, #"关于(.+?)(?:的|内容|$)"#,
                    #"主题(?:是|为)?[:：]?(.+?)(?:的|，|。|$)"#, #"讲(.+?)(?:的|，|。|$)"#,
                    #"(?i)(?:ppt|word|excel|pdf|文档|表格|幻灯片|文件)[:：]\s*(.+)$"#,
                    #"(?i)(?:生成|制作|做|写|导出|整理|弄|来|给我|帮我)(?:一个|一份|个|份)?(.+?)的(?:ppt|word|excel|pdf|文档|表格|幻灯片|课件|文件)"#,
                    #"(?i)(?:生成|制作|做|写|导出|整理|弄|来|给我|帮我)(?:一个|一份|个|份)?(.+?)(?:ppt|word|excel|pdf|文档|表格|幻灯片|课件)"#]
        var topic: String? = nil
        for pat in pats {
            if let re = try? NSRegularExpression(pattern: pat),
               let m = re.firstMatch(in: t, range: NSRange(t.startIndex..., in: t)),
               let r = Range(m.range(at: 1), in: t) {
                let cand = String(t[r]).trimmingCharacters(in: .whitespaces)
                if cand.count >= 2 { topic = cand; break }
            }
        }
        var s = topic ?? t
        s = s.replacingOccurrences(of: #"(?i)(pptx?|word|excel|pdf|markdown|txt|md|文档|表格|幻灯片|演示文稿|课件|文件|内容)"#,
                                   with: "", options: .regularExpression)
        s = s.replacingOccurrences(of: #"^(帮我|请|麻烦|生成|制作|做|写|导出|整理|弄|来|给我|一个|一份|个|份|包含|关于|成|的|了|：|:)+"#,
                                   with: "", options: .regularExpression)
        s = s.replacingOccurrences(of: #"(的|了|吧|呀|啊|。|，|！|!|？|\?)+$"#,
                                   with: "", options: .regularExpression)
        s = s.trimmingCharacters(in: .whitespaces)
        if s.count < 2 { s = "我的主题" }
        return String(s.prefix(40))
    }

    static func typeLabel(_ type: String) -> String {
        switch type {
        case "pptx": return "PPT"
        case "docx": return "Word文档"
        case "xlsx": return "Excel表格"
        case "pdf": return "PDF"
        case "md": return "Markdown"
        default: return "文本文件"
        }
    }
    static func icon(_ name: String) -> String {
        let n = name.lowercased()
        if n.hasSuffix(".pptx") { return "📊" }
        if n.hasSuffix(".docx") { return "📝" }
        if n.hasSuffix(".xlsx") { return "📈" }
        if n.hasSuffix(".pdf") { return "📕" }
        return "📄"
    }

    // MARK: 本机模板内容（与安卓同结构；配模型大纲在 iOS 暂走模板并如实说明）
    static func templateContent(_ topic: String) -> Doc {
        let fmt = DateFormatter(); fmt.dateFormat = "yyyy年M月d日"; fmt.locale = Locale(identifier: "zh_CN")
        var d = Doc(title: topic, subtitle: "小白本机生成 · \(fmt.string(from: Date()))", sections: [])
        if topic.contains("佛汝德") || topic.lowercased().contains("froude") {
            d.sections = [
                Section(head: "什么是佛汝德数", lines: [
                    "佛汝德数 Fr 是惯性力与重力之比的无量纲数，用来判别水流流态。",
                    "明渠水流：Fr = v / √(g·h)，v 为断面平均流速，h 为水力水深。",
                    "船舶运动：Fr = v / √(g·L)，L 为船长，用来比较兴波阻力。"]),
                Section(head: "流态判别", lines: [
                    "Fr < 1：缓流，扰动能向上游传播，下游水位会影响上游。",
                    "Fr = 1：临界流，水深为临界水深，断面比能最小。",
                    "Fr > 1：急流，扰动只能向下游传播。"]),
                Section(head: "实验步骤", lines: [
                    "1. 检查水槽、量水堰与测针，调平槽底，记录槽宽。",
                    "2. 开启水泵，量水堰测流量 Q，待水流稳定。",
                    "3. 沿程测水深 h，算平均流速 v = Q/A。",
                    "4. 计算各断面 Fr，判别流态并记录水面形态。",
                    "5. 改变流量或底坡，重复测量三种流态。"]),
                Section(head: "总结", lines: [
                    "Fr 是明渠流态判别的核心指标，缓流受下游控制、急流受上游控制。",
                    "误差主要来自水深测量与流量波动，整理表格画 Fr 沿程曲线。"]),
            ]
            return d
        }
        d.sections = [
            Section(head: "概述", lines: ["本文件围绕「\(topic)」展开，先说清它是什么、为什么重要。",
                                         "阅读顺序：概述 → 核心要点 → 实施步骤 → 注意事项 → 总结。"]),
            Section(head: "背景与意义", lines: ["\(topic)的来历与应用场景。", "它解决的核心问题与当前趋势。"]),
            Section(head: "核心要点", lines: ["要点一：基本概念与关键术语。", "要点二：最重要的原理或方法，配具体例子。",
                                            "要点三：常见误区与正确做法对照。"]),
            Section(head: "实施步骤", lines: ["第一步：明确目标与范围，准备材料。", "第二步：按顺序推进并记录。",
                                            "第三步：检查结果，修正偏差。", "第四步：整理成稿并复盘。"]),
            Section(head: "注意事项", lines: ["时间与资源留余量。", "关键数据注明来源，不确定处如实标注。"]),
            Section(head: "总结", lines: ["\(topic)的核心是把概念、方法与步骤串成一条线。", "下一步：动手做一遍，在实践中补齐细节。"]),
        ]
        return d
    }

    // MARK: 生成入口：返回带 [[FILE:path]] 标记的回复（显示时转文件卡）
    static func generate(type rawType: String, topic rawTopic: String) -> String {
        var type = rawType.lowercased().replacingOccurrences(of: ".", with: "")
        if type == "ppt" { type = "pptx" }
        if type == "word" || type == "doc" { type = "docx" }
        if type == "excel" || type == "xls" { type = "xlsx" }
        let topic = rawTopic.trimmingCharacters(in: .whitespaces).isEmpty ? "我的主题" : rawTopic
        let doc = templateContent(topic)
        do {
            let dir = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
                .appendingPathComponent("files", isDirectory: true)
            try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            var base = topic.replacingOccurrences(of: #"[\\/:*?"<>|\s]+"#, with: "_",
                                                  options: .regularExpression)
            base = String(base.prefix(30))
            var url = dir.appendingPathComponent("\(base).\(type)")
            if FileManager.default.fileExists(atPath: url.path) {
                let fmt = DateFormatter(); fmt.dateFormat = "MMdd-HHmm"
                url = dir.appendingPathComponent("\(base)-\(fmt.string(from: Date())).\(type)")
            }
            switch type {
            case "pptx": try writePptx(url, doc)
            case "docx": try writeDocx(url, doc)
            case "xlsx": try writeXlsx(url, doc)
            case "pdf": try writePdf(url, doc)
            case "md": try writeText(url, doc, md: true)
            default: try writeText(url, doc, md: false)
            }
            return "\(typeLabel(type))做好了，文件就在下面，点卡片就能打开。（内容是本机模板版。）\n[[FILE:\(url.path)]]"
        } catch {
            return "文件没生成成功，你再说一次「生成\(topic)的\(typeLabel(type))」，我重试。"
        }
    }

    // MARK: stored-zip（无压缩，Office/WPS 可开）
    static func zipData(_ entries: [(String, String)]) -> Data {
        var out = Data(); var central = Data()
        for (name, content) in entries {
            let nameData = Data(name.utf8); let data = Data(content.utf8)
            let crc = crc32(data); let offset = out.count
            out.append(le32(0x04034b50)); out.append(le16(20)); out.append(le16(0x0800))
            out.append(le16(0)); out.append(le16(0)); out.append(le16(0x21))
            out.append(le32(crc)); out.append(le32(UInt32(data.count))); out.append(le32(UInt32(data.count)))
            out.append(le16(UInt16(nameData.count))); out.append(le16(0))
            out.append(nameData); out.append(data)
            central.append(le32(0x02014b50)); central.append(le16(20)); central.append(le16(20))
            central.append(le16(0x0800)); central.append(le16(0)); central.append(le16(0)); central.append(le16(0x21))
            central.append(le32(crc)); central.append(le32(UInt32(data.count))); central.append(le32(UInt32(data.count)))
            central.append(le16(UInt16(nameData.count)))
            central.append(le16(0)); central.append(le16(0)); central.append(le16(0)); central.append(le16(0))
            central.append(le32(0)); central.append(le32(UInt32(offset)))
            central.append(nameData)
        }
        let cdOffset = out.count
        out.append(central)
        out.append(le32(0x06054b50)); out.append(le16(0)); out.append(le16(0))
        out.append(le16(UInt16(entries.count))); out.append(le16(UInt16(entries.count)))
        out.append(le32(UInt32(central.count))); out.append(le32(UInt32(cdOffset))); out.append(le16(0))
        return out
    }
    static func le16(_ v: UInt16) -> Data { Data([UInt8(v & 0xff), UInt8(v >> 8)]) }
    static func le32(_ v: UInt32) -> Data {
        Data([UInt8(v & 0xff), UInt8((v >> 8) & 0xff), UInt8((v >> 16) & 0xff), UInt8(v >> 24)])
    }
    static func crc32(_ data: Data) -> UInt32 {
        var table = [UInt32](repeating: 0, count: 256)
        for i in 0..<256 {
            var c = UInt32(i)
            for _ in 0..<8 { c = (c & 1) != 0 ? 0xEDB88320 ^ (c >> 1) : c >> 1 }
            table[i] = c
        }
        var crc: UInt32 = 0xFFFFFFFF
        for b in data { crc = table[Int((crc ^ UInt32(b)) & 0xff)] ^ (crc >> 8) }
        return crc ^ 0xFFFFFFFF
    }
    static func esc(_ s: String) -> String {
        s.replacingOccurrences(of: "&", with: "&amp;")
         .replacingOccurrences(of: "<", with: "&lt;")
         .replacingOccurrences(of: ">", with: "&gt;")
         .replacingOccurrences(of: "\"", with: "&quot;")
    }
    static let head = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"

    // MARK: PPTX / DOCX / XLSX（XML 结构与安卓一致，简化版）
    static func writePptx(_ url: URL, _ doc: Doc) throws {
        var slides: [(String, String, Bool)] = [(doc.title, doc.subtitle, true)]
        for s in doc.sections {
            slides.append((s.head, s.lines.map { "• \($0)" }.joined(separator: "\n"), false))
        }
        slides.append(("谢谢", "\(doc.title)\n小白本机生成", true))
        let n = slides.count
        var ct = head + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
            + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
            + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
            + "<Override PartName=\"/ppt/presentation.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml\"/>"
            + "<Override PartName=\"/ppt/slideMasters/slideMaster1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml\"/>"
            + "<Override PartName=\"/ppt/slideLayouts/slideLayout1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml\"/>"
            + "<Override PartName=\"/ppt/theme/theme1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.theme+xml\"/>"
        for i in 1...n {
            ct += "<Override PartName=\"/ppt/slides/slide\(i).xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>"
        }
        ct += "</Types>"
        var pres = head + "<p:presentation xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" "
            + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" "
            + "xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\">"
            + "<p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"rId1\"/></p:sldMasterIdLst><p:sldIdLst>"
        var rels = head + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster\" Target=\"slideMasters/slideMaster1.xml\"/>"
        for i in 1...n {
            pres += "<p:sldId id=\"\(255 + i)\" r:id=\"rId\(i + 1)\"/>"
            rels += "<Relationship Id=\"rId\(i + 1)\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide\" Target=\"slides/slide\(i).xml\"/>"
        }
        pres += "</p:sldIdLst><p:sldSz cx=\"12192000\" cy=\"6858000\" type=\"screen16x9\"/></p:presentation>"
        rels += "</Relationships>"
        var entries: [(String, String)] = [
            ("[Content_Types].xml", ct),
            ("_rels/.rels", head + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"ppt/presentation.xml\"/></Relationships>"),
            ("ppt/presentation.xml", pres),
            ("ppt/_rels/presentation.xml.rels", rels),
            ("ppt/slideMasters/slideMaster1.xml", slideMaster),
            ("ppt/slideMasters/_rels/slideMaster1.xml.rels", head
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/>"
                + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme\" Target=\"../theme/theme1.xml\"/></Relationships>"),
            ("ppt/slideLayouts/slideLayout1.xml", slideLayout),
            ("ppt/slideLayouts/_rels/slideLayout1.xml.rels", head
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster\" Target=\"../slideMasters/slideMaster1.xml\"/></Relationships>"),
            ("ppt/theme/theme1.xml", theme),
        ]
        for (i, s) in slides.enumerated() {
            entries.append(("ppt/slides/slide\(i + 1).xml", slideXml(s.0, s.1, s.2)))
            entries.append(("ppt/slides/_rels/slide\(i + 1).xml.rels", head
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/></Relationships>"))
        }
        try zipData(entries).write(to: url)
    }
    static func shape(_ id: Int, _ x: Int, _ y: Int, _ cx: Int, _ cy: Int,
                      _ fill: String?, _ text: String?, _ sz: Int, _ bold: Bool, _ color: String) -> String {
        var s = "<p:sp><p:nvSpPr><p:cNvPr id=\"\(id)\" name=\"s\(id)\"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr><p:spPr>"
            + "<a:xfrm><a:off x=\"\(x)\" y=\"\(y)\"/><a:ext cx=\"\(cx)\" cy=\"\(cy)\"/></a:xfrm>"
            + "<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom>"
        s += fill != nil ? "<a:solidFill><a:srgbClr val=\"\(fill!)\"/></a:solidFill>" : "<a:noFill/>"
        s += "<a:ln><a:noFill/></a:ln></p:spPr>"
        if let text = text {
            s += "<p:txBody><a:bodyPr wrap=\"square\"><a:normAutofit/></a:bodyPr><a:lstStyle/>"
            for line in text.split(separator: "\n", omittingEmptySubsequences: false) {
                s += "<a:p><a:pPr><a:lnSpc><a:spcPct val=\"130000\"/></a:lnSpc>"
                    + "<a:spcAft><a:spcPts val=\"800\"/></a:spcAft></a:pPr>"
                    + "<a:r><a:rPr lang=\"zh-CN\" sz=\"\(sz)\"\(bold ? " b=\"1\"" : "") dirty=\"0\">"
                    + "<a:solidFill><a:srgbClr val=\"\(color)\"/></a:solidFill>"
                    + "<a:latin typeface=\"Microsoft YaHei\"/><a:ea typeface=\"Microsoft YaHei\"/></a:rPr>"
                    + "<a:t>\(esc(String(line)))</a:t></a:r></a:p>"
            }
            s += "</p:txBody>"
        }
        return s + "</p:sp>"
    }
    static func slideXml(_ title: String, _ body: String, _ titlePage: Bool) -> String {
        var s = head + "<p:sld xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" "
            + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" "
            + "xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\"><p:cSld><p:spTree>"
            + "<p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>"
            + "<p:grpSpPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/>"
            + "<a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"0\" cy=\"0\"/></a:xfrm></p:grpSpPr>"
        s += shape(2, 0, 0, 12192000, 6858000, titlePage ? "1F4E79" : "FFFFFF", nil, 0, false, "000000")
        if titlePage {
            s += shape(3, 914400, 2286000, 10363200, 1600000, nil, title, 4000, true, "FFFFFF")
            if !body.isEmpty {
                s += shape(4, 914400, 4000000, 10363200, 900000, nil, body, 2000, false, "D9E2F3")
            }
        } else {
            s += shape(3, 685800, 457200, 10820400, 900000, nil, title, 3200, true, "1F4E79")
            s += shape(4, 685800, 1371600, 1828800, 68580, "2E75B6", nil, 0, false, "000000")
            s += shape(5, 685800, 1645920, 10820400, 4754880, nil, body, 2000, false, "262626")
        }
        return s + "</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>"
    }
    static var slideMaster: String {
        head + "<p:sldMaster xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" "
            + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" "
            + "xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\"><p:cSld><p:spTree>"
            + "<p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>"
            + "<p:grpSpPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/>"
            + "<a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"0\" cy=\"0\"/></a:xfrm></p:grpSpPr></p:spTree></p:cSld>"
            + "<p:clrMap bg1=\"lt1\" tx1=\"dk1\" bg2=\"lt2\" tx2=\"dk2\" accent1=\"accent1\" accent2=\"accent2\" "
            + "accent3=\"accent3\" accent4=\"accent4\" accent5=\"accent5\" accent6=\"accent6\" hlink=\"hlink\" folHlink=\"folHlink\"/>"
            + "<p:sldLayoutIdLst><p:sldLayoutId id=\"2147483649\" r:id=\"rId1\"/></p:sldLayoutIdLst>"
            + "<p:txStyles><p:titleStyle/><p:bodyStyle/><p:otherStyle/></p:txStyles></p:sldMaster>"
    }
    static var slideLayout: String {
        head + "<p:sldLayout xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" "
            + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" "
            + "xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\" type=\"blank\" preserve=\"1\">"
            + "<p:cSld name=\"Blank\"><p:spTree>"
            + "<p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>"
            + "<p:grpSpPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/>"
            + "<a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"0\" cy=\"0\"/></a:xfrm></p:grpSpPr>"
            + "</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sldLayout>"
    }
    static var theme: String {
        head + "<a:theme xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" name=\"Xiaobai\">"
            + "<a:themeElements><a:clrScheme name=\"Xiaobai\">"
            + "<a:dk1><a:sysClr val=\"windowText\" lastClr=\"000000\"/></a:dk1>"
            + "<a:lt1><a:sysClr val=\"window\" lastClr=\"FFFFFF\"/></a:lt1>"
            + "<a:dk2><a:srgbClr val=\"1F4E79\"/></a:dk2><a:lt2><a:srgbClr val=\"D9E2F3\"/></a:lt2>"
            + "<a:accent1><a:srgbClr val=\"2E75B6\"/></a:accent1><a:accent2><a:srgbClr val=\"ED7D31\"/></a:accent2>"
            + "<a:accent3><a:srgbClr val=\"A5A5A5\"/></a:accent3><a:accent4><a:srgbClr val=\"FFC000\"/></a:accent4>"
            + "<a:accent5><a:srgbClr val=\"5B9BD5\"/></a:accent5><a:accent6><a:srgbClr val=\"70AD47\"/></a:accent6>"
            + "<a:hlink><a:srgbClr val=\"0563C1\"/></a:hlink><a:folHlink><a:srgbClr val=\"954F72\"/></a:folHlink>"
            + "</a:clrScheme><a:fontScheme name=\"Xiaobai\">"
            + "<a:majorFont><a:latin typeface=\"Microsoft YaHei\"/><a:ea typeface=\"Microsoft YaHei\"/></a:majorFont>"
            + "<a:minorFont><a:latin typeface=\"Microsoft YaHei\"/><a:ea typeface=\"Microsoft YaHei\"/></a:minorFont>"
            + "</a:fontScheme><a:fmtScheme name=\"Xiaobai\">"
            + "<a:fillStyleLst><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill>"
            + "<a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill>"
            + "<a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:fillStyleLst>"
            + "<a:lnStyleLst><a:ln w=\"9525\"><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:ln>"
            + "<a:ln w=\"9525\"><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:ln>"
            + "<a:ln w=\"9525\"><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:ln></a:lnStyleLst>"
            + "<a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle>"
            + "<a:effectStyle><a:effectLst/></a:effectStyle>"
            + "<a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst>"
            + "<a:bgFillStyleLst><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill>"
            + "<a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill>"
            + "<a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:bgFillStyleLst>"
            + "</a:fmtScheme></a:themeElements></a:theme>"
    }

    static func writeDocx(_ url: URL, _ doc: Doc) throws {
        func para(_ text: String, _ style: String?) -> String {
            "<w:p>" + (style == nil ? "" : "<w:pPr><w:pStyle w:val=\"\(style!)\"/></w:pPr>")
                + "<w:r><w:t xml:space=\"preserve\">\(esc(text))</w:t></w:r></w:p>"
        }
        var body = head + "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>"
        body += para(doc.title, "Title")
        if !doc.subtitle.isEmpty { body += para(doc.subtitle, "Subtitle") }
        for s in doc.sections {
            body += para(s.head, "Heading1")
            for line in s.lines { body += para(line, nil) }
        }
        body += "<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/>"
            + "<w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\"/></w:sectPr></w:body></w:document>"
        let styles = head + "<w:styles xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">"
            + "<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Microsoft YaHei\" w:eastAsia=\"Microsoft YaHei\" w:hAnsi=\"Microsoft YaHei\"/>"
            + "<w:sz w:val=\"24\"/></w:rPr></w:rPrDefault></w:docDefaults>"
            + "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/></w:style>"
            + "<w:style w:type=\"paragraph\" w:styleId=\"Title\"><w:name w:val=\"Title\"/>"
            + "<w:pPr><w:jc w:val=\"center\"/></w:pPr><w:rPr><w:b/><w:color w:val=\"1F4E79\"/><w:sz w:val=\"52\"/></w:rPr></w:style>"
            + "<w:style w:type=\"paragraph\" w:styleId=\"Subtitle\"><w:name w:val=\"Subtitle\"/>"
            + "<w:pPr><w:jc w:val=\"center\"/></w:pPr><w:rPr><w:color w:val=\"595959\"/><w:sz w:val=\"28\"/></w:rPr></w:style>"
            + "<w:style w:type=\"paragraph\" w:styleId=\"Heading1\"><w:name w:val=\"heading 1\"/>"
            + "<w:rPr><w:b/><w:color w:val=\"1F4E79\"/><w:sz w:val=\"36\"/></w:rPr></w:style></w:styles>"
        let entries: [(String, String)] = [
            ("[Content_Types].xml", head
                + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>"
                + "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/></Types>"),
            ("_rels/.rels", head
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>"),
            ("word/_rels/document.xml.rels", head
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>"),
            ("word/styles.xml", styles),
            ("word/document.xml", body),
        ]
        try zipData(entries).write(to: url)
    }

    static func writeXlsx(_ url: URL, _ doc: Doc) throws {
        func cell(_ ref: String, _ value: String, _ style: Int) -> String {
            "<c r=\"\(ref)\" t=\"inlineStr\" s=\"\(style)\"><is><t xml:space=\"preserve\">\(esc(value))</t></is></c>"
        }
        var rows: [[String]] = [["章节", "要点", "说明"]]
        for s in doc.sections { for line in s.lines { rows.append([s.head, line, ""]) } }
        var sheet = head + "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
            + "<cols><col min=\"1\" max=\"1\" width=\"22\" customWidth=\"1\"/>"
            + "<col min=\"2\" max=\"2\" width=\"80\" customWidth=\"1\"/>"
            + "<col min=\"3\" max=\"3\" width=\"30\" customWidth=\"1\"/></cols><sheetData>"
        sheet += "<row r=\"1\" ht=\"28\" customHeight=\"1\">"
            + cell("A1", doc.title, 1) + cell("B1", doc.subtitle, 1) + cell("C1", "", 1) + "</row>"
        for (i, row) in rows.enumerated() {
            let r = i + 2
            sheet += "<row r=\"\(r)\" ht=\"\(i == 0 ? 24 : 36)\" customHeight=\"1\">"
            for (c, col) in ["A", "B", "C"].enumerated() {
                sheet += cell("\(col)\(r)", row[c], i == 0 ? 1 : 2)
            }
            sheet += "</row>"
        }
        sheet += "</sheetData></worksheet>"
        let sheetName = String(doc.title.replacingOccurrences(
            of: #"[\\/:*?\[\]]"#, with: "", options: .regularExpression).prefix(31))
        let entries: [(String, String)] = [
            ("[Content_Types].xml", head
                + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
                + "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/></Types>"),
            ("_rels/.rels", head
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>"),
            ("xl/workbook.xml", head
                + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" "
                + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
                + "<sheets><sheet name=\"\(esc(sheetName.isEmpty ? "Sheet1" : sheetName))\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>"),
            ("xl/_rels/workbook.xml.rels", head
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
                + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>"),
            ("xl/styles.xml", head
                + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Microsoft YaHei\"/></font>"
                + "<font><b/><sz val=\"12\"/><color rgb=\"FFFFFFFF\"/><name val=\"Microsoft YaHei\"/></font></fonts>"
                + "<fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill>"
                + "<fill><patternFill patternType=\"gray125\"/></fill>"
                + "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF1F4E79\"/></patternFill></fill></fills>"
                + "<borders count=\"1\"><border/></borders>"
                + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
                + "<cellXfs count=\"3\">"
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyAlignment=\"1\"><alignment vertical=\"center\" wrapText=\"1\"/></xf>"
                + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyAlignment=\"1\"><alignment vertical=\"center\" wrapText=\"1\"/></xf>"
                + "</cellXfs></styleSheet>"),
            ("xl/worksheets/sheet1.xml", sheet),
        ]
        try zipData(entries).write(to: url)
    }

    // MARK: PDF / 文本
    static func writePdf(_ url: URL, _ doc: Doc) throws {
        let pageRect = CGRect(x: 0, y: 0, width: 595, height: 842)
        let renderer = UIGraphicsPDFRenderer(bounds: pageRect)
        let data = renderer.pdfData { ctx in
            let margin: CGFloat = 56
            var y: CGFloat = margin
            func draw(_ text: String, _ font: UIFont, _ color: UIColor, _ gap: CGFloat) {
                let attrs: [NSAttributedString.Key: Any] = [.font: font, .foregroundColor: color]
                let h = (text as NSString).boundingRect(
                    with: CGSize(width: pageRect.width - margin * 2, height: .greatestFiniteMagnitude),
                    options: [.usesLineFragmentOrigin], attributes: attrs, context: nil).height
                if y + h > pageRect.height - margin { ctx.beginPage(); y = margin }
                (text as NSString).draw(
                    in: CGRect(x: margin, y: y, width: pageRect.width - margin * 2, height: h),
                    withAttributes: attrs)
                y += h + gap
            }
            ctx.beginPage()
            draw(doc.title, .boldSystemFont(ofSize: 26),
                 UIColor(red: 0x1F / 255, green: 0x4E / 255, blue: 0x79 / 255, alpha: 1), 10)
            if !doc.subtitle.isEmpty { draw(doc.subtitle, .systemFont(ofSize: 13), .gray, 24) }
            for s in doc.sections {
                draw(s.head, .boldSystemFont(ofSize: 17),
                     UIColor(red: 0x1F / 255, green: 0x4E / 255, blue: 0x79 / 255, alpha: 1), 8)
                for line in s.lines {
                    draw("• \(line)", .systemFont(ofSize: 13), .darkGray, 6)
                }
                y += 14
            }
        }
        try data.write(to: url)
    }
    static func writeText(_ url: URL, _ doc: Doc, md: Bool) throws {
        var s = (md ? "# " : "") + doc.title + "\n"
        if !doc.subtitle.isEmpty { s += doc.subtitle + "\n" }
        for sec in doc.sections {
            s += "\n" + (md ? "## \(sec.head)" : "【\(sec.head)】") + "\n"
            for line in sec.lines { s += (md ? "- " : "· ") + line + "\n" }
        }
        try s.write(to: url, atomically: true, encoding: .utf8)
    }
}

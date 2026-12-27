package com.justningjx.ningassistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * v0.7.25 真文件交付：PPT/Word/PDF/Excel/文本全部在本机生成真文件，聊天里直接给文件卡，
 * 绝不给链接、绝不空口承诺。PPTX/DOCX/XLSX 用 zip+OpenXML 手写最小可用格式（WPS/Office 可开），
 * PDF 用 android.graphics.pdf.PdfDocument。不依赖服务器、不花钱、卓易通可跑。
 * 配了模型时用模型生成大纲内容再落文件；没配/没网用本机模板并如实说明。
 */
public class FileMaker {

    public static class Section {
        public String head; public final List<String> lines = new ArrayList<>();
        Section(String h){ head = h; }
        Section add(String s){ if(s!=null && !s.trim().isEmpty()) lines.add(s.trim()); return this; }
    }
    public static class Doc {
        public String title = "", subtitle = "";
        public final List<Section> sections = new ArrayList<>();
    }
    public static class Intent {
        public String type, topic;
        Intent(String t, String topic){ type = t; this.topic = topic; }
    }

    // ================= 意图解析（确定性直达，不绕模型空口承诺） =================
    private static final String[][] TYPE_KEYS = {
        {"pptx", "pptx|ppt|幻灯片|演示文稿|课件"},
        {"xlsx", "xlsx|excel|电子表格|表格文件|表格"},
        {"docx", "docx|word|文档"},
        {"pdf",  "pdf"},
        {"md",   "markdown|md文件|\\.md"},
        {"txt",  "txt|文本文件|记事本"},
    };
    private static final String VERB = "(生成|制作|做|写|导出|整理|弄|来|给我|帮我)";

    /** 命中返回 Intent，否则 null。「生成一个包含佛汝德数实验内容的PPT」→ pptx/佛汝德数实验。 */
    public static Intent parseIntent(String q){
        if(q == null) return null;
        String t = q.trim();
        if(t.isEmpty() || t.length() > 120) return null;
        String low = t.toLowerCase(Locale.ROOT);
        // 问句/能力询问不拦截，交给正常问答
        if(t.matches(".*(能不能|可以吗|会不会|你会|是什么|怎么(做|生成|打开)).*")) return null;
        if(t.matches(".*(能|会).{0,12}吗[？?]?$")) return null; // 「你能生成PPT吗」是问能力，不是下单
        if(t.matches("^(打开|下载|删除|发给我|把).*(ppt|word|excel|pdf|文档|表格).*")
                && !t.matches(".*" + VERB + ".*")) return null;
        String type = null, typeWord = null;
        for(String[] tk : TYPE_KEYS){
            Matcher m = Pattern.compile(tk[1], Pattern.CASE_INSENSITIVE).matcher(low);
            if(m.find()){ type = tk[0]; typeWord = m.group(); break; }
        }
        if(type == null) return null;
        boolean hasVerb = Pattern.compile(VERB).matcher(t).find();
        boolean bareRequest = t.length() <= 40 && !t.contains("？") && !t.contains("?")
            && (low.endsWith(typeWord) || t.endsWith("文件"));
        if(!hasVerb && !bareRequest) return null;
        return new Intent(type, extractTopic(t, typeWord));
    }

    static String extractTopic(String t, String typeWord){
        String topic = null;
        String[][] pats = {
            {"包含(.+?)内容", null},
            {"关于(.+?)(?:的|内容|$)", null},
            {"主题(?:是|为)?[:：]?(.+?)(?:的|，|。|$)", null},
            {"讲(.+?)(?:的|，|。|$)", null},
            {"(?:ppt|word|excel|pdf|文档|表格|幻灯片|文件)[:：]\\s*(.+)$", "i"},
            {VERB + "(?:一个|一份|个|份)?(.+?)的(?:ppt|word|excel|pdf|文档|表格|幻灯片|课件|文件)", "i"},
            {VERB + "(?:一个|一份|个|份)?(.+?)(?:ppt|word|excel|pdf|文档|表格|幻灯片|课件)", "i"},
        };
        for(String[] p : pats){
            Matcher m = Pattern.compile(p[0], "i".equals(p[1]) ? Pattern.CASE_INSENSITIVE : 0).matcher(t);
            if(m.find()){
                topic = m.group(m.groupCount()).trim();
                if(topic.length() >= 2) break;
                topic = null;
            }
        }
        if(topic == null) topic = t;
        topic = topic.replaceAll("(?i)(pptx?|word|excel|pdf|markdown|txt|md|文档|表格|幻灯片|演示文稿|课件|文件|内容)", "")
            .replaceAll("^(帮我|请|麻烦|生成|制作|做|写|导出|整理|弄|来|给我|一个|一份|个|份|包含|关于|成|的|了|：|:)+", "")
            .replaceAll("(的|了|吧|呀|啊|。|，|！|!|？|\\?)+$", "")
            .replaceAll("\\s+", " ").trim();
        if(topic.isEmpty() || topic.length() < 2) topic = "我的主题";
        if(topic.length() > 40) topic = topic.substring(0, 40);
        return topic;
    }

    public static String typeLabel(String type){
        switch(type){
            case "pptx": return "PPT";
            case "docx": return "Word文档";
            case "xlsx": return "Excel表格";
            case "pdf": return "PDF";
            case "md": return "Markdown";
            default: return "文本文件";
        }
    }
    public static String mimeOf(String name){
        String n = name.toLowerCase(Locale.ROOT);
        if(n.endsWith(".pptx")) return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
        if(n.endsWith(".docx")) return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        if(n.endsWith(".xlsx")) return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        if(n.endsWith(".pdf")) return "application/pdf";
        if(n.endsWith(".png")) return "image/png";
        if(n.endsWith(".jpg")||n.endsWith(".jpeg")) return "image/jpeg";
        if(n.endsWith(".md")) return "text/markdown";
        return "text/plain";
    }
    public static String iconOf(String name){
        String n = name.toLowerCase(Locale.ROOT);
        if(n.endsWith(".pptx")) return "📊";
        if(n.endsWith(".docx")) return "📝";
        if(n.endsWith(".xlsx")) return "📈";
        if(n.endsWith(".pdf")) return "📕";
        return "📄";
    }

    // ================= 内容：模型大纲优先，本机模板兜底 =================
    static Doc buildContent(Store store, String type, String topic, String extraContent, boolean[] usedModel){
        if(extraContent != null && extraContent.trim().length() >= 20){
            Doc d = parseOutline(extraContent, topic);
            if(d != null){ usedModel[0] = true; return d; }
        }
        if(store != null && store.hasUsableModel()){
            try{
                String sys = "你是文件大纲助手。只输出大纲，不要解释、不要链接。格式严格如下：\n"
                    + "# 标题\n副标题一行\n## 第一节标题\n- 要点一\n- 要点二\n## 第二节标题\n- 要点\n"
                    + "共 5 到 7 节，每节 3 到 5 个要点，要点是完整短句、内容真实具体。";
                List<String[]> hist = new ArrayList<>();
                hist.add(new String[]{"user", "为主题「" + topic + "」做一份" + typeLabel(type) + "的大纲内容。"});
                String out = ChatClient.chatCustom(store, sys, hist, null, partial -> {});
                Doc d = parseOutline(Tools.stripProtocol(out), topic);
                if(d != null && d.sections.size() >= 3){ usedModel[0] = true; return d; }
            }catch(Exception ignored){ /* 没网/模型失败 → 本机模板，如实说明 */ }
        }
        usedModel[0] = false;
        return templateContent(topic);
    }

    static Doc parseOutline(String text, String topic){
        if(text == null) return null;
        Doc d = new Doc(); d.title = topic;
        Section cur = null;
        for(String raw : text.split("\n")){
            String line = raw.trim();
            if(line.isEmpty()) continue;
            if(line.startsWith("##")){
                cur = new Section(line.replaceAll("^#+\\s*", ""));
                d.sections.add(cur);
            } else if(line.startsWith("#")){
                d.title = line.replaceAll("^#+\\s*", "");
            } else if(line.startsWith("-") || line.startsWith("·") || line.startsWith("*")){
                if(cur == null){ cur = new Section("要点"); d.sections.add(cur); }
                cur.add(line.replaceAll("^[-·*]\\s*", ""));
            } else if(cur == null && d.subtitle.isEmpty()){
                d.subtitle = line;
            } else if(cur != null){
                cur.add(line);
            }
        }
        d.sections.removeIf(s -> s.lines.isEmpty());
        return d.sections.isEmpty() ? null : d;
    }

    /** 本机模板：结构完整、按主题填充；已知主题给真实要点，未知主题给通用框架并标注模板版。 */
    static Doc templateContent(String topic){
        Doc d = new Doc();
        d.title = topic;
        d.subtitle = "小白本机生成 · " + new SimpleDateFormat("yyyy年M月d日", Locale.CHINA).format(new Date());
        if(topic.contains("佛汝德") || topic.toLowerCase(Locale.ROOT).contains("froude")){
            d.sections.add(new Section("什么是佛汝德数")
                .add("佛汝德数 Fr 是惯性力与重力之比的无量纲数，用来判别水流流态。")
                .add("明渠水流：Fr = v / √(g·h)，v 为断面平均流速，h 为水力水深，g 为重力加速度。")
                .add("船舶运动：Fr = v / √(g·L)，L 为船长，用来比较兴波阻力。"));
            d.sections.add(new Section("流态判别")
                .add("Fr < 1：缓流，水面扰动能向上游传播，下游水位会影响上游。")
                .add("Fr = 1：临界流，水深为临界水深，断面比能最小。")
                .add("Fr > 1：急流，扰动只能向下游传播，上游不受下游影响。"));
            d.sections.add(new Section("实验目的")
                .add("在水槽中改变流量与底坡，实测流速和水深，计算佛汝德数。")
                .add("观察缓流、临界流、急流的水面形态，验证 Fr 判别标准。")
                .add("记录水跃发生条件，理解急流向缓流过渡的消能现象。"));
            d.sections.add(new Section("实验步骤")
                .add("1. 检查水槽、量水堰与测针，调平槽底，记录槽宽。")
                .add("2. 开启水泵，用量水堰测流量 Q，待水流稳定。")
                .add("3. 沿程测各断面水深 h，算断面面积与平均流速 v = Q/A。")
                .add("4. 计算各断面 Fr，判别流态并记录水面形态。")
                .add("5. 改变流量或底坡，重复测量，凑齐三种流态数据。"));
            d.sections.add(new Section("数据处理与注意事项")
                .add("每个断面至少测三次水深取平均，减小读数误差。")
                .add("流速用水力学公式 v = Q/A 计算，单位统一用 m/s 与 m。")
                .add("水跃段水深变化剧烈，测点要加密，并拍照记录跃首位置。")
                .add("实验后整理 Q、h、v、Fr 表格，画 Fr 沿程变化曲线。"));
            d.sections.add(new Section("总结")
                .add("Fr 把流速、水深与重力联系起来，是明渠流态判别的核心指标。")
                .add("缓流受下游控制、急流受上游控制，工程设计中要据此布置建筑物。")
                .add("本次实验数据与理论判别一致，误差主要来自水深测量与流量波动。"));
            return d;
        }
        d.sections.add(new Section("概述")
            .add("本文件围绕「" + topic + "」展开，先说清它是什么、为什么重要。")
            .add("目标读者：希望快速了解" + topic + "全貌的人。")
            .add("阅读顺序：概述 → 核心要点 → 实施步骤 → 注意事项 → 总结。"));
        d.sections.add(new Section("背景与意义")
            .add(topic + "的来历与应用场景。")
            .add("它解决的核心问题，以及不用它会有什么不便。")
            .add("当前的发展现状与趋势。"));
        d.sections.add(new Section("核心要点")
            .add("要点一：" + topic + "的基本概念与关键术语。")
            .add("要点二：最重要的原理或方法，配一个具体例子说明。")
            .add("要点三：常见误区与正确做法对照。"));
        d.sections.add(new Section("实施步骤")
            .add("第一步：明确目标与范围，准备所需材料。")
            .add("第二步：按顺序推进，每一步留好记录。")
            .add("第三步：检查结果，对照目标修正偏差。")
            .add("第四步：整理成稿，复盘可改进之处。"));
        d.sections.add(new Section("注意事项")
            .add("时间与资源要留余量，避免最后赶工。")
            .add("关键数据注明来源，不确定的地方如实标注。")
            .add("重要节点先小范围验证，再全面展开。"));
        d.sections.add(new Section("总结")
            .add(topic + "的核心是把概念、方法与步骤串成一条线。")
            .add("下一步：按实施步骤动手做一遍，在实践中补齐细节。"));
        return d;
    }

    // ================= 生成入口 =================
    /** 生成真文件并返回带 [[FILE:path]] 标记的回复（标记只在内部流转，显示时转文件卡）。 */
    public static String generate(Context ctx, Store store, String type, String topic, String extraContent){
        if(type == null || type.isEmpty()) type = "pptx";
        type = type.toLowerCase(Locale.ROOT).replace(".", "");
        if(type.equals("ppt")) type = "pptx";
        if(type.equals("word") || type.equals("doc")) type = "docx";
        if(type.equals("excel") || type.equals("xls")) type = "xlsx";
        if(topic == null || topic.trim().isEmpty()) topic = "我的主题";
        topic = topic.trim();
        boolean[] usedModel = {false};
        Doc doc = buildContent(store, type, topic, extraContent, usedModel);
        try{
            File dir = new File(ctx.getFilesDir(), "files");
            if(!dir.exists()) dir.mkdirs();
            String base = topic.replaceAll("[\\\\/:*?\"<>|\\s]+", "_");
            if(base.length() > 30) base = base.substring(0, 30);
            File f = new File(dir, base + "." + type);
            if(f.exists()){
                String ts = new SimpleDateFormat("MMdd-HHmm", Locale.CHINA).format(new Date());
                f = new File(dir, base + "-" + ts + "." + type);
            }
            switch(type){
                case "pptx": writePptx(f, doc); break;
                case "docx": writeDocx(f, doc); break;
                case "xlsx": writeXlsx(f, doc); break;
                case "pdf":  writePdf(f, doc);  break;
                case "md":   writeText(f, doc, true);  break;
                default:     writeText(f, doc, false); break;
            }
            if(!f.exists() || f.length() == 0) throw new Exception("文件没写出来");
            store.addAudit("生成文件", f.getName(), "已交付文件卡");
            return typeLabel(type) + "做好了，文件就在下面，点卡片就能打开。"
                + (usedModel[0] ? "" : "（内容是本机模板版，配了模型我能写得更具体。）")
                + "\n[[FILE:" + f.getAbsolutePath() + "]]";
        }catch(Exception e){
            return "文件没生成成功：" + (e.getMessage() == null ? "本机写入出错" : e.getMessage())
                + "。你再说一次「生成" + topic + "的" + typeLabel(type) + "」，我重试。";
        }
    }

    // ================= 通用小工具 =================
    static String esc(String s){
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
    static void zipPut(ZipOutputStream z, String name, String content) throws Exception {
        z.putNextEntry(new ZipEntry(name));
        z.write(content.getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }
    static final String XML_HEAD = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n";

    // ================= PPTX（16:9，标题页+分节页+结尾页） =================
    static void writePptx(File f, Doc doc) throws Exception {
        List<String[]> slides = new ArrayList<>(); // [标题, 正文(换行分隔), 是否标题页]
        slides.add(new String[]{doc.title, doc.subtitle, "1"});
        for(Section s : doc.sections){
            StringBuilder body = new StringBuilder();
            for(String line : s.lines) body.append("• ").append(line).append("\n");
            slides.add(new String[]{s.head, body.toString().trim(), "0"});
        }
        slides.add(new String[]{"谢谢", doc.title + "\n小白本机生成", "1"});
        int n = slides.size();
        ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f));
        StringBuilder ct = new StringBuilder(XML_HEAD)
            .append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
            .append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
            .append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
            .append("<Override PartName=\"/ppt/presentation.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml\"/>")
            .append("<Override PartName=\"/ppt/slideMasters/slideMaster1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml\"/>")
            .append("<Override PartName=\"/ppt/slideLayouts/slideLayout1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml\"/>")
            .append("<Override PartName=\"/ppt/theme/theme1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.theme+xml\"/>");
        for(int i = 1; i <= n; i++)
            ct.append("<Override PartName=\"/ppt/slides/slide").append(i)
              .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>");
        ct.append("</Types>");
        zipPut(z, "[Content_Types].xml", ct.toString());
        zipPut(z, "_rels/.rels", XML_HEAD
            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"ppt/presentation.xml\"/>"
            + "</Relationships>");
        StringBuilder pres = new StringBuilder(XML_HEAD)
            .append("<p:presentation xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" ")
            .append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" ")
            .append("xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\">")
            .append("<p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"rId1\"/></p:sldMasterIdLst>")
            .append("<p:sldIdLst>");
        StringBuilder presRels = new StringBuilder(XML_HEAD)
            .append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
            .append("<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster\" Target=\"slideMasters/slideMaster1.xml\"/>");
        for(int i = 1; i <= n; i++){
            pres.append("<p:sldId id=\"").append(255 + i).append("\" r:id=\"rId").append(i + 1).append("\"/>");
            presRels.append("<Relationship Id=\"rId").append(i + 1)
                .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide\" Target=\"slides/slide")
                .append(i).append(".xml\"/>");
        }
        pres.append("</p:sldIdLst><p:sldSz cx=\"12192000\" cy=\"6858000\" type=\"screen16x9\"/>")
            .append("<p:notesSz cx=\"6858000\" cy=\"9144000\"/></p:presentation>");
        presRels.append("</Relationships>");
        zipPut(z, "ppt/presentation.xml", pres.toString());
        zipPut(z, "ppt/_rels/presentation.xml.rels", presRels.toString());
        zipPut(z, "ppt/slideMasters/slideMaster1.xml", slideMaster());
        zipPut(z, "ppt/slideMasters/_rels/slideMaster1.xml.rels", XML_HEAD
            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/>"
            + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme\" Target=\"../theme/theme1.xml\"/>"
            + "</Relationships>");
        zipPut(z, "ppt/slideLayouts/slideLayout1.xml", slideLayout());
        zipPut(z, "ppt/slideLayouts/_rels/slideLayout1.xml.rels", XML_HEAD
            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster\" Target=\"../slideMasters/slideMaster1.xml\"/>"
            + "</Relationships>");
        zipPut(z, "ppt/theme/theme1.xml", theme());
        for(int i = 0; i < n; i++){
            String[] s = slides.get(i);
            zipPut(z, "ppt/slides/slide" + (i + 1) + ".xml", slideXml(s[0], s[1], "1".equals(s[2])));
            zipPut(z, "ppt/slides/_rels/slide" + (i + 1) + ".xml.rels", XML_HEAD
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/>"
                + "</Relationships>");
        }
        z.close();
    }
    static String slideXml(String title, String body, boolean titlePage){
        StringBuilder sb = new StringBuilder(XML_HEAD)
            .append("<p:sld xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" ")
            .append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" ")
            .append("xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\">")
            .append("<p:cSld><p:spTree>")
            .append("<p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>")
            .append("<p:grpSpPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/>")
            .append("<a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"0\" cy=\"0\"/></a:xfrm></p:grpSpPr>");
        // 背景色块
        sb.append(shape(2, "bg", 0, 0, 12192000, 6858000, titlePage ? "1F4E79" : "FFFFFF", null, 0, false, "000000"));
        if(titlePage){
            sb.append(shape(3, "title", 914400, 2286000, 10363200, 1600000, null, title, 4000, true, "FFFFFF"));
            if(body != null && !body.isEmpty())
                sb.append(shape(4, "sub", 914400, 4000000, 10363200, 900000, null, body, 2000, false, "D9E2F3"));
        } else {
            sb.append(shape(3, "head", 685800, 457200, 10820400, 900000, null, title, 3200, true, "1F4E79"));
            sb.append(shape(4, "bar", 685800, 1371600, 1828800, 68580, "2E75B6", null, 0, false, "000000"));
            sb.append(shape(5, "body", 685800, 1645920, 10820400, 4754880, null, body, 2000, false, "262626"));
        }
        sb.append("</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>");
        return sb.toString();
    }
    static String shape(int id, String name, int x, int y, int cx, int cy,
                        String fill, String text, int fontSz, boolean bold, String color){
        StringBuilder sb = new StringBuilder();
        sb.append("<p:sp><p:nvSpPr><p:cNvPr id=\"").append(id).append("\" name=\"").append(name)
          .append("\"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr><p:spPr>")
          .append("<a:xfrm><a:off x=\"").append(x).append("\" y=\"").append(y)
          .append("\"/><a:ext cx=\"").append(cx).append("\" cy=\"").append(cy).append("\"/></a:xfrm>")
          .append("<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom>");
        if(fill != null)
            sb.append("<a:solidFill><a:srgbClr val=\"").append(fill).append("\"/></a:solidFill>");
        else
            sb.append("<a:noFill/>");
        sb.append("<a:ln><a:noFill/></a:ln></p:spPr>");
        if(text != null){
            sb.append("<p:txBody><a:bodyPr wrap=\"square\"><a:normAutofit/></a:bodyPr><a:lstStyle/>");
            for(String line : text.split("\n", -1)){
                sb.append("<a:p><a:pPr><a:lnSpc><a:spcPct val=\"130000\"/></a:lnSpc>")
                  .append("<a:spcAft><a:spcPts val=\"800\"/></a:spcAft></a:pPr>")
                  .append("<a:r><a:rPr lang=\"zh-CN\" sz=\"").append(fontSz).append("\"")
                  .append(bold ? " b=\"1\"" : "").append(" dirty=\"0\">")
                  .append("<a:solidFill><a:srgbClr val=\"").append(color).append("\"/></a:solidFill>")
                  .append("<a:latin typeface=\"Microsoft YaHei\"/><a:ea typeface=\"Microsoft YaHei\"/></a:rPr>")
                  .append("<a:t>").append(esc(line)).append("</a:t></a:r></a:p>");
            }
            sb.append("</p:txBody>");
        }
        sb.append("</p:sp>");
        return sb.toString();
    }
    static String slideMaster(){
        return XML_HEAD
            + "<p:sldMaster xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" "
            + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" "
            + "xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\">"
            + "<p:cSld><p:spTree>"
            + "<p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>"
            + "<p:grpSpPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/>"
            + "<a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"0\" cy=\"0\"/></a:xfrm></p:grpSpPr>"
            + "</p:spTree></p:cSld>"
            + "<p:clrMap bg1=\"lt1\" tx1=\"dk1\" bg2=\"lt2\" tx2=\"dk2\" accent1=\"accent1\" accent2=\"accent2\" "
            + "accent3=\"accent3\" accent4=\"accent4\" accent5=\"accent5\" accent6=\"accent6\" hlink=\"hlink\" folHlink=\"folHlink\"/>"
            + "<p:sldLayoutIdLst><p:sldLayoutId id=\"2147483649\" r:id=\"rId1\"/></p:sldLayoutIdLst>"
            + "<p:txStyles><p:titleStyle/><p:bodyStyle/><p:otherStyle/></p:txStyles></p:sldMaster>";
    }
    static String slideLayout(){
        return XML_HEAD
            + "<p:sldLayout xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" "
            + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" "
            + "xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\" type=\"blank\" preserve=\"1\">"
            + "<p:cSld name=\"Blank\"><p:spTree>"
            + "<p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>"
            + "<p:grpSpPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/>"
            + "<a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"0\" cy=\"0\"/></a:xfrm></p:grpSpPr>"
            + "</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sldLayout>";
    }
    static String theme(){
        return XML_HEAD
            + "<a:theme xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" name=\"Xiaobai\">"
            + "<a:themeElements>"
            + "<a:clrScheme name=\"Xiaobai\">"
            + "<a:dk1><a:sysClr val=\"windowText\" lastClr=\"000000\"/></a:dk1>"
            + "<a:lt1><a:sysClr val=\"window\" lastClr=\"FFFFFF\"/></a:lt1>"
            + "<a:dk2><a:srgbClr val=\"1F4E79\"/></a:dk2><a:lt2><a:srgbClr val=\"D9E2F3\"/></a:lt2>"
            + "<a:accent1><a:srgbClr val=\"2E75B6\"/></a:accent1><a:accent2><a:srgbClr val=\"ED7D31\"/></a:accent2>"
            + "<a:accent3><a:srgbClr val=\"A5A5A5\"/></a:accent3><a:accent4><a:srgbClr val=\"FFC000\"/></a:accent4>"
            + "<a:accent5><a:srgbClr val=\"5B9BD5\"/></a:accent5><a:accent6><a:srgbClr val=\"70AD47\"/></a:accent6>"
            + "<a:hlink><a:srgbClr val=\"0563C1\"/></a:hlink><a:folHlink><a:srgbClr val=\"954F72\"/></a:folHlink>"
            + "</a:clrScheme>"
            + "<a:fontScheme name=\"Xiaobai\">"
            + "<a:majorFont><a:latin typeface=\"Microsoft YaHei\"/><a:ea typeface=\"Microsoft YaHei\"/></a:majorFont>"
            + "<a:minorFont><a:latin typeface=\"Microsoft YaHei\"/><a:ea typeface=\"Microsoft YaHei\"/></a:minorFont>"
            + "</a:fontScheme>"
            + "<a:fmtScheme name=\"Xiaobai\">"
            + "<a:fillStyleLst><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill>"
            + "<a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill>"
            + "<a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:fillStyleLst>"
            + "<a:lnStyleLst>"
            + "<a:ln w=\"9525\"><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:ln>"
            + "<a:ln w=\"9525\"><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:ln>"
            + "<a:ln w=\"9525\"><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:ln>"
            + "</a:lnStyleLst>"
            + "<a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle>"
            + "<a:effectStyle><a:effectLst/></a:effectStyle>"
            + "<a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst>"
            + "<a:bgFillStyleLst><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill>"
            + "<a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill>"
            + "<a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:bgFillStyleLst>"
            + "</a:fmtScheme></a:themeElements></a:theme>";
    }

    // ================= DOCX =================
    static void writeDocx(File f, Doc doc) throws Exception {
        ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f));
        zipPut(z, "[Content_Types].xml", XML_HEAD
            + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
            + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
            + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
            + "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>"
            + "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>"
            + "</Types>");
        zipPut(z, "_rels/.rels", XML_HEAD
            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>"
            + "</Relationships>");
        zipPut(z, "word/_rels/document.xml.rels", XML_HEAD
            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
            + "</Relationships>");
        zipPut(z, "word/styles.xml", XML_HEAD
            + "<w:styles xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">"
            + "<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Microsoft YaHei\" w:eastAsia=\"Microsoft YaHei\" w:hAnsi=\"Microsoft YaHei\"/>"
            + "<w:sz w:val=\"24\"/><w:szCs w:val=\"24\"/></w:rPr></w:rPrDefault>"
            + "<w:pPrDefault><w:pPr><w:spacing w:after=\"160\" w:line=\"360\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults>"
            + "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/></w:style>"
            + "<w:style w:type=\"paragraph\" w:styleId=\"Title\"><w:name w:val=\"Title\"/>"
            + "<w:pPr><w:jc w:val=\"center\"/><w:spacing w:before=\"720\" w:after=\"240\"/></w:pPr>"
            + "<w:rPr><w:b/><w:color w:val=\"1F4E79\"/><w:sz w:val=\"52\"/></w:rPr></w:style>"
            + "<w:style w:type=\"paragraph\" w:styleId=\"Subtitle\"><w:name w:val=\"Subtitle\"/>"
            + "<w:pPr><w:jc w:val=\"center\"/><w:spacing w:after=\"480\"/></w:pPr>"
            + "<w:rPr><w:color w:val=\"595959\"/><w:sz w:val=\"28\"/></w:rPr></w:style>"
            + "<w:style w:type=\"paragraph\" w:styleId=\"Heading1\"><w:name w:val=\"heading 1\"/>"
            + "<w:pPr><w:keepNext/><w:spacing w:before=\"360\" w:after=\"160\"/></w:pPr>"
            + "<w:rPr><w:b/><w:color w:val=\"1F4E79\"/><w:sz w:val=\"36\"/></w:rPr></w:style>"
            + "</w:styles>");
        StringBuilder body = new StringBuilder(XML_HEAD)
            .append("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>");
        body.append(para(doc.title, "Title"));
        if(!doc.subtitle.isEmpty()) body.append(para(doc.subtitle, "Subtitle"));
        for(Section s : doc.sections){
            body.append(para(s.head, "Heading1"));
            for(String line : s.lines) body.append(para(line, null));
        }
        body.append("<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/>")
            .append("<w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\"/></w:sectPr>")
            .append("</w:body></w:document>");
        zipPut(z, "word/document.xml", body.toString());
        z.close();
    }
    static String para(String text, String style){
        return "<w:p>" + (style == null ? "" : "<w:pPr><w:pStyle w:val=\"" + style + "\"/></w:pPr>")
            + "<w:r><w:t xml:space=\"preserve\">" + esc(text) + "</w:t></w:r></w:p>";
    }

    // ================= XLSX =================
    static void writeXlsx(File f, Doc doc) throws Exception {
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"章节", "要点", "说明"});
        for(Section s : doc.sections)
            for(String line : s.lines)
                rows.add(new String[]{s.head, line, ""});
        ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f));
        zipPut(z, "[Content_Types].xml", XML_HEAD
            + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
            + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
            + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
            + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
            + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
            + "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>"
            + "</Types>");
        zipPut(z, "_rels/.rels", XML_HEAD
            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
            + "</Relationships>");
        zipPut(z, "xl/workbook.xml", XML_HEAD
            + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" "
            + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
            + "<sheets><sheet name=\"" + esc(sheetName(doc.title)) + "\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
        zipPut(z, "xl/_rels/workbook.xml.rels", XML_HEAD
            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
            + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
            + "</Relationships>");
        zipPut(z, "xl/styles.xml", XML_HEAD
            + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
            + "<fonts count=\"2\">"
            + "<font><sz val=\"11\"/><name val=\"Microsoft YaHei\"/></font>"
            + "<font><b/><sz val=\"12\"/><color rgb=\"FFFFFFFF\"/><name val=\"Microsoft YaHei\"/></font></fonts>"
            + "<fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill>"
            + "<fill><patternFill patternType=\"gray125\"/></fill>"
            + "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF1F4E79\"/></patternFill></fill></fills>"
            + "<borders count=\"1\"><border/></borders>"
            + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
            + "<cellXfs count=\"3\">"
            + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyAlignment=\"1\">"
            + "<alignment vertical=\"center\" wrapText=\"1\"/></xf>"
            + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyAlignment=\"1\">"
            + "<alignment horizontal=\"center\" vertical=\"center\"/></xf>"
            + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyAlignment=\"1\">"
            + "<alignment vertical=\"center\" wrapText=\"1\"/></xf>"
            + "</cellXfs></styleSheet>");
        StringBuilder sheet = new StringBuilder(XML_HEAD)
            .append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
            .append("<cols><col min=\"1\" max=\"1\" width=\"22\" customWidth=\"1\"/>")
            .append("<col min=\"2\" max=\"2\" width=\"80\" customWidth=\"1\"/>")
            .append("<col min=\"3\" max=\"3\" width=\"30\" customWidth=\"1\"/></cols><sheetData>");
        // 标题行
        sheet.append("<row r=\"1\" ht=\"28\" customHeight=\"1\">")
             .append(cell("A1", doc.title, 1)).append(cell("B1", doc.subtitle, 1)).append(cell("C1", "", 1))
             .append("</row>");
        for(int i = 0; i < rows.size(); i++){
            int r = i + 2;
            sheet.append("<row r=\"").append(r).append("\" ht=\"")
                 .append(i == 0 ? 24 : 36).append("\" customHeight=\"1\">");
            String[] cols = {"A", "B", "C"};
            for(int c = 0; c < 3; c++)
                sheet.append(cell(cols[c] + r, rows.get(i)[c], i == 0 ? 1 : 2));
            sheet.append("</row>");
        }
        sheet.append("</sheetData></worksheet>");
        zipPut(z, "xl/worksheets/sheet1.xml", sheet.toString());
        z.close();
    }
    static String cell(String ref, String value, int style){
        return "<c r=\"" + ref + "\" t=\"inlineStr\" s=\"" + style + "\"><is><t xml:space=\"preserve\">"
            + esc(value == null ? "" : value) + "</t></is></c>";
    }
    static String sheetName(String title){
        String s = title.replaceAll("[\\\\/:*?\\[\\]]", "").trim();
        if(s.isEmpty()) s = "Sheet1";
        return s.length() > 31 ? s.substring(0, 31) : s;
    }

    // ================= PDF（A4，自动分页换行） =================
    static void writePdf(File f, Doc doc) throws Exception {
        PdfDocument pdf = new PdfDocument();
        int W = 595, H = 842, margin = 56;
        Paint title = new Paint(Paint.ANTI_ALIAS_FLAG);
        title.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        title.setTextSize(26); title.setColor(0xFF1F4E79);
        Paint sub = new Paint(Paint.ANTI_ALIAS_FLAG);
        sub.setTextSize(13); sub.setColor(0xFF595959);
        Paint head = new Paint(Paint.ANTI_ALIAS_FLAG);
        head.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        head.setTextSize(17); head.setColor(0xFF1F4E79);
        Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
        body.setTextSize(13); body.setColor(0xFF262626);
        Paint bar = new Paint(); bar.setColor(0xFF2E75B6);
        int pageNo = 1;
        PdfDocument.Page page = pdf.startPage(new PdfDocument.PageInfo.Builder(W, H, pageNo).create());
        Canvas cv = page.getCanvas();
        float y = margin + 30;
        for(String line : wrap(doc.title, title, W - margin * 2)){
            cv.drawText(line, margin, y, title); y += 34;
        }
        if(!doc.subtitle.isEmpty()){ y += 4; cv.drawText(doc.subtitle, margin, y, sub); y += 26; }
        cv.drawRect(margin, y, margin + 72, y + 4, bar); y += 34;
        for(Section s : doc.sections){
            if(y > H - margin - 70){
                pdf.finishPage(page); pageNo++;
                page = pdf.startPage(new PdfDocument.PageInfo.Builder(W, H, pageNo).create());
                cv = page.getCanvas(); y = margin + 20;
            }
            cv.drawText(s.head, margin, y, head); y += 28;
            for(String line : s.lines){
                for(String w : wrap("• " + line, body, W - margin * 2)){
                    if(y > H - margin){
                        pdf.finishPage(page); pageNo++;
                        page = pdf.startPage(new PdfDocument.PageInfo.Builder(W, H, pageNo).create());
                        cv = page.getCanvas(); y = margin + 20;
                    }
                    cv.drawText(w, margin, y, body); y += 22;
                }
                y += 4;
            }
            y += 14;
        }
        pdf.finishPage(page);
        FileOutputStream out = new FileOutputStream(f);
        pdf.writeTo(out); out.close(); pdf.close();
    }
    static List<String> wrap(String text, Paint paint, float maxWidth){
        List<String> lines = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for(int i = 0; i < text.length(); i++){
            char c = text.charAt(i);
            if(paint.measureText(cur.toString() + c) > maxWidth && cur.length() > 0){
                lines.add(cur.toString()); cur = new StringBuilder();
            }
            cur.append(c);
        }
        if(cur.length() > 0) lines.add(cur.toString());
        if(lines.isEmpty()) lines.add("");
        return lines;
    }

    // ================= TXT / MD =================
    static void writeText(File f, Doc doc, boolean md) throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append(md ? "# " : "").append(doc.title).append("\n");
        if(!doc.subtitle.isEmpty()) sb.append(doc.subtitle).append("\n");
        for(Section s : doc.sections){
            sb.append("\n").append(md ? "## " : "【").append(s.head).append(md ? "" : "】").append("\n");
            for(String line : s.lines) sb.append(md ? "- " : "· ").append(line).append("\n");
        }
        FileOutputStream out = new FileOutputStream(f);
        out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
        out.close();
    }
}

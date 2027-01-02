package com.justningjx.ningassistant;

import android.content.Context;
import android.os.Build;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * v0.7.22 OpenClaw 能力手机端等价层（借鉴思路/架构，原创实现，不抄代码；
 * OpenClaw 为 MIT 许可证，github.com/openclaw/openclaw）。
 * OpenClaw 是跑在电脑/服务器上的 Gateway + 多通道 + 节点；小白是手机独立运行，
 * 因此逐项做手机端等价：多通道连接器（用户自备 Token/Webhook）、本机节点状态、
 * SKILL.md 技能系统、心跳/定时、多会话/子任务队列、浏览器工具、Canvas 卡片、
 * 语音唤醒设置、工具审批/黑名单/花费上限/审计（AgentGuard 已有）、多模型故障切换。
 * 做不到的如实标注（见 docs/openclaw-capability-map.md），不吹牛。
 */
public class ClawHub {

    // ---------- 多通道消息接入（用户自备 Token/Webhook，零花费） ----------
    public static class Channel {
        public String id,name,how; public boolean webhookKind;
        Channel(String id,String name,boolean webhookKind,String how){
            this.id=id;this.name=name;this.webhookKind=webhookKind;this.how=how;
        }
    }
    public static final Channel[] CHANNELS = {
        new Channel("telegram","Telegram",false,"在 @BotFather 免费建机器人拿 Bot Token，再填机器人要发的 chat_id（给机器人发一条消息后查 getUpdates）"),
        new Channel("discord","Discord",true,"频道设置 → 整合 → Webhook，复制 Webhook URL"),
        new Channel("slack","Slack",true,"Slack App 里开启 Incoming Webhooks，复制 Webhook URL"),
        new Channel("feishu","飞书",true,"群设置 → 群机器人 → 自定义机器人，复制 Webhook 地址"),
        new Channel("dingtalk","钉钉",true,"群设置 → 智能群助手 → 自定义机器人，复制 Webhook 地址（安全设置选关键词时消息需含关键词）"),
        new Channel("whatsapp","WhatsApp",false,"需 Meta 商业账号与永久 Token（个人号无官方 API），填 Token+接收号码后走官方 Cloud API"),
        new Channel("webhook","通用 Webhook",true,"任意能收 POST JSON 的地址（自己的服务器/自动化平台），小白 POST {\"text\":\"...\"}"),
    };
    public static Channel channelById(String id){
        for(Channel c:CHANNELS) if(c.id.equals(id)) return c;
        return null;
    }
    public static String channelList(Store store){
        StringBuilder sb=new StringBuilder("多通道接入（OpenClaw 式通道的手机等价版，你自备 Token/Webhook，小白不收费）：");
        for(Channel c:CHANNELS){
            boolean configured=!store.prefs.getString("claw_hook_"+c.id,"").isEmpty()
                || !store.prefs.getString("claw_token_"+c.id,"").isEmpty();
            sb.append("\n· ").append(c.name).append(configured?"（已配置）":"（未配置）")
              .append("：").append(c.how);
        }
        sb.append("\n配置办法：在「小白管家 → 通道与节点」里粘贴保存；聊天里说「发到 Telegram：…」即可发送（发送前会按审批模式确认）。");
        sb.append("\n诚实说明：手机端不能像电脑 Gateway 那样 24 小时挂着收所有通道消息（系统后台限制+各平台无个人 API），小白做的是主动发送+本机通知记录；微信/QQ 个人号无官方 API，不做违规挂机。");
        return sb.toString();
    }
    /** 向已配置通道发送文本。Token/Webhook 只存本机，审计只记通道名不记密钥。 */
    public static String channelSend(Store store,String channelId,String text) throws Exception {
        Channel c=channelById(channelId==null?"":channelId.trim().toLowerCase(Locale.ROOT));
        if(c==null) return "没有这个通道。可选：Telegram、Discord、Slack、飞书、钉钉、WhatsApp、通用 Webhook。说「看看通道」看配置办法。";
        if(text==null||text.trim().isEmpty()) return "要发的内容是空的。";
        String hook=store.prefs.getString("claw_hook_"+c.id,"").trim();
        String token=store.prefs.getString("claw_token_"+c.id,"").trim();
        String target=store.prefs.getString("claw_target_"+c.id,"").trim();
        String url; JSONObject body=new JSONObject();
        switch(c.id){
            case "telegram":
                if(token.isEmpty()||target.isEmpty())
                    return "Telegram 还没配置好：需要 Bot Token 和 chat_id。在「小白管家 → 通道与节点」里填好再发。";
                url="https://api.telegram.org/bot"+token+"/sendMessage";
                body.put("chat_id",target).put("text",text);
                break;
            case "discord":
                if(hook.isEmpty()) return "Discord 还没配置 Webhook URL，在「小白管家 → 通道与节点」里填好再发。";
                url=hook; body.put("content",text); break;
            case "slack":
                if(hook.isEmpty()) return "Slack 还没配置 Webhook URL，在「小白管家 → 通道与节点」里填好再发。";
                url=hook; body.put("text",text); break;
            case "feishu":
                if(hook.isEmpty()) return "飞书还没配置 Webhook 地址，在「小白管家 → 通道与节点」里填好再发。";
                url=hook; body.put("msg_type","text")
                    .put("content",new JSONObject().put("text",text)); break;
            case "dingtalk":
                if(hook.isEmpty()) return "钉钉还没配置 Webhook 地址，在「小白管家 → 通道与节点」里填好再发。";
                url=hook; body.put("msgtype","text")
                    .put("text",new JSONObject().put("content",text)); break;
            case "whatsapp":
                if(token.isEmpty()||target.isEmpty())
                    return "WhatsApp 需 Meta 商业账号永久 Token 和接收号码（个人号无官方 API）。在「小白管家 → 通道与节点」里填好再发。";
                // target 格式：phoneNumberId|接收号码
                String[] parts=target.split("\\|");
                if(parts.length<2) return "WhatsApp 目标格式应为「phoneNumberId|接收号码」，在通道配置里改好再发。";
                url="https://graph.facebook.com/v21.0/"+parts[0].trim()+"/messages";
                body.put("messaging_product","whatsapp").put("to",parts[1].trim())
                    .put("type","text").put("text",new JSONObject().put("body",text));
                return postWithBearer(store,c,url,body.toString(),token);
            default: // webhook
                if(hook.isEmpty()) return "通用 Webhook 还没配置地址，在「小白管家 → 通道与节点」里填好再发。";
                url=hook; body.put("text",text).put("source","xiaobai"); break;
        }
        return postWithBearer(store,c,url,body.toString(),null);
    }
    static String postWithBearer(Store store,Channel c,String url,String json,String bearer) throws Exception {
        HttpURLConnection conn=(HttpURLConnection)new URL(url).openConnection();
        conn.setConnectTimeout(20000); conn.setReadTimeout(30000);
        conn.setRequestMethod("POST"); conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type","application/json");
        if(bearer!=null && !bearer.isEmpty())
            conn.setRequestProperty("Authorization","Bearer "+bearer);
        OutputStream os=conn.getOutputStream();
        os.write(json.getBytes(StandardCharsets.UTF_8)); os.close();
        int code=conn.getResponseCode();
        String resp=readAll(code>=400?conn.getErrorStream():conn.getInputStream());
        store.addAudit("通道发送·"+c.name,"（内容长度 "+json.length()+"，密钥不记录）",
            code<400?"成功 HTTP "+code:"失败 HTTP "+code);
        if(code>=400) return "发到 "+c.name+" 失败（HTTP "+code+"）："
            +resp.substring(0,Math.min(180,resp.length()))+"。检查 Token/Webhook 是否有效。";
        return "已发到 "+c.name+"。";
    }
    static String readAll(InputStream in) throws Exception {
        if(in==null) return "";
        BufferedReader br=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8));
        StringBuilder sb=new StringBuilder(); String line;
        while((line=br.readLine())!=null) sb.append(line);
        br.close(); return sb.toString();
    }

    // ---------- 网关/节点配对的手机端等价：本机节点状态与设备能力清单 ----------
    public static String nodeStatus(Context ctx,Store store){
        boolean a11y=XiaobaiAccessibilityService.get()!=null;
        int notif=store.notificationNotes().size();
        long freeMb=ctx.getFilesDir().getFreeSpace()/1024/1024;
        String wake=store.prefs.getString("wake_phrase","小白");
        boolean wakeOn=store.prefs.getBoolean("wake_enabled",false);
        StringBuilder sb=new StringBuilder();
        sb.append("本机节点状态（OpenClaw Gateway/节点的手机等价版：这台手机就是节点，不用电脑配对）：\n");
        sb.append("· 设备：").append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
          .append("，Android ").append(Build.VERSION.RELEASE).append("（API ").append(Build.VERSION.SDK_INT).append("）\n");
        sb.append("· 运行方式：手机独立运行，只需配置模型 Key；没配模型本机也能办事；不依赖 GMS，华为卓易通可装\n");
        sb.append("· 当前模型：").append(Providers.byId(store.providerId()).name)
          .append(" / ").append(store.model())
          .append(store.hasUsableModel()?"（已配置）":"（未配置，本机小脑兜底）").append("\n");
        sb.append("· 硅基流动：").append(SiliconFlow.hasKey(store)?"已填 Key（对话/视觉/生图/TTS/ASR/向量/重排/OCR 可用）":"未填 Key").append("\n");
        sb.append("· 读屏与操作（无障碍）：").append(a11y?"已开启，可读屏/打开App/滑动/点普通按钮":"未开启，去「小白管家 → 读屏与操作」手动开（卓易通下不可用时其余功能照常）").append("\n");
        sb.append("· 通知记录：已记 ").append(notif).append(" 条（只记来源+标题，不自动回复）\n");
        sb.append("· 任务/例行/记忆：任务 ").append(store.tasks().size()).append(" 个，例行 ")
          .append(store.routines().size()).append(" 个，长期记忆 ").append(store.memories().size()).append(" 条\n");
        sb.append("· 审批模式：").append(AgentGuard.modeLabel(store.approvalMode()))
          .append("，花费上限 ").append(store.spendCapYuan()).append(" 元，黑名单 ")
          .append(store.blacklistWords().size()).append(" 个词\n");
        sb.append("· 语音唤醒：").append(wakeOn?"已开（前台通话页说「"+wake+"」唤醒连续对话）":"未开")
          .append("；后台常驻唤醒受安卓/鸿蒙后台限制，小白不做耗电挂机，打开 App 或通话页即可连续语音对话\n");
        sb.append("· 本机可用空间约 ").append(freeMb).append(" MB\n");
        sb.append("做不到的如实说：不能远程控制电脑、不能 24 小时挂机收微信/QQ 消息、不能替你付款下单登录发帖。");
        return sb.toString();
    }

    // ---------- SKILL.md 技能系统：清单/导入/启用停用 ----------
    public static class SkillItem {
        public String name,desc,body,origin,from; public boolean enabled,builtin;
        SkillItem(String n,String d,String b,boolean e,boolean bi){
            name=n;desc=d;body=b;enabled=e;builtin=bi;origin=bi?"builtin":"imported";
        }
    }
    static final String[][] BUILTIN_SKILLS = {
        {"生成图片","说「生成一张…」，硅基/智谱免费生图，没 Key 走免费排队"},
        {"生成视频","说「生成一个…视频」，智谱免费云端或本机合成 MP4"},
        {"搜图片","说「搜一下…的图片」，联网免费搜图直接显示"},
        {"联网搜索与浏览器","搜索、抓网页正文、提取链接（SSRF 防护，不抓内网）"},
        {"天气时间计算","本机直答，天气免 Key 接口+缓存"},
        {"笔记记忆目标","长期记忆可看可改可搜，相关性召回"},
        {"任务与例行","任务清单持续卡、每天例行、心跳汇总"},
        {"多通道发送","Telegram/Discord/Slack/飞书/钉钉/WhatsApp/Webhook（自备 Token）"},
        {"硅基流动全功能","对话/视觉/OCR/生图/TTS/ASR/embedding/rerank/可用模型"},
        {"读屏与操作","无障碍读屏、打开 App、滑动、点普通按钮（付款登录永不代点）"},
        {"翻译文案计划","走你选的免费云端模型"},
        {"Canvas 卡片","聊天内交互卡片+选项按钮"},
        {"AMD免费额度使用须知","AMD Token Factory 免费额度领取与注意事项，问 AMD/免费额度按此提醒"},
    };
    // v0.7.47 内置技能正文（随包 assets/skills/amd-token-factory/SKILL.md 同步）
    static final String AMD_SKILL_BODY=
        "AMD 中国站 Token Factory：热门开源模型免费调用，兼容 OpenAI/Anthropic 接口，入口 developer.amd.com.cn/radeon/tokenfactory，接口 https://developer.amd.com.cn/radeon/api/v1，Key 以 rc- 开头，不绑卡不付费。"
        +"必须提醒：①只用免费基础档，每天1.0点、约20次/分钟、北京时间零点重置，额度按账号而异以控制台为准；"
        +"②千万不要打开积分兑换/翻倍档开关，开了当天第一次请求扣1个云平台积分，不开也能用；"
        +"③新账号送100开发者积分，第一次建Key前先只兑1分拿优惠码，再到控制台积分与用量兑换入账，其余保留不要兑完；"
        +"④Beta服务不适合生产、禁止转售、可能满载优先挑空闲模型；"
        +"⑤模型以 GET /v1/models 接口列表为准，可手动填模型名；⑥任何要付款绑卡的步骤停下来不要操作。"
        +"小白里用：设置→模型配置选 AMD Token Factory（免费），粘贴 rc- Key 选免费组模型。";
    public static List<SkillItem> skills(Store store){
        List<SkillItem> out=new ArrayList<>();
        for(String[] b:BUILTIN_SKILLS){
            boolean en=store.prefs.getBoolean("skill_on_"+b[0],true);
            String body=b[0].equals("AMD免费额度使用须知")?AMD_SKILL_BODY:"";
            out.add(new SkillItem(b[0],b[1],body,en,true));
        }
        try{
            JSONArray a=new JSONArray(store.prefs.getString("custom_skills","[]"));
            for(int i=0;i<a.length();i++){
                JSONObject o=a.getJSONObject(i);
                SkillItem si=new SkillItem(JsonText.str(o,"name"),JsonText.str(o,"desc"),
                    JsonText.str(o,"body"),o.optBoolean("enabled",true),false);
                si.origin=JsonText.str(o,"origin","imported");
                si.from=JsonText.str(o,"from");
                out.add(si);
            }
        }catch(Exception ignored){}
        return out;
    }
    /** 技能来源标注：自我进化/导入/来自好友（备注名+尾号）。 */
    public static String originLabel(SkillItem s){
        if(s.builtin) return "内置";
        if("local-evolve".equals(s.origin)) return "仅本机·自我进化";
        if("friend".equals(s.origin))
            return "来自好友 "+(s.from==null||s.from.isEmpty()?"好友小白":s.from);
        return "仅本机·导入";
    }
    public static String skillList(Store store){
        StringBuilder sb=new StringBuilder("技能系统（SKILL.md 式，可导入/启用/停用/删除）：");
        for(SkillItem s:skills(store))
            sb.append("\n").append(s.enabled?"✅ ":"⏸️ ").append(s.name)
              .append("（").append(originLabel(s)).append("）")
              .append("：").append(s.desc);
        sb.append("\n自我进化只改变你自己的小白，不会自动影响其他用户；"
            +"想分享给好友或想要好友的技能，走双批准：分享方发出、接收方预览批准才导入启用，"
            +"索取方请求、分享方批准才发出。在技能清单点「分享」，或说「我要老张的小白的技能」。");
        sb.append("\n导入办法：把 SKILL.md 全文发给我并说「导入技能」，或在「小白管家 → 技能系统」粘贴保存；说「停用技能 生成图片」「启用技能 生成图片」可开关。");
        return sb.toString();
    }
    /** 导入 SKILL.md：解析 frontmatter 的 name/description，正文存本机，启用后注入系统提示。
     *  v0.7.33 隔离：技能只存本机应用私有区（SharedPreferences），绝不上传/共享；
     *  origin 标来源（local-evolve=本机自我进化，imported=本机用户粘贴导入）。 */
    public static String importSkill(Store store,String content){
        return importSkill(store,content,"imported",false); // v0.7.58 导入技能默认不启用，逐个确认再开
    }
    public static String importSkill(Store store,String content,String origin,boolean enabled){
        return importSkill(store,content,origin,enabled,"");
    }
    public static String importSkill(Store store,String content,String origin,boolean enabled,String from){
        if(content==null||content.trim().isEmpty()) return "技能内容是空的，把 SKILL.md 全文发给我。";
        String name="",desc="";
        String text=content.trim();
        if(text.startsWith("---")){
            int end=text.indexOf("---",3);
            if(end>0){
                String fm=text.substring(3,end);
                for(String line:fm.split("\\n")){
                    String l=line.trim();
                    if(l.startsWith("name:")) name=l.substring(5).trim().replaceAll("^[\"']|[\"']$","");
                    if(l.startsWith("description:")) desc=l.substring(12).trim().replaceAll("^[\"']|[\"']$","");
                }
            }
        }
        if(name.isEmpty()){
            java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?m)^#\\s+(.+)$").matcher(text);
            name=m.find()?m.group(1).trim():"导入技能"+(skills(store).size()+1);
        }
        if(desc.isEmpty()) desc=text.replaceAll("\\s+"," ").substring(0,Math.min(60,text.length()))+"…";
        try{
            JSONArray a=new JSONArray(store.prefs.getString("custom_skills","[]"));
            JSONArray out=new JSONArray();
            for(int i=0;i<a.length();i++)
                if(!name.equals(JsonText.str(a.getJSONObject(i),"name"))) out.put(a.get(i));
            out.put(new JSONObject().put("name",name).put("desc",desc)
                .put("body",text.substring(0,Math.min(4000,text.length())))
                .put("enabled",enabled).put("origin",origin)
                .put("from",from==null?"":from));
            store.prefs.edit().putString("custom_skills",out.toString()).commit();
            store.addAudit("导入技能",name,"成功（SKILL.md，仅本机保存，来源 "+origin+"）");
            return "技能「"+name+"」"+(enabled?"导入并启用了":"已保存（未启用）")+"："+desc
                +"\n它只存在这台手机上，只改变你自己的小白，不会影响其他用户。说「停用技能 "+name+"」可关掉，说「删除技能 "+name+"」可彻底删掉。";
        }catch(Exception e){ return "技能导入失败："+e.getMessage(); }
    }
    public static String setSkillEnabled(Store store,String name,boolean enabled){
        if(name==null||name.trim().isEmpty()) return "要"+(enabled?"启用":"停用")+"哪个技能？说「看看技能系统」看清单。";
        String n=name.trim();
        for(String[] b:BUILTIN_SKILLS) if(b[0].contains(n)||n.contains(b[0])){
            store.prefs.edit().putBoolean("skill_on_"+b[0],enabled).commit();
            store.addAudit((enabled?"启用":"停用")+"技能",b[0],"成功");
            return "技能「"+b[0]+"」已"+(enabled?"启用":"停用")+"。";
        }
        try{
            JSONArray a=new JSONArray(store.prefs.getString("custom_skills","[]"));
            for(int i=0;i<a.length();i++){
                JSONObject o=a.getJSONObject(i);
                if(JsonText.str(o,"name").contains(n)||n.contains(JsonText.str(o,"name"))){
                    o.put("enabled",enabled);
                    store.prefs.edit().putString("custom_skills",a.toString()).commit();
                    store.addAudit((enabled?"启用":"停用")+"技能",JsonText.str(o,"name"),"成功");
                    return "技能「"+JsonText.str(o,"name")+"」已"+(enabled?"启用":"停用")+"。";
                }
            }
        }catch(Exception ignored){}
        return "没找到技能「"+n+"」。说「看看技能系统」看清单。";
    }
    /** v0.7.33 删除本机技能（回滚彻底版）；内置技能只能停用不能删。 */
    public static String deleteSkill(Store store,String name){
        if(name==null||name.trim().isEmpty()) return "要删除哪个技能？说「看看技能系统」看清单。";
        String n=name.trim();
        for(String[] b:BUILTIN_SKILLS) if(b[0].contains(n)||n.contains(b[0]))
            return "「"+b[0]+"」是内置技能，不能删除；说「停用技能 "+b[0]+"」可以关掉。";
        try{
            JSONArray a=new JSONArray(store.prefs.getString("custom_skills","[]"));
            JSONArray out=new JSONArray(); String hit=null;
            for(int i=0;i<a.length();i++){
                JSONObject o=a.getJSONObject(i);
                if(hit==null&&(JsonText.str(o,"name").contains(n)||n.contains(JsonText.str(o,"name"))))
                    hit=JsonText.str(o,"name");
                else out.put(o);
            }
            if(hit==null) return "没找到技能「"+n+"」。说「看看技能系统」看清单。";
            store.prefs.edit().putString("custom_skills",out.toString()).commit();
            store.addAudit("删除技能",hit,"已删除（仅本机）");
            return "技能「"+hit+"」已从这台手机上删掉。";
        }catch(Exception e){ return "删除技能失败："+e.getMessage(); }
    }
    public static int customSkillCount(Store store){
        try{ return new JSONArray(store.prefs.getString("custom_skills","[]")).length(); }
        catch(Exception e){ return 0; }
    }
    /** 导入他人备份后调用：带来的技能默认全部不启用，本机用户逐个确认才开。 */
    public static int disableAllCustomSkills(Store store){
        try{
            JSONArray a=new JSONArray(store.prefs.getString("custom_skills","[]"));
            int n=0;
            for(int i=0;i<a.length();i++){ a.getJSONObject(i).put("enabled",false); n++; }
            store.prefs.edit().putString("custom_skills",a.toString()).commit();
            if(n>0) store.addAudit("技能隔离","导入备份带来的 "+n+" 个技能默认不启用","待本机用户逐个确认");
            return n;
        }catch(Exception e){ return 0; }
    }
    /** 已启用导入技能注入系统提示（截断防刷 token）。 */
    public static String skillsBlock(Store store){
        StringBuilder sb=new StringBuilder();
        for(SkillItem s:skills(store)){
            if(!s.enabled||s.body.isEmpty()) continue;
            sb.append("\n【技能：").append(s.name).append("】")
              .append(s.body.substring(0,Math.min(1200,s.body.length()))).append("\n");
            if(sb.length()>3600) break;
        }
        return sb.length()==0?"":"\n\n【主人导入并启用的技能（SKILL.md，按说明办事）】"+sb;
    }

    // ---------- 心跳与定时（cron 等价：例行+提醒+心跳汇总） ----------
    public static String heartbeat(Store store){
        int open=0; StringBuilder tasks=new StringBuilder();
        for(Store.TaskItem t:store.tasks()) if(!"done".equals(t.status)){
            open++; if(tasks.length()<300) tasks.append("\n· ").append(t.title);
        }
        StringBuilder routines=new StringBuilder();
        for(Store.Routine r:store.routines()) if(r.enabled)
            routines.append("\n· 每天 ").append(r.timeText()).append(" ").append(r.title);
        List<String> notifs=store.notificationNotes();
        String now=new SimpleDateFormat("M月d日 HH:mm",Locale.CHINA).format(new Date());
        store.prefs.edit().putLong("heartbeat_last",System.currentTimeMillis()).apply();
        store.addAudit("心跳检查",now,"未完成任务 "+open+" 个");
        StringBuilder sb=new StringBuilder("心跳检查（"+now+"，本机汇总，不靠服务器）：");
        sb.append(open>0?"\n未完成任务 "+open+" 件："+tasks:"\n任务清单清空啦。");
        sb.append(routines.length()>0?"\n今日例行："+routines:"\n还没有例行任务，可在「小白管家」添加。");
        if(!notifs.isEmpty()) sb.append("\n最近通知记录：").append(notifs.get(0));
        sb.append("\n每天首次打开 App 会自动心跳汇总到主聊天；说「心跳检查」随时手动查。");
        return sb.toString();
    }
    public static String cronList(Store store){
        StringBuilder sb=new StringBuilder("定时任务（cron 手机等价版，本机 AlarmManager，重启自动恢复）：");
        List<Store.Routine> rs=store.routines();
        if(rs.isEmpty()) sb.append("\n还没有例行。说「每天8点提醒我看简报」或在「小白管家 → 例行任务」添加。");
        for(Store.Routine r:rs)
            sb.append("\n· 每天 ").append(r.timeText()).append(" ").append(r.title)
              .append("（").append(r.actionLabel()).append(r.enabled?"":"，已暂停").append("）");
        sb.append("\n一次性提醒说「30分钟后提醒我喝水」；心跳说「心跳检查」。");
        return sb.toString();
    }

    // ---------- 多会话 / 子任务队列 ----------
    public static String sessions(Store store){
        List<Store.Conversation> all=store.conversations();
        StringBuilder sb=new StringBuilder("会话列表（多会话隔离，侧边栏可切换/新建）：共 "+all.size()+" 个");
        for(Store.Conversation c:all){
            String title=c.title==null||c.title.isEmpty()?"（未命名）":c.title;
            sb.append("\n· ").append(title).append("（").append(c.messages.size()).append(" 条）");
        }
        sb.append("\n子任务队列：说「子任务：查一下章丘天气」加入队列，说「跑子任务」依次在本机执行，说「看看子任务」看进度。");
        return sb.toString();
    }
    public static String subtask(Store store,String op,String text){
        try{
            JSONArray a=new JSONArray(store.prefs.getString("subtasks","[]"));
            if("add".equals(op)){
                if(text==null||text.trim().isEmpty()) return "子任务内容是空的。";
                a.put(new JSONObject().put("text",text.trim()).put("status","queued")
                    .put("result","").put("ts",System.currentTimeMillis()));
                store.prefs.edit().putString("subtasks",a.toString()).commit();
                store.addAudit("子任务入队",text.trim(),"排队中");
                return "子任务已入队："+text.trim()+"。说「跑子任务」我就依次办。";
            }
            if(a.length()==0) return "子任务队列是空的。说「子任务：…」添加。";
            StringBuilder sb=new StringBuilder("子任务队列：");
            for(int i=0;i<a.length();i++){
                JSONObject o=a.getJSONObject(i);
                String st=JsonText.str(o,"status","queued");
                sb.append("\n").append(i+1).append(". ")
                  .append("done".equals(st)?"✅ ":"doing".equals(st)?"🔄 ":"⬜ ")
                  .append(JsonText.str(o,"text"));
                String r=JsonText.str(o,"result");
                if(!r.isEmpty()) sb.append("\n   结果：").append(r.substring(0,Math.min(160,r.length())));
            }
            return sb.toString();
        }catch(Exception e){ return "子任务队列出错："+e.getMessage(); }
    }
    /** 依次执行排队子任务：确定性工具本机直办，其余记笔记式结果并标注需模型。 */
    public static String runSubtasks(Context ctx,Store store){
        try{
            JSONArray a=new JSONArray(store.prefs.getString("subtasks","[]"));
            int ran=0; StringBuilder sb=new StringBuilder();
            for(int i=0;i<a.length();i++){
                JSONObject o=a.getJSONObject(i);
                if(!"queued".equals(JsonText.str(o,"status","queued"))) continue;
                String text=JsonText.str(o,"text");
                o.put("status","doing");
                store.prefs.edit().putString("subtasks",a.toString()).commit();
                String result;
                try{
                    if(text.contains("天气")){
                        java.util.regex.Matcher m=java.util.regex.Pattern
                            .compile("([\\u4e00-\\u9fa5]{2,6}?)(?:的)?天气").matcher(text);
                        String city=m.find()?m.group(1).replaceAll("^(查|看|一下|的)+",""):"章丘";
                        result=Tools.execute(ctx,store,Tools.makeCall("weather",
                            new JSONObject().put("city",city.length()>=2?city:"章丘")));
                    } else if(text.matches(".*(搜一下|搜索|查一下).*")){
                        String q=text.replaceAll(".*(搜一下|搜索|查一下)[:：\\s]*","").trim();
                        result=Tools.execute(ctx,store,Tools.makeCall("search",
                            new JSONObject().put("query",q.isEmpty()?text:q)));
                    } else if(text.startsWith("记")||text.contains("笔记")){
                        result=Tools.execute(ctx,store,Tools.makeCall("note",
                            new JSONObject().put("text",text)));
                    } else if(text.contains("任务清单")){
                        result=Tools.execute(ctx,store,Tools.makeCall("tasks",new JSONObject()));
                    } else if(text.contains("心跳")){
                        result=heartbeat(store);
                    } else {
                        result="这个子任务需要大模型思考，已记入任务清单，聊天里直接问我就能办。";
                        store.addTask(text,"子任务队列转入");
                    }
                }catch(Exception e){ result="执行失败："+e.getMessage(); }
                o.put("status","done").put("result",result);
                store.prefs.edit().putString("subtasks",a.toString()).commit();
                store.addAudit("子任务完成",text,"成功");
                ran++;
                sb.append("\n✅ ").append(text).append("\n")
                  .append(result.substring(0,Math.min(300,result.length())));
            }
            if(ran==0) return "没有排队的子任务。说「子任务：…」添加。";
            return "子任务跑完 "+ran+" 个："+sb;
        }catch(Exception e){ return "跑子任务出错："+e.getMessage(); }
    }

    // ---------- Canvas 式实时卡片（聊天内交互卡片） ----------
    public static String canvas(Store store,String title,String body,String optionsCsv){
        String t=title==null||title.trim().isEmpty()?"小白卡片":title.trim();
        String b=body==null?"":body.trim();
        try{
            JSONArray a=new JSONArray(store.prefs.getString("canvas_cards","[]"));
            JSONArray out=new JSONArray();
            out.put(new JSONObject().put("title",t).put("body",b)
                .put("ts",System.currentTimeMillis()));
            for(int i=0;i<a.length()&&out.length()<20;i++) out.put(a.get(i));
            store.prefs.edit().putString("canvas_cards",out.toString()).commit();
        }catch(Exception ignored){}
        store.addAudit("Canvas卡片",t,"已生成");
        StringBuilder sb=new StringBuilder();
        sb.append("🃏 【").append(t).append("】");
        if(!b.isEmpty()) sb.append("\n").append(b);
        if(optionsCsv!=null && !optionsCsv.trim().isEmpty()){
            String opts=optionsCsv.replaceAll("[，、;；]","|");
            sb.append("\n[[OPTIONS: ").append(opts).append("]]");
        }
        return sb.toString();
    }
    public static String canvasList(Store store){
        try{
            JSONArray a=new JSONArray(store.prefs.getString("canvas_cards","[]"));
            if(a.length()==0) return "还没有 Canvas 卡片。说「做张卡片：标题|内容|选项1,选项2」生成。";
            StringBuilder sb=new StringBuilder("最近的 Canvas 卡片：");
            for(int i=0;i<a.length();i++){
                JSONObject o=a.getJSONObject(i);
                sb.append("\n🃏 ").append(JsonText.str(o,"title"));
                String b=JsonText.str(o,"body");
                if(!b.isEmpty()) sb.append("：").append(b.substring(0,Math.min(60,b.length())));
            }
            return sb.toString();
        }catch(Exception e){ return "卡片列表出错："+e.getMessage(); }
    }

    // ---------- 浏览器工具（打开网页/读正文/提取链接，SSRF 防护沿用 Tools.fetch） ----------
    public static String browser(Store store,String op,String arg) throws Exception {
        if("search".equals(op)) return Tools.search(arg);
        String url=arg==null?"":arg.trim();
        if(!url.startsWith("http")) return "浏览器工具需要完整网址，如 https://example.com 。也可以说「搜一下…」先搜索。";
        String text=Tools.fetch(url);
        return "已打开并读取："+url+"\n"+text;
    }
}

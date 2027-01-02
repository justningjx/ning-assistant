package com.justningjx.ningassistant;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 小白可调用的工具：时间/计算/天气/搜索/网页/笔记/提醒/记忆/目标/连接器。
 *
 * 工具调用解析必须宽容：不同免费模型吐出的格式五花八门——
 *   [[TOOL: weather {"city":"章丘"}]]   （系统提示教的格式）
 *   weather {"city":"章丘"}             （智谱 GLM 会把外壳丢掉，v0.4.7 真机泄漏）
 *   time {} / weather("章丘") / <tool_call>{...}</tool_call>
 *   ```json {"tool":"weather","args":{...}} ``` / {"name":"time","arguments":{}}
 *   原生 tool_calls（ChatClient 转成 [[TOOL:...]] 再进来）
 * 全部识别并执行；stripProtocol 保证任何工具语法都不显示给用户（含流式半截）。
 */
public class Tools {
    public static class Call { public String name; public JSONObject args; }

    private static final Pattern OPTIONS_RE = Pattern.compile("\\[\\[OPTIONS:\\s*(.+?)\\s*\\]\\]", Pattern.DOTALL);
    private static final Pattern FENCE_RE = Pattern.compile("```[A-Za-z]*\\s*\\n?(.*?)```", Pattern.DOTALL);
    private static final Pattern TAG_RE = Pattern.compile(
        "<(tool_call|function_call|tool|function|invoke)>\\s*(.*?)\\s*</\\1>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    private static final Set<String> KNOWN = new HashSet<>();
    private static final Map<String,String> ALIAS = new HashMap<>();
    private static final Map<String,String> PRIMARY_ARG = new HashMap<>();
    static {
        String[] known = {"time","calc","weather","search","fetch","note","notes","remind",
            "remember","recall","goal","connector_search","connector_open",
            "generate_image","generate_video","search_images","translate","delete_chat","skills","watch_video",
            "tasks","routines","audit","workspace","screen_read","open_app","ui_action",
            "channel","node_status","skill_manage","heartbeat","cron","sessions","subtask","browser","canvas","siliconflow","generate_file",
            "file_find","code_explore","sub_agents","lan","change_skin","local_models"};
        for(String k : known) KNOWN.add(k);
        String[][] alias = {
            {"get_time","time"},{"current_time","time"},{"date","time"},{"now","time"},
            {"get_weather","weather"},{"weather_query","weather"},{"query_weather","weather"},
            {"calculator","calc"},{"calculate","calc"},{"math","calc"},
            {"web_search","search"},{"search_web","search"},{"google","search"},{"bing","search"},
            {"fetch_url","fetch"},{"web_fetch","fetch"},{"open_url","fetch"},{"browse","fetch"},
            {"add_note","note"},{"save_note","note"},{"list_notes","notes"},{"get_notes","notes"},
            {"set_reminder","remind"},{"reminder","remind"},
            {"save_memory","remember"},{"memory_save","remember"},{"memorize","remember"},
            {"memory_recall","recall"},{"get_memory","recall"},{"list_memory","recall"},{"memories","recall"},
            {"create_goal","goal"},{"add_goal","goal"},
            {"search_app","connector_search"},{"platform_search","connector_search"},
            {"open_app","connector_open"},{"open_connector","connector_open"},{"platform_open","connector_open"},
            {"image_gen","generate_image"},{"generate_pic","generate_image"},{"draw","generate_image"},
            {"text_to_image","generate_image"},{"create_image","generate_image"},{"make_image","generate_image"},
            {"video_gen","generate_video"},{"generate_vid","generate_video"},{"text_to_video","generate_video"},{"make_video","generate_video"},{"create_video","generate_video"},{"watch_link","watch_video"},{"video_watch","watch_video"},
            {"image_search","search_images"},{"search_image","search_images"},{"find_images","search_images"},
            {"find_image","search_images"},{"picture_search","search_images"},
            {"translation","translate"},
            {"clear_chat","delete_chat"},{"delete_history","delete_chat"},{"clear_history","delete_chat"},
            {"list_skills","skills"},{"my_skills","skills"},{"capabilities","skills"},
            {"list_tasks","tasks"},{"add_task","tasks"},{"task","tasks"},{"todo","tasks"},
            {"list_routines","routines"},{"routine","routines"},
            {"audit_log","audit"},{"history_log","audit"},
            {"files","workspace"},{"list_files","workspace"},{"notes_workspace","workspace"},
            {"read_screen","screen_read"},{"get_screen_info","screen_read"},{"screen","screen_read"},
            {"launch_app","open_app"},
            {"tap","ui_action"},{"click","ui_action"},{"swipe","ui_action"},{"back","ui_action"},{"home","ui_action"},
            {"channels","channel"},{"send_channel","channel"},{"channel_send","channel"},{"webhook","channel"},
            {"node","node_status"},{"gateway","node_status"},{"device_status","node_status"},
            {"skill","skill_manage"},{"import_skill","skill_manage"},
            {"heart_beat","heartbeat"},{"cron_list","cron"},{"schedule","cron"},
            {"session","sessions"},{"session_list","sessions"},
            {"subtasks","subtask"},{"spawn","subtask"},
            {"web_browser","browser"},{"open_page","browser"},
            {"card","canvas"},{"a2ui","canvas"},
            {"sf","siliconflow"},{"silicon_flow","siliconflow"},
            {"make_file","generate_file"},{"create_file","generate_file"},{"export_file","generate_file"},
            {"make_ppt","generate_file"},{"create_ppt","generate_file"},{"generate_ppt","generate_file"},
            {"make_doc","generate_file"},{"make_excel","generate_file"},{"generate_document","generate_file"},
            {"find_file","file_find"},{"search_files","file_find"},{"file_search","file_find"},
            {"code_search","code_explore"},{"grep","code_explore"},{"explore_code","code_explore"},
            {"parallel_agents","sub_agents"},{"spawn_agents","sub_agents"},{"subagents","sub_agents"},
            {"lan_send","lan"},{"interconnect","lan"},{"change_appearance","change_skin"},{"set_skin","change_skin"},
        };
        for(String[] a : alias) ALIAS.put(a[0], a[1]);
        PRIMARY_ARG.put("weather","city"); PRIMARY_ARG.put("calc","expr");
        PRIMARY_ARG.put("search","query"); PRIMARY_ARG.put("fetch","url");
        PRIMARY_ARG.put("note","text"); PRIMARY_ARG.put("remember","text");
        PRIMARY_ARG.put("recall","query"); PRIMARY_ARG.put("goal","title");
        PRIMARY_ARG.put("remind","text"); PRIMARY_ARG.put("connector_open","service");
        PRIMARY_ARG.put("generate_image","prompt"); PRIMARY_ARG.put("generate_video","prompt"); PRIMARY_ARG.put("watch_video","url"); PRIMARY_ARG.put("search_images","query");
        PRIMARY_ARG.put("translate","text"); PRIMARY_ARG.put("delete_chat","keyword");
        PRIMARY_ARG.put("tasks","title"); PRIMARY_ARG.put("open_app","app");
        PRIMARY_ARG.put("ui_action","action"); PRIMARY_ARG.put("routines","title");
        PRIMARY_ARG.put("channel","text"); PRIMARY_ARG.put("skill_manage","name");
        PRIMARY_ARG.put("subtask","text"); PRIMARY_ARG.put("browser","url");
        PRIMARY_ARG.put("canvas","title"); PRIMARY_ARG.put("siliconflow","text");
        PRIMARY_ARG.put("generate_file","topic");
        PRIMARY_ARG.put("file_find","query"); PRIMARY_ARG.put("code_explore","query");
        PRIMARY_ARG.put("sub_agents","tasks"); PRIMARY_ARG.put("lan","text"); PRIMARY_ARG.put("change_skin","skin");
    }

    public static String normalizeName(String raw){
        if(raw==null) return null;
        String n = raw.trim().toLowerCase(Locale.ROOT).replace('-','_').replace(' ','_');
        if(KNOWN.contains(n)) return n;
        return ALIAS.get(n);
    }

    // ---------- JSON 修复：单引号/中文引号/无引号键/尾逗号 ----------
    static String repairJson(String s){
        if(s==null) return "{}";
        String r = s.replace('“','"').replace('”','"').replace('‘','\'').replace('’','\'')
                    .replace('，',',').replace('：',':');
        r = Pattern.compile("'([^']*)'").matcher(r).replaceAll("\"$1\"");
        r = Pattern.compile("([{,]\\s*)([A-Za-z_][A-Za-z0-9_]*)\\s*:").matcher(r).replaceAll("$1\"$2\":");
        r = r.replaceAll(",\\s*([}\\]])", "$1");
        return r;
    }
    static JSONObject parseArgs(String json){
        if(json==null || json.trim().isEmpty()) return new JSONObject();
        try{ return new JSONObject(json); }catch(Exception ignored){}
        try{ return new JSONObject(repairJson(json)); }catch(Exception ignored){}
        return new JSONObject();
    }
    /** 从 start 处的 { 开始提取配平的 JSON 对象文本，找不到返回 null。 */
    static String balancedObject(String text, int start){
        int depth=0; boolean inStr=false, esc=false;
        for(int i=start;i<text.length();i++){
            char ch=text.charAt(i);
            if(inStr){
                if(esc) esc=false;
                else if(ch=='\\') esc=true;
                else if(ch=='"') inStr=false;
            } else if(ch=='"') inStr=true;
            else if(ch=='{') depth++;
            else if(ch=='}'){ depth--; if(depth==0) return text.substring(start,i+1); }
        }
        return null;
    }
    static Call makeCall(String rawName, JSONObject args){
        String name = normalizeName(rawName);
        if(name==null) return null;
        Call c=new Call(); c.name=name; c.args = args==null?new JSONObject():args;
        return c;
    }
    /** {"tool":"weather","args":{...}} / {"name":..,"arguments":"{...}"} / {"function":..} */
    static Call callFromObject(JSONObject o){
        if(o==null) return null;
        String rawName=null;
        for(String k : new String[]{"tool","name","function","tool_name","action"})
            if(o.has(k) && o.opt(k) instanceof String){ rawName=JsonText.str(o,k); break; }
        if(rawName==null || normalizeName(rawName)==null) return null;
        JSONObject args=null;
        for(String k : new String[]{"args","arguments","parameters","params","input"}){
            if(!o.has(k)) continue;
            Object v=o.opt(k);
            if(v instanceof JSONObject) args=(JSONObject)v;
            else if(v instanceof String) args=parseArgs((String)v);
            if(args!=null) break;
        }
        if(args==null){ // 其余键就是参数
            args=new JSONObject();
            Iterator<String> it=o.keys();
            while(it.hasNext()){
                String k=it.next();
                if(k.equals("tool")||k.equals("name")||k.equals("function")
                        ||k.equals("tool_name")||k.equals("action")) continue;
                try{ args.put(k,o.opt(k)); }catch(Exception ignored){}
            }
        }
        return makeCall(rawName,args);
    }
    /** 一行裸调用：weather {"city":"章丘"} / time {} / weather("章丘") / calc(1+2) / weather 章丘 */
    static Call parsePlainLine(String line){
        if(line==null) return null;
        String s=line.trim()
            .replaceAll("^(工具调用|调用工具|tool\\s*call|调用|执行工具)\\s*[:：]?\\s*","")
            .replaceAll("^[-*>#\\s]+","");
        Matcher m=Pattern.compile("^([A-Za-z][A-Za-z0-9_\\-]*)\\s*[:=]?\\s*(.*)$").matcher(s);
        if(!m.matches()) return null;
        String name=normalizeName(m.group(1));
        if(name==null) return null;
        String rest=m.group(2).trim().replaceAll("[。.;；]+$","").trim();
        if(rest.isEmpty()){
            // 裸工具名一行：仅无参工具才认，避免误伤正文单词
            if(m.group(1).equals(m.group(1).toLowerCase(Locale.ROOT))
                    && (name.equals("time")||name.equals("notes")||name.equals("recall")))
                return makeCall(name,new JSONObject());
            return null;
        }
        if(rest.startsWith("{")){
            String obj=balancedObject(rest,0);
            if(obj==null) return null;
            // 对象后面只允许空白/标点，否则是正文里提了一句，不当调用
            String tail=rest.substring(obj.length()).trim().replaceAll("[。.;；\\]]+$","").trim();
            if(!tail.isEmpty()) return null;
            return makeCall(name,parseArgs(obj));
        }
        if(rest.startsWith("(") && rest.endsWith(")")){
            String inner=rest.substring(1,rest.length()-1).trim();
            if(inner.startsWith("{")) return makeCall(name,parseArgs(inner));
            JSONObject args=new JSONObject();
            String key=PRIMARY_ARG.get(name);
            String val=inner.replaceAll("^[\"'“”‘’]|[\"'“”‘’]$","");
            if(key!=null){ try{ args.put(key,val); }catch(Exception ignored){} }
            return makeCall(name,args);
        }
        // weather 章丘 / search 今天新闻（无括号无 JSON 的位置参数）。
        // 只认小写工具名 + 受限参数形态，避免误伤 "Search results are..." 这类英文正文。
        String key=PRIMARY_ARG.get(name);
        boolean positionalOk = m.group(1).equals(m.group(1).toLowerCase(Locale.ROOT))
            && rest.length()<=60 && !rest.contains("{")
            && ((name.equals("weather")||name.equals("connector_open")) && !rest.contains(" ")
                || name.equals("fetch") && rest.startsWith("http")
                || name.equals("calc") && rest.matches("[0-9+\\-*/().×÷ ]+")
                || name.equals("search") && rest.matches(".*[\\u4e00-\\u9fff].*"));
        if(key!=null && positionalOk){
            JSONObject args=new JSONObject();
            try{ args.put(key,rest); }catch(Exception ignored){}
            return makeCall(name,args);
        }
        return null;
    }
    static Call parseInner(String inner){
        if(inner==null) return null;
        String s=inner.trim();
        if(s.startsWith("{")){
            String obj=balancedObject(s,0);
            if(obj!=null){
                Call c=callFromObject(parseArgs(obj));
                if(c!=null) return c;
            }
        }
        for(String line : s.split("\\n")){
            Call c=parsePlainLine(line);
            if(c!=null) return c;
        }
        return null;
    }

    /** 全格式工具调用解析。识别不了返回 null（调用方再用 looksLikeToolCall 兜底）。 */
    public static Call parseCall(String text){
        if(text==null || text.trim().isEmpty()) return null;
        // 1) [[TOOL: name {json}]]（json 可缺省、可嵌套）
        int idx=text.indexOf("[[TOOL:");
        if(idx>=0){
            String tail=text.substring(idx+7).trim();
            Matcher m=Pattern.compile("^([A-Za-z][A-Za-z0-9_\\-]*)").matcher(tail);
            if(m.find()){
                String name=m.group(1);
                String after=tail.substring(m.end()).trim();
                JSONObject args=new JSONObject();
                if(after.startsWith("{")){
                    String obj=balancedObject(after,0);
                    if(obj!=null) args=parseArgs(obj);
                }
                Call c=makeCall(name,args);
                if(c!=null) return c;
            }
        }
        // 2) <tool_call>...</tool_call> 等标签
        Matcher tm=TAG_RE.matcher(text);
        while(tm.find()){
            Call c=parseInner(tm.group(2));
            if(c!=null) return c;
        }
        // 3) ```json / ```tool 代码围栏
        Matcher fm=FENCE_RE.matcher(text);
        while(fm.find()){
            Call c=parseInner(fm.group(1));
            if(c!=null) return c;
        }
        // 4) 裸 JSON 对象 {"tool":...}
        for(int i=0;i<text.length();i++){
            if(text.charAt(i)!='{') continue;
            String obj=balancedObject(text,i);
            if(obj==null) break;
            Call c=callFromObject(parseArgs(obj));
            if(c!=null) return c;
            i+=obj.length()-1;
        }
        // 5) 裸一行 name {json}（智谱泄漏格式）等
        for(String line : text.split("\\n")){
            Call c=parsePlainLine(line);
            if(c!=null) return c;
        }
        return null;
    }

    /** v0.7.18 多工具解析：一次输出里多个 [[TOOL:...]] 全部取出（只读的并行执行，见 executeAll）。
     *  借鉴各家 ToolDispatcher 思路，原创实现。解析不出多个时退回单工具解析。 */
    public static List<Call> parseCalls(String text){
        List<Call> out=new ArrayList<>();
        if(text==null) return out;
        int from=0;
        while(true){
            int idx=text.indexOf("[[TOOL:",from);
            if(idx<0) break;
            String tail=text.substring(idx+7).trim();
            Matcher m=Pattern.compile("^([A-Za-z][A-Za-z0-9_\\-]*)").matcher(tail);
            if(m.find()){
                String after=tail.substring(m.end()).trim();
                JSONObject args=new JSONObject();
                if(after.startsWith("{")){
                    String obj=balancedObject(after,0);
                    if(obj!=null) args=parseArgs(obj);
                }
                Call c=makeCall(m.group(1),args);
                if(c!=null) out.add(c);
            }
            from=idx+7;
            if(out.size()>=4) break; // 一次最多 4 个，防失控
        }
        if(out.isEmpty()){
            Call single=parseCall(text);
            if(single!=null) out.add(single);
        }
        return out;
    }
    /** 只读工具：可并行、可缓存。写/动手类一律串行且不缓存。 */
    public static boolean isReadOnly(String name){
        return "time".equals(name)||"calc".equals(name)||"weather".equals(name)
            ||"search".equals(name)||"fetch".equals(name)||"notes".equals(name)
            ||"recall".equals(name)||"search_images".equals(name)||"skills".equals(name)
            ||"tasks".equals(name)||"routines".equals(name)||"audit".equals(name)
            ||"workspace".equals(name)||"node_status".equals(name)||"heartbeat".equals(name)
            ||"cron".equals(name)||"sessions".equals(name)||"browser".equals(name)
            ||"file_find".equals(name)||"code_explore".equals(name)||"local_models".equals(name);
    }
    // v0.7.18 只读结果缓存：搜索/抓网页/搜图 5 分钟内重复问直接命中，省一轮网络往返。
    private static final java.util.Map<String,Object[]> RESULT_CACHE=
        java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<String,Object[]>());
    static String cacheGet(String key){
        Object[] hit=RESULT_CACHE.get(key);
        if(hit!=null && System.currentTimeMillis()-(Long)hit[0]<5*60_000L) return (String)hit[1];
        return null;
    }
    static void cachePut(String key,String value){
        if(value==null || value.contains("失败")) return;
        RESULT_CACHE.put(key,new Object[]{System.currentTimeMillis(),value});
        if(RESULT_CACHE.size()>60){
            java.util.Iterator<String> it=RESULT_CACHE.keySet().iterator();
            if(it.hasNext()){ it.next(); it.remove(); }
        }
    }

    /** 看起来像工具调用但没解析出来（残缺/未知工具名）：绝不能原样显示给用户。 */
    public static boolean looksLikeToolCall(String text){
        if(text==null) return false;
        String s=text.trim();
        if(s.contains("[[TOOL") || s.contains("<tool_call") || s.contains("<function_call")) return true;
        if(Pattern.compile("\\{\\s*\"(tool|function|tool_name)\"\\s*:").matcher(s).find()) return true;
        for(String line : s.split("\\n")){
            String t=line.trim().replaceAll("^[-*>#\\s]+","");
            Matcher m=Pattern.compile("^([A-Za-z][A-Za-z0-9_\\-]*)\\s*[:=]?\\s*(\\{|\\()").matcher(t);
            if(m.find() && normalizeName(m.group(1))!=null) return true;
        }
        return false;
    }

    /** 去掉一切工具/选项协议语法，含流式输出的半截尾巴。用户永远看不到工具语法。 */
    public static String stripProtocol(String text){
        if(text==null) return "";
        String s=OPTIONS_RE.matcher(JsonText.clean(text)).replaceAll("");
        s=s.replaceAll("\\[\\[UPDATE:[^\\]]+\\]\\]",""); // 去更新按钮标记不显示原文
        s=s.replaceAll("<\\|[^|]*\\|>",""); // 特殊 token
        // [[TOOL: ...]]（含未闭合的半截）
        while(true){
            int i=s.indexOf("[[TOOL:");
            if(i<0) break;
            int j=s.indexOf("]]",i);
            s = j>=0 ? s.substring(0,i)+s.substring(j+2) : s.substring(0,i);
        }
        s=TAG_RE.matcher(s).replaceAll("");
        s=s.replaceAll("(?s)<(tool_call|function_call)[^>]*>.*$","");
        // 围栏里是工具调用的整段去掉；普通代码围栏保留
        Matcher fm=FENCE_RE.matcher(s);
        StringBuffer buf=new StringBuffer();
        while(fm.find()){
            String rep = parseInner(fm.group(1))!=null ? "" : fm.group(0);
            fm.appendReplacement(buf,Matcher.quoteReplacement(rep));
        }
        fm.appendTail(buf); s=buf.toString();
        // 裸 JSON 工具对象
        StringBuilder out=new StringBuilder();
        for(int i=0;i<s.length();i++){
            if(s.charAt(i)=='{'){
                String obj=balancedObject(s,i);
                if(obj!=null && callFromObject(parseArgs(obj))!=null){ i+=obj.length()-1; continue; }
            }
            out.append(s.charAt(i));
        }
        s=out.toString();
        // 裸工具行 + 流式半截尾行
        List<String> kept=new ArrayList<>();
        String[] lines=s.split("\\n",-1);
        for(int li=0;li<lines.length;li++){
            String line=lines[li];
            if(parsePlainLine(line)!=null) continue;
            boolean last = li==lines.length-1;
            String t=line.trim();
            if(last && isPartialToolTail(t)) continue;
            kept.add(line);
        }
        s=String.join("\n",kept);
        // v0.6.2 输出守卫：内部标记绝不显示（模型把【工具结果】原样吐回的真机泄漏）
        s=s.replaceAll("【\\s*(工具结果|系统|内部|工具调用|tool_result)\\s*】\\s*[:：]?\\s*","");
        s=s.replaceAll("\\[\\s*(工具结果|系统)\\s*\\]\\s*[:：]?\\s*","");
        s=s.replaceAll("(?m)^[ \\t]*(工具结果|tool_result)\\s*[:：]\\s*","");
        s=s.replaceAll("（已查到：",""); s=s.replaceAll("请用大白话告诉用户。?","");
        // 【说人话】最终守卫：显示/朗读前清掉残留的协议与术语痕迹
        s=s.replaceAll("（调用[^）]*\\{[^）]*）","");        // （调用weather {"city":...}）
        s=s.replaceAll("\\(调用[^)]*\\{[^)]*\\)","");
        s=s.replaceAll("`[^`]*\\{[^`]*`","");               // 反引号里的 JSON/工具示例
        s=s.replaceAll("(?im)^[ \t]*\\{\"[^\n]*\\}[ \t]*$",""); // 独占一行的 JSON
        s=s.replaceAll("(?i)\\bundefined\\b","");
        return JsonText.clean(s).replaceAll("\\n{3,}","\n\n").trim();
    }
    /** 流式半截：[[TO / <tool_ / ```json { / weather {"ci / 整个文本只是工具名拼到一半 */
    static boolean isPartialToolTail(String t){
        if(t.isEmpty()) return false;
        if(t.startsWith("[[") && "[[TOOL:".startsWith(t)) return true;
        if(t.startsWith("<") && ("<tool_call>".startsWith(t)||"<function_call>".startsWith(t))) return true;
        if(t.startsWith("```")) return true;
        Matcher m=Pattern.compile("^([A-Za-z][A-Za-z0-9_\\-]*)\\s*[:=]?\\s*(\\{|\\().*$").matcher(t);
        if(m.matches() && normalizeName(m.group(1))!=null) return true;
        // 全文只是一个工具名的前缀（如 "weath"），先藏起来等拼完
        if(t.matches("[A-Za-z_]+")){
            for(String k:KNOWN) if(k.startsWith(t.toLowerCase(Locale.ROOT)) && t.length()<k.length()) return true;
            for(String k:ALIAS.keySet()) if(k.startsWith(t.toLowerCase(Locale.ROOT)) && t.length()<k.length()) return true;
        }
        return false;
    }
    public static String[] parseOptions(String text){
        Matcher m = OPTIONS_RE.matcher(text);
        if(!m.find()) return null;
        String[] parts = m.group(1).split("\\|");
        for(int i=0;i<parts.length;i++) parts[i]=parts[i].trim();
        return parts;
    }
    public static String label(String name){
        switch(name){
            case "time": return "查时间";
            case "calc": return "计算";
            case "weather": return "查天气";
            case "search": return "联网搜索";
            case "fetch": return "抓网页";
            case "note": return "记笔记";
            case "notes": return "看笔记";
            case "remind": return "设定提醒";
            case "remember": return "记住";
            case "recall": return "翻记忆";
            case "goal": return "新建目标";
            case "connector_search": return "平台搜索";
            case "connector_open": return "打开平台";
            case "generate_image": return "生成图片";
            case "generate_video": return "生成视频";
            case "watch_video": return "看链接视频";
            case "search_images": return "搜索图片";
            case "translate": return "翻译";
            case "delete_chat": return "删除聊天记录";
            case "skills": return "技能清单";
            case "tasks": return "任务清单";
            case "routines": return "例行任务";
            case "audit": return "操作审计";
            case "workspace": return "文件/笔记工作区";
            case "screen_read": return "读屏幕";
            case "open_app": return "打开应用";
            case "ui_action": return "屏幕操作";
            case "channel": return "多通道发送";
            case "node_status": return "本机节点状态";
            case "skill_manage": return "技能系统";
            case "heartbeat": return "心跳检查";
            case "cron": return "定时任务";
            case "sessions": return "会话列表";
            case "subtask": return "子任务队列";
            case "browser": return "浏览器";
            case "canvas": return "Canvas卡片";
            case "siliconflow": return "硅基流动";
            case "generate_file": return "生成文件";
            case "file_find": return "文件发现";
            case "code_explore": return "代码探索";
            case "sub_agents": return "子Agent并行";
            case "lan": return "局域网互联";
            case "change_skin": return "换形象";
            case "local_models": return "本地模型";
            default: return name;
        }
    }

    /** v0.6.4 本地直答：时间/天气/简单计算不绕模型，省1-2轮往返。匹配不上返回 null 走模型。 */
    public static String directAnswer(Context ctx, Store store, String q){
        if(q==null) return null;
        String s=q.trim();
        if(s.length()>40) return null;
        try{
            if(s.matches(".*(几点|现在.*时间|今天.*(几号|星期|日期)|什么日期).*") && !s.contains("提醒"))
                return "现在是"+execute(ctx,store,makeCall("time",new JSONObject()))+"。";
            if(s.contains("天气")){
                String city="章丘";
                java.util.regex.Matcher m=Pattern.compile("([\\u4e00-\\u9fa5]{2,6}?)(?:的)?天气").matcher(s);
                if(m.find()){ String c=m.group(1).replaceAll("^(查|看|问|今天|明天|现在|一下|的)+",""); if(c.length()>=2) city=c; }
                JSONObject a=new JSONObject(); a.put("city",city);
                return stripProtocol(execute(ctx,store,makeCall("weather",a))).trim();
            }
            String expr=s.replaceAll("^(算一下|计算|帮我算)[:：]?","").replaceAll("[=＝?？。]+$","").trim()
                .replace('×','*').replace('÷','/').replace('＋','+').replace('－','-');
            if(expr.matches("[0-9+\\-*/(). ]+") && expr.matches(".*[+\\-*/].*") && expr.matches(".*[0-9].*")){
                JSONObject a=new JSONObject(); a.put("expr",expr);
                return execute(ctx,store,makeCall("calc",a))+"。";
            }
        }catch(Exception ignored){}
        return null;
    }
    /** v0.7.18 工具入口：审批守卫（铁律/黑名单/花费上限）+ 只读缓存 + 审计日志 + 结果截断。
     *  「问我」弹窗在 MainActivity 做（需要 UI 线程）；这里拦一切模式都不许做的。 */
    /** v0.7.33 隔离：执行好友远程任务期间为 true，进化/改记忆类动作一律拒绝。
     *  自我进化只能由本机用户当面指令触发，对方小白无权给本机加技能、改记忆配置。 */
    public static volatile boolean remoteTaskMode=false;
    public static String execute(Context ctx, Store store, Call call){
        String argsText=call.args==null?"":call.args.toString();
        if(remoteTaskMode){
            String op=call.args==null?"list":JsonText.str(call.args,"op","list");
            boolean evolve="remember".equals(call.name)
                ||("skill_manage".equals(call.name)&&!"list".equals(op));
            if(evolve){
                store.addAudit("远程任务隔离","拒绝 "+call.name+"（"+op+"）","进化/改记忆只能本机用户当面指令");
                return "这个动作我没做：自我进化（加技能/改记忆配置）只能由这台手机的主人当面指令，"
                    +"好友的远程任务不能触发。";
            }
        }
        // v0.7.49 内置技能停用真拦截
        String[][] skillMap={{"generate_image","生成图片"},{"generate_video","生成视频"},{"search_images","搜图片"},{"search","联网搜索与浏览器"},{"fetch","联网搜索与浏览器"},{"browser","联网搜索与浏览器"},{"channel","多通道发送"},{"screen_read","读屏与操作"},{"open_app","读屏与操作"},{"ui_action","读屏与操作"},{"canvas","Canvas 卡片"}};
        for(String[] sm:skillMap) if(sm[0].equals(call.name)&&!store.prefs.getBoolean("skill_on_"+sm[1],true))
            return "「"+sm[1]+"」技能已停用，我没做。想用先到技能清单里启用它。";
        // v0.7.49 远程任务危险工具拒绝（本机批准后也不直执行）
        if(remoteTaskMode&&("delete_chat".equals(call.name)||"ui_action".equals(call.name)||"channel".equals(call.name)||"open_app".equals(call.name)))
            return "这个动作我没做：好友远程任务不能触发删除/点屏/通道发送/打开App，需主人本机当面操作。";
        AgentGuard.Decision d=AgentGuard.decide(store,call.name,argsText);
        if(d.action==AgentGuard.DENY){
            store.addAudit("工具·"+label(call.name),argsText,"已拦截："+d.reason);
            return "这个动作我没做："+d.reason;
        }
        boolean cacheable=isReadOnly(call.name)
            && ("search".equals(call.name)||"fetch".equals(call.name)||"search_images".equals(call.name));
        String cacheKey=call.name+"|"+argsText;
        if(cacheable){
            String hit=cacheGet(cacheKey);
            if(hit!=null){ store.addAudit("工具·"+label(call.name),argsText,"命中缓存"); return hit; }
        }
        long t0=System.currentTimeMillis();
        String result=executeInner(ctx,store,call);
        if(cacheable) cachePut(cacheKey,result);
        // 工具结果截断：喂模型前封顶，防长结果拖慢下一轮（借鉴 nanoMuse tool-result shortening）
        String shown=result;
        if(shown!=null && shown.length()>4000) shown=shown.substring(0,4000)+"\n…（结果太长已截断）";
        store.addAudit("工具·"+label(call.name),argsText,
            "完成 "+(System.currentTimeMillis()-t0)+"ms"+(shown!=result?"，结果已截断":""));
        return shown;
    }
    /** v0.7.18 并行调度：多个只读工具同时跑（线程池），写/动手类按顺序串行；结果按原顺序拼回。 */
    public static String executeAll(final Context ctx, final Store store, List<Call> calls){
        if(calls==null || calls.isEmpty()) return "";
        if(calls.size()==1) return execute(ctx,store,calls.get(0));
        final String[] results=new String[calls.size()];
        List<Thread> threads=new ArrayList<>();
        for(int i=0;i<calls.size();i++){
            final int idx=i; final Call call=calls.get(i);
            if(isReadOnly(call.name)){
                Thread th=new Thread(new Runnable(){ public void run(){
                    results[idx]=execute(ctx,store,call);
                }},"xiaobai-tool-"+idx);
                th.setDaemon(true); threads.add(th); th.start();
            }
        }
        for(int i=0;i<calls.size();i++)
            if(!isReadOnly(calls.get(i).name)) results[i]=execute(ctx,store,calls.get(i));
        for(Thread th:threads){ try{ th.join(60000); }catch(Exception ignored){} }
        StringBuilder sb=new StringBuilder();
        for(int i=0;i<calls.size();i++){
            if(sb.length()>0) sb.append("\n");
            sb.append("【").append(label(calls.get(i).name)).append("】")
              .append(results[i]==null?"没等到结果":results[i]);
        }
        return sb.toString();
    }
    static String executeInner(Context ctx, Store store, Call call){
        try{
            switch(call.name){
                case "time":
                    return new SimpleDateFormat("M月d日EEEE H点mm分", Locale.CHINA).format(new Date()); // v0.7.1 一句短答
                case "calc": {
                    String expr=JsonText.str(call.args,"expr",JsonText.str(call.args,"expression"));
                    double v = new Calc(expr).eval();
                    return expr+" = "+(v==Math.rint(v)?String.valueOf((long)v):String.valueOf(v));
                }
                case "weather": return weather(store,JsonText.str(call.args,"city","章丘"));
                case "search": return search(JsonText.str(call.args,"query",JsonText.str(call.args,"q")));
                case "fetch": return fetch(JsonText.str(call.args,"url"));
                case "note": {
                    String t = JsonText.str(call.args,"text");
                    store.addNote(t); return "已记下笔记："+t;
                }
                case "notes": {
                    List<String> ns = store.notes();
                    if(ns.isEmpty()) return "还没有笔记。";
                    StringBuilder sb=new StringBuilder();
                    for(int i=0;i<ns.size();i++) sb.append(i+1).append(". ").append(ns.get(i)).append("\n");
                    return sb.toString().trim();
                }
                case "remind": {
                    int minutes = Math.max(1, call.args.optInt("minutes",10));
                    String text = JsonText.str(call.args,"text","提醒");
                    scheduleReminder(ctx, minutes, text);
                    return "已设定 "+minutes+" 分钟后提醒："+text;
                }
                case "remember": {
                    String t = JsonText.str(call.args,"text");
                    store.addMemory(t); return "已记住："+t;
                }
                case "recall": {
                    List<Store.MemoryItem> ms=store.memories();
                    if(ms.isEmpty()) return "还没有长期记忆。";
                    String q=JsonText.str(call.args,"query");
                    StringBuilder sb=new StringBuilder();
                    for(Store.MemoryItem mi:ms)
                        if(q.isEmpty()||mi.text.contains(q)) sb.append("- ").append(mi.text).append("\n");
                    return sb.length()==0?"记忆里没有和「"+q+"」相关的内容。":sb.toString().trim();
                }
                case "goal": {
                    String t = JsonText.str(call.args,"title");
                    store.addGoal(t); return "已创建目标："+t;
                }
                case "connector_search": {
                    Connectors.Service svc=Connectors.byName(JsonText.str(call.args,"service"));
                    if(svc==null) return "没有这个连接器。可选：微信、淘宝、京东、美团、支付宝、小红书、抖音、快手、微博、汽水音乐。";
                    String q=JsonText.str(call.args,"query");
                    return "已为你在"+svc.name+"搜索「"+q+"」，点链接打开（登录/下单/付款请在平台内确认）：\n"
                        +"[在"+svc.name+"打开搜索]("+svc.searchLink(q)+")";
                }
                case "connector_open": {
                    Connectors.Service svc=Connectors.byName(JsonText.str(call.args,"service"));
                    if(svc==null) return "没有这个连接器。可选：微信、淘宝、京东、美团、支付宝、小红书、抖音、快手、微博、汽水音乐。";
                    return "点链接打开"+svc.name+"（也可以在侧边栏「连接器」里直连）：\n"
                        +"[打开"+svc.name+"]("+svc.homeUrl+")";
                }
                case "generate_image": return generateImage(store,JsonText.str(call.args,"prompt",JsonText.str(call.args,"text")));
                case "generate_video": return generateVideo(ctx,store,JsonText.str(call.args,"prompt",JsonText.str(call.args,"text")),lastImageBase64,lastImagePath);
                case "watch_video": {
                    String u=JsonText.str(call.args,"url",JsonText.str(call.args,"link"));
                    if(u.isEmpty()||!u.startsWith("http")) u=VideoWatch.firstUrl(JsonText.str(call.args,"text"));
                    if(u==null) return "把视频链接发给我，我抽帧看画面讲给你听。";
                    return VideoWatch.watchLink(ctx,store,u,JsonText.str(call.args,"question"));
                }
                case "search_images": return searchImages(JsonText.str(call.args,"query",JsonText.str(call.args,"q")));
                case "translate": {
                    String t=JsonText.str(call.args,"text");
                    String lang=JsonText.str(call.args,"target","中文");
                    java.util.List<String[]> h=new ArrayList<>();
                    h.add(new String[]{"user","把下面这段话翻译成"+lang+"，只输出译文：\n"+t});
                    return ChatClient.chatCustom(store,"你是翻译，只输出译文，不解释。",h,null,null);
                }
                case "delete_chat": {
                    String kw=JsonText.str(call.args,"keyword");
                    if(kw.isEmpty()){
                        int n=store.clearConversationMessages("main");
                        return "聊天记录已清空（删了"+n+"条）。";
                    }
                    int n=store.deleteMessagesMatching("main",kw);
                    return n>0?"已删除包含「"+kw+"」的"+n+"条记录。":"没找到包含「"+kw+"」的记录。";
                }
                case "skills": return skillsText();
                case "tasks": {
                    String op=JsonText.str(call.args,"op","list");
                    if("add".equals(op)){
                        String t=JsonText.str(call.args,"title",JsonText.str(call.args,"text"));
                        if(t.trim().isEmpty()) return "任务标题是空的。";
                        store.addTask(t,JsonText.str(call.args,"detail"));
                        return "已加入任务清单："+t;
                    }
                    if("done".equals(op)){
                        String kw=JsonText.str(call.args,"title",JsonText.str(call.args,"text"));
                        for(Store.TaskItem t:store.tasks())
                            if(!"done".equals(t.status) && t.title.contains(kw)){
                                store.setTaskStatus(t.id,"done"); return "已完成任务："+t.title;
                            }
                        return "没找到未完成的任务「"+kw+"」。";
                    }
                    List<Store.TaskItem> ts=store.tasks();
                    if(ts.isEmpty()) return "任务清单是空的。在「小白管家」里可以添加，或跟我说「记个任务：…」。";
                    StringBuilder sb=new StringBuilder("任务清单：");
                    for(Store.TaskItem t:ts)
                        sb.append("\n").append("done".equals(t.status)?"✅":"⬜").append(" ").append(t.title)
                          .append("doing".equals(t.status)?"（进行中）":"");
                    return sb.toString();
                }
                case "routines": {
                    List<Store.Routine> rs=store.routines();
                    if(rs.isEmpty()) return "还没有例行任务。在「小白管家 → 例行任务」里添加，比如每天 8 点简报、21 点看任务清单。";
                    StringBuilder sb=new StringBuilder("例行任务：");
                    for(Store.Routine r:rs)
                        sb.append("\n· 每天 ").append(r.timeText()).append(" ").append(r.title)
                          .append("（").append(r.actionLabel()).append(r.enabled?"":"，已暂停").append("）");
                    return sb.toString();
                }
                case "audit": {
                    List<Store.AuditItem> log=store.auditLog();
                    if(log.isEmpty()) return "审计日志还是空的。小白做过的工具、例行和屏幕操作都会记在这里。";
                    StringBuilder sb=new StringBuilder("最近的操作记录：");
                    java.text.SimpleDateFormat f=new java.text.SimpleDateFormat("MM-dd HH:mm",Locale.CHINA);
                    int n=0;
                    for(Store.AuditItem a:log){
                        if(++n>15) break;
                        sb.append("\n· ").append(f.format(new Date(a.ts))).append(" ")
                          .append(a.action).append("：").append(a.result);
                    }
                    return sb.toString();
                }
                case "workspace": {
                    StringBuilder sb=new StringBuilder("文件/笔记工作区（都在这台手机上）：");
                    List<String> ns=store.notes();
                    sb.append("\n笔记 ").append(ns.size()).append(" 条");
                    for(int i=0;i<Math.min(5,ns.size());i++)
                        sb.append("\n· ").append(ns.get(i).length()>40?ns.get(i).substring(0,40)+"…":ns.get(i));
                    List<Store.Resource> res=store.resources();
                    sb.append("\n资源库 ").append(res.size()).append(" 项");
                    for(int i=0;i<Math.min(5,res.size());i++) sb.append("\n· ").append(res.get(i).title);
                    sb.append("\n空间 ").append(store.spaces().size()).append(" 个");
                    sb.append("\n完整查看/编辑在侧边栏「资源库」和「小白管家」里。托管电脑/终端小白没有，做不到的不装。");
                    return sb.toString();
                }
                case "screen_read": {
                    XiaobaiAccessibilityService svc=XiaobaiAccessibilityService.get();
                    if(svc==null) return "无障碍服务还没开启，我读不到屏幕。去「小白管家 → 读屏与操作」按引导在系统设置里手动开启（小白不能自己开）。";
                    return svc.readScreenText();
                }
                case "open_app": {
                    String app=JsonText.str(call.args,"app",JsonText.str(call.args,"name",JsonText.str(call.args,"text")));
                    return AppLauncher.open(ctx,app);
                }
                case "ui_action": {
                    XiaobaiAccessibilityService svc=XiaobaiAccessibilityService.get();
                    if(svc==null) return "无障碍服务还没开启，我操作不了屏幕。去「小白管家 → 读屏与操作」按引导开启。";
                    String act=JsonText.str(call.args,"action");
                    String text=JsonText.str(call.args,"text");
                    if("click".equals(act)||"tap".equals(act)||"点击".equals(act)) return svc.clickText(text);
                    if("scroll_down".equals(act)||"下滑".equals(act)) return svc.scroll(true);
                    if("scroll_up".equals(act)||"上滑".equals(act)) return svc.scroll(false);
                    return svc.globalAction(act);
                }
                case "channel": {
                    String op=JsonText.str(call.args,"op","list");
                    if("send".equals(op))
                        return ClawHub.channelSend(store,JsonText.str(call.args,"channel"),
                            JsonText.str(call.args,"text"));
                    return ClawHub.channelList(store);
                }
                case "node_status": return ClawHub.nodeStatus(ctx,store);
                case "skill_manage": {
                    String op=JsonText.str(call.args,"op","list");
                    if("import".equals(op)) return ClawHub.importSkill(store,
                        JsonText.str(call.args,"content",JsonText.str(call.args,"text")));
                    if("enable".equals(op)) return ClawHub.setSkillEnabled(store,JsonText.str(call.args,"name"),true);
                    if("disable".equals(op)) return ClawHub.setSkillEnabled(store,JsonText.str(call.args,"name"),false);
                    return ClawHub.skillList(store);
                }
                case "heartbeat": return ClawHub.heartbeat(store);
                case "cron": {
                    String op=JsonText.str(call.args,"op","list");
                    if("add".equals(op)){
                        int h=call.args.optInt("hour",8), m=call.args.optInt("minute",0);
                        Store.Routine r=store.addRoutine(JsonText.str(call.args,"title","例行提醒"),
                            JsonText.str(call.args,"action","remind"),h,m);
                        RoutineReceiver.schedule(ctx,r);
                        return "定时任务已添加：每天 "+r.timeText()+" "+r.title+"（本机触发，重启自动恢复）。";
                    }
                    return ClawHub.cronList(store);
                }
                case "sessions": return ClawHub.sessions(store);
                case "subtask": {
                    String op=JsonText.str(call.args,"op","list");
                    if("run".equals(op)) return ClawHub.runSubtasks(ctx,store);
                    return ClawHub.subtask(store,op,JsonText.str(call.args,"text",JsonText.str(call.args,"title")));
                }
                case "browser": return ClawHub.browser(store,JsonText.str(call.args,"op","open"),
                    JsonText.str(call.args,"url",JsonText.str(call.args,"query",JsonText.str(call.args,"text"))));
                case "canvas": {
                    String op=JsonText.str(call.args,"op","create");
                    if("list".equals(op)) return ClawHub.canvasList(store);
                    return ClawHub.canvas(store,JsonText.str(call.args,"title"),
                        JsonText.str(call.args,"body",JsonText.str(call.args,"text")),
                        JsonText.str(call.args,"options"));
                }
                case "file_find": return AgentPlus.fileFind(ctx,JsonText.str(call.args,"query",JsonText.str(call.args,"keyword",JsonText.str(call.args,"text"))));
                case "code_explore": return AgentPlus.codeExplore(ctx,JsonText.str(call.args,"op","tree"),JsonText.str(call.args,"query",JsonText.str(call.args,"keyword",JsonText.str(call.args,"text"))));
                case "sub_agents": return AgentPlus.subAgents(ctx,store,JsonText.str(call.args,"tasks",JsonText.str(call.args,"text")));
                case "local_models": return AgentPlus.localModelsText(ctx);
                case "change_skin": {
                    String skin=JsonText.str(call.args,"skin",JsonText.str(call.args,"text","xiaopang"));
                    XiaobaiView.setSkin(ctx,skin);
                    return "形象换好啦，现在是"+XiaobaiView.skinLabel(XiaobaiView.skin(ctx))+"。";
                }
                case "lan": {
                    String op=JsonText.str(call.args,"op","status");
                    if("start".equals(op)||"on".equals(op)) return AgentPlus.startLan(ctx,store);
                    if("stop".equals(op)||"off".equals(op)) return AgentPlus.stopLan(store);
                    if("discover".equals(op)||"find".equals(op)) return AgentPlus.lanDiscover();
                    if("inbox".equals(op)) return AgentPlus.lanInbox(store);
                    if("send".equals(op)) return AgentPlus.lanSend(JsonText.str(call.args,"peer",JsonText.str(call.args,"ip")),
                        JsonText.str(call.args,"code"),JsonText.str(call.args,"text"));
                    return "互联状态：本机 "+AgentPlus.localIp()+":"+AgentPlus.LAN_PORT+"，配对码 "+AgentPlus.pairCode(store)+"。说「开启互联」打开，「发现小白」找同网设备。跨互联网需要服务器中转，零花费先局域网。";
                }
                case "generate_file": {
                    String ftype=JsonText.str(call.args,"type",JsonText.str(call.args,"format","pptx"));
                    String ftopic=JsonText.str(call.args,"topic",JsonText.str(call.args,"title",JsonText.str(call.args,"text")));
                    String fcontent=JsonText.str(call.args,"content");
                    // 模型只给了主题没给类型时按主题词猜，猜不到默认 PPT
                    return FileMaker.generate(ctx,store,ftype,ftopic,fcontent);
                }
                case "siliconflow": {
                    String op=JsonText.str(call.args,"op","capabilities");
                    String model=JsonText.str(call.args,"model");
                    String text=JsonText.str(call.args,"text",JsonText.str(call.args,"prompt"));
                    switch(op){
                        case "chat": return SiliconFlow.chat(store,model,text,JsonText.str(call.args,"image"));
                        case "vision": return SiliconFlow.chat(store,model,
                            text.isEmpty()?"描述这张图片":text,JsonText.str(call.args,"image",JsonText.str(call.args,"url")));
                        case "ocr": return SiliconFlow.ocr(store,JsonText.str(call.args,"image",JsonText.str(call.args,"url")));
                        case "image": return SiliconFlow.image(store,model,text);
                        case "video": return SiliconFlow.video(ctx,store,model,text);
                        case "tts": return SiliconFlow.tts(ctx,store,model,text,JsonText.str(call.args,"voice"));
                        case "asr": return SiliconFlow.asr(store,model,
                            new java.io.File(JsonText.str(call.args,"path",JsonText.str(call.args,"file"))));
                        case "embedding": return SiliconFlow.embedding(store,model,text);
                        case "rerank": return SiliconFlow.rerank(store,model,
                            JsonText.str(call.args,"query",text),JsonText.str(call.args,"documents"));
                        case "models": return SiliconFlow.models(store);
                        default: return SiliconFlow.capabilityText(store);
                    }
                }
                default: return "未知工具："+call.name;
            }
        }catch(Exception e){
            return "工具执行失败（"+call.name+"）："+e.getMessage();
        }
    }

    public static void scheduleReminder(Context ctx, int minutes, String text){
        AlarmManager am = (AlarmManager)ctx.getSystemService(Context.ALARM_SERVICE);
        Intent i = new Intent(ctx, ReminderReceiver.class);
        i.putExtra("title","小白提醒"); i.putExtra("text",text);
        PendingIntent pi = PendingIntent.getBroadcast(ctx, (int)(System.currentTimeMillis()%100000),
            i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        long at = System.currentTimeMillis() + minutes*60_000L;
        try{
            if(Build.VERSION.SDK_INT>=23) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            else am.set(AlarmManager.RTC_WAKEUP, at, pi);
        }catch(Exception e){ am.set(AlarmManager.RTC_WAKEUP, at, pi); }
    }

    static String get(String url) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android) xiaobai/0.4.8");
        BufferedReader br=new BufferedReader(new InputStreamReader(c.getInputStream(),StandardCharsets.UTF_8));
        StringBuilder sb=new StringBuilder(); String line;
        while((line=br.readLine())!=null) sb.append(line).append("\n");
        return sb.toString();
    }
    /** 天气：Open-Meteo（免 Key）优先，失败/查无城市时 wttr.in 兜底。 */
    private static final java.util.Map<String,Object[]> WEATHER_CACHE=new java.util.HashMap<>();
    /** v0.7.18 天气持久缓存：查到就存本机，断网/接口挂时用最近一次结果并标注时间（没 Key 也能答）。 */
    static String weather(Store store,String city){
        String r=weather(city);
        if(store!=null && r!=null && !r.contains("查询失败")){
            store.prefs.edit().putString("weather_cache_city",city==null?"":city.trim())
                .putString("weather_cache_text",r)
                .putLong("weather_cache_ts",System.currentTimeMillis()).apply();
            return r;
        }
        if(store!=null){
            String cached=store.prefs.getString("weather_cache_text","");
            long ts=store.prefs.getLong("weather_cache_ts",0);
            if(!cached.isEmpty() && ts>0){
                String when=new SimpleDateFormat("M月d日 HH:mm",Locale.CHINA).format(new Date(ts));
                return cached+"\n（这是 "+when+" 缓存的天气，现在网络/接口不通，先供参考。）";
            }
        }
        return r;
    }
    static String weather(String city){
        if(city==null||city.trim().isEmpty()) city="章丘";
        String key=city.trim()+"|v2"; // v0.7.1 缓存换版，旧串城结果不复用
        Object[] hit=WEATHER_CACHE.get(key);
        if(hit!=null && System.currentTimeMillis()-(Long)hit[0]<30*60_000L)
            return (String)hit[1];
        try{ String r=weatherOpenMeteo(city.trim());
            WEATHER_CACHE.put(key,new Object[]{System.currentTimeMillis(),r}); return r; }
        catch(Exception e){
            try{ String r=weatherWttr(city.trim());
                WEATHER_CACHE.put(key,new Object[]{System.currentTimeMillis(),r}); return r; }
            catch(Exception e2){ return "天气查询失败（"+city+"）：网络可能不通，稍后再试。"; }
        }
    }
    /** v0.7.1 选城校验：同名地名很多（海口首条是云南镇，11°C串城）。
     *  同时查「城市」和「城市市」，按市级名/人口选真正的市。 */
    static JSONObject pickPlace(String city) throws Exception {
        JSONObject best=null; double bestScore=-1;
        String[] queries=city.endsWith("市")||city.endsWith("区")?new String[]{city}
            :new String[]{city,city+"市"};
        for(String q:queries){
            String geo=get("https://geocoding-api.open-meteo.com/v1/search?count=10&language=zh&name="
                +URLEncoder.encode(q,"UTF-8"));
            JSONArray results=new JSONObject(geo).optJSONArray("results");
            if(results==null) continue;
            for(int i=0;i<results.length();i++){
                JSONObject r=results.getJSONObject(i);
                String name=JsonText.str(r,"name");
                if(!name.equals(city) && !name.equals(city+"市")) continue;
                double score=Math.log10(r.optLong("population",0)+1);
                if(name.equals(city+"市")) score+=100; // 市级优先于同名镇村
                if("中国".equals(JsonText.str(r,"country"))) score+=10;
                if(score>bestScore){ bestScore=score; best=r; }
            }
        }
        if(best==null) throw new Exception("没找到城市："+city);
        return best;
    }
    static String weatherOpenMeteo(String city) throws Exception {
        JSONObject place = pickPlace(city);
        String fc = get("https://api.open-meteo.com/v1/forecast?current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m"
            +"&daily=temperature_2m_max,temperature_2m_min,weather_code&timezone=Asia%2FShanghai&forecast_days=3"
            +"&latitude="+place.getDouble("latitude")+"&longitude="+place.getDouble("longitude"));
        JSONObject root = new JSONObject(fc);
        JSONObject cur = root.getJSONObject("current");
        JSONObject daily = root.getJSONObject("daily");
        StringBuilder sb=new StringBuilder();
        sb.append(city).append("现在 ") // 显示用户问的城市名.append(cur.optDouble("temperature_2m")).append("°C，")
          .append(codeText(cur.optInt("weather_code"))).append("，湿度 ").append(cur.optInt("relative_humidity_2m"))
          .append("%，风速 ").append(cur.optDouble("wind_speed_10m")).append(" km/h。未来三天：");
        JSONArray dates=daily.getJSONArray("time"), max=daily.getJSONArray("temperature_2m_max"),
                  min=daily.getJSONArray("temperature_2m_min"), codes=daily.getJSONArray("weather_code");
        for(int i=0;i<dates.length();i++)
            sb.append("\n").append(JsonText.str(dates,i)).append(" ").append(codeText(codes.optInt(i)))
              .append(" ").append(min.optDouble(i)).append("~").append(max.optDouble(i)).append("°C");
        return sb.toString();
    }
    static String weatherWttr(String city) throws Exception {
        String json=get("https://wttr.in/"+URLEncoder.encode(city,"UTF-8")+"?format=j1");
        JSONObject root=new JSONObject(json);
        JSONObject cur=root.getJSONArray("current_condition").getJSONObject(0);
        String desc="";
        JSONArray wd=cur.optJSONArray("weatherDesc");
        if(wd!=null&&wd.length()>0) desc=JsonText.str(wd.getJSONObject(0),"value");
        StringBuilder sb=new StringBuilder();
        sb.append(city).append("现在 ").append(JsonText.str(cur,"temp_C")).append("°C，").append(desc)
          .append("，体感 ").append(JsonText.str(cur,"FeelsLikeC")).append("°C，湿度 ")
          .append(JsonText.str(cur,"humidity")).append("%。未来三天：");
        JSONArray days=root.optJSONArray("weather");
        if(days!=null) for(int i=0;i<Math.min(3,days.length());i++){
            JSONObject d=days.getJSONObject(i);
            sb.append("\n").append(JsonText.str(d,"date")).append(" ")
              .append(JsonText.str(d,"mintempC")).append("~").append(JsonText.str(d,"maxtempC")).append("°C");
        }
        return sb.toString();
    }
    static String codeText(int code){
        if(code==0) return "晴"; if(code<=2) return "多云"; if(code==3) return "阴";
        if(code==45||code==48) return "雾"; if(code>=51&&code<=57) return "毛毛雨";
        if(code>=61&&code<=67) return "雨"; if(code>=71&&code<=77) return "雪";
        if(code>=80&&code<=82) return "阵雨"; if(code>=95) return "雷阵雨";
        return "天气代码"+code;
    }
    /** 联网搜索（免 Key）：DuckDuckGo HTML 优先，Bing 兜底。 */
    static String search(String query){
        if(query==null||query.trim().isEmpty()) return "搜索词为空。";
        try{
            String html=get("https://html.duckduckgo.com/html/?q="+URLEncoder.encode(query.trim(),"UTF-8"));
            String r=parseSearchHtml(html);
            if(!r.isEmpty()) return r;
        }catch(Exception ignored){}
        try{
            String html=get("https://cn.bing.com/search?q="+URLEncoder.encode(query.trim(),"UTF-8"));
            String r=parseSearchHtml(html);
            if(!r.isEmpty()) return r;
        }catch(Exception ignored){}
        return "搜索失败（"+query+"）：网络可能不通或搜索服务暂时不可用，稍后再试。";
    }
    static String parseSearchHtml(String html){
        List<String> items=new ArrayList<>();
        Matcher m=Pattern.compile("(?is)<a[^>]+class=\"[^\"]*result__a[^\"]*\"[^>]+href=\"([^\"]+)\"[^>]*>(.*?)</a>")
            .matcher(html);
        Matcher sm=Pattern.compile("(?is)<a[^>]+class=\"[^\"]*result__snippet[^\"]*\"[^>]*>(.*?)</a>").matcher(html);
        List<String> snippets=new ArrayList<>();
        while(sm.find()) snippets.add(cleanHtml(sm.group(1)));
        int i=0;
        while(m.find() && items.size()<5){
            String title=cleanHtml(m.group(2));
            String url=m.group(1).replace("&amp;","&");
            int u=url.indexOf("uddg=");
            if(u>=0){ try{ url=java.net.URLDecoder.decode(url.substring(u+5).split("&")[0],"UTF-8"); }catch(Exception ignored){} }
            String snip=i<snippets.size()?snippets.get(i):"";
            items.add((items.size()+1)+". "+title+(snip.isEmpty()?"":"\n   "+snip)+"\n   "+url);
            i++;
        }
        if(items.isEmpty()){ // Bing 结构
            Matcher bm=Pattern.compile("(?is)<li class=\"b_algo\".*?<h2[^>]*><a[^>]+href=\"([^\"]+)\"[^>]*>(.*?)</a>.*?(?:<p[^>]*>(.*?)</p>)?")
                .matcher(html);
            while(bm.find() && items.size()<5){
                items.add((items.size()+1)+". "+cleanHtml(bm.group(2))
                    +(bm.group(3)==null?"":"\n   "+cleanHtml(bm.group(3)))
                    +"\n   "+bm.group(1).replace("&amp;","&"));
            }
        }
        return String.join("\n",items);
    }
    static String cleanHtml(String s){
        return s.replaceAll("(?s)<[^>]+>"," ").replace("&nbsp;"," ").replace("&amp;","&")
                .replace("&quot;","\"").replace("&#39;","'").replaceAll("\\s+"," ").trim();
    }
    static String fetch(String url) throws Exception {
        if(!url.startsWith("http")) return "网址不对："+url;
        // v0.7.18 SSRF 防护（借鉴 OpenMuse 分层校验思路）：不抓本机/内网地址
        try{
            java.net.URL u=new java.net.URL(url);
            String host=u.getHost()==null?"":u.getHost().toLowerCase(Locale.ROOT);
            if(host.equals("localhost")||host.endsWith(".local")||host.endsWith(".internal")
                ||host.startsWith("127.")||host.startsWith("10.")||host.startsWith("192.168.")
                ||host.matches("172\\.(1[6-9]|2\\d|3[01])\\..*")||host.equals("0.0.0.0"))
                return "这个地址是本机/内网地址，我不抓（安全防护）。";
        }catch(Exception e){ return "网址不对："+url; }
        String html = get(url);
        String text = html.replaceAll("(?is)<(script|style)[^>]*>.*?</\\1>"," ")
                          .replaceAll("(?s)<[^>]+>"," ")
                          .replaceAll("&nbsp;"," ").replaceAll("&amp;","&")
                          .replaceAll("\\s+"," ").trim();
        return text.substring(0,Math.min(3000,text.length()));
    }


    /** v0.7.17 技能清单（诚实标注：本机/免费云端/做不到）。 */
    public static String skillsText(){
        return "我会的技能都在这儿，直接跟我说就行：\n"
            +"🎨 生成图片：说「帮我生成一张小白跳舞的照片」（用你填的硅基/智谱免费生图模型，没填Key走免费排队通道，可能慢）\n"
            +"🎬 生成视频：说「帮我生成一个小白跳舞的视频」（填了智谱Key走免费CogVideoX-Flash云端真视频约5秒；没Key本机把图片做成6秒推拉动效+字幕+配音MP4，聊天里直接播放）\n"
            +"📄 生成文件：说「生成一个包含佛汝德数实验内容的PPT」，我本机真做成 PPT/Word/PDF/Excel 文件直接发你，点卡片打开，不给链接\n"
            +"🖼️ 搜图片：说「搜一下白猫的图片」（联网免费搜图）\n"
            +"🗑️ 删聊天记录：说「清空聊天记录」「删掉上一条」「删掉关于天气的记录」，长按任意一条也能删\n"
            +"🌤️ 查天气/时间/日期、🧮 计算和单位换算（本机直答，快）\n"
            +"🔎 联网搜索、抓网页内容（免费）\n"
            +"📝 记笔记、记事、长期记忆、定目标、⏰ 提醒和闹钟（本机）\n"
            +"🌐 翻译、写文案、做计划、总结、改写（走你选的免费云端模型）\n"
            +"👀 看图/看视频：点左下角 + 发图片（可多张）或视频文件给我看；发抖音/Facebook/B站等视频链接我也能抽帧看画面讲内容（免费视觉通道，填智谱免费Key最稳）\n"
            +"🎞️ 图生视频：发一张图说「让这张图动起来生成视频」，用你的图作首帧生成（智谱免费云端，没Key本机用你的图做动效）\n"
            +"📱 平台搜索：淘宝/京东/小红书/抖音等生成官方搜索链接（下单付款要你自己确认）\n"
            +"🗂️ 小白管家：任务清单、每天例行（简报/清单提醒）、记忆查看编辑、审批模式（问我/自动安全/禁止危险）+黑名单+花费上限、操作审计日志，都在 + 菜单里\n"
            +"👁️ 读屏与操作：你在系统设置手动开启无障碍后，我能读屏幕文字、打开App、返回/主页/滑动、点普通按钮；付款/登录/发送类永远不代点\n"
            +"🧠 长对话会自动摘要压缩，记忆按相关性召回；简单问题本机直答不绕模型，多个只读查询并行跑\n"
            +"🦞 OpenClaw 式能力（v0.7.22 手机等价版）：多通道发送（Telegram/Discord/Slack/飞书/钉钉/WhatsApp/Webhook，自备Token）、本机节点状态、SKILL.md 技能导入/开关、心跳检查、定时任务、多会话/子任务队列、浏览器读网页、Canvas 卡片，说「看看通道」「节点状态」「心跳检查」试试\n"
            +"⚡ 硅基流动全功能：对话/视觉/OCR/生图/TTS/ASR/向量/重排/可用模型，填你自己的 Key 就能用（pk-/sk- 都行），付费模型花费上限0时自动拦截\n"
            +"做不到的我也不装：不能替你付款下单、不能登录你的账号替你发帖、没有托管电脑/终端、2.6GB端侧大模型不塞安装包（可选下载还没做）、没有Key时生图要排队、视频是本机图片动效不是AI真画面。";
    }

    static String postJson(String url,String json,String key) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(20000); c.setReadTimeout(120000);
        c.setRequestMethod("POST"); c.setDoOutput(true);
        c.setRequestProperty("Content-Type","application/json");
        if(key!=null && !key.isEmpty()) c.setRequestProperty("Authorization","Bearer "+key);
        java.io.OutputStream os=c.getOutputStream();
        os.write(json.getBytes(StandardCharsets.UTF_8)); os.close();
        int code=c.getResponseCode();
        java.io.InputStream in=code>=400?c.getErrorStream():c.getInputStream();
        BufferedReader br=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8));
        StringBuilder sb=new StringBuilder(); String line;
        while((line=br.readLine())!=null) sb.append(line);
        if(code>=400) throw new Exception("这边没接上，稍后再试。");
        return sb.toString();
    }

    /** v0.7.17 生成图片：硅基Key→智谱Key（免费生图模型）→Pollinations旧通道→AI Horde匿名免费排队。 */
    public static String generateImage(Store store,String prompt){
        if(prompt==null||prompt.trim().isEmpty()) return "你想生成什么图片？跟我说清楚一点，比如「生成一张小白跳舞的照片」。";
        String p=prompt.trim();
        StringBuilder errs=new StringBuilder();
        // 1) 硅基流动（用户已填Key，Kolors/FLUX）
        String sf=store.apiKey("siliconflow");
        if(!sf.isEmpty()){
            for(String model:new String[]{"Kwai-Kolors/Kolors","black-forest-labs/FLUX.1-schnell"}){
                try{
                    JSONObject body=new JSONObject().put("model",model).put("prompt",p)
                        .put("image_size","1024x1024").put("batch_size",1);
                    JSONObject r=new JSONObject(postJson("https://api.siliconflow.cn/v1/images/generations",body.toString(),sf));
                    JSONArray imgs=r.optJSONArray("images");
                    if(imgs!=null&&imgs.length()>0){
                        String url=JsonText.str(imgs.getJSONObject(0),"url");
                        if(!url.isEmpty()) return "![生成的图片]("+url+")\n生成好了：「"+p+"」。长按图片可以打开大图。";
                    }
                    errs.append("硅基无图;");
                }catch(Exception e){ errs.append("硅基:").append(e.getMessage()).append(";"); }
            }
        }
        // 2) 智谱 CogView-3-Flash（免费）
        String zp=store.apiKey("zhipu");
        if(!zp.isEmpty()){
            try{
                JSONObject body=new JSONObject().put("model","cogview-3-flash").put("prompt",p);
                JSONObject r=new JSONObject(postJson("https://open.bigmodel.cn/api/paas/v4/images/generations",body.toString(),zp));
                JSONArray data=r.optJSONArray("data");
                if(data!=null&&data.length()>0){
                    String url=JsonText.str(data.getJSONObject(0),"url");
                    if(!url.isEmpty()) return "![生成的图片]("+url+")\n生成好了：「"+p+"」。长按图片可以打开大图。";
                }
                errs.append("智谱无图;");
            }catch(Exception e){ errs.append("智谱:").append(e.getMessage()).append(";"); }
        }
        // 3) Pollinations 旧免Key通道（可能已收费，验证是图片才用）
        try{
            String url="https://image.pollinations.ai/prompt/"+URLEncoder.encode(p,"UTF-8")
                +"?width=768&height=768&nologo=true&seed="+(System.currentTimeMillis()%100000);
            HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
            c.setConnectTimeout(15000); c.setReadTimeout(90000);
            c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android) xiaobai");
            int code=c.getResponseCode(); String ct=c.getContentType();
            c.disconnect();
            if(code==200 && ct!=null && ct.startsWith("image"))
                return "![生成的图片]("+url+")\n生成好了：「"+p+"」。";
            errs.append("免费通道HTTP").append(code).append(";");
        }catch(Exception e){ errs.append("免费通道:").append(e.getMessage()).append(";"); }
        // 4) AI Horde 匿名免费排队（慢，最多等约2分钟）
        try{
            JSONObject params=new JSONObject().put("width",512).put("height",512).put("steps",20).put("n",1);
            JSONObject body=new JSONObject().put("prompt",p).put("params",params).put("nsfw",false);
            HttpURLConnection c=(HttpURLConnection)new URL("https://aihorde.net/api/v2/generate/async").openConnection();
            c.setConnectTimeout(20000); c.setReadTimeout(30000);
            c.setRequestMethod("POST"); c.setDoOutput(true);
            c.setRequestProperty("Content-Type","application/json");
            c.setRequestProperty("apikey","0000000000");
            c.setRequestProperty("Client-Agent","xiaobai:0.7.17:justningjx");
            java.io.OutputStream os=c.getOutputStream();
            os.write(body.toString().getBytes(StandardCharsets.UTF_8)); os.close();
            BufferedReader br=new BufferedReader(new InputStreamReader(
                c.getResponseCode()>=400?c.getErrorStream():c.getInputStream(),StandardCharsets.UTF_8));
            StringBuilder sb=new StringBuilder(); String line;
            while((line=br.readLine())!=null) sb.append(line);
            String id=JsonText.str(new JSONObject(sb.toString()),"id");
            if(!id.isEmpty()){
                for(int i=0;i<24;i++){
                    Thread.sleep(5000);
                    JSONObject st=new JSONObject(get("https://aihorde.net/api/v2/generate/status/"+id));
                    if(st.optBoolean("done")){
                        JSONArray gens=st.optJSONArray("generations");
                        if(gens!=null&&gens.length()>0){
                            String img=JsonText.str(gens.getJSONObject(0),"img");
                            if(img.startsWith("http"))
                                return "![生成的图片]("+img+")\n生成好了：「"+p+"」（免费排队通道）。";
                        }
                        break;
                    }
                    if(st.optBoolean("faulted")) break;
                }
                errs.append("排队超时;");
            } else errs.append("排队无任务号;");
        }catch(Exception e){ errs.append("排队:").append(e.getMessage()).append(";"); }
        return "这次没生成出来（"+errs+"）。最稳的办法：在设置里填硅基流动或智谱的免费Key，生图就走免费模型、又快又稳；填好再跟我说一次。";
    }


    /** v0.7.21 生成视频：智谱免费 CogVideoX-Flash 云端真视频优先（零花费），
     *  没Key/失败本机合成：先生成或搜一张图，Ken Burns 动效+字幕+TTS配音编码 MP4。
     *  返回 [[VIDEO:路径]] 标记，聊天里直接播放。硅基视频模型收费，不调用（零花费）。 */
    /** v0.7.45 最近一次用户附件图（聊天层写入，图生视频工具取用）。 */
    public static volatile String lastImageBase64=null;
    public static volatile String lastImagePath=null;
    /** v0.7.48 交付前校验：文件存在、大小够、能解码抽帧且时长>0，才算真视频。 */
    public static boolean validVideo(java.io.File f){
        if(f==null||!f.isFile()||f.length()<=10000) return false;
        android.media.MediaMetadataRetriever r=new android.media.MediaMetadataRetriever();
        try{
            r.setDataSource(f.getAbsolutePath());
            String d=r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
            if(d==null||Long.parseLong(d)<=0) return false;
            return r.getFrameAtTime(0,android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)!=null;
        }catch(Exception e){ return false; }
        finally{ try{r.release();}catch(Exception ignored){} }
    }
    public static String generateVideo(Context ctx,Store store,String prompt){
        return generateVideo(ctx,store,prompt,lastImageBase64,lastImagePath);
    }
    public static String generateVideo(Context ctx,Store store,String prompt,String imageBase64,String imagePath){
        if(prompt==null||prompt.trim().isEmpty())
            return "能生成视频。你想生成什么视频？比如「生成一个小白跳舞的视频」。";
        String p=prompt.trim();
        java.io.File dir=new java.io.File(ctx.getFilesDir(),"videos");
        dir.mkdirs();
        java.io.File out=new java.io.File(dir,"xiaobai_"+System.currentTimeMillis()+".mp4");
        StringBuilder errs=new StringBuilder();
        // 1) 智谱 CogVideoX-Flash（免费视频模型，需用户已填智谱Key）
        String zp=store.apiKey("zhipu");
        if(!zp.isEmpty()){
            try{
                JSONObject body=new JSONObject().put("model","cogvideox-flash").put("prompt",p)
                    .put("quality","speed").put("with_audio",false)
                    .put("size","720x1280").put("fps",30).put("duration",5);
                // v0.7.45 图生视频：用户发的图作首帧（官方 image_url，接受 base64 data URI）
                if(imageBase64!=null&&!imageBase64.isEmpty())
                    body.put("image_url","data:image/jpeg;base64,"+imageBase64);
                JSONObject r=new JSONObject(postJson(
                    "https://open.bigmodel.cn/api/paas/v4/videos/generations",body.toString(),zp));
                String id=JsonText.str(r,"id");
                if(!id.isEmpty()){
                    for(int i=0;i<36;i++){
                        Thread.sleep(5000);
                        HttpURLConnection c=(HttpURLConnection)new URL(
                            "https://open.bigmodel.cn/api/paas/v4/async-result/"+id).openConnection();
                        c.setConnectTimeout(20000); c.setReadTimeout(30000);
                        c.setRequestProperty("Authorization","Bearer "+zp);
                        BufferedReader br=new BufferedReader(new InputStreamReader(
                            c.getResponseCode()>=400?c.getErrorStream():c.getInputStream(),StandardCharsets.UTF_8));
                        StringBuilder sb=new StringBuilder(); String line;
                        while((line=br.readLine())!=null) sb.append(line);
                        JSONObject st=new JSONObject(sb.toString());
                        String status=JsonText.str(st,"task_status");
                        if("SUCCESS".equals(status)){
                            JSONArray vr=st.optJSONArray("video_result");
                            if(vr!=null&&vr.length()>0){
                                String url=JsonText.str(vr.getJSONObject(0),"url");
                                if(url.startsWith("http") && downloadTo(url,out) && validVideo(out))
                                    return "[[VIDEO:"+out.getAbsolutePath()+"]]\n视频生成好了：「"+p
                                        +"」（智谱免费云端模型，约5秒720x1280）。点视频可以暂停/继续。";
                            }
                            errs.append("云端无视频;");
                            break;
                        }
                        if("FAIL".equals(status)){ errs.append("云端生成失败;"); break; }
                    }
                    if(errs.length()==0) errs.append("云端超时;");
                } else errs.append("云端无任务号;");
            }catch(Exception e){ errs.append("云端:").append(e.getMessage()).append(";"); }
        }
        // 2) 本机合成兜底：生图/搜图/当前形象图 -> 动效+字幕+配音
        try{
            android.graphics.Bitmap bmp=null;
            // v0.7.45 本机合成优先用用户发的图，不用搜图图
            if(imagePath!=null) bmp=android.graphics.BitmapFactory.decodeFile(imagePath);
            if(bmp==null&&imageBase64!=null){
                byte[] raw=android.util.Base64.decode(imageBase64,android.util.Base64.DEFAULT);
                bmp=android.graphics.BitmapFactory.decodeByteArray(raw,0,raw.length);
            }
            String img=bmp!=null?"":generateImage(store,p);
            Matcher m=Pattern.compile("!\\[[^\\]]*\\]\\((https?://[^)\\s]+)\\)").matcher(img);
            if(m.find()) bmp=downloadBitmap(m.group(1));
            if(bmp==null){
                String found=searchImages(p);
                Matcher m2=Pattern.compile("!\\[[^\\]]*\\]\\((https?://[^)\\s]+)\\)").matcher(found);
                if(m2.find()) bmp=downloadBitmap(m2.group(1));
            }
            if(bmp==null){
                java.io.InputStream in=ctx.getAssets().open(
                    XiaobaiView.isXiaopangSkin(ctx)?"xiaopang.png"
                    :XiaobaiView.isCatSkin(ctx)?"xiaocat.png":"xiaobai.png");
                bmp=android.graphics.BitmapFactory.decodeStream(in); in.close();
            }
            if(bmp==null) return "这次视频没真做出来：找不到可用图片。填智谱免费Key后视频走云端真模型（硅基没有免费视频模型）。";
            VideoMaker.makeLocal(ctx,bmp,p,out);
            if(!validVideo(out)){ try{out.delete();}catch(Exception ignored){}
                return "这次视频没真做出来：本机合成的文件校验没通过，我就不拿空白框糊弄你了。再试一次，或在设置里填智谱免费Key走云端真视频模型（硅基没有免费视频模型，我不会假装生成）。"; }
            return "[[VIDEO:"+out.getAbsolutePath()+"]]\n视频生成好了：「"+p
                +"」（本机合成，6秒540x960，图片推拉动效+字幕+配音；填智谱免费Key可走云端真视频模型）。点视频可以暂停/继续。";
        }catch(Exception e){
            return "这次视频没真做出来，我就不假装了。再试一次，或在设置里填智谱免费Key走云端真视频模型（硅基没有免费视频模型）。";
        }
    }

    static boolean downloadTo(String url,java.io.File out){
        try{
            HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
            c.setConnectTimeout(20000); c.setReadTimeout(120000);
            c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android) xiaobai");
            java.io.InputStream in=c.getInputStream();
            java.io.FileOutputStream fos=new java.io.FileOutputStream(out);
            byte[] buf=new byte[8192]; int n;
            while((n=in.read(buf))>0) fos.write(buf,0,n);
            fos.close(); in.close();
            return out.length()>0;
        }catch(Exception e){ return false; }
    }
    static android.graphics.Bitmap downloadBitmap(String url){
        try{
            HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
            c.setConnectTimeout(15000); c.setReadTimeout(60000);
            c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android) xiaobai");
            java.io.InputStream in=c.getInputStream();
            android.graphics.Bitmap b=android.graphics.BitmapFactory.decodeStream(in);
            in.close(); return b;
        }catch(Exception e){ return null; }
    }

    /** v0.7.17 搜图片：必应图片（免Key）优先，Openverse 兜底。返回 Markdown 图片，聊天里直接显示。 */
    public static String searchImages(String query){
        if(query==null||query.trim().isEmpty()) return "你想搜什么图片？比如「搜一下白猫的图片」。";
        String q=query.trim();
        List<String> urls=new ArrayList<>();
        try{
            String html=get("https://cn.bing.com/images/search?q="+URLEncoder.encode(q,"UTF-8")+"&first=1");
            Matcher m=Pattern.compile("murl&quot;:&quot;(https?://[^&\" ]+?)&quot;").matcher(html);
            while(m.find() && urls.size()<4){
                String u=m.group(1).replace("&amp;","&");
                if(!urls.contains(u)) urls.add(u);
            }
        }catch(Exception ignored){}
        if(urls.isEmpty()){
            try{
                String json=get("https://api.openverse.org/v1/images/?q="+URLEncoder.encode(q,"UTF-8")+"&page_size=4");
                JSONArray results=new JSONObject(json).optJSONArray("results");
                if(results!=null) for(int i=0;i<results.length()&&urls.size()<4;i++){
                    String u=JsonText.str(results.getJSONObject(i),"url");
                    if(u.startsWith("http")) urls.add(u);
                }
            }catch(Exception ignored){}
        }
        if(urls.isEmpty()) return "没搜到「"+q+"」的图片，可能是网络不通或搜图服务忙，换个词或稍后再试。";
        StringBuilder sb=new StringBuilder();
        for(String u:urls) sb.append("![搜到的图片](").append(u).append(")\n");
        sb.append("这是搜到的「").append(q).append("」图片，点图片看大图。");
        return sb.toString();
    }

    /** 安全四则运算求值（递归下降，不执行任意代码）。 */
    static class Calc {
        private final String s; private int pos;
        Calc(String s){ this.s=s.replace("×","*").replace("÷","/").replace(" ",""); }
        double eval(){ double v=expr(); if(pos<s.length()) throw new IllegalArgumentException("表达式有误"); return v; }
        double expr(){ double v=term(); while(pos<s.length()&&(s.charAt(pos)=='+'||s.charAt(pos)=='-')){
            char op=s.charAt(pos++); double r=term(); v = op=='+'?v+r:v-r; } return v; }
        double term(){ double v=factor(); while(pos<s.length()&&(s.charAt(pos)=='*'||s.charAt(pos)=='/')){
            char op=s.charAt(pos++); double r=factor(); v = op=='*'?v*r:v/r; } return v; }
        double factor(){
            if(pos<s.length()&&s.charAt(pos)=='('){ pos++; double v=expr();
                if(pos<s.length()&&s.charAt(pos)==')') pos++; return v; }
            if(pos<s.length()&&s.charAt(pos)=='-'){ pos++; return -factor(); }
            int start=pos;
            while(pos<s.length()&&(Character.isDigit(s.charAt(pos))||s.charAt(pos)=='.')) pos++;
            if(start==pos) throw new IllegalArgumentException("表达式有误");
            return Double.parseDouble(s.substring(start,pos));
        }
    }
}

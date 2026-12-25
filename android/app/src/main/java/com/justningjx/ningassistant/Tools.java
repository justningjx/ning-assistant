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
            "remember","recall","goal","connector_search","connector_open"};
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
        };
        for(String[] a : alias) ALIAS.put(a[0], a[1]);
        PRIMARY_ARG.put("weather","city"); PRIMARY_ARG.put("calc","expr");
        PRIMARY_ARG.put("search","query"); PRIMARY_ARG.put("fetch","url");
        PRIMARY_ARG.put("note","text"); PRIMARY_ARG.put("remember","text");
        PRIMARY_ARG.put("recall","query"); PRIMARY_ARG.put("goal","title");
        PRIMARY_ARG.put("remind","text"); PRIMARY_ARG.put("connector_open","service");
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
    public static String execute(Context ctx, Store store, Call call){
        try{
            switch(call.name){
                case "time":
                    return new SimpleDateFormat("M月d日EEEE H点mm分", Locale.CHINA).format(new Date()); // v0.7.1 一句短答
                case "calc": {
                    String expr=JsonText.str(call.args,"expr",JsonText.str(call.args,"expression"));
                    double v = new Calc(expr).eval();
                    return expr+" = "+(v==Math.rint(v)?String.valueOf((long)v):String.valueOf(v));
                }
                case "weather": return weather(JsonText.str(call.args,"city","章丘"));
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
        String html = get(url);
        String text = html.replaceAll("(?is)<(script|style)[^>]*>.*?</\\1>"," ")
                          .replaceAll("(?s)<[^>]+>"," ")
                          .replaceAll("&nbsp;"," ").replaceAll("&amp;","&")
                          .replaceAll("\\s+"," ").trim();
        return text.substring(0,Math.min(3000,text.length()));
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

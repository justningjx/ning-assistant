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
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 伙伴可调用的工具：时间/计算/天气/网页/笔记/提醒/记忆/目标。 */
public class Tools {
    public static class Call { public String name; public JSONObject args; }
    private static final Pattern TOOL_RE = Pattern.compile("\\[\\[TOOL:\\s*(\\w+)\\s*(\\{.*?\\})\\s*\\]\\]", Pattern.DOTALL);
    private static final Pattern OPTIONS_RE = Pattern.compile("\\[\\[OPTIONS:\\s*(.+?)\\s*\\]\\]", Pattern.DOTALL);

    public static Call parseCall(String text){
        Matcher m = TOOL_RE.matcher(text);
        if(!m.find()) return null;
        Call c = new Call(); c.name = m.group(1);
        try{ c.args = new JSONObject(m.group(2)); }catch(Exception e){ c.args = new JSONObject(); }
        return c;
    }
    public static String stripProtocol(String text){
        return OPTIONS_RE.matcher(TOOL_RE.matcher(text).replaceAll("")).replaceAll("").trim();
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
            case "time": return "🕐 查时间";
            case "calc": return "🧮 计算";
            case "weather": return "🌤 查天气";
            case "fetch": return "🌐 抓网页";
            case "note": return "📝 记笔记";
            case "notes": return "📝 看笔记";
            case "remind": return "⏰ 设定提醒";
            case "remember": return "🧠 记住";
            case "goal": return "🎯 新建目标";
            case "connector_search": return "🔗 平台搜索";
            case "connector_open": return "🔗 打开平台";
            default: return "🔧 "+name;
        }
    }

    public static String execute(Context ctx, Store store, Call call){
        try{
            switch(call.name){
                case "time":
                    return new SimpleDateFormat("yyyy年M月d日 EEEE HH:mm", Locale.CHINA).format(new Date());
                case "calc": {
                    double v = new Calc(call.args.optString("expr")).eval();
                    return call.args.optString("expr")+" = "+(v==Math.rint(v)?String.valueOf((long)v):String.valueOf(v));
                }
                case "weather": return weather(call.args.optString("city","北京"));
                case "fetch": return fetch(call.args.optString("url"));
                case "note": {
                    String t = call.args.optString("text");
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
                    String text = call.args.optString("text","提醒");
                    scheduleReminder(ctx, minutes, text);
                    return "已设定 "+minutes+" 分钟后提醒："+text;
                }
                case "remember": {
                    String t = call.args.optString("text");
                    store.addMemory(t); return "已记住："+t;
                }
                case "goal": {
                    String t = call.args.optString("title");
                    store.addGoal(t); return "已创建目标："+t;
                }
                case "connector_search": {
                    Connectors.Service svc=Connectors.byName(call.args.optString("service"));
                    if(svc==null) return "没有这个连接器。可选：微信、淘宝、京东、美团、支付宝、小红书、抖音、快手、微博、汽水音乐。";
                    String q=call.args.optString("query");
                    return "已为你在"+svc.name+"搜索「"+q+"」，点链接打开（登录/下单/付款请在平台内确认）：\n"
                        +"[在"+svc.name+"打开搜索]("+svc.searchLink(q)+")";
                }
                case "connector_open": {
                    Connectors.Service svc=Connectors.byName(call.args.optString("service"));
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
        i.putExtra("title","⏰ Ning 提醒"); i.putExtra("text",text);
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
        c.setRequestProperty("User-Agent","ning-assistant/0.2");
        BufferedReader br=new BufferedReader(new InputStreamReader(c.getInputStream(),StandardCharsets.UTF_8));
        StringBuilder sb=new StringBuilder(); String line;
        while((line=br.readLine())!=null) sb.append(line).append("\n");
        return sb.toString();
    }
    static String weather(String city) throws Exception {
        String geo = get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=zh&name="
            + URLEncoder.encode(city,"UTF-8"));
        JSONArray results = new JSONObject(geo).optJSONArray("results");
        if(results==null || results.length()==0) return "没找到城市："+city;
        JSONObject place = results.getJSONObject(0);
        String fc = get("https://api.open-meteo.com/v1/forecast?current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m"
            +"&daily=temperature_2m_max,temperature_2m_min,weather_code&timezone=Asia%2FShanghai&forecast_days=3"
            +"&latitude="+place.getDouble("latitude")+"&longitude="+place.getDouble("longitude"));
        JSONObject root = new JSONObject(fc);
        JSONObject cur = root.getJSONObject("current");
        JSONObject daily = root.getJSONObject("daily");
        StringBuilder sb=new StringBuilder();
        sb.append(place.optString("name")).append("现在 ").append(cur.optDouble("temperature_2m")).append("°C，")
          .append(codeText(cur.optInt("weather_code"))).append("，湿度 ").append(cur.optInt("relative_humidity_2m"))
          .append("%，风速 ").append(cur.optDouble("wind_speed_10m")).append(" km/h。未来三天：");
        JSONArray dates=daily.getJSONArray("time"), max=daily.getJSONArray("temperature_2m_max"),
                  min=daily.getJSONArray("temperature_2m_min"), codes=daily.getJSONArray("weather_code");
        for(int i=0;i<dates.length();i++)
            sb.append("\n").append(dates.optString(i)).append(" ").append(codeText(codes.optInt(i)))
              .append(" ").append(min.optDouble(i)).append("~").append(max.optDouble(i)).append("°C");
        return sb.toString();
    }
    static String codeText(int code){
        if(code==0) return "晴"; if(code<=2) return "多云"; if(code==3) return "阴";
        if(code==45||code==48) return "雾"; if(code>=51&&code<=57) return "毛毛雨";
        if(code>=61&&code<=67) return "雨"; if(code>=71&&code<=77) return "雪";
        if(code>=80&&code<=82) return "阵雨"; if(code>=95) return "雷阵雨";
        return "天气代码"+code;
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

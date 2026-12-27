package com.justningjx.ningassistant;

import android.graphics.Color;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.URLSpan;

/**
 * 极简 Markdown 渲染：**粗体**、`代码`、```代码块```、[链接](url)、- 列表、# 标题。
 * v0.7.24 主人要求：工作细节不刷屏——图片 markdown 不显示原文（聊天里由气泡单独显示图片，
 * 这里只留「[图片]」），超长/签名 URL 一律隐藏成「[链接已隐藏]」，绝不贴长串参数。
 */
public class Markdown {
    /** 超长或带签名参数的 URL：不给用户看原文。 */
    public static boolean isHiddenUrl(String url){
        if(url==null) return true;
        if(url.length()>80) return true;
        String u=url.toLowerCase(java.util.Locale.ROOT);
        return u.contains("x-amz-")||u.contains("signature=")||u.contains("security-token")
            ||u.contains("access_token")||u.contains("token=")||u.contains("expires=");
    }
    /** 显示净化：图片语法（含流式半截）与长/签名链接全部隐藏。 */
    public static String sanitize(String text){
        if(text==null) return "";
        String s=text;
        s=s.replaceAll("\\[\\[(FILE|VIDEO|AUDIO):[^\\]]+\\]\\]",""); // 内部文件/媒体标记不显示不朗读
        s=s.replaceAll("!\\[[^\\]]*\\]\\(https?://[^)\\s]+\\)","[图片]");
        s=s.replaceAll("!\\[[^\\]]*\\]\\([^)]*$","[图片]");      // 流式半截图片语法
        s=s.replaceAll("!\\[[^\\]]*$","");                        // 半截 ![
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("https?://[^\\s)\\]<>\"']+").matcher(s);
        StringBuffer sb=new StringBuffer();
        while(m.find()){
            String url=m.group();
            m.appendReplacement(sb,java.util.regex.Matcher.quoteReplacement(
                isHiddenUrl(url)?"[链接已隐藏]":url));
        }
        m.appendTail(sb);
        return sb.toString();
    }
    public static CharSequence render(String md){
        md = sanitize(JsonText.clean(md==null?"":md));
        SpannableStringBuilder out = new SpannableStringBuilder();
        String[] lines = md.split("\n", -1);
        boolean inCode = false;
        for(int li=0; li<lines.length; li++){
            String line = lines[li];
            if(line.trim().startsWith("```")){ inCode = !inCode; continue; }
            if(inCode){
                int start = out.length();
                out.append(line);
                out.setSpan(new TypefaceSpan("monospace"), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new BackgroundColorSpan(0xFFF1F1F3), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(0xFF374151), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if(line.startsWith("#")){
                String t = line.replaceFirst("^#+\\s*","");
                int start = out.length();
                out.append(t);
                out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else {
                String t = line;
                if(t.trim().startsWith("- ") || t.trim().startsWith("* "))
                    t = "• " + t.trim().substring(2);
                appendInline(out, t);
            }
            if(li < lines.length-1) out.append("\n");
        }
        return out;
    }
    private static void appendInline(SpannableStringBuilder out, String s){
        int i = 0;
        while(i < s.length()){
            if(s.startsWith("**", i)){
                int end = s.indexOf("**", i+2);
                if(end > i){
                    int start = out.length();
                    out.append(s.substring(i+2, end));
                    out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end+2; continue;
                }
            }
            if(s.charAt(i)=='`'){
                int end = s.indexOf('`', i+1);
                if(end > i){
                    int start = out.length();
                    out.append(s.substring(i+1, end));
                    out.setSpan(new TypefaceSpan("monospace"), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new BackgroundColorSpan(0xFFF1F1F3), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new ForegroundColorSpan(0xFF374151), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end+1; continue;
                }
            }
            if(s.startsWith("![", i)){
                int mid = s.indexOf("](", i), end = s.indexOf(')', i);
                if(mid > i && end > mid){ out.append("[图片]"); i = end+1; continue; }
                out.append("[图片]"); break; // 半截图片语法不显示原文
            }
            if(s.startsWith("http://", i) || s.startsWith("https://", i)){
                int end = i;
                while(end < s.length() && !Character.isWhitespace(s.charAt(end))
                        && s.charAt(end)!=')' && s.charAt(end)!=']') end++;
                String url = s.substring(i, end);
                if(isHiddenUrl(url)){ out.append("[链接已隐藏]"); }
                else {
                    int start = out.length();
                    String label = url.replaceFirst("^https?://","");
                    if(label.length()>42) label = label.substring(0,42)+"…";
                    out.append(label);
                    out.setSpan(new URLSpan(url), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new ForegroundColorSpan(0xFF60A5FA), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                i = end; continue;
            }
            if(s.charAt(i)=='['){
                int mid = s.indexOf("](", i), end = s.indexOf(')', i);
                if(mid > i && end > mid){
                    int start = out.length();
                    out.append(s.substring(i+1, mid));
                    String linkUrl = s.substring(mid+2, end);
                    if(!isHiddenUrl(linkUrl)){
                        out.setSpan(new URLSpan(linkUrl), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        out.setSpan(new ForegroundColorSpan(0xFF60A5FA), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    i = end+1; continue;
                }
            }
            out.append(s.charAt(i)); i++;
        }
    }
}

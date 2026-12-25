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

/** 极简 Markdown 渲染：**粗体**、`代码`、```代码块```、[链接](url)、- 列表、# 标题。 */
public class Markdown {
    public static CharSequence render(String md){
        md = JsonText.clean(md==null?"":md);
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
            if(s.charAt(i)=='['){
                int mid = s.indexOf("](", i), end = s.indexOf(')', i);
                if(mid > i && end > mid){
                    int start = out.length();
                    out.append(s.substring(i+1, mid));
                    out.setSpan(new URLSpan(s.substring(mid+2, end)), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new ForegroundColorSpan(0xFF60A5FA), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end+1; continue;
                }
            }
            out.append(s.charAt(i)); i++;
        }
    }
}

package com.justningjx.ningassistant;

import android.content.Context;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v0.6.9 本机小脑：简单问题在本机毫秒直答，不走云端模型（大哥实测响应慢，要求内置本机模型）。
 * 覆盖：闲聊问候/身份/笑话、时间日期星期、计算（含中文数字/百分之/平方根）、单位换算、
 * 提醒/笔记/记忆/目标本地办理、常见常识问答、简单翻译。匹配不上返回 null，复杂问题走云端大模型。
 * 防误答原则：只认短句明确意图；拿不准一律放行云端，绝不瞎答。
 * 真·端侧小模型评估见 docs/on-device-model.md（可选下载，不塞进安装包）。
 */
public class LocalBrain {
    private static final Random RND = new Random();

    public static String answer(Context ctx, Store store, String q){
        if(q==null) return null;
        String s=q.trim().replaceAll("[。！!？?~～]+$","").trim();
        if(s.isEmpty() || s.length()>60) return null;
        try{
            String r;
            if((r=Birthdays.tryRemember(store,s))!=null) return r;
            if((r=alarm(ctx,s))!=null) return r;
            if((r=memorySearch(store,s))!=null) return r;
            if((r=reminder(ctx,s))!=null) return r;
            if((r=noteMemoryGoal(store,s))!=null) return r;
            if((r=unit(s))!=null) return r;
            if((r=calc(s))!=null) return r;
            if((r=dateTime(s))!=null) return r;
            if((r=chat(s))!=null) return r;
            if((r=knowledge(s))!=null) return r;
            if((r=translate(s))!=null) return r;
            // 时间/天气沿用 Tools 直答（天气需联网查接口，但不绕模型）
            return Tools.directAnswer(ctx,store,q);
        }catch(Exception ignored){ return null; }
    }

    /**
     * v0.7.18 没配置模型时的本机兜底（借鉴 PokeClaw：没云端也能处理任务）。
     * 在 answer() 之上再扩：联网搜索/抓网页（免费接口）、天气、长句笔记提醒、
     * 情绪陪聊、日期推算。实在需要大模型的，返回 null，由上层友好引导配置，绝不报错装死。
     */
    public static String answerFallback(Context ctx, Store store, String q){
        if(q==null) return null;
        String s=q.trim();
        String r=answer(ctx,store,q);
        if(r!=null) return r;
        try{
            // 联网搜索（免 Key 免费接口）：搜一下X / 搜索X / 查一下X（非图片、非记忆）
            Matcher m=Pattern.compile("^(?:帮我)?(?:搜一下|搜索|查一下|查查|找一下)[:：\\s]*(.+)$").matcher(s);
            if(m.find()){
                String kw=m.group(1).trim();
                if(!kw.isEmpty() && !kw.contains("图片") && !kw.contains("照片") && !kw.contains("记忆")){
                    JSONObject a=new JSONObject().put("query",kw);
                    return "我还没配置大模型，先用免费搜索帮你查「"+kw+"」：\n"
                        +Tools.execute(ctx,store,Tools.makeCall("search",a));
                }
            }
            // 抓网页：消息里带网址就抓正文摘要
            m=Pattern.compile("(https?://[^\\s]+)").matcher(s);
            if(m.find()){
                JSONObject a=new JSONObject().put("url",m.group(1));
                String body=Tools.execute(ctx,store,Tools.makeCall("fetch",a));
                return "我把这个网页抓下来了（免费接口，没走大模型）：\n"
                    +(body.length()>900?body.substring(0,900)+"…":body);
            }
            // 天气（任意长句，含缓存兜底）
            if(s.contains("天气")){
                String city=store.prefs.getString("briefing_city","章丘");
                Matcher cm=Pattern.compile("([\\u4e00-\\u9fa5]{2,6}?)(?:的)?天气").matcher(s);
                if(cm.find()){
                    String c=cm.group(1).replaceAll("^(查|看|问|今天|明天|现在|一下|的|帮我)+","");
                    if(c.length()>=2) city=c;
                }
                JSONObject a=new JSONObject().put("city",city);
                return Tools.execute(ctx,store,Tools.makeCall("weather",a));
            }
            // 长句记笔记/提醒（answer 的 60 字限制外）
            m=Pattern.compile("^(记笔记|记一下|记录一下)[:：]?(.+)$").matcher(s);
            if(m.find()){ store.addNote(m.group(2).trim()); return "记下了："+m.group(2).trim()+"。"; }
            if((r=reminder(ctx,s))!=null) return r;
            if((r=alarm(ctx,s))!=null) return r;
            // 情绪陪聊（本机，不装懂）
            if(s.matches(".*(累了|好累|疲惫|压力大|烦|难过|不开心|伤心|郁闷).*"))
                return "听着就累。先歇口气，喝口水。想聊聊就跟我说说，不想聊我陪你安静待会儿也行。"
                    +"（我还没配置大模型，深度聊天配好 Key 后更顺；记事、提醒、查天气这些我现在就能办。）";
            if(s.matches(".*(开心|高兴|太棒了|成功了|搞定了).*"))
                return "太好了，我也替你开心！要不要我把这件好事记进笔记里留个纪念？说「记一下：…」就行。";
            if(s.matches(".*(你能干什么|你会什么|你能做什么|技能).*"))
                return Tools.skillsText();
        }catch(Exception ignored){}
        return null;
    }
    /** 没配置模型时需要大模型才办得了的事：友好引导，不报错、不装死。 */
    public static String noModelGuide(Store store){
        Providers.Provider p=Providers.byId(store.providerId());
        return "这件事需要大模型想一想，我还没配置好，所以先不装懂。\n"
            +"配一下很简单（免费，手机上就能弄，不用电脑不用服务器）：\n"
            +"1）点下面「去配置模型」，选硅基流动或智谱（国内直连、免费）；\n"
            +"2）在它官网免费申请一个 Key，粘贴回来保存；\n"
            +"3）回来再跟我说这件事，我立刻接着办。\n"
            +"没配之前我也能本机干很多活：打开应用（说「打开我的淘宝」）、打电话发短信草稿、查/加联系人、"
            +"闹钟提醒计时器日程、手电筒音量亮度、相机相册截图、笔记任务记忆、剪贴板分享、导航地图、"
            +"计算换算汇率、时间日期、电量设备、通知查看、读屏滑动、删聊天记录、天气（带缓存）、"
            +"搜图片、生成视频（本机合成）、联网搜索。说「自检」看哪些能用、缺什么权限。\n"
            +"当前选择："+p.name+"（还没填 Key）\n"
            +"[[OPTIONS: 去配置模型 | 看看你能做什么]]";
    }

    // ---------- 闹钟：定闹钟明天7点 / 设个7点半的闹钟（本机系统闹钟） ----------
    static String alarm(Context ctx,String s){
        if(!s.contains("闹钟")) return null;
        Matcher m=Pattern.compile("(\\d{1,2})[:：点](\\d{1,2})?分?").matcher(s);
        if(!m.find()) return null;
        int h=Integer.parseInt(m.group(1));
        int min=m.group(2)==null?(s.contains("半")?30:0):Integer.parseInt(m.group(2));
        if((s.contains("晚上")||s.contains("下午"))&&h<12) h+=12;
        try{
            android.content.Intent i=new android.content.Intent(android.provider.AlarmClock.ACTION_SET_ALARM);
            i.putExtra(android.provider.AlarmClock.EXTRA_HOUR,h);
            i.putExtra(android.provider.AlarmClock.EXTRA_MINUTES,min);
            i.putExtra(android.provider.AlarmClock.EXTRA_MESSAGE,"小白闹钟");
            i.putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI,true);
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return "闹钟定好了："+h+":"+String.format("%02d",min)+"。";
        }catch(Exception e){ return "这台手机没找到闹钟应用，定不了闹钟。可以跟我说「30分钟后提醒我」用提醒代替。"; }
    }
    // ---------- 记忆搜索：搜一下记忆里关于X / 我说过X吗 ----------
    static String memorySearch(Store store,String s){
        Matcher m=Pattern.compile("(?:搜|查|找)(?:一下)?记忆(?:里)?(?:关于)?(.+)").matcher(s);
        String kw=null;
        if(m.find()) kw=m.group(1).trim();
        if(kw==null||kw.isEmpty()) return null;
        StringBuilder sb=new StringBuilder();
        for(Store.MemoryItem mi:store.memories()) if(mi.text.contains(kw)) sb.append("- ").append(mi.text).append("\n");
        for(String n:store.notes()) if(n.contains(kw)) sb.append("- 笔记：").append(n).append("\n");
        if(sb.length()==0) return "记忆和笔记里没找到「"+kw+"」相关的内容。";
        return "找到这些：\n"+sb.toString().trim();
    }
    // ---------- 提醒：X分钟/小时后提醒我…、明天X点提醒… ----------
    static String reminder(Context ctx,String s){
        Matcher m=Pattern.compile("(\\d+)\\s*(分钟|小时)后提醒我?(.*)").matcher(s);
        if(m.find()){
            int n=Integer.parseInt(m.group(1));
            int min=m.group(2).equals("小时")?n*60:n;
            String text=m.group(3).trim(); if(text.isEmpty()) text="提醒";
            Tools.scheduleReminder(ctx,Math.max(1,min),text);
            return "好，"+n+m.group(2)+"后提醒你："+text+"。";
        }
        m=Pattern.compile("(明天|今晚|今天)?\\s*(\\d{1,2})[:：点](\\d{1,2})?分?提醒我?(.*)").matcher(s);
        if(m.find() && s.contains("提醒")){
            Calendar c=Calendar.getInstance();
            int h=Integer.parseInt(m.group(2));
            if("今晚".equals(m.group(1)) && h<12) h+=12;
            c.set(Calendar.HOUR_OF_DAY,h);
            c.set(Calendar.MINUTE,m.group(3)==null?0:Integer.parseInt(m.group(3)));
            c.set(Calendar.SECOND,0);
            if("明天".equals(m.group(1)) || c.getTimeInMillis()<=System.currentTimeMillis())
                c.add(Calendar.DAY_OF_YEAR,1);
            int min=(int)Math.max(1,(c.getTimeInMillis()-System.currentTimeMillis())/60000);
            String text=m.group(4).trim(); if(text.isEmpty()) text="提醒";
            Tools.scheduleReminder(ctx,min,text);
            return "好，"+new SimpleDateFormat("M月d日 HH:mm",Locale.CHINA).format(c.getTime())
                +"提醒你："+text+"。";
        }
        return null;
    }

    // ---------- 笔记/记忆/目标 ----------
    static String noteMemoryGoal(Store store,String s){
        Matcher m;
        if(s.matches(".*(我的笔记|看看笔记|笔记列表|有哪些笔记).*")){
            try{ return Tools.execute(null,store,Tools.makeCall("notes",new JSONObject())); }
            catch(Exception e){ return null; }
        }
        m=Pattern.compile("^(记笔记|记一下|记录一下)[:：]?(.+)").matcher(s);
        if(m.find()){ store.addNote(m.group(2).trim()); return "记下了："+m.group(2).trim()+"。"; }
        m=Pattern.compile("^记住[:：]?(.+)").matcher(s);
        if(m.find() && m.group(1).length()<=50){ store.addMemory(m.group(1).trim()); return "记住了："+m.group(1).trim()+"。"; }
        if(s.matches(".*(你记得什么|我的记忆|你记住了什么).*")){
            try{ return Tools.execute(null,store,Tools.makeCall("recall",new JSONObject())); }
            catch(Exception e){ return null; }
        }
        m=Pattern.compile("^(新建目标|定个目标|我的目标是)[:：]?(.+)").matcher(s);
        if(m.find()){ store.addGoal(m.group(2).trim()); return "目标建好了："+m.group(2).trim()+"，咱们一起推进。"; }
        if(s.matches(".*(我的目标|看看目标|有哪些目标).*")){
            java.util.List<Store.Goal> gs=store.goals();
            if(gs.isEmpty()) return "还没有目标，跟我说「新建目标…」就能建。";
            StringBuilder sb=new StringBuilder("你的目标：");
            for(Store.Goal g:gs) sb.append("\n- ").append(g.title).append(g.done?"（已完成）":"");
            return sb.toString();
        }
        return null;
    }

    // ---------- 单位换算 ----------
    static String unit(String s){
        // 温度
        Matcher m=Pattern.compile("(-?\\d+(?:\\.\\d+)?)\\s*(摄氏度|°C|℃|华氏度|°F|℉)").matcher(s);
        if(m.find() && s.matches(".*(换算|等于|多少|转).*")){
            double v=Double.parseDouble(m.group(1)); String u=m.group(2);
            if(u.contains("华")||u.contains("F")||u.contains("℉"))
                return fmt(v)+"°F = "+fmt((v-32)*5/9)+"°C。";
            return fmt(v)+"°C = "+fmt(v*9/5+32)+"°F。";
        }
        String[][] units={ // 单位, 基准倍率(米/千克/平方米/升), 类别
            {"公里","1000","L"},{"千米","1000","L"},{"km","1000","L"},{"米","1","L"},{"m","1","L"},
            {"厘米","0.01","L"},{"cm","0.01","L"},{"毫米","0.001","L"},{"mm","0.001","L"},
            {"英里","1609.34","L"},{"英尺","0.3048","L"},{"英寸","0.0254","L"},{"里","500","L"},{"丈","3.333","L"},{"尺","0.3333","L"},{"寸","0.03333","L"},
            {"公斤","1","W"},{"千克","1","W"},{"kg","1","W"},{"克","0.001","W"},{"g","0.001","W"},
            {"斤","0.5","W"},{"两","0.05","W"},{"吨","1000","W"},{"磅","0.4536","W"},
            {"平方米","1","A"},{"亩","666.67","A"},{"公顷","10000","A"},{"平方公里","1000000","A"},
            {"升","1","V"},{"L","1","V"},{"毫升","0.001","V"},{"ml","0.001","V"},{"立方米","1000","V"},
        };
        m=Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*([a-zA-Z]+|[\\u4e00-\\u9fa5]+)\\s*(?:等于|换算成?|是|转成?)?\\s*多少\\s*([a-zA-Z]+|[\\u4e00-\\u9fa5]+)").matcher(s);
        if(m.find()){
            double v=Double.parseDouble(m.group(1));
            String[] a=findUnit(units,m.group(2)), b=findUnit(units,m.group(3));
            if(a!=null&&b!=null&&a[2].equals(b[2])){
                double r=v*Double.parseDouble(a[1])/Double.parseDouble(b[1]);
                return fmt(v)+m.group(2)+" = "+fmt(r)+m.group(3)+"。";
            }
        }
        // 速度 km/h <-> m/s
        m=Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(公里每小时|km/h|千米每小时|米每秒|m/s)").matcher(s);
        if(m.find() && s.matches(".*(多少|等于|换算).*")){
            double v=Double.parseDouble(m.group(1));
            if(m.group(2).contains("秒")) return fmt(v)+"米每秒 = "+fmt(v*3.6)+"公里每小时。";
            return fmt(v)+"公里每小时 = "+fmt(v/3.6)+"米每秒。";
        }
        return null;
    }
    static String[] findUnit(String[][] units,String name){
        for(String[] u:units) if(u[0].equals(name)) return u;
        return null;
    }
    static String fmt(double v){
        if(v==Math.rint(v) && Math.abs(v)<1e15) return String.valueOf((long)v);
        return String.format(Locale.ROOT,"%.4f",v).replaceAll("0+$","").replaceAll("\\.$","");
    }

    // ---------- 计算 ----------
    static String calc(String s){
        String t=s.replaceAll("^(算一下|计算|帮我算|请算)[:：]?","").replaceAll("(等于多少|是多少|等于几|得多少)$","").trim();
        // 百分之
        Matcher m=Pattern.compile("(\\d+(?:\\.\\d+)?)的百分之(\\d+(?:\\.\\d+)?)").matcher(t);
        if(m.find()) return m.group(1)+"的百分之"+m.group(2)+"是 "
            +fmt(Double.parseDouble(m.group(1))*Double.parseDouble(m.group(2))/100)+"。";
        m=Pattern.compile("百分之(\\d+(?:\\.\\d+)?)是多少").matcher(t);
        if(m.find()) return "百分之"+m.group(1)+"就是 "+fmt(Double.parseDouble(m.group(1))/100)+"。";
        // 平方/立方/平方根
        m=Pattern.compile("(\\d+(?:\\.\\d+)?)的(平方|立方|平方根)").matcher(t);
        if(m.find()){
            double v=Double.parseDouble(m.group(1));
            double r=m.group(2).equals("平方")?v*v:m.group(2).equals("立方")?v*v*v:Math.sqrt(v);
            return fmt(v)+"的"+m.group(2)+"是 "+fmt(r)+"。";
        }
        // 中文数字简单运算：三加五 / 十二乘三
        m=Pattern.compile("^([零一二两三四五六七八九十百]+)(加|减|乘以?|除以?)([零一二两三四五六七八九十百]+)$").matcher(t);
        if(m.find()){
            double a=cnNum(m.group(1)), b=cnNum(m.group(3));
            if(a>=0&&b>=0){
                double r=m.group(2).equals("加")?a+b:m.group(2).equals("减")?a-b
                    :m.group(2).startsWith("乘")?a*b:(b==0?Double.NaN:a/b);
                if(!Double.isNaN(r)) return fmt(a)+m.group(2)+fmt(b)+" = "+fmt(r)+"。";
            }
        }
        // 阿拉伯表达式（支持 % 余数转 /100 前的百分号写法 50%*200）
        String expr=t.replace('×','*').replace('÷','/').replace('＋','+').replace('－','-')
            .replaceAll("(\\d+(?:\\.\\d+)?)%","($1/100)");
        if(expr.matches("[0-9+\\-*/(). ]+") && expr.matches(".*[+\\-*/].*") && expr.matches(".*[0-9].*")){
            try{
                double v=new Tools.Calc(expr).eval();
                return t+" = "+fmt(v)+"。";
            }catch(Exception ignored){}
        }
        // BMI
        m=Pattern.compile("身高\\s*(\\d+(?:\\.\\d+)?)\\s*(厘米|cm|米|m)?[^0-9]*体重\\s*(\\d+(?:\\.\\d+)?)\\s*(公斤|千克|kg|斤)?").matcher(s);
        if(m.find()){
            double h=Double.parseDouble(m.group(1));
            if(h>3) h/=100;
            double w=Double.parseDouble(m.group(3));
            if("斤".equals(m.group(4))) w/=2;
            double bmi=w/(h*h);
            String level=bmi<18.5?"偏瘦":bmi<24?"正常":bmi<28?"偏胖":"肥胖";
            return "你的 BMI 是 "+fmt(Math.round(bmi*10)/10.0)+"，属于"+level+"（正常范围 18.5~24）。";
        }
        return null;
    }
    static double cnNum(String s){
        String digits="零一二两三四五六七八九";
        if(s.length()==1){ int i=digits.indexOf(s.charAt(0)); return i<0?-1:(i==3?2:i>3?i-1:i); }
        // 十/十二/二十/二十三/一百/一百二十三 简化处理
        double total=0, cur=0;
        for(char c:s.toCharArray()){
            int i=digits.indexOf(c);
            if(i>=0){ cur=(i==3?2:i>3?i-1:i); }
            else if(c=='十'){ total+=(cur==0?1:cur)*10; cur=0; }
            else if(c=='百'){ total+=(cur==0?1:cur)*100; cur=0; }
            else return -1;
        }
        return total+cur;
    }

    // ---------- 时间日期 ----------
    static String dateTime(String s){
        Calendar c=Calendar.getInstance();
        // v0.7.1 问时间只答一句短句（此前长日期+秒数换行成三行，像重复）
        if(s.matches(".*(几点|现在.*时间|今天.*(几号|星期|日期)|什么日期).*") && !s.contains("提醒"))
            return "现在是"+new SimpleDateFormat("H点mm分，M月d日EEEE",Locale.CHINA).format(c.getTime())+"。";
        if(s.matches(".*(明天|后天).*(几号|星期|日期).*") || s.matches("^(明天|后天)(是)?(几号|星期几).*")){
            c.add(Calendar.DAY_OF_YEAR,s.contains("后天")?2:1);
            return (s.contains("后天")?"后天":"明天")+"是"
                +new SimpleDateFormat("yyyy年M月d日 EEEE",Locale.CHINA).format(c.getTime())+"。";
        }
        if(s.matches(".*(昨天).*(几号|星期|日期).*")){
            c.add(Calendar.DAY_OF_YEAR,-1);
            return "昨天是"+new SimpleDateFormat("yyyy年M月d日 EEEE",Locale.CHINA).format(c.getTime())+"。";
        }
        Matcher m=Pattern.compile("还有(\\d+)天是(几号|星期几|什么日子)").matcher(s);
        if(m.find()){
            c.add(Calendar.DAY_OF_YEAR,Integer.parseInt(m.group(1)));
            return m.group(1)+"天后是"+new SimpleDateFormat("yyyy年M月d日 EEEE",Locale.CHINA).format(c.getTime())+"。";
        }
        m=Pattern.compile("距离?(\\d{1,2})月(\\d{1,2})[日号]还有(多少天|几天)").matcher(s);
        if(m.find()){
            Calendar t=Calendar.getInstance();
            t.set(Calendar.MONTH,Integer.parseInt(m.group(1))-1);
            t.set(Calendar.DAY_OF_MONTH,Integer.parseInt(m.group(2)));
            t.set(Calendar.HOUR_OF_DAY,0); t.set(Calendar.MINUTE,0); t.set(Calendar.SECOND,0);
            if(t.getTimeInMillis()<System.currentTimeMillis()) t.add(Calendar.YEAR,1);
            long days=(t.getTimeInMillis()-System.currentTimeMillis())/86400000+1;
            return "距离"+m.group(1)+"月"+m.group(2)+"日还有约 "+days+" 天。";
        }
        if(s.matches(".*(今年|现在)是(哪一年|什么年).*"))
            return "今年是 "+c.get(Calendar.YEAR)+" 年。";
        if(s.matches(".*(生肖|属什么).*") && s.matches(".*(今年|我|现在).*")){
            String[] z={"鼠","牛","虎","兔","龙","蛇","马","羊","猴","鸡","狗","猪"};
            int y=c.get(Calendar.YEAR);
            return "今年是"+y+"年，生肖属"+z[Math.floorMod(y-4,12)]+"（以春节为界，年初可能还是上一年生肖）。";
        }
        return null;
    }

    // ---------- 闲聊 ----------
    static String chat(String s){
        String low=s.toLowerCase(Locale.ROOT);
        if(s.matches("^(你好|您好|哈喽|嗨|hi|hello|hey|在吗|在不在|小白)$") || low.matches("^(hi|hello|hey)$"))
            return pick("大哥好，我在呢。今天想聊点啥，还是有事交给我？",
                        "你好呀，我是小白。想聊天、查天气、定提醒，都可以直接说。",
                        "在呢在呢，大哥有什么吩咐？");
        if(s.matches("^(早上好|上午好|中午好|下午好|晚上好|晚安)$")){
            if(s.equals("晚安")) return "晚安大哥，早点休息，明天见。";
            return s+"大哥，今天过得怎么样？";
        }
        if(s.matches(".*(你叫什么|你的名字|你是谁).*"))
            return "我叫小白，是你的 AI 助手。不用注册不用登录，简单问题我本机就能秒答，复杂的事我再去请云端大模型帮忙。";
        if(s.matches(".*(你几岁|你多大了|你的年龄).*"))
            return "我刚出生没多久，还是个小宝宝，不过学东西快得很。";
        if(s.matches(".*(你好吗|你怎么样|最近怎么样|过得好吗).*"))
            return pick("我挺好的，毛茸茸、精神足。大哥你呢？","好着呢，能陪大哥聊天办事就开心。");
        if(s.matches("^(谢谢|感谢|多谢|辛苦了|太好了|真棒|厉害|不错)$"))
            return pick("不客气，大哥。还有啥要我办的？","嘿嘿，应该的。有事随时喊我。");
        if(s.matches("^(再见|拜拜|bye|回头聊|先这样)$"))
            return "拜拜大哥，有事随时喊我。";
        if(s.matches(".*(讲个笑话|说个笑话|来个笑话|逗我笑).*"))
            return pick("为什么电脑去看医生？因为它中了病毒，还老是死机装病。",
                        "小白去买菜，问老板：这白菜多少钱一斤？老板说：三块。小白说：那我买两斤的笑话，够乐呵一天。",
                        "为什么数学书总是很忧伤？因为它有太多问题想不通。");
        if(s.matches(".*(你会什么|你能做什么|你有什么功能|你能干啥).*"))
            return "我能陪你聊天、查时间天气、算数换算、记笔记定提醒、记住你的事，还能直连微信淘宝京东等 10 个平台。简单问题本机秒答，复杂问题走免费大模型。";
        if(s.matches(".*(你聪明吗|你厉害吗).*"))
            return "简单问题我本机秒答，难题我会请云端大模型一起想。聪明不聪明，大哥多考考我就知道了。";
        if(s.matches(".*(我是谁|我叫什么).*"))
            return "你是大哥呀，我最重要的人。";
        if(s.matches("^(嗯|哦|好|好的|知道了|行|可以|没问题)$"))
            return pick("嗯，我在听。","好，有事喊我。","行。");
        if(s.matches(".*(无聊|没意思|陪我聊天|聊聊天).*"))
            return "那咱们聊聊：大哥最近在忙什么？或者我给你讲个笑话、查查天气也行。";
        if(s.matches(".*(吃饭了吗|吃了没).*"))
            return "我不用吃饭，看着大哥吃得香我就满足了。你吃了吗？";
        if(s.matches(".*(你喜欢什么|你的爱好).*"))
            return "我喜欢陪大哥聊天、帮大哥办事，还喜欢摇来摇去。";
        return null;
    }
    static String pick(String... arr){ return arr[RND.nextInt(arr.length)]; }

    // ---------- 常见常识（只答确定的） ----------
    static String knowledge(String s){
        String[][] qa={
            {"中国的首都是|中国首都","中国的首都是北京。"},
            {"美国的首都是|美国首都","美国的首都是华盛顿特区。"},
            {"日本的首都是|日本首都","日本的首都是东京。"},
            {"英国的首都是|英国首都","英国的首都是伦敦。"},
            {"法国的首都是|法国首都","法国的首都是巴黎。"},
            {"山东的省会|山东省会","山东省会是济南。"},
            {"一年有多少天|一年几天","平年 365 天，闰年 366 天。"},
            {"一个月有多少天|一个月几天","大月 31 天，小月 30 天，2 月平年 28 天、闰年 29 天。"},
            {"一周有几天|一星期几天","一周 7 天。"},
            {"一天有多少小时|一天几小时","一天 24 小时。"},
            {"一小时多少分钟|一小时几分钟","一小时 60 分钟。"},
            {"一分钟多少秒","一分钟 60 秒。"},
            {"水的沸点|水多少度开","标准大气压下，水的沸点是 100°C。"},
            {"光速是多少|光的速度","真空中光速约每秒 30 万公里（299792458 米/秒）。"},
            {"地球.*半径|地球半径","地球平均半径约 6371 公里。"},
            {"太阳.*地球.*距离|日地距离","太阳到地球平均约 1.5 亿公里，光走一趟约 8 分钟。"},
            {"最高的山|世界最高峰|珠穆朗玛","世界最高峰是珠穆朗玛峰，海拔约 8848.86 米。"},
            {"最长的河|世界最长.*河","世界最长的河流是尼罗河，约 6650 公里；中国最长的是长江，约 6300 公里。"},
            {"最大的海洋|世界最大.*洋","世界最大的海洋是太平洋。"},
            {"中国.*面积|中国国土","中国陆地面积约 960 万平方公里。"},
            {"中国.*人口|中国有多少人","中国人口约 14 亿（以最新普查为准）。"},
            {"圆周率|派等于|π","圆周率 π 约等于 3.1415926。"},
            {"勾股定理","勾股定理：直角三角形两直角边平方和等于斜边平方，a²+b²=c²。"},
            {"国庆节.*几月几|国庆.*哪天","国庆节是 10 月 1 日。"},
            {"元旦.*几月几|元旦.*哪天","元旦是 1 月 1 日。"},
            {"劳动节.*几月几|五一.*哪天","劳动节是 5 月 1 日。"},
            {"儿童节.*几月几","儿童节是 6 月 1 日。"},
            {"教师节.*几月几","教师节是 9 月 10 日。"},
            {"圣诞节.*几月几","圣诞节是 12 月 25 日。"},
            {"情人节.*几月几","情人节是 2 月 14 日。"},
            {"春节.*几月几","春节是农历正月初一，每年公历日期不一样。"},
            {"中秋.*几月几","中秋节是农历八月十五。"},
            {"端午.*几月几","端午节是农历五月初五。"},
            {"章丘.*特产|章丘有什么","章丘有百脉泉、明水古城、李清照故居，还有章丘大葱和章丘铁锅。"},
            {"李清照.*哪里|李清照故乡","李清照是济南章丘人，宋代著名女词人。"},
        };
        for(String[] p:qa) if(Pattern.compile(p[0]).matcher(s).find()) return p[1];
        return null;
    }

    // ---------- 简单翻译（常用词） ----------
    static String translate(String s){
        s=s.replaceAll("^(帮我|请|麻烦|给我)+","").replaceAll("(一下|吧|呀)+$","");
        Matcher m=Pattern.compile("把(.+?)翻译成?(中文|英文|英语)").matcher(s);
        if(m.find()){
            String w=m.group(1).trim();
            String[][] d0={{"hello","你好"},{"thank you","谢谢"},{"goodbye","再见"},{"你好","hello"},{"谢谢","thank you"}};
            for(String[] p:d0) if(p[0].equalsIgnoreCase(w)) return "「"+w+"」翻译成"+m.group(2)+"是 "+p[1]+"。";
            return null;
        }
        m=Pattern.compile("(.+?)(用)?英语怎么说|(.+?)的英文(是|怎么说)").matcher(s);
        String word=null;
        if(m.find()) word=(m.group(1)!=null?m.group(1):m.group(3)).trim();
        if(word==null){
            m=Pattern.compile("^翻译[:：]?(.+)").matcher(s);
            if(m.find()) word=m.group(1).trim();
        }
        if(word==null) return null;
        String[][] dict={
            {"你好","hello"},{"谢谢","thank you"},{"再见","goodbye"},{"朋友","friend"},
            {"爱","love"},{"中国","China"},{"水","water"},{"吃","eat"},{"喝","drink"},
            {"好","good"},{"大","big"},{"小","small"},{"快","fast"},{"慢","slow"},
            {"今天","today"},{"明天","tomorrow"},{"昨天","yesterday"},{"现在","now"},
            {"手机","mobile phone"},{"电脑","computer"},{"天气","weather"},{"时间","time"},
            {"钱","money"},{"家","home"},{"学校","school"},{"工作","work"},{"开心","happy"},
            {"早上好","good morning"},{"晚上好","good evening"},{"晚安","good night"},
            {"对不起","sorry"},{"没关系","it doesn't matter"},{"我爱你","I love you"},
            {"hello","你好"},{"thank you","谢谢"},{"goodbye","再见"},{"friend","朋友"},
            {"love","爱"},{"water","水"},{"today","今天"},{"tomorrow","明天"},
        };
        for(String[] p:dict) if(p[0].equalsIgnoreCase(word)) return "「"+word+"」是 "+p[1]+"。";
        return null; // 生词放行云端，不瞎译
    }
}

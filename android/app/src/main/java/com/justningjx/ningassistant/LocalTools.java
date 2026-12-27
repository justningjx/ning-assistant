package com.justningjx.ningassistant;

import android.Manifest;
import android.app.NotificationManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.provider.AlarmClock;
import android.provider.CalendarContract;
import android.provider.ContactsContract;
import android.provider.MediaStore;
import android.provider.Settings;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v0.7.23 纯本机能力层：没配模型、没网也能干活。
 * 确定性口语意图（剥修饰词/容错）→ 本机工具，零模型往返。
 * 拨号/短信只打开拨号盘/草稿由主人确认发送；付款/登录/验证码永不代办。
 */
public class LocalTools {
    private static String strip(String t){
        String s=t.trim().replaceAll("[。！？!?~～]+$","");
        s=s.replaceAll("^(小白[，,]?|帮我|给我|请你|请|麻烦你|麻烦|能不能|可以)+","");
        return s.trim();
    }
    private static String cleanArg(String s){
        if(s==null) return "";
        return s.trim().replaceAll("^(我的|我|一下|下|的)+","")
                .replaceAll("(一下|吧|呀|啊|呢|哦|嘛|看看)+$","").trim();
    }

    /** 解析本机意图，返回 {工具id, 参数1, 参数2}；不是本机指令返回 null。 */
    public static String[] parse(String text){
        if(text==null) return null;
        String raw=text.trim();
        String t=strip(raw);
        Matcher m;
        // 自检 / 能力
        if(t.matches(".*(本机能力自检|能力自检|自检|你能干什么|你会什么|你能做什么|你有什么本事).*")&&t.length()<=16)
            return new String[]{"selfcheck","",""};
        if(t.matches(".*(去开无障碍|打开无障碍设置|开启读屏).*")) return new String[]{"grant","accessibility",""};
        if(t.matches(".*(去开通知使用权|打开通知监听|开启通知查看).*")) return new String[]{"grant","notification",""};
        if(t.matches(".*(去开亮度权限|打开修改系统设置).*")) return new String[]{"grant","writesettings",""};
        // 列应用
        if(t.matches(".*(手机上装了什么|装了哪些应用|有哪些应用|已装应用|应用列表|列出应用).*"))
            return new String[]{"listapps","",""};
        // 应用内搜索：在淘宝搜手机 / 淘宝上搜一下耳机 / 去京东找键盘
        m=Pattern.compile("^(?:在|去)?(.{2,8}?)(?:上|里|里面)?(?:搜一下|搜索|搜|找一下|找)[:：\\s]*(.+)$").matcher(t);
        if(m.matches()){
            String canon=AppLauncher.canonical(cleanArg(m.group(1)));
            String kw=cleanArg(m.group(2));
            if(canon!=null&&!kw.isEmpty()&&!kw.contains("图片")&&!kw.contains("照片"))
                return new String[]{"appsearch",canon,kw};
        }
        // 打电话
        m=Pattern.compile("^(?:打电话给|给(.+?)打电话|拨打|拨号|呼叫)[:：\\s]*(.*)$").matcher(t);
        if(m.matches()){
            String who=m.group(1)!=null?m.group(1):m.group(2);
            who=cleanArg(who);
            if(!who.isEmpty()&&who.length()<=20) return new String[]{"call",who,""};
        }
        // 发短信草稿
        m=Pattern.compile("^(?:发短信给|给(.+?)发短信)(?:说|内容是)?[:：\\s]*(.*)$").matcher(t);
        if(m.matches()){
            String who=m.group(1)!=null?cleanArg(m.group(1)):"";
            String body=m.group(2)==null?"":m.group(2).trim();
            // 「发短信给138xxxx：你好」形式
            if(who.isEmpty()&&body.contains("：")){String[] p=body.split("：",2);who=cleanArg(p[0]);body=p[1].trim();}
            else if(who.isEmpty()&&body.contains(":")){String[] p=body.split(":",2);who=cleanArg(p[0]);body=p[1].trim();}
            if(!who.isEmpty()) return new String[]{"sms",who,body};
        }
        // 联系人
        m=Pattern.compile("^(?:查一下|查|找一下|找)?联系人[:：\\s]*(.+)$").matcher(t);
        if(m.matches()&&t.contains("联系人")) return new String[]{"contact_search",cleanArg(m.group(1)),""};
        m=Pattern.compile("^(?:添加|新建|加)联系人[:：\\s]*(.+)$").matcher(t);
        if(m.matches()){
            String rest=m.group(1).trim();
            Matcher ph=Pattern.compile("(1[3-9]\\d{9}|\\d{5,})").matcher(rest);
            String phone=ph.find()?ph.group(1):"";
            String name=cleanArg(rest.replace(phone,""));
            return new String[]{"contact_add",name,phone};
        }
        // 计时器
        m=Pattern.compile("^(?:计时器?|倒计时)[:：\\s]*(\\d+)\\s*(分钟|分|秒|小时)").matcher(t);
        if(m.find()){
            int v=Integer.parseInt(m.group(1)); String u=m.group(2);
            int sec=u.contains("小时")?v*3600:(u.equals("秒")?v:v*60);
            return new String[]{"timer",String.valueOf(sec),""};
        }
        // 日历
        if(t.matches(".*(看日历|打开日历|我的日程|今天有什么安排|看看日程).*")&&!t.contains("加"))
            return new String[]{"calendar_view","",""};
        m=Pattern.compile("^(?:加个?日程|添加日程|新建日程|记到日历里?)[:：\\s]*(.+)$").matcher(t);
        if(m.matches()) return new String[]{"calendar_add",m.group(1).trim(),""};
        // 手电筒
        if(t.matches(".*(打开|开启|开)手电筒.*")||t.equals("手电筒")) return new String[]{"torch","on",""};
        if(t.matches(".*(关闭|关掉|关)手电筒.*")) return new String[]{"torch","off",""};
        // 音量
        m=Pattern.compile("音量(?:调到|调成|设为|开到)?\\s*(\\d{1,3})\\s*%?").matcher(t);
        if(m.find()&&t.contains("音量")) return new String[]{"volume",m.group(1),""};
        if(t.matches(".*(音量大一点|大声一点|声音大一点|调大音量).*")) return new String[]{"volume","up",""};
        if(t.matches(".*(音量小一点|小声一点|声音小一点|调小音量).*")) return new String[]{"volume","down",""};
        if(t.matches(".*(静音|开静音).*")&&t.length()<=8) return new String[]{"volume","mute",""};
        // 亮度
        m=Pattern.compile("亮度(?:调到|调成|设为)?\\s*(\\d{1,3})\\s*%?").matcher(t);
        if(m.find()&&t.contains("亮度")) return new String[]{"brightness",m.group(1),""};
        if(t.matches(".*(亮一点|调亮).*")&&t.length()<=8) return new String[]{"brightness","up",""};
        if(t.matches(".*(暗一点|调暗).*")&&t.length()<=8) return new String[]{"brightness","down",""};
        // 设置面板
        String[][] panels={{"wifi","WiFi|wifi|无线网"},{"bluetooth","蓝牙"},{"data","移动数据|流量设置|蜂窝"},
            {"location","定位|位置服务|GPS"},{"display","显示设置"},{"sound","声音设置"},
            {"battery_settings","电池设置"},{"apps_settings","应用管理"},{"dnd_settings","勿扰设置"}};
        for(String[] p:panels)
            if(t.matches(".*(打开|进入|去).*("+p[1]+").*")||t.matches("("+p[1]+")设置"))
                return new String[]{"panel",p[0],""};
        if(t.matches(".*(勿扰模式|勿扰状态|开着勿扰吗).*")&&t.length()<=14) return new String[]{"dnd","",""};
        // 相机/录像/相册/截图
        if(t.matches(".*(拍张照片|拍照|打开相机).*")) return new String[]{"camera","photo",""};
        if(t.matches(".*(录个视频|录像|拍视频).*")&&!t.contains("生成")) return new String[]{"camera","video",""};
        if(t.matches(".*(打开相册|看相册|看照片|打开图库).*")) return new String[]{"gallery","",""};
        if(t.matches(".*(截个图|截图|截屏).*")&&t.length()<=10) return new String[]{"screenshot","",""};
        // 剪贴板 / 分享
        m=Pattern.compile("^(?:复制到剪贴板|复制)[:：\\s]+(.+)$").matcher(t);
        if(m.matches()) return new String[]{"clipboard",m.group(1).trim(),""};
        m=Pattern.compile("^把(.+?)复制到剪贴板$").matcher(t);
        if(m.matches()) return new String[]{"clipboard",m.group(1).trim(),""};
        m=Pattern.compile("^(?:分享)[:：\\s]+(.+)$").matcher(t);
        if(m.matches()) return new String[]{"share",m.group(1).trim(),""};
        // 导航 / 地图搜索
        m=Pattern.compile("^(?:导航去|导航到|带我去|去)[:：\\s]*(.+?)(?:怎么走)?$").matcher(t);
        if(m.matches()&&(t.startsWith("导航")||t.startsWith("带我去")))
            return new String[]{"navigate",cleanArg(m.group(1)),""};
        m=Pattern.compile("^(?:在地图上|地图上|用地图)(?:搜一下|搜索|搜|找)[:：\\s]*(.+)$").matcher(t);
        if(m.matches()) return new String[]{"mapsearch",cleanArg(m.group(1)),""};
        m=Pattern.compile("^(.+?)在哪(?:里|儿)?$").matcher(t);
        if(m.matches()&&m.group(1).length()>=2&&m.group(1).length()<=16
                &&!t.contains("你")&&!t.contains("我")&&!t.contains("手机"))
            return new String[]{"mapsearch",cleanArg(m.group(1)),""};
        // 汇率
        m=Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(美元|美金|欧元|英镑|日元|港币|韩元|人民币|块钱?)\\s*(?:等于|换|是)?\\s*(?:多少)?\\s*(美元|美金|欧元|英镑|日元|港币|韩元|人民币)").matcher(t);
        if(m.find()) return new String[]{"exchange",m.group(1)+"|"+m.group(2)+"|"+m.group(3),""};
        // 电池/设备
        if(t.matches(".*(还有多少电|电池电量|电量多少|查电量).*")) return new String[]{"battery","",""};
        if(t.matches(".*(手机什么型号|设备信息|手机信息|存储空间|还剩多少空间|内存多少).*"))
            return new String[]{"deviceinfo","",""};
        // 通知
        if(t.matches(".*(看看通知|有哪些通知|最近的通知|通知栏有什么).*")) return new String[]{"notifications","",""};
        // 记忆增删查（删）
        m=Pattern.compile("^(?:忘掉|删除记忆|删掉记忆)(?:关于)?[:：\\s]*(.+)$").matcher(t);
        if(m.matches()) return new String[]{"memory_delete",
            cleanArg(m.group(1)).replaceAll("的记忆$",""),""};
        // 朗读
        m=Pattern.compile("^(?:朗读|读一下|念一下)[:：\\s]+(.+)$").matcher(t);
        if(m.matches()) return new String[]{"speak",m.group(1).trim(),""};
        // 屏幕安全动作口语
        if(t.matches("^(往下滑|下滑|向下滑动?)$")) return new String[]{"ui","scroll_down",""};
        if(t.matches("^(往上滑|上滑|向上滑动?)$")) return new String[]{"ui","scroll_up",""};
        m=Pattern.compile("^(?:点一下|点击|点)[:：\\s]*(.+)$").matcher(t);
        if(m.matches()&&m.group(1).length()<=20) return new String[]{"ui","click",cleanArg(m.group(1))};
        return null;
    }

    private static boolean hasPerm(Context ctx,String p){
        return ctx.checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED;
    }
    private static void start(Context ctx,Intent it){
        it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); ctx.startActivity(it);
    }
    private static String phoneOf(Context ctx,String who){
        if(who.matches("[0-9+\\- ]{5,}")) return who.replaceAll("[\\- ]","");
        if(!hasPerm(ctx,Manifest.permission.READ_CONTACTS)) return null;
        Cursor c=null;
        try{
            c=ctx.getContentResolver().query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER},
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME+" LIKE ?",
                new String[]{"%"+who+"%"},null);
            if(c!=null&&c.moveToFirst()) return c.getString(0);
        }catch(Exception ignored){}finally{if(c!=null)c.close();}
        return null;
    }

    public static String execute(Context ctx,Store store,String text){
        String[] p=parse(text);
        if(p==null) return null;
        String id=p[0],a=p[1],b=p[2];
        try{
            switch(id){
                case "selfcheck": return selfCheck(ctx,store);
                case "grant": {
                    if(a.equals("accessibility")){XiaobaiAccessibilityService.openSettings(ctx);
                        return "已打开无障碍设置，找到「小白读屏与操作」打开它，读屏/滑动/点文字/截图就能用了。";}
                    if(a.equals("notification")){XiaobaiNotificationListener.openSettings(ctx);
                        return "已打开通知使用权设置，允许小白后我就能帮你看最近通知（只在本机记标题，不自动回复）。";}
                    start(ctx,new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                        Uri.parse("package:"+ctx.getPackageName())));
                    return "已打开「修改系统设置」授权页，允许小白后就能调亮度了。";
                }
                case "listapps": {
                    TreeSet<String> names=new TreeSet<>();
                    Intent main=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                    for(ResolveInfo ri:ctx.getPackageManager().queryIntentActivities(main,0))
                        if(ri.activityInfo!=null) names.add(String.valueOf(ri.loadLabel(ctx.getPackageManager())));
                    StringBuilder sb=new StringBuilder("这台手机上能打开的应用有 "+names.size()+" 个：\n");
                    int i=0; for(String n:names){ if(i++>=60){sb.append("…等");break;} sb.append(n).append("、"); }
                    sb.append("\n说「打开淘宝」这样就能打开，没装的我会明说并给网页版。");
                    store.addAudit("本机·列应用","","成功 "+names.size()+"个");
                    return sb.toString();
                }
                case "appsearch": {
                    Connectors.Service svc=Connectors.byName(a);
                    String url;
                    if(svc!=null) url=svc.searchLink(b);
                    else{
                        String web=AppLauncher.webUrl(a);
                        url=web!=null?web+"search?q="+URLEncoder.encode(b,"UTF-8")
                            :"https://www.baidu.com/s?wd="+URLEncoder.encode(a+" "+b,"UTF-8");
                    }
                    start(ctx,new Intent(Intent.ACTION_VIEW,Uri.parse(url)));
                    store.addAudit("本机·应用内搜索",a+" 搜 "+b,"已打开搜索页");
                    return "已在"+a+"里帮你搜「"+b+"」（打开的是"+a+"搜索页；下单付款请主人自己确认）。";
                }
                case "call": {
                    String num=phoneOf(ctx,a);
                    if(num==null){
                        if(!hasPerm(ctx,Manifest.permission.READ_CONTACTS))
                            return "我想给「"+a+"」打电话，但还没拿到通讯录权限，查不到号码。"
                                +"你直接说号码（比如「打电话给138xxxx」），或在系统设置里给小白开通讯录权限。";
                        return "通讯录里没找到「"+a+"」。你说号码我就拨，或者先「添加联系人"+a+" 号码」。";
                    }
                    start(ctx,new Intent(Intent.ACTION_DIAL,Uri.parse("tel:"+num)));
                    store.addAudit("本机·拨号",a,"已打开拨号盘");
                    return "已打开拨号盘："+a+" "+num+"，你点拨号键就打出去（我不直接拨，防误拨）。";
                }
                case "sms": {
                    String num=phoneOf(ctx,a);
                    if(num==null) return "没找到「"+a+"」的号码，短信草稿没法写。你说号码，或先添加联系人。";
                    Intent it=new Intent(Intent.ACTION_SENDTO,Uri.parse("smsto:"+num));
                    if(!b.isEmpty()) it.putExtra("sms_body",b);
                    start(ctx,it);
                    store.addAudit("本机·短信草稿",a,"已打开草稿");
                    return "短信草稿写好了（收件人 "+a+" "+num+(b.isEmpty()?"":"，内容「"+b+"」")
                        +"），你检查一下点发送就行，我不代发。";
                }
                case "contact_search": {
                    if(!hasPerm(ctx,Manifest.permission.READ_CONTACTS))
                        return "还没拿到通讯录权限，查不了联系人。在系统设置→应用→小白→权限里开通讯录，或者直接说号码办事。";
                    StringBuilder sb=new StringBuilder();
                    Cursor c=ctx.getContentResolver().query(
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                                     ContactsContract.CommonDataKinds.Phone.NUMBER},
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME+" LIKE ?",
                        new String[]{"%"+a+"%"},null);
                    if(c!=null){ while(c.moveToNext()&&sb.length()<600)
                        sb.append("· ").append(c.getString(0)).append(" ").append(c.getString(1)).append("\n");
                        c.close(); }
                    return sb.length()==0?"通讯录里没找到「"+a+"」。":"找到这些联系人：\n"+sb;
                }
                case "contact_add": {
                    Intent it=new Intent(Intent.ACTION_INSERT,ContactsContract.Contacts.CONTENT_URI);
                    if(!a.isEmpty()) it.putExtra(ContactsContract.Intents.Insert.NAME,a);
                    if(!b.isEmpty()) it.putExtra(ContactsContract.Intents.Insert.PHONE,b);
                    start(ctx,it);
                    store.addAudit("本机·加联系人",a+" "+b,"已打开新建页");
                    return "已打开新建联系人页"+(a.isEmpty()?"":"（"+a+(b.isEmpty()?"":" "+b)+"已填好）")
                        +"，你点保存就存进通讯录了。";
                }
                case "timer": {
                    int sec=Integer.parseInt(a);
                    Intent it=new Intent(AlarmClock.ACTION_SET_TIMER)
                        .putExtra(AlarmClock.EXTRA_LENGTH,sec)
                        .putExtra(AlarmClock.EXTRA_MESSAGE,"小白计时")
                        .putExtra(AlarmClock.EXTRA_SKIP_UI,false);
                    try{ start(ctx,it); }
                    catch(Exception e){ return "这台手机没找到时钟应用，计时器开不了。可以说「"+(sec/60)+"分钟后提醒我」用提醒代替。"; }
                    store.addAudit("本机·计时器",sec+"秒","已打开");
                    return "计时器开好了："+(sec>=60?(sec/60)+"分钟":sec+"秒")+"，到点系统时钟会响。";
                }
                case "calendar_view": {
                    try{ start(ctx,new Intent(Intent.ACTION_VIEW,
                        Uri.parse("content://com.android.calendar/time"))); }
                    catch(Exception e){ return AppLauncher.open(ctx,"日历"); }
                    return "已打开日历。想加日程就说「加日程：明天9点开会」。";
                }
                case "calendar_add": {
                    Calendar cal=Calendar.getInstance();
                    String title=a;
                    if(a.contains("明天")) cal.add(Calendar.DAY_OF_YEAR,1);
                    else if(a.contains("后天")) cal.add(Calendar.DAY_OF_YEAR,2);
                    Matcher hm=Pattern.compile("(\\d{1,2})[:：点](\\d{1,2})?分?").matcher(a);
                    if(hm.find()){
                        int h=Integer.parseInt(hm.group(1));
                        int min=hm.group(2)==null?(a.contains("半")?30:0):Integer.parseInt(hm.group(2));
                        if((a.contains("下午")||a.contains("晚上"))&&h<12) h+=12;
                        cal.set(Calendar.HOUR_OF_DAY,h); cal.set(Calendar.MINUTE,min);
                        title=a.replace(hm.group(0),"");
                    }
                    title=title.replaceAll("(明天|后天|今天|上午|下午|晚上|早上)","").trim();
                    if(title.isEmpty()) title="日程";
                    Intent it=new Intent(Intent.ACTION_INSERT)
                        .setData(CalendarContract.Events.CONTENT_URI)
                        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,cal.getTimeInMillis())
                        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME,cal.getTimeInMillis()+3600000)
                        .putExtra(CalendarContract.Events.TITLE,title);
                    try{ start(ctx,it); }
                    catch(Exception e){ return "这台手机没找到日历应用，日程加不了。可以说「明天9点提醒我"+title+"」用提醒代替。"; }
                    store.addAudit("本机·加日程",title,"已打开新建页");
                    return "日程新建页打开了：「"+title+"」，时间已填好，你点保存就进日历了。";
                }
                case "torch": {
                    CameraManager cm=(CameraManager)ctx.getSystemService(Context.CAMERA_SERVICE);
                    String cam=null;
                    for(String cid:cm.getCameraIdList()){
                        Boolean flash=cm.getCameraCharacteristics(cid)
                            .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE);
                        if(Boolean.TRUE.equals(flash)){cam=cid;break;}
                    }
                    if(cam==null) return "这台手机没找到闪光灯，手电筒开不了。";
                    cm.setTorchMode(cam,a.equals("on"));
                    store.prefs.edit().putBoolean("torch_on",a.equals("on")).apply();
                    store.addAudit("本机·手电筒",a,"成功");
                    return a.equals("on")?"手电筒打开了。说「关手电筒」就关。":"手电筒关了。";
                }
                case "volume": {
                    AudioManager am=(AudioManager)ctx.getSystemService(Context.AUDIO_SERVICE);
                    int max=am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                    int cur=am.getStreamVolume(AudioManager.STREAM_MUSIC);
                    int target;
                    if(a.equals("up")) target=Math.min(max,cur+Math.max(1,max/10));
                    else if(a.equals("down")) target=Math.max(0,cur-Math.max(1,max/10));
                    else if(a.equals("mute")) target=0;
                    else target=Math.round(max*Math.min(100,Integer.parseInt(a))/100f);
                    am.setStreamVolume(AudioManager.STREAM_MUSIC,target,AudioManager.FLAG_SHOW_UI);
                    store.addAudit("本机·音量",a,"成功");
                    return "媒体音量调到 "+Math.round(target*100f/max)+"% 了。";
                }
                case "brightness": {
                    if(!Settings.System.canWrite(ctx))
                        return "调亮度需要「修改系统设置」权限，我还没拿到。说「去开亮度权限」我带你去开；"
                            +"或者下拉通知栏拖亮度条也行。";
                    int cur=Settings.System.getInt(ctx.getContentResolver(),
                        Settings.System.SCREEN_BRIGHTNESS,128);
                    int target;
                    if(a.equals("up")) target=Math.min(255,cur+40);
                    else if(a.equals("down")) target=Math.max(10,cur-40);
                    else target=Math.round(255*Math.min(100,Integer.parseInt(a))/100f);
                    Settings.System.putInt(ctx.getContentResolver(),
                        Settings.System.SCREEN_BRIGHTNESS_MODE,Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                    Settings.System.putInt(ctx.getContentResolver(),
                        Settings.System.SCREEN_BRIGHTNESS,target);
                    store.addAudit("本机·亮度",a,"成功");
                    return "亮度调到 "+Math.round(target*100f/255)+"% 了（已切手动亮度）。";
                }
                case "panel": {
                    String action;
                    switch(a){
                        case "wifi": action=Settings.ACTION_WIFI_SETTINGS; break;
                        case "bluetooth": action=Settings.ACTION_BLUETOOTH_SETTINGS; break;
                        case "data": action=Settings.ACTION_DATA_ROAMING_SETTINGS; break;
                        case "location": action=Settings.ACTION_LOCATION_SOURCE_SETTINGS; break;
                        case "display": action=Settings.ACTION_DISPLAY_SETTINGS; break;
                        case "sound": action=Settings.ACTION_SOUND_SETTINGS; break;
                        case "battery_settings": action=Settings.ACTION_BATTERY_SAVER_SETTINGS; break;
                        case "apps_settings": action=Settings.ACTION_APPLICATION_SETTINGS; break;
                        case "dnd_settings": action=Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS; break;
                        default: action=Settings.ACTION_SETTINGS;
                    }
                    try{ start(ctx,new Intent(action)); }
                    catch(Exception e){ start(ctx,new Intent(Settings.ACTION_SETTINGS)); }
                    store.addAudit("本机·设置面板",a,"已打开");
                    return "设置页打开了，你在里面开关就行（系统不让我直接替你开关，我带你到门口）。";
                }
                case "dnd": {
                    NotificationManager nm=(NotificationManager)ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                    int f=nm.getCurrentInterruptionFilter();
                    String s=f==NotificationManager.INTERRUPTION_FILTER_ALL?"没开勿扰，通知正常响"
                        :f==NotificationManager.INTERRUPTION_FILTER_NONE?"勿扰开着（全部静音）"
                        :f==NotificationManager.INTERRUPTION_FILTER_PRIORITY?"勿扰开着（只放行优先通知）"
                        :f==NotificationManager.INTERRUPTION_FILTER_ALARMS?"勿扰开着（只放行闹钟）"
                        :"勿扰状态未知";
                    return s+"。想改就说「打开勿扰设置」。";
                }
                case "camera": {
                    Intent it=new Intent(a.equals("video")
                        ?MediaStore.ACTION_VIDEO_CAPTURE:MediaStore.ACTION_IMAGE_CAPTURE);
                    try{ start(ctx,it); }
                    catch(Exception e){ return "相机没打开，这台手机可能没装相机应用。"; }
                    store.addAudit("本机·相机",a,"已打开");
                    return a.equals("video")?"相机打开了，录像模式，你点录制就行。":"相机打开了，你点快门就行。";
                }
                case "gallery": return AppLauncher.open(ctx,"相册");
                case "screenshot": {
                    XiaobaiAccessibilityService svc=XiaobaiAccessibilityService.get();
                    if(svc==null) return "截图需要无障碍服务。说「去开无障碍」开启「小白读屏与操作」后，我就能帮你截图、读屏、滑动。"
                        +"\n[[OPTIONS: 去开无障碍]]";
                    return svc.screenshot();
                }
                case "clipboard": {
                    ClipboardManager cm=(ClipboardManager)ctx.getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("小白",a));
                    store.addAudit("本机·剪贴板","","已复制");
                    return "复制好了，去别的应用长按粘贴就行。";
                }
                case "share": {
                    Intent it=new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT,a);
                    start(ctx,Intent.createChooser(it,"分享到"));
                    store.addAudit("本机·分享","","已打开分享面板");
                    return "分享面板打开了，你选发给谁（我不代发）。";
                }
                case "navigate": {
                    String enc=URLEncoder.encode(a,"UTF-8");
                    try{ start(ctx,new Intent(Intent.ACTION_VIEW,
                        Uri.parse("androidamap://route?sourceApplication=xiaobai&dname="+enc+"&dev=0&t=0"))); }
                    catch(Exception e){
                        try{ start(ctx,new Intent(Intent.ACTION_VIEW,Uri.parse("geo:0,0?q="+enc))); }
                        catch(Exception e2){ start(ctx,new Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://uri.amap.com/search?keyword="+enc))); }
                    }
                    store.addAudit("本机·导航",a,"已打开地图");
                    return "已打开地图导航去「"+a+"」，路线在地图里确认（没装高德会用其他地图/网页）。";
                }
                case "mapsearch": {
                    String enc=URLEncoder.encode(a,"UTF-8");
                    try{ start(ctx,new Intent(Intent.ACTION_VIEW,Uri.parse("geo:0,0?q="+enc))); }
                    catch(Exception e){ start(ctx,new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://uri.amap.com/search?keyword="+enc))); }
                    store.addAudit("本机·地图搜索",a,"已打开");
                    return "已在地图上搜「"+a+"」。想去就说「导航去"+a+"」。";
                }
                case "exchange": return exchange(a);
                case "battery": {
                    Intent bi=ctx.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                    int level=bi==null?-1:bi.getIntExtra(BatteryManager.EXTRA_LEVEL,-1);
                    int scale=bi==null?100:bi.getIntExtra(BatteryManager.EXTRA_SCALE,100);
                    int status=bi==null?0:bi.getIntExtra(BatteryManager.EXTRA_STATUS,0);
                    boolean charging=status==BatteryManager.BATTERY_STATUS_CHARGING
                        ||status==BatteryManager.BATTERY_STATUS_FULL;
                    int pct=level>=0?Math.round(level*100f/scale):-1;
                    return pct<0?"电量读不到。":"现在电量 "+pct+"%"+(charging?"，正在充电。":"，没在充电。");
                }
                case "deviceinfo": {
                    StatFs sf=new StatFs(Environment.getDataDirectory().getPath());
                    long free=sf.getAvailableBytes()/1024/1024/1024;
                    long total=sf.getTotalBytes()/1024/1024/1024;
                    return "这台手机："+Build.MANUFACTURER+" "+Build.MODEL
                        +"，Android "+Build.VERSION.RELEASE
                        +"。存储还剩约 "+free+"GB / 共 "+total+"GB。";
                }
                case "notifications": {
                    if(!XiaobaiNotificationListener.isEnabled(ctx))
                        return "我还没拿到通知使用权，看不到通知。说「去开通知使用权」开启后，我只在本机记通知标题帮你回看，不自动回复。"
                            +"\n[[OPTIONS: 去开通知使用权]]";
                    List<String> notes=store.notificationNotes();
                    if(notes.isEmpty()) return "最近没记到通知。有新通知我会记下标题，你再问我。";
                    StringBuilder sb=new StringBuilder("最近的通知（只记了标题）：\n");
                    for(int i=Math.max(0,notes.size()-10);i<notes.size();i++)
                        sb.append("· ").append(notes.get(i)).append("\n");
                    return sb.toString().trim();
                }
                case "memory_delete": {
                    int n=0;
                    for(Store.MemoryItem mi:new ArrayList<>(store.memories()))
                        if(mi.text.contains(a)){store.deleteMemory(mi.id);n++;}
                    store.addAudit("本机·删记忆",a,"删了"+n+"条");
                    return n>0?"忘掉了，删了 "+n+" 条关于「"+a+"」的记忆。":"记忆里没有关于「"+a+"」的内容。";
                }
                case "speak": return a; // 通话/朗读开关开着时系统TTS会读出来
                case "ui": {
                    XiaobaiAccessibilityService svc=XiaobaiAccessibilityService.get();
                    if(svc==null) return "滑动/点按需要无障碍服务。说「去开无障碍」开启后就能用；付款/登录/验证码我永远不点。"
                        +"\n[[OPTIONS: 去开无障碍]]";
                    if(a.equals("scroll_down")) return svc.scroll(true);
                    if(a.equals("scroll_up")) return svc.scroll(false);
                    return svc.clickText(b);
                }
            }
        }catch(Exception e){
            store.addAudit("本机工具",id,"失败 "+e.getMessage());
            return "这件事本机没办成（"+e.getMessage()+"）。换个说法再试，或者说「自检」看看缺什么权限。";
        }
        return null;
    }

    private static String exchange(String arg){
        String[] p=arg.split("\\|");
        Map<String,String> cur=new HashMap<>();
        cur.put("美元","USD");cur.put("美金","USD");cur.put("欧元","EUR");cur.put("英镑","GBP");
        cur.put("日元","JPY");cur.put("港币","HKD");cur.put("韩元","KRW");
        cur.put("人民币","CNY");cur.put("块钱","CNY");cur.put("块","CNY");
        String from=cur.get(p[1]),to=cur.get(p[2]);
        if(from==null||to==null) return "这个币种我暂时换不了。";
        if(from.equals(to)) return p[0]+p[1]+"就是"+p[0]+p[2]+"。";
        HttpURLConnection conn=null;
        try{
            URL url=new URL("https://api.frankfurter.app/latest?amount="+p[0]+"&from="+from+"&to="+to);
            conn=(HttpURLConnection)url.openConnection();
            conn.setConnectTimeout(6000); conn.setReadTimeout(6000);
            BufferedReader br=new BufferedReader(new InputStreamReader(conn.getInputStream(),"UTF-8"));
            StringBuilder sb=new StringBuilder(); String line;
            while((line=br.readLine())!=null) sb.append(line);
            org.json.JSONObject o=new org.json.JSONObject(sb.toString());
            double v=o.getJSONObject("rates").getDouble(to);
            return p[0]+p[1]+" ≈ "+String.format(Locale.CHINA,"%.2f",v)+p[2]
                +"（免费汇率接口实时查的，不用模型；实际兑换以银行为准）。";
        }catch(Exception e){
            return "汇率要联网查，现在没查到（可能没网）。连上网再问我，不用配模型也能查。";
        }finally{ if(conn!=null) conn.disconnect(); }
    }

    /** 本机能力自检：可用/缺权限/需模型，诚实标注，一键跳授权。 */
    public static String selfCheck(Context ctx,Store store){
        boolean contacts=hasPerm(ctx,Manifest.permission.READ_CONTACTS);
        boolean calendar=hasPerm(ctx,Manifest.permission.READ_CALENDAR);
        boolean mic=hasPerm(ctx,Manifest.permission.RECORD_AUDIO);
        boolean a11y=XiaobaiAccessibilityService.isEnabled(ctx);
        boolean notif=XiaobaiNotificationListener.isEnabled(ctx);
        boolean write=Settings.System.canWrite(ctx);
        boolean net=false;
        try{
            ConnectivityManager cm=(ConnectivityManager)ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo ni=cm.getActiveNetworkInfo();
            net=ni!=null&&ni.isConnected();
        }catch(Exception ignored){}
        boolean model=store.hasUsableModel();
        StringBuilder sb=new StringBuilder();
        sb.append("本机能力自检（没配模型、没网也能干的都在这儿）：\n");
        sb.append("✅ 直接能干：打开应用/列应用/应用内搜索、拨号盘、短信草稿、加联系人、闹钟/提醒/计时器、加日程、")
          .append("手电筒、音量、设置面板、勿扰状态、相机/相册、笔记/任务/记忆增删查、剪贴板、分享、")
          .append("导航/地图搜索、时间日期、计算/单位换算、电量/设备信息、本机合成视频、系统朗读。\n");
        sb.append(contacts?"✅ 通讯录：已授权，查联系人/按名字打电话发短信可用。\n"
            :"⚠️ 通讯录：没授权，查联系人/按名字拨号用不了（说号码照样能拨）。去系统设置→应用→小白→权限开通讯录。\n");
        sb.append(calendar?"✅ 日历：已授权。\n":"⚠️ 日历：没授权读日历，但加日程走系统新建页不用授权。\n");
        sb.append(mic?"✅ 麦克风：已授权，语音对话可用（华为/卓易通无谷歌语音时走已配的云端识别，没配就打字）。\n"
            :"⚠️ 麦克风：没授权，语音用不了，打字照常。\n");
        sb.append(a11y?"✅ 无障碍：已开启，读屏/滑动/点文字/截图可用（付款登录验证码永不点）。\n"
            :"⚠️ 无障碍：没开启，读屏/滑动/点文字/截图用不了。点下面去开。\n");
        sb.append(notif?"✅ 通知查看：已授权。\n":"⚠️ 通知查看：没授权，看不到通知标题。点下面去开。\n");
        sb.append(write?"✅ 亮度：可调。\n":"⚠️ 亮度：缺「修改系统设置」权限。点下面去开。\n");
        sb.append(net?"✅ 网络：已连接，天气/搜索/汇率/打开网页不用模型也能查。\n"
            :"⚠️ 网络：没连上，天气给缓存、搜索汇率暂时查不了；其余本机功能照常。\n");
        sb.append(model?"✅ 大模型：已配置，深度聊天/写作/生图等可用。\n"
            :"ℹ️ 大模型：还没配。上面本机活儿照干；深度聊天、写长文、云端生图视频才需要配免费 Key。\n");
        sb.append("[[OPTIONS: 去开无障碍 | 去开通知使用权 | 去开亮度权限 | 去配置模型]]");
        store.addAudit("本机·自检","","完成");
        return sb.toString();
    }
}

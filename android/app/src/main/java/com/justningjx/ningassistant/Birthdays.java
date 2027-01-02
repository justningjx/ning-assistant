package com.justningjx.ningassistant;

import android.Manifest;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.CalendarContract;
import android.provider.ContactsContract;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v0.6.9 生日本机功能（大哥要求，全本机不走云端）：
 * - 记住主人生日（聊天说「我的生日是X月X日」），当天主动问候（通知+打开App时）。
 * - 记住家人朋友生日（「记住妈妈生日是X月X日」），提前一天提醒主人。
 * - 读手机日历/联系人生日（权限按需申请，用户在设置→本机小脑里点授权才申请），提前一天提醒。
 * 每日 9 点检查一次（BirthdayReceiver），同一天不重复提醒。
 */
public class Birthdays {
    public static class Item { public String name; public int month, day; }

    /** 聊天里记生日，命中返回回复。 */
    public static String tryRemember(Store store,String s){
        Matcher m=Pattern.compile("我的生日是\\s*(\\d{1,2})月(\\d{1,2})[日号]").matcher(s);
        if(m.find()){
            store.prefs.edit().putInt("my_birthday_m",Integer.parseInt(m.group(1)))
                .putInt("my_birthday_d",Integer.parseInt(m.group(2))).apply();
            return "记住啦大哥，你的生日是"+m.group(1)+"月"+m.group(2)+"日。那天我一早就来给你庆生。";
        }
        m=Pattern.compile("(?:记住)?(.{1,8}?)的?生日是\\s*(\\d{1,2})月(\\d{1,2})[日号]").matcher(s);
        if(m.find() && !m.group(1).contains("我")){
            String name=m.group(1).replace("记住","").trim();
            if(name.isEmpty()) return null;
            String all=store.prefs.getString("birthdays","");
            String entry=name+"|"+m.group(2)+"|"+m.group(3);
            if(!all.contains(entry))
                store.prefs.edit().putString("birthdays",all.isEmpty()?entry:all+";"+entry).apply();
            return "记住了，"+name+"生日是"+m.group(2)+"月"+m.group(3)+"日，我提前一天提醒你。";
        }
        if(s.matches(".*(我的生日|我生日).*")){
            int mm=store.prefs.getInt("my_birthday_m",0), dd=store.prefs.getInt("my_birthday_d",0);
            if(mm>0) return "大哥你的生日是"+mm+"月"+dd+"日，我记着呢。";
            return "大哥还没告诉我你的生日呢，说一句「我的生日是X月X日」我就记住。";
        }
        if(s.matches(".*(谁.*生日|生日列表|都有哪些生日).*")){
            List<Item> items=saved(store);
            if(items.isEmpty()) return "还没记过谁的生日。说「记住妈妈生日是X月X日」，或者去设置→本机小脑授权读日历/联系人，我自动提前一天提醒。";
            StringBuilder sb=new StringBuilder("我记着的生日：");
            for(Item i:items) sb.append("\n- ").append(i.name).append(" ").append(i.month).append("月").append(i.day).append("日");
            return sb.toString();
        }
        return null;
    }
    static List<Item> saved(Store store){
        List<Item> out=new ArrayList<>();
        String all=store.prefs.getString("birthdays","");
        for(String e:all.split(";")){
            String[] p=e.split("\\|");
            if(p.length==3){ Item i=new Item(); i.name=p[0];
                i.month=Integer.parseInt(p[1]); i.day=Integer.parseInt(p[2]); out.add(i); }
        }
        return out;
    }

    /** 每日检查：主人今天生日→问候；家人朋友/日历/联系人明天生日→提前一天提醒。同日去重。 */
    public static void check(Context ctx){
        Store store=new Store(ctx);
        Calendar now=Calendar.getInstance();
        String todayKey=now.get(Calendar.YEAR)+"-"+now.get(Calendar.DAY_OF_YEAR);
        if(todayKey.equals(store.prefs.getString("birthday_checked",""))) return;
        store.prefs.edit().putString("birthday_checked",todayKey).apply();
        int m=now.get(Calendar.MONTH)+1, d=now.get(Calendar.DAY_OF_MONTH);
        if(store.prefs.getInt("my_birthday_m",0)==m && store.prefs.getInt("my_birthday_d",0)==d)
            ReminderReceiver.remind(ctx,"主人，生日快乐！",
                "今天是主人的生日，小白祝你身体健康、心想事成、越来越顺！");
        Calendar tmr=(Calendar)now.clone(); tmr.add(Calendar.DAY_OF_YEAR,1);
        int tm=tmr.get(Calendar.MONTH)+1, td=tmr.get(Calendar.DAY_OF_MONTH);
        List<String> names=new ArrayList<>();
        for(Item i:saved(store)) if(i.month==tm&&i.day==td) names.add(i.name);
        names.addAll(fromContacts(ctx,tm,td));
        names.addAll(fromCalendar(ctx,tmr));
        // 去重
        List<String> uniq=new ArrayList<>();
        for(String n:names) if(!uniq.contains(n)) uniq.add(n);
        if(!uniq.isEmpty())
            ReminderReceiver.remind(ctx,"明天有人过生日",
                "主人，明天是"+String.join("、",uniq)+"的生日，记得提前准备祝福或礼物哦。");
    }

    static List<String> fromContacts(Context ctx,int month,int day){
        List<String> out=new ArrayList<>();
        if(ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS)!=PackageManager.PERMISSION_GRANTED)
            return out;
        try{
            Uri uri=ContactsContract.Data.CONTENT_URI;
            String[] proj={ContactsContract.CommonDataKinds.Event.DISPLAY_NAME,
                           ContactsContract.CommonDataKinds.Event.START_DATE};
            String sel=ContactsContract.Data.MIMETYPE+"=? AND "
                +ContactsContract.CommonDataKinds.Event.TYPE+"=?";
            String[] args={ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE,
                String.valueOf(ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY)};
            Cursor c=ctx.getContentResolver().query(uri,proj,sel,args,null);
            if(c!=null){
                while(c.moveToNext()){
                    String date=c.getString(1); // yyyy-MM-dd 或 --MM-dd
                    if(date==null) continue;
                    Matcher mm=Pattern.compile("(\\d{1,2})-(\\d{1,2})$").matcher(date.trim());
                    if(mm.find() && Integer.parseInt(mm.group(1))==month
                            && Integer.parseInt(mm.group(2))==day){
                        String name=c.getString(0);
                        if(name!=null) out.add(name);
                    }
                }
                c.close();
            }
        }catch(Exception ignored){}
        return out;
    }
    static List<String> fromCalendar(Context ctx,Calendar day){
        List<String> out=new ArrayList<>();
        if(ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR)!=PackageManager.PERMISSION_GRANTED)
            return out;
        try{
            Calendar start=(Calendar)day.clone();
            start.set(Calendar.HOUR_OF_DAY,0); start.set(Calendar.MINUTE,0); start.set(Calendar.SECOND,0);
            Uri.Builder b=CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(b,start.getTimeInMillis());
            android.content.ContentUris.appendId(b,start.getTimeInMillis()+86400000L);
            Cursor c=ctx.getContentResolver().query(b.build(),
                new String[]{CalendarContract.Instances.TITLE},null,null,null);
            if(c!=null){
                while(c.moveToNext()){
                    String title=c.getString(0);
                    if(title!=null && title.contains("生日"))
                        out.add(title.replaceAll("的?生日.*$","").trim());
                }
                c.close();
            }
        }catch(Exception ignored){}
        return out;
    }

    /** 每天 9 点检查（开机/打开App 时补排）。 */
    public static void scheduleDaily(Context ctx){
        AlarmManager am=(AlarmManager)ctx.getSystemService(Context.ALARM_SERVICE);
        Intent i=new Intent(ctx,BirthdayReceiver.class);
        PendingIntent pi=PendingIntent.getBroadcast(ctx,4242,i,
            PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Calendar c=Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY,9); c.set(Calendar.MINUTE,0); c.set(Calendar.SECOND,0);
        if(c.getTimeInMillis()<=System.currentTimeMillis()) c.add(Calendar.DAY_OF_YEAR,1);
        try{
            if(Build.VERSION.SDK_INT>=23) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,c.getTimeInMillis(),pi);
            else am.set(AlarmManager.RTC_WAKEUP,c.getTimeInMillis(),pi);
        }catch(Exception e){ am.set(AlarmManager.RTC_WAKEUP,c.getTimeInMillis(),pi); }
    }
}

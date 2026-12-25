package com.justningjx.ningassistant;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** 晨间简报：定时用默认伙伴生成简报并推送通知，同时排好明天的。 */
public class BriefingReceiver extends BroadcastReceiver {
    @Override public void onReceive(final Context ctx, Intent intent){
        scheduleNext(ctx);
        final PendingResult pending = goAsync();
        new Thread(new Runnable(){ public void run(){
            try{
                String text = generate(ctx);
                Store store = new Store(ctx);
                store.prefs.edit().putString("last_briefing", text)
                    .putLong("last_briefing_ts", System.currentTimeMillis()).apply();
                store.addFeed("🌅", "晨间简报", text);
                String snippet = text.length()>120 ? text.substring(0,120)+"…" : text;
                ReminderReceiver.notify(ctx, "🌅 晨间简报", snippet);
            }catch(Exception e){
                ReminderReceiver.notify(ctx, "🌅 晨间简报", "生成失败："+e.getMessage()+"。打开 App 可手动生成。");
            }finally{ pending.finish(); }
        }}).start();
    }
    public static String generate(Context ctx) throws Exception {
        Store store = new Store(ctx);
        List<Providers.Partner> partners = store.loadPartners();
        Providers.Partner p = store.defaultPartner(partners);
        String topics = store.prefs.getString("briefing_topics","AI、世界政治、军事、经济、教育");
        String city = store.prefs.getString("briefing_city","章丘");
        String weather = "";
        try{ weather = Tools.weather(city); }catch(Exception ignored){}
        List<String[]> history = new ArrayList<>();
        history.add(new String[]{"user",
            "请生成今天的晨间简报，中文，简洁分条。关注领域："+topics+"。"
            +(weather.isEmpty()?"":"本地天气（"+city+"）："+weather+"。")
            +"结构：🌤 天气一句话；📰 你关注的领域各一条要点（没有实时新闻源时，基于常识给出今日值得关注的方向，并注明是建议关注而非实时新闻）；"
            +"🎯 结合我的目标给一句今日建议。不要编造具体新闻事件和数据。"});
        String out = ChatClient.chat(store, p, history, null, null);
        return Tools.stripProtocol(out);
    }
    public static void scheduleNext(Context ctx){
        Store store = new Store(ctx);
        if(!store.prefs.getBoolean("briefing_enabled", false)) return;
        int hour = store.prefs.getInt("briefing_hour", 8);
        int minute = store.prefs.getInt("briefing_minute", 0);
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, hour); cal.set(Calendar.MINUTE, minute);
        cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0);
        if(cal.getTimeInMillis() <= System.currentTimeMillis()) cal.add(Calendar.DAY_OF_YEAR, 1);
        AlarmManager am = (AlarmManager)ctx.getSystemService(Context.ALARM_SERVICE);
        Intent i = new Intent(ctx, BriefingReceiver.class);
        PendingIntent pi = PendingIntent.getBroadcast(ctx, 42, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try{
            if(Build.VERSION.SDK_INT>=23) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), pi);
            else am.set(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), pi);
        }catch(Exception e){ am.set(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), pi); }
    }
    public static void cancel(Context ctx){
        AlarmManager am = (AlarmManager)ctx.getSystemService(Context.ALARM_SERVICE);
        Intent i = new Intent(ctx, BriefingReceiver.class);
        PendingIntent pi = PendingIntent.getBroadcast(ctx, 42, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(pi);
    }
}

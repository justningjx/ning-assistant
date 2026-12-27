package com.justningjx.ningassistant;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import java.util.Calendar;

/**
 * v0.7.18 例行任务 / 定时例行（借鉴 nanoMuse 后台持续工作 + Rakazo routines 的思路，原创实现）。
 * 用 AlarmManager 每天定时触发（不用 WorkManager，零依赖、手动打包防呆不变）：
 * 到点发通知 + 写进「动态」+ 审计日志，并自动排好明天。重启后由 BootReceiver 恢复。
 * 例行动作：remind=纯提醒；briefing=生成简报；checklist=提醒看任务清单。
 */
public class RoutineReceiver extends BroadcastReceiver {
    @Override public void onReceive(final Context ctx, Intent intent){
        final String id = intent.getStringExtra("routine_id");
        final Store store = new Store(ctx);
        Store.Routine found = null;
        for(Store.Routine r:store.routines()) if(r.id.equals(id)) found = r;
        if(found==null || !found.enabled) return;
        final Store.Routine routine = found;
        schedule(ctx, routine); // 先排明天，保证持续工作不断
        store.addAudit("例行任务", routine.title, "到点执行（"+routine.action+"）");
        if("briefing".equals(routine.action)){
            final PendingResult pending = goAsync();
            new Thread(new Runnable(){ public void run(){
                try{
                    String text = BriefingReceiver.generate(ctx);
                    store.addFeed("", routine.title, text);
                    ReminderReceiver.notify(ctx, routine.title,
                        text.length()>120?text.substring(0,120)+"…":text);
                }catch(Exception e){
                    ReminderReceiver.notify(ctx, routine.title, "简报生成失败，打开小白可手动生成。");
                }finally{ pending.finish(); }
            }}).start();
        } else if("checklist".equals(routine.action)){
            int open = 0; StringBuilder sb = new StringBuilder();
            for(Store.TaskItem t:store.tasks()) if(!"done".equals(t.status)){
                open++; if(sb.length()<200) sb.append("\n· ").append(t.title);
            }
            String body = open==0 ? "任务清单是空的，今天轻松。" : "还有 "+open+" 件没做完："+sb;
            store.addFeed("", routine.title, body);
            ReminderReceiver.notify(ctx, routine.title, body);
        } else {
            store.addFeed("", routine.title, "例行提醒到点啦。");
            ReminderReceiver.notify(ctx, routine.title, "例行提醒到点啦。");
        }
    }

    public static void schedule(Context ctx, Store.Routine r){
        if(!r.enabled){ cancel(ctx, r); return; }
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, r.hour); cal.set(Calendar.MINUTE, r.minute);
        cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0);
        if(cal.getTimeInMillis() <= System.currentTimeMillis()) cal.add(Calendar.DAY_OF_YEAR, 1);
        AlarmManager am = (AlarmManager)ctx.getSystemService(Context.ALARM_SERVICE);
        try{
            if(Build.VERSION.SDK_INT>=23)
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), pending(ctx, r));
            else am.set(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), pending(ctx, r));
        }catch(Exception e){
            try{ am.set(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), pending(ctx, r)); }
            catch(Exception ignored){}
        }
    }
    public static void cancel(Context ctx, Store.Routine r){
        try{
            AlarmManager am = (AlarmManager)ctx.getSystemService(Context.ALARM_SERVICE);
            am.cancel(pending(ctx, r));
        }catch(Exception ignored){}
    }
    public static void scheduleAll(Context ctx){
        for(Store.Routine r:new Store(ctx).routines()) schedule(ctx, r);
    }
    private static PendingIntent pending(Context ctx, Store.Routine r){
        Intent i = new Intent(ctx, RoutineReceiver.class);
        i.putExtra("routine_id", r.id);
        return PendingIntent.getBroadcast(ctx, 7000 + Math.abs(r.id.hashCode()%2000), i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}

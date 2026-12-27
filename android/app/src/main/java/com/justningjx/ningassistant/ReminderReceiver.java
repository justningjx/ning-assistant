package com.justningjx.ningassistant;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent intent){
        String title = intent.getStringExtra("title");
        String text = intent.getStringExtra("text");
        notify(ctx, title==null?"小白提醒":title, text==null?"":text);
    }
    public static void notify(Context ctx, String title, String text){
        NotificationManager nm = (NotificationManager)ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        // v0.7.18 通知后台兜底：没通知权限/被系统拦截（华为/卓易通常见）时写进「动态」，不丢提醒
        try{
            if(nm==null || !nm.areNotificationsEnabled()){
                new Store(ctx).addFeed("", title, text);
                if(nm==null) return;
            }
        }catch(Exception ignored){}
        String channel = "ning";
        if(Build.VERSION.SDK_INT>=26){
            NotificationChannel ch = new NotificationChannel(channel,"小白提醒",NotificationManager.IMPORTANCE_DEFAULT);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(ctx, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(ctx, 7, open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        android.app.Notification.Builder b = Build.VERSION.SDK_INT>=26
            ? new android.app.Notification.Builder(ctx, channel)
            : new android.app.Notification.Builder(ctx);
        b.setSmallIcon(android.R.drawable.ic_dialog_info)
         .setContentTitle(title)
         .setContentText(text)
         .setStyle(new android.app.Notification.BigTextStyle().bigText(text))
         .setContentIntent(pi)
         .setAutoCancel(true);
        nm.notify((int)(System.currentTimeMillis()%100000), b.build());
    }
}

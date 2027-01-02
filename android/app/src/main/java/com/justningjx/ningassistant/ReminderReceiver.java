package com.justningjx.ningassistant;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * v0.7.44 主人定版：小白所有提醒都在主聊天里提醒，不在下方蹦 Toast 文字。
 * 提醒先写入主聊天会话（小白消息）；App 前台时即时刷新主聊天、不弹系统通知；
 * App 后台/关闭时保留系统通知栏提醒，点开落主聊天且消息已在主聊天里。
 */
public class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent intent){
        String title = intent.getStringExtra("title");
        String text = intent.getStringExtra("text");
        remind(ctx, title==null?"小白提醒":title, text==null?"":text);
    }
    /** 兼容旧调用：等同 remind。 */
    public static void notify(Context ctx, String title, String text){ remind(ctx,title,text); }
    public static void remind(Context ctx, String title, String text){
        String chat=(title==null||title.trim().isEmpty())?text
            :(text==null||text.trim().isEmpty()?title:title+"\n"+text);
        remind(ctx,title,text,chat);
    }
    /** notifText=通知栏摘要；chatText=主聊天里的小白消息全文（可带 [[UPDATE:版本]] 去更新按钮）。 */
    public static void remind(Context ctx, String title, String notifText, String chatText){
        try{ new Store(ctx).addMainChatMessage(chatText); }catch(Exception ignored){}
        MainActivity.onReminderPosted(chatText);
        if(MainActivity.isAppForeground()) return; // 前台只进主聊天，不蹦字、不弹通知
        NotificationManager nm = (NotificationManager)ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if(nm==null || !nm.areNotificationsEnabled()) return; // 没通知权限也不丢：已在主聊天
        String channel = "ning";
        if(Build.VERSION.SDK_INT>=26){
            NotificationChannel ch = new NotificationChannel(channel,"小白提醒",NotificationManager.IMPORTANCE_DEFAULT);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(ctx, MainActivity.class);
        open.putExtra("open_main_chat", true);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(ctx, 7, open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String body=notifText==null?"":notifText.replaceAll("\\[\\[UPDATE:[^\\]]+\\]\\]","").trim();
        android.app.Notification.Builder b = Build.VERSION.SDK_INT>=26
            ? new android.app.Notification.Builder(ctx, channel)
            : new android.app.Notification.Builder(ctx);
        b.setSmallIcon(android.R.drawable.ic_dialog_info)
         .setContentTitle(title)
         .setContentText(body)
         .setStyle(new android.app.Notification.BigTextStyle().bigText(body))
         .setContentIntent(pi)
         .setAutoCancel(true);
        nm.notify((int)(System.currentTimeMillis()%100000), b.build());
    }
}

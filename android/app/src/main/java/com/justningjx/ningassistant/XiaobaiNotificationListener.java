package com.justningjx.ningassistant;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * v0.7.18 通知监听骨架（借鉴 PokeClaw 通知监听的思路，原创实现）。
 * 必须由主人在系统设置里手动授权「通知使用权」才会运行。
 * 只在本机记下最近通知的来源 App + 标题（截断），供主人回看/小白汇报；
 * 不自动回复、不点通知里的按钮、不上传。主人可在小白管家里关掉记录。
 */
public class XiaobaiNotificationListener extends NotificationListenerService {
    @Override public void onNotificationPosted(StatusBarNotification sbn){
        try{
            Store store = new Store(this);
            if(!store.prefs.getBoolean("notif_listen_on", true)) return;
            if(sbn==null || getPackageName().equals(sbn.getPackageName())) return;
            Bundle ex = sbn.getNotification()==null?null:sbn.getNotification().extras;
            String title = ex==null?"":String.valueOf(ex.getCharSequence(Notification.EXTRA_TITLE,""));
            String app = sbn.getPackageName();
            try{
                CharSequence lab = getPackageManager().getApplicationLabel(
                    getPackageManager().getApplicationInfo(app, 0));
                if(lab!=null) app = lab.toString();
            }catch(Exception ignored){}
            if(title.length()>60) title = title.substring(0,60)+"…";
            store.addNotificationNote(app, title);
        }catch(Exception ignored){}
    }
    @Override public void onNotificationRemoved(StatusBarNotification sbn){}

    public static boolean isEnabled(Context ctx){
        try{
            String enabled = Settings.Secure.getString(ctx.getContentResolver(),
                "enabled_notification_listeners");
            if(enabled==null) return false;
            String me = new ComponentName(ctx, XiaobaiNotificationListener.class).flattenToString();
            return enabled.contains(me) || enabled.contains(ctx.getPackageName());
        }catch(Exception e){ return false; }
    }
    public static void openSettings(Context ctx){
        String[] actions={"android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS",
            android.provider.Settings.ACTION_SETTINGS};
        for(String a:actions){
            try{ ctx.startActivity(new android.content.Intent(a)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); return; }
            catch(Exception ignored){}
        }
    }
}

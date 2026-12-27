package com.justningjx.ningassistant;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** v0.7.18 开机恢复：例行任务/晨间简报/生日检查在重启后自动续上（后台持续工作）。 */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent intent){
        try{ RoutineReceiver.scheduleAll(ctx); }catch(Exception ignored){}
        try{ BriefingReceiver.scheduleNext(ctx); }catch(Exception ignored){}
        try{ Birthdays.scheduleDaily(ctx); }catch(Exception ignored){}
    }
}

package com.justningjx.ningassistant;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 每日生日检查：主人当天问候，家人朋友提前一天提醒，全本机。 */
public class BirthdayReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent intent){
        Birthdays.check(ctx);
        Birthdays.scheduleDaily(ctx);
    }
}

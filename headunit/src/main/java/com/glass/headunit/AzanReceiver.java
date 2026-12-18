package com.glass.headunit;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** The azan alarm rings here: play it, then set the next one. Boot, update and clock changes only set the alarm again. */
public class AzanReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context ctx, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (AzanAlarm.ACTION_FIRE.equals(action)) {
            String prayer = intent.getStringExtra(AzanAlarm.EXTRA_PRAYER);
            long at = intent.getLongExtra(AzanAlarm.EXTRA_AT, System.currentTimeMillis());
            Spike.log("azan: alarm for " + prayer);
            AzanService.start(ctx, prayer == null ? "" : prayer, at, false);
        }
        AzanAlarm.schedule(ctx);
    }
}

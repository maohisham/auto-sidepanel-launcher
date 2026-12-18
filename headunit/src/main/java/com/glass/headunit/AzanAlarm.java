package com.glass.headunit;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import java.util.Calendar;

/**
 * Sets the one alarm for the next azan, from the saved prayer times, so it rings with the panel closed. It is a clock
 * alarm (no extra permission), set again after every azan, boot, update, clock change, new prayer times and settings change.
 */
final class AzanAlarm {

    static final String ACTION_FIRE = "com.glass.headunit.AZAN_FIRE";
    static final String EXTRA_PRAYER = "prayer", EXTRA_AT = "at";

    private AzanAlarm() { }

    /** The next switched-on azan from the saved prayer times, or null. */
    static AzanSchedule.Next next(Context ctx) {
        Settings s = Settings.of(ctx);
        Prayer.Data d = Cache.loadPrayer(ctx);
        if (!s.azan() || d == null) return null;
        return AzanSchedule.next(d.times, s::azanPrayer, System.currentTimeMillis());
    }

    static void schedule(Context ctx) {
        Context c = ctx.getApplicationContext();
        try {
            AlarmManager am = c.getSystemService(AlarmManager.class);
            PendingIntent op = PendingIntent.getBroadcast(c, 4202, new Intent(c, AzanReceiver.class).setAction(ACTION_FIRE),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            AzanSchedule.Next n = next(c);
            if (n == null) { am.cancel(op); Spike.log("azan: nothing to schedule"); return; }
            Intent fire = new Intent(c, AzanReceiver.class).setAction(ACTION_FIRE).putExtra(EXTRA_PRAYER, n.name).putExtra(EXTRA_AT, n.ms);
            PendingIntent withExtras = PendingIntent.getBroadcast(c, 4202, fire, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            PendingIntent show = PendingIntent.getActivity(c, 4203, new Intent(c, PanelActivity.class), PendingIntent.FLAG_IMMUTABLE);
            am.setAlarmClock(new AlarmManager.AlarmClockInfo(n.ms, show), withExtras);
            Spike.log("azan: next " + n.name + " at " + new java.text.SimpleDateFormat("EEE HH:mm", java.util.Locale.US).format(new java.util.Date(n.ms)));
        } catch (RuntimeException e) { Spike.log("azan: could not set the alarm (" + e.getClass().getSimpleName() + ")"); }
    }

    /** One line for Settings: "Next azan: Asar 4:21 pm", or why there is none. */
    static String statusLine(Context ctx) {
        Settings s = Settings.of(ctx);
        if (!s.azan()) return "Azan is off.";
        if (Cache.loadPrayer(ctx) == null) return "Waiting for prayer times: open the panel once.";
        AzanSchedule.Next n = next(ctx);
        if (n == null) return "No prayer is switched on.";
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(n.ms);
        return "Next azan: " + n.name + " " + Prayer.to12(String.format(java.util.Locale.US, "%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)));
    }
}

package com.glass.headunit;

import android.Manifest;
import android.app.Notification;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.StatusBarNotification;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;

/**
 * Watches for an incoming call so the panel can show a heads-up card. It only LOOKS: it never becomes the dialer, never
 * answers or rejects, and never reads call logs or contacts. Three sources, any of which may or may not work on a unit:
 * the telephony call state, the Bluetooth hands-free link's call event (best effort, read by reflection), and the
 * call notification (which also carries the caller's name). Off by default (Settings > Setup). UNTESTED on the units.
 */
final class CallWatch {
    private CallWatch() { }

    interface Listener { void onCallChanged(boolean showing, String name); }

    static final CallHeadsUp STATE = new CallHeadsUp();
    private static final String HFP_CALL_CHANGED = "android.bluetooth.headsetclient.profile.action.AG_CALL_CHANGED";
    private static final String HFP_EXTRA_CALL = "android.bluetooth.headsetclient.extra.CALL";
    private static final Handler main = new Handler(Looper.getMainLooper());

    private static Listener listener;
    private static Context app;
    private static TelephonyManager tm;
    private static TelephonyCallback telCallback;
    private static boolean registered;
    private static volatile boolean on;

    private static final BroadcastReceiver hfp = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            try {
                Object call = i.getParcelableExtra(HFP_EXTRA_CALL);
                if (call == null) return;
                int state = (Integer) call.getClass().getMethod("getState").invoke(call);
                if (state == 4 || state == 5) {   // incoming, or a second call waiting
                    String who = null;
                    try { who = (String) call.getClass().getMethod("getNumber").invoke(call); } catch (Throwable ignored) { }
                    ring("hands-free link", who);
                } else if (state == 0 || state == 7) {   // active (answered) or terminated
                    stop("hands-free link");
                }
            } catch (Throwable t) {
                Spike.log("call: hands-free event not readable (" + t.getClass().getSimpleName() + ")");
            }
        }
    };

    private static final class CallCb extends TelephonyCallback implements TelephonyCallback.CallStateListener {
        @Override public void onCallStateChanged(int state) {
            if (state == TelephonyManager.CALL_STATE_RINGING) ring("call state", null);
            else stop("call state");
        }
    }

    static void start(Context c, Listener l) {
        app = c.getApplicationContext();
        listener = l;
        on = Settings.of(app).callCard();
        if (!on || registered) return;
        registered = true;
        try {
            IntentFilter f = new IntentFilter(HFP_CALL_CHANGED);
            if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(hfp, f, Context.RECEIVER_EXPORTED);
            else app.registerReceiver(hfp, f);
        } catch (RuntimeException e) { Spike.log("call: cannot listen for hands-free events (" + e.getClass().getSimpleName() + ")"); }
        if (app.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
            try {
                tm = (TelephonyManager) app.getSystemService(Context.TELEPHONY_SERVICE);
                telCallback = new CallCb();
                tm.registerTelephonyCallback(app.getMainExecutor(), telCallback);
            } catch (RuntimeException e) { telCallback = null; Spike.log("call: call state not observable (" + e.getClass().getSimpleName() + ")"); }
        } else Spike.log("call: phone-state permission missing, relying on the hands-free link and notification");
        Spike.log("call: watching for incoming calls");
    }

    static void stop() {
        if (!registered) return;
        registered = false;
        try { app.unregisterReceiver(hfp); } catch (RuntimeException ignored) { }
        if (tm != null && telCallback != null) { try { tm.unregisterTelephonyCallback(telCallback); } catch (RuntimeException ignored) { } }
        telCallback = null;
        listener = null;
        STATE.stop();
    }

    /** From the notification listener: a call notification posted. The caller's name is the notification's title; it is kept in memory only, never logged. */
    static void notificationPosted(StatusBarNotification sbn, Context ctx) {
        if (!on && !Settings.of(ctx).callCard()) return;
        if (sbn == null || ctx.getPackageName().equals(sbn.getPackageName())) return;
        try {
            Notification n = sbn.getNotification();
            if (!Notification.CATEGORY_CALL.equals(n.category)) return;
            CharSequence title = n.extras == null ? null : n.extras.getCharSequence(Notification.EXTRA_TITLE);
            int type = n.extras == null ? 0 : n.extras.getInt(Notification.EXTRA_CALL_TYPE, 0);
            String who = title == null ? null : title.toString();
            if (type == Notification.CallStyle.CALL_TYPE_INCOMING) ring("call notification", who);
            else main.post(() -> { if (STATE.nameOnly(who, System.currentTimeMillis())) tell(); });
        } catch (RuntimeException e) { Spike.log("call: notification not readable (" + e.getClass().getSimpleName() + ")"); }
    }

    static void notificationRemoved(StatusBarNotification sbn) {
        if (sbn == null || !on || !STATE.visible(System.currentTimeMillis())) return;
        try { if (Notification.CATEGORY_CALL.equals(sbn.getNotification().category)) stop("call notification"); } catch (RuntimeException ignored) { }
    }

    private static void ring(String source, String who) {
        main.post(() -> {
            if (!on) return;
            long now = System.currentTimeMillis();
            boolean was = STATE.visible(now);
            if (STATE.ring(who, now)) {
                if (!was) Spike.log("call: ringing (seen by " + source + ", caller name " + (STATE.name().isEmpty() ? "unknown" : "known") + ")");
                tell();
            }
        });
    }

    private static void stop(String source) {
        main.post(() -> { if (STATE.stop()) { Spike.log("call: stopped (seen by " + source + ")"); tell(); } });
    }

    private static void tell() {
        Listener l = listener;
        if (l != null) l.onCallChanged(STATE.visible(System.currentTimeMillis()), STATE.name());
    }
}

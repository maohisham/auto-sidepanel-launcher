package com.glass.headunit;

import android.content.Context;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

/**
 * Resumes the last player once per start: after a reboot that is the first time the media listener is connected (the
 * system does that by itself at start-up, panel open or not); after the unit wakes from sleep (getting back into the
 * car, when the unit sleeps instead of switching off) it is the screen coming back on; otherwise the first panel start.
 * It presses Play in the last player; if that player has not come back a few seconds later, it presses Play through the
 * system, which after a reboot goes to the app that played last.
 */
final class AutoPlay {

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final long CHECK_MS = 8_000;
    private static boolean pending, attempted;
    private static int busyTries;
    private static long screenOffAt;   // elapsedRealtime when the screen went off, 0 while it is on
    private static long lastAliveAt;   // elapsedRealtime of the last tick: a suspend that sends no screen-off leaves a gap here
    private static final long TICK_MS = 30_000;

    /** Starts watching the screen, so a wake from sleep counts as a new start. Call once per process. */
    static void watchScreen(Context ctx) {
        android.content.IntentFilter f = new android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF);
        f.addAction(android.content.Intent.ACTION_SCREEN_ON);
        f.addAction(android.content.Intent.ACTION_USER_PRESENT);   // some units only say this when they wake
        f.addAction(android.content.Intent.ACTION_SHUTDOWN);
        f.addAction("android.intent.action.QUICKBOOT_POWEROFF");   // units that power off without the usual broadcast
        lastAliveAt = SystemClock.elapsedRealtime();
        H.postDelayed(new Runnable() {
            @Override public void run() { lastAliveAt = SystemClock.elapsedRealtime(); H.postDelayed(this, TICK_MS); }
        }, TICK_MS);
        ctx.getApplicationContext().registerReceiver(new android.content.BroadcastReceiver() {
            @Override public void onReceive(Context c, android.content.Intent i) {
                long now = SystemClock.elapsedRealtime();
                if (android.content.Intent.ACTION_SHUTDOWN.equals(i.getAction()) || "android.intent.action.QUICKBOOT_POWEROFF".equals(i.getAction())) {
                    Spike.log("power off: " + i.getAction());
                    DriveRecorder.onShutdown(c);
                    return;
                }
                if (android.content.Intent.ACTION_SCREEN_OFF.equals(i.getAction())) { screenOffAt = now; DriveRecorder.onSleep(c); return; }
                long off = AutoPlayPolicy.sleepStart(screenOffAt, lastAliveAt);
                boolean wake = AutoPlayPolicy.isWake(off, now);
                Spike.log(i.getAction() + (off > 0 ? " after " + (now - off) / 1000 + " s" + (screenOffAt > 0 ? " off" : " without a tick") : "") + (wake ? ": a wake from sleep" : ""));
                screenOffAt = 0;
                lastAliveAt = now;
                DriveRecorder.onWake(c);   // a sleep of 10 minutes or more ends the drive
                DriveEvents.sendWaiting(c);   // anything saved while the unit slept goes now, not at the next backoff
                if (wake) {
                    SplitHelperService h = SplitHelperService.get();
                    if (h != null) { h.checkSideLater(8_000, "wake"); h.checkSideLater(25_000, "wake (again)"); }   // the unit may restore the split the wrong way round
                    rearm(c, "the unit woke from sleep"); StartSummary.arm("wake"); DriveRecorder.newDrive(c); }
            }
        }, f);
    }

    /** Allows one more try (a new start) and schedules it. */
    static synchronized void rearm(Context ctx, String from) {
        attempted = false;
        busyTries = 0;
        schedule(ctx, 6_000, from);
    }

    private AutoPlay() { }

    /** Asks for one try after delayMs; later calls do nothing once a try is pending or done. from is for the log. */
    static synchronized void schedule(Context ctx, long delayMs, String from) {
        if (pending || attempted) return;
        pending = true;
        final Context app = ctx.getApplicationContext();
        if (busyTries == 0) delayMs = Settings.of(app).autoPlayDelaySec() * 1000L;   // the callers' own numbers are only a minimum idea; Setup decides
        Spike.log("auto-play: will check in " + delayMs / 1000 + " s (" + from + ")");
        H.postDelayed(() -> run(app), delayMs);
    }

    private static void run(Context app) {
        synchronized (AutoPlay.class) { pending = false; if (attempted) return; attempted = true; }
        Settings s = Settings.of(app);
        String pkg = s.lastPlayer();
        boolean installed = false;
        try { installed = !pkg.isEmpty() && app.getPackageManager().getApplicationInfo(pkg, 0).enabled; } catch (Exception ignored) { }
        boolean playing = playingNow(app);
        AudioManager am0 = app.getSystemService(AudioManager.class);
        if (am0 != null && !playing && s.autoPlayLast() && AutoPlayPolicy.busy(am0.getMode(), am0.isMusicActive())) {
            synchronized (AutoPlay.class) {
                if (busyTries < AutoPlayPolicy.MAX_BUSY_RETRIES) {
                    busyTries++; attempted = false;
                    Spike.log("auto-play: a call or other sound is going, will look again (" + busyTries + ")");
                    schedule(app, AutoPlayPolicy.BUSY_RETRY_MS, "busy");
                    return;
                }
            }
            Spike.log("auto-play: still a call or other sound, giving up for this start");
            return;
        }
        if (!AutoPlayPolicy.shouldStart(s.autoPlayLast(), pkg, installed, playing, false)) {
            Spike.log("auto-play: not starting (setting " + (s.autoPlayLast() ? "on" : "off") + ", last player '" + pkg
                    + "', installed " + installed + ", playing " + playing + ", " + SystemClock.elapsedRealtime() / 1000 + " s since start-up)");
            return;
        }
        if (AutoPlayPolicy.radioInsteadOfQuran(pkg, s.quranLast())) {
            s.setQuranLast(false);   // Proxy.wake then starts the radio, not the Quran
            Spike.log("auto-play: the Quran was the last thing played; starting the radio instead");
        }
        Spike.log("auto-play: resuming " + pkg);
        new PlayerSwitcher(app, null).resume(pkg);
        H.postDelayed(() -> nudge(app, pkg), CHECK_MS);
    }

    /** Still silent: press Play again in that player's session, or through the system when it has none. */
    private static void nudge(Context app, String pkg) {
        if (playingNow(app)) { Spike.log("auto-play: playing"); return; }
        MediaController c = Proxy.find(app, pkg);
        if (c == null && Proxy.OWN.equals(pkg)) {
            Proxy.wake(app, Proxy.OWN, false);   // the first start may have been refused while the app was in the background; try again
            Spike.log("auto-play: the radio had not started, asked it again");
        } else if (c != null) {
            c.getTransportControls().play();
            Spike.log("auto-play: " + pkg + " was not playing yet, pressed Play again");
        } else {
            AudioManager am = app.getSystemService(AudioManager.class);
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY));
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY));
            Spike.log("auto-play: " + pkg + " has no session yet, pressed Play through the system");
        }
        H.postDelayed(() -> Spike.log(playingNow(app) ? "auto-play: playing" : "auto-play: still nothing playing, open the player once by hand"), CHECK_MS);
    }

    private static boolean playingNow(Context app) {
        MediaController c = Proxy.findActive(app, null);
        android.media.session.PlaybackState ps = c == null ? null : c.getPlaybackState();
        return ps != null && ps.getState() == android.media.session.PlaybackState.STATE_PLAYING;
    }
}

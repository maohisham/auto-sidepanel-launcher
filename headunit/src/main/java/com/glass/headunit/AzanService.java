package com.glass.headunit;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/**
 * Plays the short azan clip once. Other audio (the radio, a streaming app) is asked to pause and carries on afterwards;
 * a call in progress means no azan. The media volume is raised to the azan volume if it is lower, then put back.
 * Audio only: nothing is shown on the panel.
 */
public class AzanService extends Service {

    private static final String EXTRA_PRAYER = "prayer", EXTRA_AT = "at", EXTRA_TEST = "test";
    private static final String CHANNEL = "azan";
    private static final int NOTIFICATION_ID = 4204;
    private static final long FOCUS_WAIT_MS = 10_000L, MAX_MS = 40_000L;

    static void start(Context ctx, String prayer, long atMs, boolean test) {
        Intent i = new Intent(ctx, AzanService.class).putExtra(EXTRA_PRAYER, prayer).putExtra(EXTRA_AT, atMs).putExtra(EXTRA_TEST, test);
        try { ctx.getApplicationContext().startForegroundService(i); }
        catch (RuntimeException e) { Spike.log("azan: could not start (" + e.getClass().getSimpleName() + ")"); }
    }

    private final Handler h = new Handler(Looper.getMainLooper());
    private AudioManager am;
    private AudioFocusRequest focus;
    private MediaPlayer mp;
    private boolean begun, finished, raised;
    private int volBefore, volRaisedTo;

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String prayer = intent == null ? "" : intent.getStringExtra(EXTRA_PRAYER);
        long at = intent == null ? 0 : intent.getLongExtra(EXTRA_AT, 0);
        boolean test = intent != null && intent.getBooleanExtra(EXTRA_TEST, false);
        startForegroundNow(prayer);
        if (begun || finished) return START_NOT_STICKY;   // one azan at a time
        begun = true;
        Settings s = Settings.of(this);
        if (!test && (!s.azan() || !s.azanPrayer(prayer))) { Spike.log("azan: " + prayer + " is switched off"); finish(); return START_NOT_STICKY; }
        long nowMs = System.currentTimeMillis();
        if (!test && !AzanSchedule.shouldPlay(at, nowMs, nowMs - android.os.SystemClock.elapsedRealtime())) { Spike.log("azan: " + prayer + " time had already passed (late or before this start), skipped"); finish(); return START_NOT_STICKY; }
        am = getSystemService(AudioManager.class);
        int mode = am.getMode();
        if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION || mode == AudioManager.MODE_RINGTONE) {
            Spike.log("azan: a call is on, skipped " + prayer);
            finish();
            return START_NOT_STICKY;
        }
        h.postDelayed(this::finish, MAX_MS);
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener(change -> { if (change == AudioManager.AUDIOFOCUS_GAIN && mp == null && !finished) play(); }, h)
                .build();
        int r;
        try { r = am.requestAudioFocus(focus); } catch (RuntimeException e) { r = AudioManager.AUDIOFOCUS_REQUEST_FAILED; }
        if (r == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) play();
        else if (r == AudioManager.AUDIOFOCUS_REQUEST_DELAYED) { Spike.log("azan: waiting for the audio focus"); h.postDelayed(() -> { if (mp == null) { Spike.log("azan: no audio focus in time, skipped"); finish(); } }, FOCUS_WAIT_MS); }
        else { Spike.log("azan: audio focus refused, skipped"); finish(); }
        return START_NOT_STICKY;
    }

    private void play() {
        if (finished || mp != null) return;
        try {
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            volBefore = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            volRaisedTo = BeepVolume.target(volBefore, max, Settings.of(this).azanVolume());
            if (volRaisedTo > volBefore) { am.setStreamVolume(AudioManager.STREAM_MUSIC, volRaisedTo, 0); raised = true; }
            if (am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) Spike.log("azan: the media volume is at zero, so it cannot be heard");
            mp = MediaPlayer.create(this, R.raw.azan_short,
                    new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
                    AudioManager.AUDIO_SESSION_ID_GENERATE);
            if (mp == null) { Spike.log("azan: the clip could not be opened"); finish(); return; }
            mp.setOnCompletionListener(p -> finish());
            mp.setOnErrorListener((p, what, extra) -> { Spike.log("azan: playback error " + what + "/" + extra); finish(); return true; });
            mp.start();
            Spike.log("azan: playing");
        } catch (RuntimeException e) { Spike.log("azan: could not play (" + e.getClass().getSimpleName() + ")"); finish(); }
    }

    private void finish() {
        if (finished) return;
        finished = true;
        h.removeCallbacksAndMessages(null);
        if (mp != null) { try { mp.release(); } catch (RuntimeException ignored) { } mp = null; }
        try {
            if (am != null) {
                int back = BeepVolume.restoreLevel(raised, volBefore, volRaisedTo, am.getStreamVolume(AudioManager.STREAM_MUSIC));
                if (back >= 0) am.setStreamVolume(AudioManager.STREAM_MUSIC, back, 0);
                if (focus != null) am.abandonAudioFocusRequest(focus);
            }
        } catch (RuntimeException ignored) { }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public void onDestroy() {
        finish();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    private void startForegroundNow(String prayer) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Azan", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Azan")
                .setContentText(prayer == null || prayer.isEmpty() ? "Azan" : prayer)
                .setOngoing(true)
                .build();
        try { startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK); }
        catch (RuntimeException e) { Spike.log("azan: could not go foreground (" + e.getClass().getSimpleName() + ")"); }
    }
}

package com.glass.headunit;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.AudioTimestamp;
import android.media.AudioTrack;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;

/**
 * Karaoke feasibility test. Captures what other apps play (AudioPlaybackCapture through MediaProjection), runs it
 * through VocalFilter and plays the result on our own AudioTrack. Takes no audio focus on purpose: asking for it would
 * make the streaming app pause, and then there would be nothing to capture. Started only from VocalProbeActivity.
 */
public class VocalProbeService extends Service {

    static final String EXTRA_CODE = "code", EXTRA_DATA = "data", EXTRA_KARAOKE = "karaoke", EXTRA_USAGE = "usage", EXTRA_FOCUS = "focus", EXTRA_DELAYED = "delayed", EXTRA_MUTE = "mute";
    private static final String CHANNEL = "karaoke_test";
    private static final int NOTE_ID = 7311, RATE = 44100;

    private volatile boolean stop, ending;
    private Thread worker;
    private MediaProjection projection;
    private int savedMusicVolume = -1;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int startId) {
        if (i == null || i.getAction() != null && i.getAction().equals("stop")) { finish("stopped"); return START_NOT_STICKY; }
        if (worker != null) return START_NOT_STICKY;
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Karaoke test", NotificationManager.IMPORTANCE_LOW));
        Intent stopIntent = new Intent(this, VocalProbeService.class).setAction("stop");
        PendingIntent stopPi = PendingIntent.getService(this, 0, stopIntent, PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Karaoke test running")
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Stop", stopPi).build())
                .build();
        VocalProbe.reset();
        try {
            startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            VocalProbe.step("foreground service of type mediaProjection started");
        } catch (RuntimeException e) {
            VocalProbe.step("FAILED foreground (mediaProjection): " + e);
            finish("foreground refused");
            return START_NOT_STICKY;
        }
        final int code = i.getIntExtra(EXTRA_CODE, 0);
        final Intent data = i.getParcelableExtra(EXTRA_DATA);
        final boolean karaoke = i.getBooleanExtra(EXTRA_KARAOKE, true);
        final int usage = i.getIntExtra(EXTRA_USAGE, 0), focusMode = i.getIntExtra(EXTRA_FOCUS, 0);
        final boolean delayed = i.getBooleanExtra(EXTRA_DELAYED, false), mute = i.getBooleanExtra(EXTRA_MUTE, false);
        VocalProbe.mode = (karaoke ? "karaoke" : "pass-through") + (mute ? ", media volume muted" : "");
        VocalProbe.outName = VocalFocus.USAGES[usage] + " usage, focus: " + VocalFocus.MODES[focusMode] + (delayed ? " (delayed ok)" : "");
        worker = new Thread(() -> run(code, data, karaoke, usage, focusMode, delayed, mute), "karaoke-test");
        worker.start();
        return START_NOT_STICKY;
    }

    private void run(int code, Intent data, boolean karaoke, int usage, int focusMode, boolean delayed, boolean mute) {
        int rate = RATE;
        VocalFocus focus = null;
        AudioRecord rec = null;
        AudioTrack track = null;
        try {
            MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            projection = mpm.getMediaProjection(code, data);
            if (projection == null) { VocalProbe.step("FAILED: unit gave no MediaProjection"); return; }
            projection.registerCallback(new MediaProjection.Callback() {
                @Override public void onStop() { if (!ending) VocalProbe.step("projection was stopped by Android"); stop = true; }
            }, new Handler(Looper.getMainLooper()));   // null would need a Looper on this worker thread, which it has not got
            VocalProbe.step("MediaProjection granted");

            VocalProbe.step(appOps());
            // This unit family differs: the first one captured at 44.1 kHz; the Android 15 one may only take 48 kHz or fewer usages.
            int[][] tries = {{44100, 0, 1}, {48000, 0, 1}, {48000, 1, 1}, {48000, 1, 0}};   // rate, media usage only, exclude our own uid
            for (int[] t : tries) {
                rec = openCapture(t[0], t[1] == 1, t[2] == 1);
                if (rec != null) { rate = t[0]; break; }
            }
            if (rec == null) { VocalProbe.step("FAILED: no capture variant would start; see the lines above for each"); return; }
            int recBytes = Math.max(AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT), 4096);
            VocalProbe.recBufferMs = (int) (recBytes / 4 * 1000L / rate);
            VocalProbe.step("capture is recording at " + rate + " Hz, buffer " + VocalProbe.recBufferMs + " ms");

            AudioAttributes out = VocalFocus.attrs(usage);
            AudioFormat outFmt = new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build();
            int trackBytes = Math.max(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT), 4096);
            track = new AudioTrack.Builder().setAudioAttributes(out).setAudioFormat(outFmt).setBufferSizeInBytes(trackBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM).setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY).build();
            VocalProbe.trackBufferMs = (int) (track.getBufferSizeInFrames() * 1000L / rate);

            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (mute) {
                savedMusicVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
                VocalProbe.step("media volume " + savedMusicVolume + " -> " + am.getStreamVolume(AudioManager.STREAM_MUSIC)
                        + " (the unit may refuse or have its own volume)");
            }

            long focusAt = 0;
            focus = VocalFocus.acquire(this, focusMode, usage, delayed, "karaoke");
            if (focus != null) focusAt = SystemClock.elapsedRealtime();
            boolean focusChecked = focus == null;
            track.play();
            VocalProbe.running = true;
            VocalProbe.step("capturing and playing; now start a song in the other app");

            VocalFilter filter = new VocalFilter(rate, 120f);
            short[] buf = new short[1024 * 2];
            AudioTimestamp ts = new AudioTimestamp();
            long lastPeakReset = SystemClock.elapsedRealtime(), lastLoop = lastPeakReset, written = 0, silentSince = lastPeakReset;
            int windowPeak = 0;
            double sumSq = 0; long sum = 0, zeros = 0, cnt = 0;
            boolean dumped = false;
            track.setVolume(1f);
            while (!stop) {
                int n = rec.read(buf, 0, buf.length, AudioRecord.READ_BLOCKING);
                long t0 = SystemClock.elapsedRealtime();
                if (n < 0) { VocalProbe.step("FAILED: capture read error " + n); break; }
                if (n == 0) continue;
                VocalProbe.framesRead += n / 2;
                if (!focusChecked && t0 - focusAt > 3000) {
                    focusChecked = true;
                    VocalProbe.step("3 s after focus: source still captured at " + VocalProbe.db(VocalProbe.peakNow)
                            + ", silent for " + VocalProbe.silentMs / 1000 + " s (silent = the other app paused or ducked to nothing)");
                }
                int p = VocalFilter.peak(buf, n);
                if (p > 0) { silentSince = t0; VocalProbe.everLoudAt = System.currentTimeMillis(); }
                VocalProbe.silentMs = t0 - silentSince;
                windowPeak = Math.max(windowPeak, p);
                for (int k = 0; k < n; k++) { int v = buf[k]; sumSq += (double) v * v; sum += v; if (v == 0) zeros++; }
                cnt += n;
                if (!dumped && (p > 0 || VocalProbe.framesRead > rate * 3L)) {
                    dumped = true;
                    StringBuilder d = new StringBuilder();
                    for (int k = 0; k < 12 && k < n; k++) d.append(buf[k]).append(' ');
                    VocalProbe.sampleDump = d.toString().trim();
                    VocalProbe.step("first captured samples (L R L R...): " + VocalProbe.sampleDump);
                }
                VocalProbe.peakEver = Math.max(VocalProbe.peakEver, p);
                if (t0 - lastPeakReset > 500) {
                    VocalProbe.peakNow = windowPeak; windowPeak = 0; lastPeakReset = t0;
                    if (cnt > 0) {
                        VocalProbe.rmsRaw = (int) Math.sqrt(sumSq / cnt);
                        VocalProbe.zeroPct = (int) (zeros * 100 / cnt);
                        VocalProbe.dc = (int) (sum / cnt);
                    }
                    sumSq = 0; sum = 0; zeros = 0; cnt = 0;
                    VocalProbe.trackRoute = VocalProbe.device(track.getRoutedDevice());
                    VocalProbe.recRoute = VocalProbe.device(rec.getRoutedDevice());
                    VocalProbe.playState = track.getPlayState();
                }
                filter.process(buf, n, karaoke);
                int w = track.write(buf, 0, n);
                if (w > 0) { written += w / 2; VocalProbe.framesWritten = written; }
                VocalProbe.underruns = track.getUnderrunCount();
                if (track.getTimestamp(ts)) VocalProbe.playedFrames = ts.framePosition;
                if (track.getTimestamp(ts)) VocalProbe.queuedMs = (int) Math.max(0, (written - ts.framePosition) * 1000L / rate);
                long took = SystemClock.elapsedRealtime() - lastLoop;
                lastLoop = SystemClock.elapsedRealtime();
                VocalProbe.maxLoopMs = (int) Math.max(VocalProbe.maxLoopMs, took);
            }
        } catch (SecurityException e) {
            VocalProbe.step("REFUSED by Android: " + e.getMessage());
        } catch (RuntimeException e) {
            VocalProbe.step("FAILED: " + e);
        } finally {
            if (focus != null) focus.release();
            if (rec != null) { try { rec.stop(); } catch (RuntimeException ignored) { } rec.release(); }
            if (track != null) { try { track.stop(); } catch (RuntimeException ignored) { } track.release(); }
            VocalProbe.running = false;
            restoreVolume();
            ending = true;   // our own stop below calls the callback; do not blame Android for it
            if (projection != null) { try { projection.stop(); } catch (RuntimeException ignored) { } }
            VocalProbe.step("test ended");
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        }
    }

    /** One capture attempt. Returns a recording AudioRecord, or null after logging exactly why it did not work. */
    private AudioRecord openCapture(int rateHz, boolean mediaOnly, boolean excludeSelf) {
        String tag = "capture " + rateHz + " Hz, " + (mediaOnly ? "media usage only" : "media+game+unknown") + (excludeSelf ? "" : ", not excluding our uid");
        AudioRecord r = null;
        try {
            AudioPlaybackCaptureConfiguration.Builder cb = new AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA);
            if (!mediaOnly) cb.addMatchingUsage(AudioAttributes.USAGE_GAME).addMatchingUsage(AudioAttributes.USAGE_UNKNOWN);
            if (excludeSelf) cb.excludeUid(Process.myUid());   // never capture our own output (or our radio): no feedback loop
            AudioFormat in = new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rateHz).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build();
            int bytes = Math.max(AudioRecord.getMinBufferSize(rateHz, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT), 4096);
            r = new AudioRecord.Builder().setAudioFormat(in).setAudioPlaybackCaptureConfig(cb.build()).setBufferSizeInBytes(bytes).build();
            if (r.getState() != AudioRecord.STATE_INITIALIZED) {
                VocalProbe.step(tag + ": did not initialise (state " + r.getState() + ")");
                r.release();
                return null;
            }
            r.startRecording();
            long end = SystemClock.elapsedRealtime() + 1500;
            while (r.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING && SystemClock.elapsedRealtime() < end) SystemClock.sleep(50);
            if (r.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                VocalProbe.step(tag + ": startRecording gave state " + r.getRecordingState() + " after 1.5 s (1 = stopped), record state " + r.getState());
                r.release();
                return null;
            }
            VocalProbe.step(tag + ": recording");
            return r;
        } catch (RuntimeException e) {
            VocalProbe.step(tag + ": " + e.getClass().getSimpleName() + ": " + e.getMessage());
            if (r != null) { try { r.release(); } catch (RuntimeException ignored) { } }
            return null;
        }
    }

    /** What Android says about our right to record: the permission and the app-op behind it. */
    private String appOps() {
        String perm = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED ? "granted" : "NOT granted";
        String op;
        try {
            int m = getSystemService(android.app.AppOpsManager.class).unsafeCheckOpNoThrow(android.app.AppOpsManager.OPSTR_RECORD_AUDIO, Process.myUid(), getPackageName());
            op = m == android.app.AppOpsManager.MODE_ALLOWED ? "allowed" : "mode " + m + " (0 allowed, 1 ignored, 2 errored, 4 foreground only)";
        } catch (RuntimeException e) { op = "unreadable"; }
        return "record-audio permission " + perm + ", app-op " + op;
    }

    private void restoreVolume() {
        if (savedMusicVolume < 0) return;
        try {
            ((AudioManager) getSystemService(Context.AUDIO_SERVICE)).setStreamVolume(AudioManager.STREAM_MUSIC, savedMusicVolume, 0);
            VocalProbe.step("media volume restored to " + savedMusicVolume);
        } catch (RuntimeException e) { VocalProbe.step("could not restore media volume: " + e); }
        savedMusicVolume = -1;
    }

    private void finish(String why) {
        VocalProbe.stopReason = why;
        stop = true;
        if (worker == null) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); }
    }

    @Override public void onDestroy() {
        stop = true;
        restoreVolume();
        super.onDestroy();
    }
}

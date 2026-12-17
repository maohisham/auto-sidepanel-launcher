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

    private volatile boolean stop;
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
        VocalFocus focus = null;
        AudioRecord rec = null;
        AudioTrack track = null;
        try {
            MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            projection = mpm.getMediaProjection(code, data);
            if (projection == null) { VocalProbe.step("FAILED: unit gave no MediaProjection"); return; }
            projection.registerCallback(new MediaProjection.Callback() {
                @Override public void onStop() { VocalProbe.step("projection was stopped by Android"); stop = true; }
            }, new Handler(Looper.getMainLooper()));   // null would need a Looper on this worker thread, which it has not got
            VocalProbe.step("MediaProjection granted");

            AudioPlaybackCaptureConfiguration cfg = new AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .excludeUid(Process.myUid())   // never capture our own output (or our radio): no feedback loop
                    .build();
            AudioFormat in = new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build();
            int recBytes = Math.max(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT), 4096);
            rec = new AudioRecord.Builder().setAudioFormat(in).setAudioPlaybackCaptureConfig(cfg).setBufferSizeInBytes(recBytes).build();
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) { VocalProbe.step("FAILED: AudioRecord did not initialise"); return; }
            VocalProbe.recBufferMs = (int) (recBytes / 4 * 1000L / RATE);
            VocalProbe.step("AudioRecord (playback capture) created, buffer " + VocalProbe.recBufferMs + " ms");

            AudioAttributes out = VocalFocus.attrs(usage);
            AudioFormat outFmt = new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build();
            int trackBytes = Math.max(AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT), 4096);
            track = new AudioTrack.Builder().setAudioAttributes(out).setAudioFormat(outFmt).setBufferSizeInBytes(trackBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM).setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY).build();
            VocalProbe.trackBufferMs = (int) (track.getBufferSizeInFrames() * 1000L / RATE);

            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (mute) {
                savedMusicVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
                VocalProbe.step("media volume " + savedMusicVolume + " -> " + am.getStreamVolume(AudioManager.STREAM_MUSIC)
                        + " (the unit may refuse or have its own volume)");
            }

            rec.startRecording();
            if (rec.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) { VocalProbe.step("FAILED: capture would not start"); return; }
            long focusAt = 0;
            focus = VocalFocus.acquire(this, focusMode, usage, delayed, "karaoke");
            if (focus != null) focusAt = SystemClock.elapsedRealtime();
            boolean focusChecked = focus == null;
            track.play();
            VocalProbe.running = true;
            VocalProbe.step("capturing and playing; now start a song in the other app");

            VocalFilter filter = new VocalFilter(RATE, 120f);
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
                if (!dumped && (p > 0 || VocalProbe.framesRead > RATE * 3L)) {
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
                if (track.getTimestamp(ts)) VocalProbe.queuedMs = (int) Math.max(0, (written - ts.framePosition) * 1000L / RATE);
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
            if (projection != null) { try { projection.stop(); } catch (RuntimeException ignored) { } }
            VocalProbe.step("test ended");
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        }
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

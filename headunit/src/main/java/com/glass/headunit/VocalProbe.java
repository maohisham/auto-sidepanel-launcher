package com.glass.headunit;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.media.audiofx.AudioEffect;
import android.os.Build;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * State and findings of the karaoke feasibility test (Setup > Karaoke test). Written by VocalProbeService, read by
 * VocalProbeActivity. Nothing here reaches the panel.
 */
final class VocalProbe {

    private VocalProbe() { }

    static volatile boolean running;
    static volatile String mode = "";
    static volatile long framesRead;
    static volatile long framesWritten;
    static volatile int peakNow;          // loudest sample in the last ~0.5 s of what was captured, 0..32768
    static volatile int peakEver;
    static volatile long silentMs;        // how long capture has delivered nothing but zeros
    static volatile long everLoudAt;      // wall-clock ms of the last non-silent capture, 0 = never
    static volatile int recBufferMs;
    static volatile int trackBufferMs;
    static volatile int queuedMs = -1;    // frames written but not yet played, from AudioTrack.getTimestamp
    static volatile int underruns;
    static volatile int maxLoopMs;
    static volatile int outStream;        // 0 media, 1 alarm
    static volatile String stopReason = "";
    static volatile int rmsRaw, zeroPct, dc;   // of the last ~0.5 s of captured samples: average level, share of exact zeros, DC offset
    static volatile String sampleDump = "", trackRoute = "?", recRoute = "?";
    static volatile int playState;
    static volatile long playedFrames;

    private static final ArrayDeque<String> LINES = new ArrayDeque<>();
    private static final SimpleDateFormat TIME = new SimpleDateFormat("HH:mm:ss", Locale.US);

    static synchronized void step(String line) {
        LINES.addLast(TIME.format(new Date()) + "  " + line);
        while (LINES.size() > 40) LINES.removeFirst();
        Spike.log("karaoke: " + line);
    }

    static synchronized void reset() {
        LINES.clear();
        framesRead = 0; framesWritten = 0; peakNow = 0; peakEver = 0; silentMs = 0; everLoudAt = 0;
        queuedMs = -1; underruns = 0; maxLoopMs = 0; stopReason = "";
    }

    static synchronized String steps() {
        StringBuilder sb = new StringBuilder();
        for (String s : LINES) sb.append(s).append('\n');
        return sb.toString();
    }

    /** Peak or average level with its raw number, so a broken meter cannot hide in the dB maths. */
    static String db(int peak) {
        if (peak <= 0) return "silent (0)";
        return String.format(Locale.US, "%.1f dBFS (raw %d of 32768)", 20.0 * Math.log10(peak / 32768.0), peak);
    }

    static String device(android.media.AudioDeviceInfo d) {
        if (d == null) return "none yet";
        return "type " + d.getType() + " \"" + d.getProductName() + "\" id " + d.getId();
    }

    /** One-screen summary of what the test found so far. */
    static String report(Context c) {
        StringBuilder sb = new StringBuilder();
        sb.append("Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append("), ")
                .append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        sb.append(running ? "RUNNING (" + mode + ")" : "stopped" + (stopReason.isEmpty() ? "" : " (" + stopReason + ")")).append('\n');
        sb.append("captured peak now: ").append(db(peakNow)).append('\n');
        sb.append("captured average now: ").append(db(rmsRaw)).append(", exact zeros ").append(zeroPct).append("%, DC offset ").append(dc).append('\n');
        sb.append("captured loudest ever: ").append(db(peakEver)).append('\n');
        sb.append("first samples: ").append(sampleDump.isEmpty() ? "-" : sampleDump).append('\n');
        sb.append("capture routed from: ").append(recRoute).append('\n');
        sb.append("our track routed to: ").append(trackRoute).append(", play state ").append(playState)
                .append(" (3 = playing), frames actually played ").append(playedFrames).append('\n');
        sb.append("silent for: ").append(silentMs / 1000).append(" s");
        if (running && silentMs > 5000) {
            sb.append(everLoudAt == 0 ? "  <- never any sound: the app blocks capture, or nothing is playing, or the unit mixes elsewhere"
                    : "  <- sound stopped: paused, or focus taken by another app");
        }
        sb.append('\n');
        sb.append("frames in/out: ").append(framesRead).append(" / ").append(framesWritten)
                .append(", underruns: ").append(underruns).append(", slowest loop: ").append(maxLoopMs).append(" ms\n");
        sb.append("added delay (buffers): capture ").append(recBufferMs).append(" ms + playback ").append(trackBufferMs).append(" ms");
        if (queuedMs >= 0) sb.append(", queued now ").append(queuedMs).append(" ms");
        sb.append("\nour output: ").append(outStream == 1 ? "alarm stream" : "media stream").append('\n');
        sb.append("volumes: music ").append(vol(c, AudioManager.STREAM_MUSIC)).append(", alarm ").append(vol(c, AudioManager.STREAM_ALARM)).append('\n');
        sb.append(players(c));
        sb.append(effects());
        return sb.toString();
    }

    private static String vol(Context c, int stream) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        return am.getStreamVolume(stream) + "/" + am.getStreamMaxVolume(stream);
    }

    /** Who is playing right now, as far as a normal app may see: usage and whether the player allows capture. */
    private static String players(Context c) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        StringBuilder sb = new StringBuilder("active players:");
        try {
            List<AudioPlaybackConfiguration> l = am.getActivePlaybackConfigurations();
            if (l.isEmpty()) sb.append(" none seen");
            for (AudioPlaybackConfiguration p : l) {
                AudioAttributes a = p.getAudioAttributes();
                sb.append("\n  usage ").append(a.getUsage()).append(" content ").append(a.getContentType())
                        .append(" capture-policy ").append(policy(a.getAllowedCapturePolicy()));
                String who = owner(c, p);
                if (!who.isEmpty()) sb.append(" app ").append(who);
            }
        } catch (RuntimeException e) {
            sb.append(" unreadable (").append(e.getClass().getSimpleName()).append(')');
        }
        return sb.append('\n').toString();
    }

    private static String policy(int p) {
        switch (p) {
            case AudioAttributes.ALLOW_CAPTURE_BY_ALL: return "all";
            case AudioAttributes.ALLOW_CAPTURE_BY_SYSTEM: return "system-only (blocks us)";
            case AudioAttributes.ALLOW_CAPTURE_BY_NONE: return "none (blocks us)";
            default: return String.valueOf(p);
        }
    }

    /** The owning app is a hidden field; ask for it, and say nothing when the unit does not give it. */
    private static String owner(Context c, AudioPlaybackConfiguration p) {
        try {
            Object uid = AudioPlaybackConfiguration.class.getMethod("getClientUid").invoke(p);
            String[] pk = c.getPackageManager().getPackagesForUid((Integer) uid);
            return pk == null || pk.length == 0 ? "" : pk[0];
        } catch (ReflectiveOperationException | RuntimeException e) {
            return "";
        }
    }

    /** The alternative route: audio effects the unit offers. A karaoke / vocal-remover effect would show up here. */
    private static String effects() {
        StringBuilder sb = new StringBuilder("audio effects on this unit:");
        try {
            AudioEffect.Descriptor[] d = AudioEffect.queryEffects();
            if (d == null || d.length == 0) return sb.append(" none\n").toString();
            for (AudioEffect.Descriptor e : d) sb.append("\n  ").append(e.name).append(" (").append(e.implementor).append(')');
        } catch (RuntimeException e) {
            sb.append(" unreadable");
        }
        return sb.append('\n').toString();
    }
}

package com.glass.headunit;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTimestamp;
import android.media.AudioTrack;

/**
 * Karaoke test helper: plays a short 440 Hz beep from our own AudioTrack, with no capture involved, to show whether this
 * unit lets a second app's sound through while YouTube Music is playing, on the media stream or the alarm stream.
 */
final class VocalTone {

    private static final int RATE = 44100;

    private VocalTone() { }

    /** Runs on its own thread; every result goes to the steps list on the test page. */
    static void play(Context c, int usage, int focusMode, boolean delayed) {
        new Thread(() -> run(c.getApplicationContext(), usage, focusMode, delayed), "karaoke-tone").start();
    }

    private static void run(Context c, int usage, int focusMode, boolean delayed) {
        String name = VocalFocus.USAGES[usage] + " usage";
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        VocalFocus focus = null;
        AudioTrack track = null;
        try {
            AudioAttributes attrs = VocalFocus.attrs(usage);
            focus = VocalFocus.acquire(c, focusMode, usage, delayed, "tone");
            short[] pcm = new short[RATE * 2 * 2];   // 2 s stereo
            for (int i = 0; i < RATE * 2; i++) {
                short v = (short) (Math.sin(2 * Math.PI * 440.0 * i / RATE) * 9000);
                pcm[2 * i] = v; pcm[2 * i + 1] = v;
            }
            AudioFormat fmt = new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build();
            track = new AudioTrack.Builder().setAudioAttributes(attrs).setAudioFormat(fmt)
                    .setBufferSizeInBytes(pcm.length * 2).setTransferMode(AudioTrack.MODE_STATIC).build();
            track.write(pcm, 0, pcm.length);
            track.setVolume(1f);
            track.play();
            VocalProbe.step("tone: beep started on the " + name + " (music vol " + am.getStreamVolume(AudioManager.STREAM_MUSIC)
                    + ", alarm vol " + am.getStreamVolume(AudioManager.STREAM_ALARM) + ")");
            Thread.sleep(800);
            AudioTimestamp ts = new AudioTimestamp();
            boolean has = track.getTimestamp(ts);
            VocalProbe.step("tone: routed to " + VocalProbe.device(track.getRoutedDevice()) + ", play state " + track.getPlayState()
                    + ", frames played after 0.8 s: " + (has ? ts.framePosition : -1) + " (about 35000 means the unit consumed it)");
            Thread.sleep(1500);
            VocalProbe.step("tone: finished. Heard it? That tells us this stream gets through next to the other app.");
        } catch (InterruptedException ignored) {
        } catch (RuntimeException e) {
            VocalProbe.step("tone: FAILED " + e);
        } finally {
            if (track != null) { try { track.stop(); } catch (RuntimeException ignored) { } track.release(); }
            if (focus != null) focus.release();
        }
    }
}

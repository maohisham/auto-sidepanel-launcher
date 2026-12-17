package com.glass.headunit;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;

/**
 * Karaoke test: this unit keeps a second app's sound quiet unless that app holds audio focus, so the test tries the
 * different kinds of focus request and logs what comes back and what other apps are told. Which kind lets YouTube
 * Music keep playing underneath (it must, or there is nothing to capture) is what the test is looking for.
 */
final class VocalFocus {

    static final String[] MODES = {"No focus", "Transient, may duck others", "Transient, others pause", "Full gain (others stop)"};
    static final String[] USAGES = {"Media", "Alarm", "Navigation guidance", "Game"};

    private final AudioManager am;
    private AudioFocusRequest req;

    private VocalFocus(AudioManager am) { this.am = am; }

    static AudioAttributes attrs(int usageIdx) {
        int u;
        switch (usageIdx) {
            case 1: u = AudioAttributes.USAGE_ALARM; break;
            case 2: u = AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE; break;
            case 3: u = AudioAttributes.USAGE_GAME; break;
            default: u = AudioAttributes.USAGE_MEDIA;
        }
        return new AudioAttributes.Builder().setUsage(u).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    }

    /** Null for "No focus". Logs the answer, so the page shows whether the unit granted, refused or delayed it. */
    static VocalFocus acquire(Context c, int mode, int usageIdx, boolean delayed, String who) {
        if (mode <= 0) { VocalProbe.step(who + ": no audio focus requested"); return null; }
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        VocalFocus f = new VocalFocus(am);
        int gain = mode == 1 ? AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                : mode == 2 ? AudioManager.AUDIOFOCUS_GAIN_TRANSIENT : AudioManager.AUDIOFOCUS_GAIN;
        f.req = new AudioFocusRequest.Builder(gain)
                .setAudioAttributes(attrs(usageIdx))
                .setAcceptsDelayedFocusGain(delayed)
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener(ch -> VocalProbe.step(who + ": our focus changed to " + ch + " (1 = back, -1 = lost, -2 = lost for now, -3 = duck)"))
                .build();
        int r = am.requestAudioFocus(f.req);
        VocalProbe.step(who + ": focus \"" + MODES[mode] + "\" as " + USAGES[usageIdx] + " -> "
                + (r == AudioManager.AUDIOFOCUS_REQUEST_GRANTED ? "granted" : r == AudioManager.AUDIOFOCUS_REQUEST_DELAYED ? "DELAYED" : "REFUSED"));
        return f;
    }

    void release() {
        if (req != null) {
            try { am.abandonAudioFocusRequest(req); } catch (RuntimeException ignored) { }
            req = null;
        }
    }
}

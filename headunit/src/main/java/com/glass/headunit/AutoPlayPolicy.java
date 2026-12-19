package com.glass.headunit;

/** Whether to resume the last player when the panel starts. Pure. */
final class AutoPlayPolicy {

    private AutoPlayPolicy() { }

    /** The built-in player's last use was the Quran: at start-up it is the radio that comes back, never the Quran. */
    static boolean radioInsteadOfQuran(String lastPlayer, boolean quranWasLast) { return Proxy.OWN.equals(lastPlayer) && quranWasLast; }

    /** Only when the setting is on, a last player is known and still installed, nothing is playing, and we have not tried yet this start. */
    static boolean shouldStart(boolean enabled, String lastPlayer, boolean installed, boolean anythingPlaying, boolean alreadyTried) {
        if (!enabled || alreadyTried || anythingPlaying || !installed) return false;
        return lastPlayer != null && !lastPlayer.isEmpty();
    }

    /** The screen must have been off this long for its coming back on to count as getting into the car again. */
    static final long WAKE_AFTER_MS = 2 * 60_000L;

    /** True when the screen coming on (at nowMs, a clock that counts sleep) follows a real sleep, not a quick blank. offAtMs is 0 when unknown. */
    static boolean isWake(long offAtMs, long nowMs) { return offAtMs > 0 && nowMs - offAtMs >= WAKE_AFTER_MS; }

    /**
     * When the unit went to sleep: the screen-off broadcast if one came, otherwise the last time the app's own clock tick
     * ran (units that suspend without telling apps leave a gap in the tick). 0 when neither is known.
     */
    static long sleepStart(long screenOffAt, long lastAliveAt) { return screenOffAt > 0 ? screenOffAt : lastAliveAt; }

    /** The delays offered in Setup, in seconds, after the unit starts or wakes. */
    static final int[] DELAYS_SEC = {5, 10, 30, 60, 120};
    static final int DEFAULT_DELAY_SEC = 10;

    /** A saved delay snapped to one that Setup offers. */
    static int cleanDelaySec(int sec) {
        for (int d : DELAYS_SEC) if (d == sec) return d;
        return DEFAULT_DELAY_SEC;
    }

    /** Someone is on a call (the audio mode is not normal) or sound is already coming out of the unit, even from an app with no media session. */
    static boolean busy(int audioMode, boolean musicActive) { return audioMode != 0 || musicActive; }

    /** How many times a busy unit is checked again, 20 s apart, before auto-play gives up for this start. */
    static final int MAX_BUSY_RETRIES = 3;
    static final long BUSY_RETRY_MS = 20_000;
}

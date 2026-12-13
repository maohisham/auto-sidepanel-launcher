package com.glass.headunit;

/** When the built-in radio tries again after a stream drops, and when it gives up. Pure. */
final class RadioReconnect {

    private RadioReconnect() { }

    /** Waits before each retry; about a minute in all, then "Can't connect" (Play tries again). */
    private static final long[] DELAYS_MS = {2_000L, 4_000L, 8_000L, 15_000L, 30_000L};

    /** A stream that has buffered this long without playing is treated as dropped. */
    static final long STALL_MS = 20_000L;

    /** The wait before retry number attempt (0 is the first), or -1 when it is time to give up. */
    static long delayMs(int attempt) {
        if (attempt < 0) attempt = 0;
        return attempt < DELAYS_MS.length ? DELAYS_MS[attempt] : -1;
    }

    /** True when buffering began at bufferingSince (0 = it is not buffering) and has gone on too long. */
    static boolean stalled(long bufferingSince, long now) {
        return bufferingSince != 0 && now - bufferingSince >= STALL_MS;
    }
}

package com.glass.headunit;

/** When the once-a-minute check should refresh prayer times and weather. While offline nothing runs before the retry time. */
final class RefreshPolicy {

    static final long WEATHER_MS = 30 * 60_000L;

    private static final long[] RETRY_MS = {2 * 60_000L, 4 * 60_000L, 8 * 60_000L, 15 * 60_000L};

    private RefreshPolicy() { }

    /** The wait before the next try after this many failures in a row (1 = the first): 2, 4, 8, then every 15 minutes. */
    static long retryDelayMs(int failures) {
        return RETRY_MS[Math.max(0, Math.min(failures, RETRY_MS.length) - 1)];
    }

    static boolean shouldRefresh(long now, boolean haveData, boolean prayerFromToday, long weatherAt,
                                 boolean offline, long retryAt, boolean manualZoneChanged) {
        if (manualZoneChanged) return true;
        if (offline) return now >= retryAt;
        return !haveData || !prayerFromToday || now - weatherAt > WEATHER_MS;
    }
}

package com.glass.headunit;

import java.util.Calendar;
import java.util.Map;
import java.util.function.Predicate;

/**
 * When the next azan is due. Pure: it takes the day's prayer times (name to "HH:mm"), which prayers are switched on,
 * and the clock. Tomorrow's azan uses today's clock times (JAKIM moves them by about a minute a day, and the panel
 * refreshes them every time it opens).
 */
final class AzanSchedule {

    static final String[] PRAYERS = {"Subuh", "Zohor", "Asar", "Maghrib", "Isyak"};
    /** An azan that fires later than this (the unit was asleep) is skipped rather than played late. */
    static final long GRACE_MS = 45_000L;

    static final class Next {
        final String name;
        final long ms;
        Next(String name, long ms) { this.name = name; this.ms = ms; }
    }

    private AzanSchedule() { }

    /** The earliest switched-on prayer after nowMs, today or tomorrow, or null when none is on or no times are known. */
    static Next next(Map<String, String> times, Predicate<String> on, long nowMs) {
        Next best = null;
        if (times == null) return null;
        for (int day = 0; day <= 1; day++) {
            for (String name : PRAYERS) {
                String t = times.get(name);
                if (t == null || t.isEmpty() || !on.test(name)) continue;
                int m = Prayer.hhmm(t);
                Calendar c = Calendar.getInstance();
                c.setTimeInMillis(nowMs);
                c.set(Calendar.HOUR_OF_DAY, m / 60);
                c.set(Calendar.MINUTE, m % 60);
                c.set(Calendar.SECOND, 0);
                c.set(Calendar.MILLISECOND, 0);
                c.add(Calendar.DAY_OF_YEAR, day);
                long ms = c.getTimeInMillis();
                if (ms > nowMs && (best == null || ms < best.ms)) best = new Next(name, ms);
            }
        }
        return best;
    }

    /** True while an azan due at dueMs may still play at nowMs. */
    static boolean fresh(long dueMs, long nowMs) { return nowMs - dueMs <= GRACE_MS; }

    /**
     * Plays only when the prayer time was reached while the unit was already on: it fires on time (not a late catch-up
     * after a sleep or a clock jump) and the time is not before this boot. bootMs is now minus the time since boot;
     * a clock that jumps forward at startup moves it forward too, so such a catch-up is skipped.
     */
    static boolean shouldPlay(long dueMs, long nowMs, long bootMs) {
        return dueMs > 0 && fresh(dueMs, nowMs) && dueMs >= bootMs;
    }
}

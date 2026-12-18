package com.glass.headunit;

import java.util.Locale;

/** The size choices for the Quran audio kept on the unit, and how sizes read. Pure. */
final class QuranCacheSize {

    /** The choices in megabytes. The whole recitation is roughly 1 to 1.5 GB, so 2000 keeps everything played. */
    static final int[] MB_OPTIONS = {500, 1000, 2000, 4000};
    static final int DEFAULT_MB = 1000;

    private QuranCacheSize() { }

    /** The nearest allowed choice; anything unknown gives the default. */
    static int clean(int mb) {
        for (int o : MB_OPTIONS) if (o == mb) return mb;
        return DEFAULT_MB;
    }

    static long bytes(int mb) { return clean(mb) * 1024L * 1024L; }

    static String label(int mb) { return mb >= 1000 ? (mb / 1000) + " GB" : mb + " MB"; }

    /** "0 MB", "120 MB" or "1.4 GB". */
    static String format(long bytes) {
        double mb = Math.max(0, bytes) / (1024.0 * 1024.0);
        if (mb < 1000) return String.format(Locale.US, "%d MB", Math.round(mb));
        return String.format(Locale.US, "%.1f GB", mb / 1024.0);
    }
}

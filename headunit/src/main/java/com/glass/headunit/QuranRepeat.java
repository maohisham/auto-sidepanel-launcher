package com.glass.headunit;

/** The Quran player's repeat modes and the ayah-loop rule. Pure. */
final class QuranRepeat {

    static final int OFF = 0, AYAH = 1, SURAH = 2, LIST = 3;

    private QuranRepeat() { }

    static int clean(int mode) { return mode < OFF || mode > LIST ? OFF : mode; }

    /** Off, then ayah, surah, the whole list, and back to off. */
    static int next(int mode) { return (clean(mode) + 1) % 4; }

    /** The button's text. */
    static String label(int mode) {
        switch (clean(mode)) {
            case AYAH: return "Repeat ayah";
            case SURAH: return "Repeat surah";
            case LIST: return "Repeat all";
            default: return "Repeat off";
        }
    }

    /** The ayah (0-based) playing at posMs, or -1 before the first ayah starts (the Bismillah) or with no times. */
    static int indexAt(long[] starts, long posMs) {
        int idx = -1;
        if (starts == null) return -1;
        for (int i = 0; i < starts.length; i++) { if (starts[i] <= posMs) idx = i; else break; }
        return idx;
    }

    /**
     * Where to jump back to: the start of the ayah that is about to end (within leadMs of the next ayah's start, or of the
     * end of the recitation for the last one), or -1 when it is not time. durationMs of 0 or less means unknown.
     */
    static long loopTo(long[] starts, long durationMs, long posMs, long leadMs) {
        int i = indexAt(starts, posMs);
        if (i < 0) return -1;
        long end = i + 1 < starts.length ? starts[i + 1] : durationMs;
        if (end <= 0 || end <= starts[i] + leadMs) return -1;   // no known end, or an ayah shorter than the lead
        return posMs >= end - leadMs ? starts[i] : -1;
    }
}

package com.glass.headunit;

/** The playback speeds the Quran player offers, and how they read on the button. Pure. */
final class QuranSpeed {

    static final float[] STEPS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};

    private QuranSpeed() { }

    /** The offered speed closest to v; 1 when v is not a usable number. */
    static float clean(float v) {
        if (Float.isNaN(v) || v <= 0f) return 1f;
        float best = STEPS[0];
        for (float s : STEPS) if (Math.abs(s - v) < Math.abs(best - v)) best = s;
        return best;
    }

    /** The speed after this one, wrapping from the fastest back to the slowest. */
    static float next(float v) {
        float c = clean(v);
        for (int i = 0; i < STEPS.length; i++) if (STEPS[i] == c) return STEPS[(i + 1) % STEPS.length];
        return 1f;
    }

    /** "1x", "0.75x", "1.5x". */
    static String label(float v) {
        float c = clean(v);
        return (c == (int) c ? String.valueOf((int) c) : String.valueOf(c)) + "x";
    }
}

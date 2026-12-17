package com.glass.headunit;

/**
 * Centre-channel cancellation for the karaoke feasibility test. Vocals sit in the centre of most mixes, so the part
 * that is identical in left and right is taken out, but only above a cut-off: the bass (kick, bass guitar) is also
 * centred and would otherwise vanish with the voice. Pure maths so it can be unit tested.
 */
final class VocalFilter {

    private final float alpha;
    private float low1, low;   // two one-pole low-passes in a row: the kept bass, steep enough to leave the voice band alone

    VocalFilter(int sampleRate, float cutoffHz) {
        alpha = (float) (1.0 - Math.exp(-2.0 * Math.PI * cutoffHz / sampleRate));
    }

    /**
     * In place, interleaved stereo 16-bit. With karaoke false the audio passes through untouched (the low-pass still
     * runs so switching on is click-free).
     */
    void process(short[] buf, int count, boolean karaoke) {
        for (int i = 0; i + 1 < count; i += 2) {
            float l = buf[i], r = buf[i + 1];
            float mid = (l + r) * 0.5f;
            low1 += alpha * (mid - low1);
            low += alpha * (low1 - low);
            if (!karaoke) continue;
            float centreHigh = mid - low;
            buf[i] = clamp(l - centreHigh);
            buf[i + 1] = clamp(r - centreHigh);
        }
    }

    static short clamp(float v) {
        if (v > Short.MAX_VALUE) return Short.MAX_VALUE;
        if (v < Short.MIN_VALUE) return Short.MIN_VALUE;
        return (short) v;
    }

    /** Largest absolute sample, 0..32768. */
    static int peak(short[] buf, int count) {
        int p = 0;
        for (int i = 0; i < count; i++) {
            int v = Math.abs((int) buf[i]);
            if (v > p) p = v;
        }
        return p;
    }
}

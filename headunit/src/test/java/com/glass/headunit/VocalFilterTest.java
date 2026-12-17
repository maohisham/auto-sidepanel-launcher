package com.glass.headunit;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class VocalFilterTest {

    private static final int RATE = 44100;

    private static short[] tone(double hz, double left, double right, int frames) {
        short[] b = new short[frames * 2];
        for (int i = 0; i < frames; i++) {
            double s = Math.sin(2 * Math.PI * hz * i / RATE) * 10000;
            b[2 * i] = (short) (s * left);
            b[2 * i + 1] = (short) (s * right);
        }
        return b;
    }

    /** Peak after the first half second, when the filter has settled. */
    private static int settledPeak(short[] b) {
        int p = 0;
        for (int i = RATE; i < b.length; i++) p = Math.max(p, Math.abs(b[i]));
        return p;
    }

    @Test public void centredVoiceBandIsRemoved() {
        short[] b = tone(1000, 1, 1, RATE * 2);
        new VocalFilter(RATE, 120f).process(b, b.length, true);
        assertTrue("left over " + settledPeak(b), settledPeak(b) < 400);
    }

    @Test public void centredBassIsKept() {
        short[] b = tone(50, 1, 1, RATE * 2);
        new VocalFilter(RATE, 120f).process(b, b.length, true);
        assertTrue("kept only " + settledPeak(b), settledPeak(b) > 5000);
    }

    @Test public void hardPannedInstrumentSurvives() {
        short[] b = tone(1000, 1, 0, RATE * 2);
        new VocalFilter(RATE, 120f).process(b, b.length, true);
        assertTrue("kept only " + settledPeak(b), settledPeak(b) > 3000);
    }

    @Test public void passThroughLeavesAudioAlone() {
        short[] b = tone(1000, 1, 1, 4000);
        short[] copy = b.clone();
        new VocalFilter(RATE, 120f).process(b, b.length, false);
        assertTrue(java.util.Arrays.equals(b, copy));
    }

    @Test public void clampsInsteadOfWrapping() {
        assertTrue(VocalFilter.clamp(40000f) == Short.MAX_VALUE);
        assertTrue(VocalFilter.clamp(-40000f) == Short.MIN_VALUE);
    }
}

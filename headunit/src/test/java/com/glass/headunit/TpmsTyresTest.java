package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TpmsTyresTest {
    private static final long T0 = 1_000_000L;
    private static final float LOW = 2.0f;

    private static TpmsTyres fine(long now) {
        TpmsTyres t = new TpmsTyres();
        t.update(0, 2.3f, 30, 90, false, now); t.update(1, 2.3f, 30, 90, false, now);
        t.update(2, 2.4f, 30, 90, false, now); t.update(3, 2.4f, 30, 90, false, now);
        return t;
    }

    @Test public void allFineShowsNothing() {
        assertEquals("", fine(T0).tag(T0, LOW).text);
        assertEquals(TpmsTyres.NONE, fine(T0).tag(T0, LOW).level);
    }

    @Test public void noReadingsShowsNothing() { assertEquals("", new TpmsTyres().tag(T0, LOW).text); }

    @Test public void aLowTyreShowsAmberWithItsPressure() {
        TpmsTyres t = fine(T0);
        t.update(0, 1.7f, 34, 90, false, T0 + 1000);
        TpmsTyres.Tag tag = t.tag(T0 + 1000, LOW);
        assertEquals(TpmsTyres.LOW, tag.level);
        assertTrue(tag.text.contains("FL 1.7"));
    }

    @Test public void lowClearsOnlyWellAboveTheLimit() {
        TpmsTyres t = new TpmsTyres();
        t.update(1, 1.9f, 30, 90, false, T0);
        t.update(1, 1.9f, 30, 90, false, T0 + 10_000);
        assertEquals(TpmsTyres.LOW, t.level(1, T0 + 10_000, LOW));
        t.update(1, 2.02f, 30, 90, false, T0 + 20_000);   // back over the line, but not by the margin
        assertEquals(TpmsTyres.LOW, t.level(1, T0 + 20_000, LOW));
        t.update(1, 2.2f, 30, 90, false, T0 + 30_000);
        assertEquals(TpmsTyres.NONE, t.level(1, T0 + 30_000, LOW));
        assertEquals("", t.tag(T0 + 30_000, LOW).text);
    }

    @Test public void aFastDropIsALeakAndOutranksLow() {
        TpmsTyres t = fine(T0);
        t.update(0, 1.7f, 30, 90, false, T0 + 1000);                      // low
        t.update(3, 2.4f, 30, 90, false, T0 + 1000);
        t.update(3, 2.1f, 30, 90, false, T0 + 120_000);                   // 0.3 bar in two minutes
        TpmsTyres.Tag tag = t.tag(T0 + 120_000, LOW);
        assertEquals(TpmsTyres.LEAK, tag.level);
        assertTrue(tag.text.contains("RR"));
        assertTrue(tag.text.contains("+1"));   // the low front-left one is counted
    }

    @Test public void aSlowDropIsNotALeak() {
        TpmsTyres t = new TpmsTyres();
        t.update(2, 2.4f, 30, 90, false, T0);
        t.update(2, 2.35f, 30, 90, false, T0 + 5 * 60_000L);
        assertEquals(TpmsTyres.NONE, t.level(2, T0 + 5 * 60_000L, LOW));
    }

    @Test public void aLeakClearsWhenPressureRecovers() {
        TpmsTyres t = new TpmsTyres();
        t.update(3, 2.4f, 30, 90, false, T0);
        t.update(3, 2.1f, 30, 90, false, T0 + 60_000);
        assertEquals(TpmsTyres.LEAK, t.level(3, T0 + 60_000, LOW));
        t.update(3, 2.35f, 30, 90, false, T0 + 120_000);   // pumped up
        assertEquals(TpmsTyres.NONE, t.level(3, T0 + 120_000, LOW));
    }

    @Test public void aTyreNotHeardForFifteenMinutesIsIgnored() {
        TpmsTyres t = new TpmsTyres();
        t.update(0, 1.2f, 30, 90, false, T0);
        assertEquals(TpmsTyres.LOW, t.level(0, T0 + 1000, LOW));
        assertEquals(TpmsTyres.NONE, t.level(0, T0 + TpmsTyres.STALE_MS + 1000, LOW));
    }

    @Test public void agoText() {
        assertEquals("20 s ago", TpmsTyres.ago(20_000));
        assertEquals("3 min ago", TpmsTyres.ago(190_000));
        assertEquals("never", TpmsTyres.ago(-1));
    }
}

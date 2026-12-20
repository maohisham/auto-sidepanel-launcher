package com.glass.headunit;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class QuranRepeatTest {

    private static final long[] S = {5_000, 12_000, 20_000};

    @Test public void tappingCyclesOffAyahSurahAllAndBack() {
        assertEquals(QuranRepeat.AYAH, QuranRepeat.next(QuranRepeat.OFF));
        assertEquals(QuranRepeat.SURAH, QuranRepeat.next(QuranRepeat.AYAH));
        assertEquals(QuranRepeat.LIST, QuranRepeat.next(QuranRepeat.SURAH));
        assertEquals(QuranRepeat.OFF, QuranRepeat.next(QuranRepeat.LIST));
        assertEquals(QuranRepeat.AYAH, QuranRepeat.next(99));   // a bad saved value counts as off
    }

    @Test public void labels() {
        assertEquals("Repeat off", QuranRepeat.label(0));
        assertEquals("Repeat ayah", QuranRepeat.label(1));
        assertEquals("Repeat surah", QuranRepeat.label(2));
        assertEquals("Repeat all", QuranRepeat.label(3));
    }

    @Test public void findsTheAyahBeingRecited() {
        assertEquals(-1, QuranRepeat.indexAt(S, 1_000));   // the Bismillah, before ayah 1
        assertEquals(0, QuranRepeat.indexAt(S, 5_000));
        assertEquals(1, QuranRepeat.indexAt(S, 19_999));
        assertEquals(2, QuranRepeat.indexAt(S, 90_000));
        assertEquals(-1, QuranRepeat.indexAt(new long[0], 100));
        assertEquals(-1, QuranRepeat.indexAt(null, 100));
    }

    @Test public void jumpsBackJustBeforeTheAyahEnds() {
        assertEquals(-1, QuranRepeat.loopTo(S, 30_000, 8_000, 250));
        assertEquals(5_000, QuranRepeat.loopTo(S, 30_000, 11_800, 250));   // ayah 1 about to end
        assertEquals(12_000, QuranRepeat.loopTo(S, 30_000, 19_900, 250));
        assertEquals(20_000, QuranRepeat.loopTo(S, 30_000, 29_800, 250));  // the last ayah ends with the recitation
    }

    @Test public void doesNothingWhenItCannotTell() {
        assertEquals(-1, QuranRepeat.loopTo(S, 0, 29_800, 250));           // last ayah, length unknown
        assertEquals(-1, QuranRepeat.loopTo(S, 30_000, 1_000, 250));       // still in the Bismillah
        assertEquals(-1, QuranRepeat.loopTo(new long[0], 30_000, 5_000, 250));
    }
}

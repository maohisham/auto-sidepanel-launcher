package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class QuranSpeedTest {

    @Test public void tappingStepsThroughTheSpeedsAndWraps() {
        assertEquals(0.75f, QuranSpeed.next(0.5f), 0f);
        assertEquals(1f, QuranSpeed.next(0.75f), 0f);
        assertEquals(1.25f, QuranSpeed.next(1f), 0f);
        assertEquals(2f, QuranSpeed.next(1.5f), 0f);
        assertEquals(0.5f, QuranSpeed.next(2f), 0f);
    }

    @Test public void oddValuesSnapToTheNearestOfferedSpeed() {
        assertEquals(1f, QuranSpeed.clean(0f), 0f);
        assertEquals(1f, QuranSpeed.clean(Float.NaN), 0f);
        assertEquals(2f, QuranSpeed.clean(9f), 0f);
        assertEquals(0.5f, QuranSpeed.clean(0.1f), 0f);
        assertEquals(1.5f, QuranSpeed.clean(1.4f), 0f);
    }

    @Test public void labelsReadLikeThePlayerButtons() {
        assertEquals("1x", QuranSpeed.label(1f));
        assertEquals("0.75x", QuranSpeed.label(0.75f));
        assertEquals("1.5x", QuranSpeed.label(1.5f));
        assertEquals("2x", QuranSpeed.label(2f));
    }

    @Test public void theBarMovesAtTheSpeedOfThePlayer() {
        assertEquals(10_000, MediaProgress.extrapolate(0, 0, 10_000, true, 100_000, 1f));
        assertEquals(20_000, MediaProgress.extrapolate(0, 0, 10_000, true, 100_000, 2f));
        assertEquals(5_000, MediaProgress.extrapolate(0, 0, 10_000, true, 100_000, 0.5f));
        assertEquals(0, MediaProgress.extrapolate(0, 0, 10_000, false, 100_000, 2f));
    }

    @Test public void aSteadyPlayerAtTwiceTheSpeedIsNotASeek() {
        assertFalse(MediaProgress.drifted(0, 0, true, 20_000, 10_000, 2f));
        assertTrue(MediaProgress.drifted(0, 0, true, 20_000, 10_000, 1f));
    }

    @Test public void aLongAyahStartsAtItsTopAndSlidesToItsBottom() {
        assertTrue(LyricFocus.tooTall(900, 800));
        assertFalse(LyricFocus.tooTall(300, 800));
        assertEquals(500, LyricFocus.scrollForTall(500, 1000, 600, 4000, 0f));
        assertEquals(900, LyricFocus.scrollForTall(500, 1000, 600, 4000, 1f));
        assertEquals(700, LyricFocus.scrollForTall(500, 1000, 600, 4000, 0.5f));
        assertEquals(900, LyricFocus.scrollForTall(500, 1000, 600, 4000, 3f));   // never past the end
    }
}

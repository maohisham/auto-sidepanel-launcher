package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DataAgeTest {

    private static final long MIN = 60_000L, H = 60 * MIN, NOW = 1_000_000_000_000L;

    @Test public void freshDataIsNotMarked() { assertEquals("", DataAge.note(NOW - 59 * MIN, NOW)); }

    @Test public void oldDataSaysHowOld() {
        assertEquals("1 h ago", DataAge.note(NOW - 60 * MIN, NOW));
        assertEquals("5 h ago", DataAge.note(NOW - 5 * H, NOW));
    }

    @Test public void unknownTimeIsNotMarked() { assertEquals("", DataAge.note(0, NOW)); }

    @Test public void airQualityIsShownForSixHoursOnly() {
        assertTrue(DataAge.airUsable(NOW - 6 * H, NOW));
        assertFalse(DataAge.airUsable(NOW - 6 * H - 1, NOW));
        assertFalse(DataAge.airUsable(0, NOW));
    }
}

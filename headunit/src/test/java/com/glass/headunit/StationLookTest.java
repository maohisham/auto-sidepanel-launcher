package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class StationLookTest {
    @Test public void initialsFromTheFirstTwoWords() {
        assertEquals("MF", StationLook.initials("Mix FM"));
        assertEquals("FF", StationLook.initials("Fly FM"));
        assertEquals("TR", StationLook.initials("Today's R&B"));
        assertEquals("SR", StationLook.initials("Smooth R&B"));
    }

    @Test public void aSingleWordGivesTwoLettersAndNumbersAreLeftOut() {
        assertEquals("KO", StationLook.initials("Kool 101"));
        assertEquals("BF", StationLook.initials("BFM 89.9"));
        assertEquals("ER", StationLook.initials("era"));
        assertEquals("10", StationLook.initials("101"));
    }

    @Test public void emptyNamesGiveAQuestionMark() {
        assertEquals("?", StationLook.initials(""));
        assertEquals("?", StationLook.initials(null));
        assertEquals("?", StationLook.initials("  "));
    }

    @Test public void hueIsStableAndInRange() {
        assertEquals(StationLook.hue("Kool 101"), StationLook.hue("  kool 101 "));
        for (String n : new String[]{"a", "Hot FM", "Zayan FM", "x".repeat(200), ""}) {
            int h = StationLook.hue(n);
            assertTrue(h >= 0 && h < 360);
        }
    }
}

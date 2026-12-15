package com.glass.headunit;

import static org.junit.Assert.*;

import java.util.Set;
import org.junit.Test;

public class RadioGridLookTest {
    @Test public void autoKeepsToday() {
        RadioGridLook narrow = RadioGridLook.resolve("auto", 333, false, true);
        assertEquals(68, narrow.pictureDp);
        assertEquals(RadioGridFit.columns(333, false), narrow.columns);
        RadioGridLook wide = RadioGridLook.resolve(null, 1000, true, true);
        assertEquals(104, wide.pictureDp); assertEquals(14, wide.nameSp);
        assertEquals(RadioGridFit.columns(1000, true), wide.columns);
    }
    @Test public void sizesGrowAndColumnsShrink() {
        RadioGridLook s = RadioGridLook.resolve("small", 1000, false, true);
        RadioGridLook l = RadioGridLook.resolve("large", 1000, false, true);
        assertTrue(l.pictureDp > s.pictureDp);
        assertTrue(l.columns < s.columns);
        assertTrue(s.columns <= 8 && l.columns >= 2);
    }
    @Test public void heroTakesSpace() {
        assertTrue(RadioGridLook.resolve("medium", 1000, true, true).columns < RadioGridLook.resolve("medium", 1000, false, true).columns);
    }
    @Test public void narrowAlwaysTwoAtLeast() {
        assertEquals(2, RadioGridLook.resolve("large", 200, false, true).columns);
    }
    @Test public void tilesFitTheirColumns() {
        for (String size : new String[]{"auto", "small", "medium", "large"}) for (int w : new int[]{333, 515, 1000}) {
            RadioGridLook k = RadioGridLook.resolve(size, w, false, true);
            int room = (w - 24) / k.columns - 2 * k.marginDp;
            assertTrue(size + " " + w + ": " + k.pictureDp + " in " + room, k.pictureDp <= room || k.columns == 2);
        }
    }
    @Test public void namesFlagIsKept() {
        assertFalse(RadioGridLook.resolve("medium", 600, false, false).names);
    }
    @Test public void stepWalksAndClamps() {
        assertEquals("small", RadioGridLook.step("auto", -1));
        assertEquals("large", RadioGridLook.step("auto", 1));
        assertEquals("medium", RadioGridLook.step("small", 1));
        assertEquals("small", RadioGridLook.step("small", -1));
        assertEquals("large", RadioGridLook.step("large", 1));
        assertEquals("auto", RadioGridLook.clean("huge"));
    }
    @Test public void hiddenRoundTrip() {
        Set<String> h = RadioGridLook.parseHidden("Kool 101\n fly fm \n\n");
        assertEquals(2, h.size());
        assertTrue(RadioGridLook.isHidden(h, "KOOL 101"));
        assertFalse(RadioGridLook.isHidden(h, "Zayan FM"));
        Set<String> h2 = RadioGridLook.withShown(h, "Kool 101", true);
        assertFalse(RadioGridLook.isHidden(h2, "Kool 101"));
        assertEquals("fly fm", RadioGridLook.joinHidden(h2));
        assertTrue(RadioGridLook.isHidden(RadioGridLook.withShown(h2, "Zayan FM", false), "zayan fm"));
        assertTrue(RadioGridLook.parseHidden(null).isEmpty());
    }
    @Test public void plausibleCatchesStaleWidth() {
        assertTrue(RadioGridLook.plausible(380, RadioGridLook.resolve("auto", 380, false, true)));
        assertTrue(RadioGridLook.plausible(1000, RadioGridLook.resolve("auto", 1000, true, true)));
        assertTrue(RadioGridLook.plausible(1000, RadioGridLook.resolve("small", 1000, false, true)));
        assertFalse(RadioGridLook.plausible(0, RadioGridLook.resolve("auto", 380, false, true)));
        // 8 columns of 60 dp pictures counted from a 1920 dp width but laid out in 400 dp
        assertFalse(RadioGridLook.plausible(400, RadioGridLook.resolve("small", 1920, false, true)));
    }
}

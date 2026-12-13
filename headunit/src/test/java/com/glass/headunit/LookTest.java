package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

public class LookTest {

    @After
    public void back() { Look.current = Look.FLAT; }

    @Test
    public void flatIsTheDefaultAndKeepsToday() {
        assertEquals(Look.FLAT, Look.current);
        assertEquals(0, Palette.edge(true));
        assertEquals(0xFF131314, Palette.bg(true));
    }

    @Test
    public void oledIsTrueBlackAtNightAndPlainLightByDay() {
        Look.current = Look.OLED;
        assertEquals(0xFF000000, Palette.bg(true));
        assertTrue(Palette.contrast(Palette.text(true), Palette.card(true)) > 15);
        Look.current = Look.FLAT;
        int flatLight = Palette.bg(false);
        Look.current = Look.OLED;
        assertEquals(flatLight, Palette.bg(false));
        assertEquals(0, Palette.edge(false));
    }

    @Test
    public void frostedGlassHasAnEdgeAndReadableText() {
        Look.current = Look.FROSTED;
        for (boolean dark : new boolean[]{true, false}) {
            assertNotEquals(0, Palette.edge(dark));
            assertNotEquals(Palette.bg(dark), Palette.card(dark));
            assertTrue(Palette.contrast(Palette.text(dark), Palette.card(dark)) > 7);
            assertTrue(Palette.contrast(Palette.dim(dark), Palette.card(dark)) > 4.5);
        }
    }

    @Test
    public void opaqueAndLiquidGlassAreReadableInBothThemes() {
        for (int look : new int[]{Look.OPAQUE, Look.LIQUID}) {
            Look.current = look;
            for (boolean dark : new boolean[]{true, false}) {
                assertNotEquals(0, Palette.edge(dark));
                assertTrue(Palette.contrast(Palette.text(dark), Palette.card(dark)) > 7);
                assertTrue(Palette.contrast(Palette.dim(dark), Palette.card(dark)) > 4.5);
                assertTrue(Palette.contrast(Palette.text(dark), Palette.raised(dark)) > 7);
            }
        }
    }

    @Test
    public void unknownStyleFallsBackIntoRange() {
        assertEquals(Look.FLAT, Look.clamp(-3));
        assertEquals(Look.LIQUID, Look.clamp(9));
    }
}

package com.glass.headunit;

import static org.junit.Assert.*;
import org.junit.Test;

public class LogoFitTest {
    private static int[] edge(int argb, int n) { int[] e = new int[n]; java.util.Arrays.fill(e, argb); return e; }

    @Test public void solidSquareLogoFillsTheTile() {
        LogoFit.Plan p = LogoFit.plan(edge(0xFF1E7A46, 100), 300, 300);
        assertTrue(p.bleed);
        assertEquals(0xFF1E7A46, p.backing);
    }
    @Test public void transparentEdgeGetsWhiteAndRoom() {
        LogoFit.Plan p = LogoFit.plan(edge(0x00000000, 100), 300, 300);
        assertFalse(p.bleed);
        assertEquals(0xFFFFFFFF, p.backing);
    }
    @Test public void wideSolidLogoKeepsRoomOnItsOwnColour() {
        LogoFit.Plan p = LogoFit.plan(edge(0xFF000000, 100), 600, 200);
        assertFalse(p.bleed);
        assertEquals(0xFF000000, p.backing);
    }
    @Test public void whiteSquareFillsToo() {
        LogoFit.Plan p = LogoFit.plan(edge(0xFFFFFFFF, 100), 256, 256);
        assertTrue(p.bleed);
        assertEquals(0xFFFFFFFF, p.backing);
    }
    @Test public void mostlyTransparentEdgeIsTransparent() {
        int[] e = edge(0x00000000, 100);
        for (int i = 0; i < 5; i++) e[i] = 0xFF00FF00;
        assertFalse(LogoFit.plan(e, 100, 100).bleed);
        assertSame(LogoFit.WHITE_FIT, LogoFit.plan(null, 10, 10));
    }
}

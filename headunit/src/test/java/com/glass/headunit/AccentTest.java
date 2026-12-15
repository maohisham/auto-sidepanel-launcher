package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class AccentTest {

    private static final int TAN = 0xFFC9A27E, PINK = 0xFFFF6A88, BLUE = 0xFF4A90D9, YELLOW = 0xFFF2D100;

    private static double lightness(int argb) {
        double r = ((argb >> 16) & 0xFF) / 255.0, g = ((argb >> 8) & 0xFF) / 255.0, b = (argb & 0xFF) / 255.0;
        return (Math.max(r, Math.max(g, b)) + Math.min(r, Math.min(g, b))) / 2;
    }

    private static double hue(int argb) {
        double r = ((argb >> 16) & 0xFF) / 255.0, g = ((argb >> 8) & 0xFF) / 255.0, b = (argb & 0xFF) / 255.0;
        double max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
        if (d == 0) return 0;
        double h = max == r ? ((g - b) / d) % 6 : max == g ? (b - r) / d + 2 : (r - g) / d + 4;
        return (h * 60 + 360) % 360;
    }

    private static int[] fill(int n, int argb) {
        int[] a = new int[n];
        Arrays.fill(a, argb);
        return a;
    }

    @Test
    public void noPixelsGivesNone() {
        assertEquals(0, Accent.dominant(new int[0]));
        assertEquals(0, Accent.dominant(fill(100, 0xFF808080)));
    }

    @Test
    public void ignoresBlackWhiteAndTransparent() {
        int[] px = new int[300];
        Arrays.fill(px, 0, 100, 0xFF000000);
        Arrays.fill(px, 100, 200, 0xFFFFFFFF);
        Arrays.fill(px, 200, 300, 0x00FF0000);
        assertEquals(0, Accent.dominant(px));
    }

    @Test
    public void picksTheCommonColour() {
        int[] px = new int[100];
        Arrays.fill(px, 0, 80, TAN);
        Arrays.fill(px, 80, 100, BLUE);
        int d = Accent.dominant(px);
        assertTrue(d != 0);
        assertEquals(hue(TAN), hue(d), 10.0);
    }

    @Test
    public void darkThemeAccentIsLight() {
        assertTrue(lightness(Accent.forTheme(TAN, true)) >= 0.70 - 0.01);
    }

    @Test
    public void lightThemeAccentIsDark() {
        assertTrue(lightness(Accent.forTheme(TAN, false)) <= 0.38 + 0.01);
    }

    @Test
    public void accentIsReadableAgainstCards() {
        for (int c : new int[]{TAN, PINK, BLUE, YELLOW}) {
            for (boolean dark : new boolean[]{true, false}) {
                assertTrue("colour " + Integer.toHexString(c) + " dark=" + dark,
                        Palette.contrast(Accent.forTheme(c, dark), Palette.card(dark)) >= 3.0);
            }
        }
    }

    @Test
    public void noCoverFallsBackToTheDefaults() {
        assertEquals(PanelStyle.ACCENT_DARK, Accent.forTheme(0, true));
        assertEquals(PanelStyle.ACCENT_LIGHT, Accent.forTheme(0, false));
    }

    @Test
    public void onAccentHasContrast() {
        for (int c : new int[]{TAN, PINK, BLUE, YELLOW}) {
            for (boolean dark : new boolean[]{true, false}) {
                int a = Accent.forTheme(c, dark);
                assertTrue(Palette.contrast(Accent.onAccent(a), a) >= 4.5);
            }
        }
    }

    @Test
    public void liquidBackdropTakesTheAccentsHue() {
        int[] night = Accent.backdropColors(0xFF19E3A5, true);
        assertEquals(3, night.length);
        assertEquals(0xFF0F1218, night[1]);
        assertEquals(hue(0xFF19E3A5), hue(night[0]), 25);   // teal in, teal-ish out (not the old blue and violet)
        assertTrue(lightness(night[0]) < 0.35 && lightness(night[2]) < 0.35);   // deep enough for the cards and text
        int[] day = Accent.backdropColors(0xFF08906B, false);
        assertTrue(lightness(day[0]) > 0.75 && lightness(day[2]) > 0.75);
        assertEquals(hue(0xFFFF6A88), hue(Accent.backdropColors(0xFFFF6A88, true)[0]), 25);
    }
}

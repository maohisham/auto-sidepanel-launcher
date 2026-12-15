package com.glass.headunit;

/** The panel's accent colour: one colour taken from the cover, made readable on the dark or the light cards. Pure. */
final class Accent {

    private Accent() { }

    /** The contrast an accent needs against a card, for buttons and bars (not body text). */
    private static final double MIN_CONTRAST = 3.0;

    /**
     * The most common usable colour in a cover's pixels, or 0 when there is none. Usable means opaque, not grey, not
     * nearly black and not nearly white; fewer than 5% usable pixels counts as none.
     */
    static int dominant(int[] argbPixels) {
        if (argbPixels == null || argbPixels.length == 0) return 0;
        int[] votes = new int[4096];
        int usable = 0;
        for (int p : argbPixels) {
            if ((p >>> 24) < 128) continue;
            int r = (p >> 16) & 0xFF, g = (p >> 8) & 0xFF, b = p & 0xFF;
            int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
            double value = max / 255.0, saturation = max == 0 ? 0 : (max - min) / (double) max;
            if (saturation < 0.20 || value < 0.15 || value > 0.95) continue;
            usable++;
            votes[((r >> 4) << 8) | ((g >> 4) << 4) | (b >> 4)]++;
        }
        if (usable * 20 < argbPixels.length) return 0;
        int best = 0;
        for (int i = 1; i < votes.length; i++) if (votes[i] > votes[best]) best = i;
        int r = ((best >> 8) & 0xF) * 16 + 8, g = ((best >> 4) & 0xF) * 16 + 8, b = (best & 0xF) * 16 + 8;
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /**
     * The accent to draw with: the cover's colour with its hue and saturation, made light enough for the dark cards or
     * dark enough for the light ones. No cover colour (0) gives the default green.
     */
    static int forTheme(int dominantArgb, boolean dark) {
        if (dominantArgb == 0) return dark ? PanelStyle.ACCENT_DARK : PanelStyle.ACCENT_LIGHT;
        float[] hsl = toHsl(dominantArgb);
        int card = Palette.card(dark);
        if (dark) {
            hsl[2] = Math.max(hsl[2], 0.70f);
            int c = fromHsl(hsl);
            while (Palette.contrast(c, card) < MIN_CONTRAST && hsl[2] < 0.95f) { hsl[2] += 0.02f; c = fromHsl(hsl); }
            return c;
        }
        hsl[2] = Math.min(hsl[2], 0.38f);
        int c = fromHsl(hsl);
        while (Palette.contrast(c, card) < MIN_CONTRAST && hsl[2] > 0.10f) { hsl[2] -= 0.02f; c = fromHsl(hsl); }
        return c;
    }

    /**
     * The three corner colours of the Liquid glass backdrop, tinted from the accent's hue: a glow at the top left, the
     * neutral base in the middle, a neighbouring hue at the bottom right (so it is a gradient, not one flat wash).
     * Deep and muted at night, pale by day, so the cards and text stay readable on top.
     */
    static int[] backdropColors(int accentArgb, boolean dark) {
        float h = toHsl(accentArgb)[0];
        if (dark) return new int[]{tint(h - 12f, 0.42f, 0.24f), 0xFF0F1218, tint(h + 22f, 0.38f, 0.19f)};
        return new int[]{tint(h - 12f, 0.90f, 0.86f), 0xFFEEF2F8, tint(h + 22f, 0.80f, 0.88f)};
    }

    private static int tint(float hue, float sat, float light) {
        return fromHsl(new float[]{(hue + 360f) % 360f, sat, light});
    }

    /** Black or white, whichever reads better on the accent (for the icon on a filled button). */
    static int onAccent(int accentArgb) {
        return Palette.contrast(0xFF000000, accentArgb) >= Palette.contrast(0xFFFFFFFF, accentArgb) ? 0xFF000000 : 0xFFFFFFFF;
    }

    /** {hue 0..360, saturation 0..1, lightness 0..1}. */
    private static float[] toHsl(int argb) {
        float r = ((argb >> 16) & 0xFF) / 255f, g = ((argb >> 8) & 0xFF) / 255f, b = (argb & 0xFF) / 255f;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
        float l = (max + min) / 2f, h = 0f, s = 0f;
        if (d > 0f) {
            s = d / (1f - Math.abs(2f * l - 1f));
            if (max == r) h = ((g - b) / d) % 6f; else if (max == g) h = (b - r) / d + 2f; else h = (r - g) / d + 4f;
            h = (h * 60f + 360f) % 360f;
        }
        return new float[]{h, s, l};
    }

    private static int fromHsl(float[] hsl) {
        float h = hsl[0], s = hsl[1], l = Math.max(0f, Math.min(1f, hsl[2]));
        float c = (1f - Math.abs(2f * l - 1f)) * s, x = c * (1f - Math.abs((h / 60f) % 2f - 1f)), m = l - c / 2f;
        float r, g, b;
        if (h < 60f) { r = c; g = x; b = 0; } else if (h < 120f) { r = x; g = c; b = 0; } else if (h < 180f) { r = 0; g = c; b = x; }
        else if (h < 240f) { r = 0; g = x; b = c; } else if (h < 300f) { r = x; g = 0; b = c; } else { r = c; g = 0; b = x; }
        return 0xFF000000 | (Math.round((r + m) * 255) << 16) | (Math.round((g + m) * 255) << 8) | Math.round((b + m) * 255);
    }
}

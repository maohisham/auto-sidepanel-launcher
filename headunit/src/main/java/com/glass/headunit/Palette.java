package com.glass.headunit;

/** The panel's colours in the Android Auto style: soft dark and light surfaces. Pure, so it can be tested. */
final class Palette {

    private Palette() { }

    /** The panel's background (for Frosted glass, its flat mid colour; the screens draw {@link Cards#backdrop} instead). */
    static int bg(boolean dark) {
        if (Look.oled(dark)) return 0xFF000000;
        if (Look.frosted()) return dark ? 0xFF222830 : 0xFFE9EDF2;
        if (Look.opaque()) return dark ? 0xFF14171C : 0xFFE9EDF2;
        if (Look.liquid()) return dark ? 0xFF0F1218 : 0xFFEEF2F8;
        return dark ? 0xFF131314 : 0xFFF1F3F4;
    }

    /** A card on the background. */
    static int card(boolean dark) {
        if (Look.oled(dark)) return 0xFF0A0A0A;
        if (Look.frosted()) return dark ? 0xFF2F3640 : 0xFFF9FAFC;
        if (Look.opaque()) return dark ? 0xFF252B33 : 0xFFF7F9FB;
        if (Look.liquid()) return dark ? 0xFF262E3B : 0xFFF7F9FD;   // opaque stand-in for the see-through card, for contrast maths
        return dark ? 0xFF1F2023 : 0xFFFFFFFF;
    }

    /** A button or chip sitting on a card. */
    static int raised(boolean dark) {
        if (Look.oled(dark)) return 0xFF161616;
        if (Look.frosted()) return dark ? 0xFF39414C : 0xFFFFFFFF;
        if (Look.opaque()) return dark ? 0xFF343B45 : 0xFFFFFFFF;
        if (Look.liquid()) return dark ? 0xFF343E4D : 0xFFFFFFFF;
        return dark ? 0xFF2C2D30 : 0xFFE8EAED;
    }

    /** The empty part of a bar or a switch. */
    static int track(boolean dark) {
        if (Look.oled(dark)) return 0xFF2A2A2A;
        if (Look.frosted() || Look.opaque() || Look.liquid()) return dark ? 0xFF3A4450 : 0xFFD3DAE2;
        return dark ? 0xFF3C4043 : 0xFFD5D9DE;
    }

    /** A thin divider. */
    static int line(boolean dark) {
        if (Look.oled(dark)) return 0xFF1A1A1A;
        if (Look.frosted() || Look.opaque() || Look.liquid()) return dark ? 0xFF2B323B : 0xFFDDE3EA;
        return dark ? 0xFF26272A : 0xFFE3E6EA;
    }

    /** Body text. */
    static int text(boolean dark) { return Look.oled(dark) ? 0xFFF2F2F2 : dark ? 0xFFE8EAED : 0xFF202124; }

    /** Secondary text. */
    static int dim(boolean dark) { return Look.oled(dark) ? 0xFF8F8F8F : dark ? 0xFF9AA0A6 : 0xFF5F6368; }

    /** The thin edge of a card: none in Flat, a light edge in Frosted glass, a hairline in OLED at night; 0 for none. */
    static int edge(boolean dark) {
        if (Look.oled(dark)) return 0xFF1F1F1F;
        if (Look.frosted()) return dark ? 0x33FFFFFF : 0xB3FFFFFF;
        if (Look.opaque()) return dark ? 0xFF3A424D : 0xFFD5DBE3;
        if (Look.liquid()) return dark ? 0x59FFFFFF : 0xF2FFFFFF;   // the bright edge
        return 0;
    }

    /** The WCAG contrast ratio between two opaque colours, from 1 (the same) to 21 (black on white). */
    static double contrast(int argbA, int argbB) {
        double a = luminance(argbA), b = luminance(argbB);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    private static double luminance(int argb) {
        return 0.2126 * channel((argb >> 16) & 0xFF) + 0.7152 * channel((argb >> 8) & 0xFF) + 0.0722 * channel(argb & 0xFF);
    }

    private static double channel(int c) {
        double v = c / 255.0;
        return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }
}

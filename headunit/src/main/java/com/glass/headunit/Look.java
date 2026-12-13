package com.glass.headunit;

/** The panel's style, chosen in Settings > Display: how the cards and the background are drawn, apart from light or dark. */
final class Look {

    static final int FLAT = 0, FROSTED = 1 /* stored as 1: it was called Matte glass before */, OLED = 2, OPAQUE = 3, LIQUID = 4;

    /** The style every screen draws with now. Set when Settings changes it and whenever a screen reads the theme. */
    static volatile int current = FLAT;

    private Look() { }

    static boolean frosted() { return current == FROSTED; }

    /** Opaque glass: solid cards with a glossy top and a depth shadow. */
    static boolean opaque() { return current == OPAQUE; }

    /** Liquid glass: see-through cards over a coloured gradient, a bright edge and a sheen. */
    static boolean liquid() { return current == LIQUID; }

    /** Any look that draws its own gradient background. */
    static boolean gradientBackdrop() { return current == FROSTED || current == LIQUID || current == OPAQUE; }

    /** OLED is true black at night only: by day it is the plain light theme. */
    static boolean oled(boolean dark) { return current == OLED && dark; }

    static int clamp(int v) { return Math.max(FLAT, Math.min(LIQUID, v)); }
}

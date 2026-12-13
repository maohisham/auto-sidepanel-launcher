package com.glass.headunit;

/** The panel's style, chosen in Settings > Display: how the cards and the background are drawn, apart from light or dark. */
final class Look {

    static final int FLAT = 0, MATTE = 1, OLED = 2;

    /** The style every screen draws with now. Set when Settings changes it and whenever a screen reads the theme. */
    static volatile int current = FLAT;

    private Look() { }

    static boolean matte() { return current == MATTE; }

    /** OLED is true black at night only: by day it is the plain light theme. */
    static boolean oled(boolean dark) { return current == OLED && dark; }

    static int clamp(int v) { return Math.max(FLAT, Math.min(OLED, v)); }
}

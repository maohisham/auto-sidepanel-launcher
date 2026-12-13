package com.glass.headunit;

/** How the radio's station grid fits the width of the panel. Pure. */
final class RadioGridFit {

    /** From this panel width on, the playing station gets its own card beside the tiles. */
    static final int HERO_MIN_DP = 700;
    /** The width of that card plus the gap after it. */
    static final int HERO_SPACE_DP = 262;

    private RadioGridFit() { }

    /** A narrower panel (a split) shows small tiles so more stations fit. */
    static boolean dense(int widthDp) { return widthDp < HERO_MIN_DP; }

    /** Small tiles for a screen that is always narrow, like the "Choose music" list: 3 to 6 per row. */
    static int smallColumns(int widthDp) { return Math.max(3, Math.min(6, (widthDp - 24) / 104)); }

    /** Tiles per row: small tiles about 104 dp apart (3 to 6), large ones about 150 dp (2 to 5, less the card when it shows). */
    static int columns(int widthDp, boolean hero) {
        if (dense(widthDp)) return smallColumns(widthDp);
        return Math.max(2, Math.min(5, (widthDp - (hero ? HERO_SPACE_DP : 0) - 40) / 150));
    }
}

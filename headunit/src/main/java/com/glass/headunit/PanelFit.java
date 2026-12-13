package com.glass.headunit;

/**
 * Sizes for a short panel. A wide car screen (for example 1920 x 720) leaves the panel well under 600 dp tall once the
 * bottom bar is there, so the player card uses smaller buttons, a smaller cover and the app chip in the song row, so the
 * buttons are never cut off. Pure.
 */
final class PanelFit {

    private PanelFit() { }

    /** True when the panel (above the bottom bar) is shorter than 600 dp. False until the height is known. */
    static boolean isShort(int panelHeightDp) { return panelHeightDp > 0 && panelHeightDp < 600; }

    /** The play button's size. */
    static int playDp(boolean shortPanel) { return shortPanel ? 42 : 60; }

    /** The other buttons' size (previous, next, shuffle, repeat). */
    static int buttonDp(boolean shortPanel) { return shortPanel ? 34 : 40; }

    /** What the player card needs without any lyrics: padding, song row, progress and buttons (and the chip's own row when not short). */
    static int cardMinDp(boolean shortPanel) {
        return shortPanel ? 16 + 40 + 24 + playDp(true) + 8 : 24 + 31 + 48 + 28 + playDp(false) + 14;
    }

    /** The space above and below each lyric line. */
    static int lyricPadDp(boolean shortPanel) { return shortPanel ? 3 : 6; }

    /** The bottom bar's height. */
    static int barDp(boolean shortScreen) { return shortScreen ? 52 : 68; }

    /** True when the whole window (panel and bottom bar) is short enough for the slim bar. False until known. */
    static boolean isShortScreen(int screenHeightDp) { return screenHeightDp > 0 && screenHeightDp < 600 + 68; }

    /** Room the lyrics always keep on a short panel: about four lines. A tall panel has plenty without a floor. */
    static int lyricsMinDp(boolean shortPanel) { return shortPanel ? 112 : 0; }

    /** What the card plus the lyrics need below the top part of the panel. */
    static int belowHeaderMinDp(boolean shortPanel) { return cardMinDp(shortPanel) + lyricsMinDp(shortPanel); }

    /** How far the lyrics fade at the top and bottom edges. */
    static int fadeDp(boolean shortPanel) { return shortPanel ? 12 : 36; }

    /** The speed's size in sp. */
    static int speedSp(boolean shortPanel) { return shortPanel ? 24 : 30; }

    /** The current lyric line's size, and the other lines', in sp (before the user's text size). */
    static int lyricLitSp(boolean shortPanel) { return shortPanel ? 21 : 26; }
    static int lyricSp(boolean shortPanel) { return shortPanel ? 16 : 18; }

    /** The prayer and weather card's text and spacing: the temperature, the prayer line, the place, the mosque icon, and each half's padding. */
    static int weatherTempSp(boolean shortPanel) { return shortPanel ? 18 : 22; }
    static int prayerSp(boolean shortPanel) { return shortPanel ? 15 : 16; }
    static int placeSp(boolean shortPanel) { return shortPanel ? 11 : 12; }
    static int mosqueSp(boolean shortPanel) { return shortPanel ? 17 : 20; }
    static int cardRowPadDp(boolean shortPanel) { return shortPanel ? 6 : 8; }
}

package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PanelFitTest {

    @Test
    public void aWideCarScreenPanelIsShort() { assertTrue(PanelFit.isShort(472)); }

    @Test
    public void aTallPanelIsNot() { assertFalse(PanelFit.isShort(720)); }

    @Test
    public void notBeforeTheHeightIsKnown() { assertFalse(PanelFit.isShort(0)); }

    @Test
    public void aShortPanelHasSmallerButtons() {
        assertEquals(42, PanelFit.playDp(true));
        assertEquals(60, PanelFit.playDp(false));
        assertEquals(34, PanelFit.buttonDp(true));
        assertEquals(40, PanelFit.buttonDp(false));
    }

    @Test
    public void theCompactPlayerFitsTheRoomLeftOnAShortPanel() {
        // what the card needs without lyrics must fit in what a 472 dp panel leaves after the header
        assertTrue(PanelFit.cardMinDp(true) <= 190);
        assertTrue(PanelFit.cardMinDp(false) >= PanelFit.cardMinDp(true));
    }

    @Test
    public void aShortPanelKeepsRoomForAboutThreeLinesOfLyrics() {
        assertTrue(PanelFit.lyricsMinDp(true) >= 72);
        assertEquals(0, PanelFit.lyricsMinDp(false));
    }

    @Test
    public void theFadeIsSmallEnoughNotToHideShortLyrics() {
        // the fade at each edge must leave the middle of a three-line window readable
        assertTrue(PanelFit.fadeDp(true) * 2 < PanelFit.lyricsMinDp(true) / 2);
        assertEquals(36, PanelFit.fadeDp(false));
    }

    @Test
    public void aShortPanelUsesASmallerSpeedAndLyrics() {
        assertEquals(24, PanelFit.speedSp(true));
        assertEquals(30, PanelFit.speedSp(false));
        assertTrue(PanelFit.lyricLitSp(true) < PanelFit.lyricLitSp(false));
        assertTrue(PanelFit.lyricSp(true) < PanelFit.lyricSp(false));
    }

    @Test
    public void theHeaderLeavesTheCardAndTheLyricsTheirRoom() {
        assertEquals(PanelFit.cardMinDp(true) + PanelFit.lyricsMinDp(true), PanelFit.belowHeaderMinDp(true));
    }

    @Test
    public void aShortScreenHasASlimmerBottomBar() {
        assertEquals(52, PanelFit.barDp(true));
        assertEquals(68, PanelFit.barDp(false));
        assertTrue(PanelFit.isShortScreen(540));
        assertFalse(PanelFit.isShortScreen(800));
        assertFalse(PanelFit.isShortScreen(0));
    }

    @Test
    public void aShortPanelKeepsRoomForFourLinesOfLyrics() {
        // a line is the text (about 1.3 times its size) plus its padding above and below
        double line = PanelFit.lyricSp(true) * 1.3 + 2 * PanelFit.lyricPadDp(true);
        assertTrue(PanelFit.lyricsMinDp(true) >= 4 * line);
        assertEquals(6, PanelFit.lyricPadDp(false));
    }

    @Test
    public void aShortPanelHasASmallerPrayerAndWeatherCard() {
        assertEquals(18, PanelFit.weatherTempSp(true));
        assertEquals(22, PanelFit.weatherTempSp(false));
        assertEquals(15, PanelFit.prayerSp(true));
        assertEquals(16, PanelFit.prayerSp(false));
        assertEquals(11, PanelFit.placeSp(true));
        assertEquals(12, PanelFit.placeSp(false));
        assertEquals(17, PanelFit.mosqueSp(true));
        assertEquals(20, PanelFit.mosqueSp(false));
        assertEquals(6, PanelFit.cardRowPadDp(true));
        assertEquals(8, PanelFit.cardRowPadDp(false));
    }
}

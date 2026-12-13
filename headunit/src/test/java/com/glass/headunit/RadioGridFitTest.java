package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RadioGridFitTest {
    @Test public void aSplitPanelUsesSmallTiles() {
        assertTrue(RadioGridFit.dense(333));
        assertTrue(RadioGridFit.dense(515));
        assertFalse(RadioGridFit.dense(700));
    }

    @Test public void smallTilesGiveThreeToSixColumns() {
        assertEquals(3, RadioGridFit.columns(333, false));
        assertEquals(3, RadioGridFit.columns(300, false));
        assertEquals(4, RadioGridFit.columns(515, false));
        assertEquals(6, RadioGridFit.columns(699, false));
    }

    @Test public void largeTilesLeaveRoomForTheCard() {
        assertEquals(4, RadioGridFit.columns(1000, true));
        assertEquals(5, RadioGridFit.columns(1000, false));
        assertEquals(3, RadioGridFit.columns(900, true));
    }

    @Test public void theChooseMusicGridAlwaysUsesSmallTiles() {
        assertEquals(3, RadioGridFit.smallColumns(333));
        assertEquals(4, RadioGridFit.smallColumns(515));
        assertEquals(6, RadioGridFit.smallColumns(1200));
    }
}

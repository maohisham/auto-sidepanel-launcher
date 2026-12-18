package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SplitPlanTest {

    @Test
    public void mapOnTheLeftPutsTheDividerAtTheMapShare() {
        assertEquals(0.7f, SplitPlan.dividerFraction(0.7f, false), 0.001f);
    }

    @Test
    public void swappedSidesPutTheDividerAtThePanelShare() {
        assertEquals(0.3f, SplitPlan.dividerFraction(0.7f, true), 0.001f);
    }

    @Test
    public void theMapIsFirstWhenItSitsBeforeTheDivider() {
        assertTrue(SplitPlan.mapIsFirst(400f, 1280f * 0.5f));
        assertFalse(SplitPlan.mapIsFirst(900f, 1280f * 0.5f));
    }

    @Test
    public void theShareBelongsToWhicheverSideTheMapIsReallyOn() {
        // the unit put the map on the right: a 70% map needs the divider at 30% from the left
        assertEquals(0.3f, SplitPlan.dividerFraction(0.7f, !SplitPlan.mapIsFirst(900f, 640f)), 0.001f);
        assertEquals(0.7f, SplitPlan.dividerFraction(0.7f, !SplitPlan.mapIsFirst(300f, 640f)), 0.001f);
    }

    @Test
    public void aDividerStillAnimatingIsNotSettled() {
        // seen on the tablet: read at 28% while the split was still opening, it ended at 50%
        assertFalse(SplitPlan.isSettled(0.28f * 3008, 0.50f * 3008));
    }

    @Test
    public void aDividerThatStoppedMovingIsSettled() {
        assertTrue(SplitPlan.isSettled(1504f, 1505f));
        assertTrue(SplitPlan.isSettled(1504f, 1504f));
    }

    @Test
    public void mapFirstWhenThePanelIsOnTheRight() {
        assertEquals("maps", SplitPlan.firstApp(false));
        assertEquals("panel", SplitPlan.firstApp(true));
    }

    @Test
    public void gestureRunsAcrossTheDividerAxis() {
        // landscape: a vertical divider at x = 0.7 of 1280, drag along x at mid-height
        float[] g = SplitPlan.drag(1280, 720, 0.55f, 0.7f);   // fromFraction, toFraction
        assertEquals(1280 * 0.55f, g[0], 0.5f);
        assertEquals(360f, g[1], 0.5f);
        assertEquals(1280 * 0.7f, g[2], 0.5f);
        assertEquals(360f, g[3], 0.5f);
    }

    @Test
    public void portraitScreensDragAlongYBecauseTheDividerIsHorizontal() {
        float[] g = SplitPlan.drag(720, 1280, 0.5f, 0.7f);
        assertEquals(360f, g[0], 0.5f);
        assertEquals(1280 * 0.5f, g[1], 0.5f);
        assertEquals(360f, g[2], 0.5f);
        assertEquals(1280 * 0.7f, g[3], 0.5f);
    }

    @Test
    public void aDividerAlreadyNearTheTargetIsLeftAlone() {
        // the tablet snaps to 66.6%: asking for 70% again must not keep dragging
        assertFalse(SplitPlan.needsDrag(0.666f, 0.70f));
        assertFalse(SplitPlan.needsDrag(0.70f, 0.70f));
    }

    @Test
    public void aFiftyFiftySplitNeedsDraggingToSeventyThirty() {
        assertTrue(SplitPlan.needsDrag(0.50f, 0.70f));
        assertTrue(SplitPlan.needsDrag(0.50f, 0.30f));
    }

    // ---- which route, and what to record ----

    @Test
    public void theMapIsStartedFirstWhenItShouldBeOnTheFirstSide() {
        assertEquals(SplitPlan.ROUTE_MAP_FIRST, SplitPlan.firstRoute(false));      // panel on the right (the default)
        assertEquals(SplitPlan.ROUTE_PANEL_FIRST, SplitPlan.firstRoute(true));     // panel on the left
    }

    @Test
    public void theWantedOrderIsTheOppositeOfTheSwapSetting() {
        assertTrue(SplitPlan.wantedMapFirst(false));
        assertFalse(SplitPlan.wantedMapFirst(true));
    }

    @Test
    public void theLogSaysWhenThereIsNoSplit() {
        assertEquals("layout: no split appeared (route: map first, split action)", SplitPlan.layoutLine(false, null, true, "map first, split action"));
    }

    @Test
    public void theLogSaysWhenTheMapWindowCouldNotBeFound() {
        assertEquals("layout: the split is on but the map window was not found (route: panel opens map)", SplitPlan.layoutLine(true, null, true, "panel opens map"));
    }

    @Test
    public void theLogSaysWhetherTheOrderIsWhatWasAskedFor() {
        assertEquals("layout: map first, panel last, as wanted (route: map first, split action)",
                SplitPlan.layoutLine(true, Boolean.TRUE, true, "map first, split action"));
        assertEquals("layout: map last, panel first, NOT as wanted (route: panel opens map)",
                SplitPlan.layoutLine(true, Boolean.FALSE, true, "panel opens map"));
        assertEquals("layout: map last, panel first, as wanted (route: panel opens map)",
                SplitPlan.layoutLine(true, Boolean.FALSE, false, "panel opens map"));
    }

    @Test
    public void aPanelFillingTheScreenIsNotInASplit() {
        assertEquals(SplitPlan.POS_FULL, SplitPlan.panelPosition(0, 0, 3008, 1880, 3008, 1880));
    }

    @Test
    public void aLandscapePanelOnTheRightIsOnTheLastSide() {
        assertEquals(SplitPlan.POS_LAST, SplitPlan.panelPosition(1516, 0, 1492, 1880, 3008, 1880));
        assertEquals(SplitPlan.POS_FIRST, SplitPlan.panelPosition(0, 0, 1492, 1880, 3008, 1880));
    }

    @Test
    public void aPortraitPanelAtTheBottomIsOnTheLastSide() {
        assertEquals(SplitPlan.POS_LAST, SplitPlan.panelPosition(0, 1516, 1880, 1492, 1880, 3008));
        assertEquals(SplitPlan.POS_FIRST, SplitPlan.panelPosition(0, 0, 1880, 1492, 1880, 3008));
    }

    @Test
    public void panelHandsTheLayoutToTheHelperOnlyWhenTheMapShouldBeFirst() {
        assertTrue(SplitPlan.panelHandsOff(true, true, false, false));
        assertFalse(SplitPlan.panelHandsOff(false, true, false, false));   // no helper: nothing to hand to
        assertFalse(SplitPlan.panelHandsOff(true, false, false, false));   // panel on the left: opening beside it is right
        assertFalse(SplitPlan.panelHandsOff(true, true, true, false));     // the helper asked the panel to open the map
        assertFalse(SplitPlan.panelHandsOff(true, true, false, true));     // the helper already placed the map
    }

    @Test
    public void wrongSideOnlyWhenTheMapWindowWasFoundOnTheOtherSide() {
        assertTrue(SplitPlan.wrongSide(false, true));
        assertTrue(SplitPlan.wrongSide(true, false));
        assertFalse(SplitPlan.wrongSide(true, true));
        assertFalse(SplitPlan.wrongSide(null, true));
    }

    // the Carlinkit after a restart: the divider is drawn at 53% but the panel was given a window for a 70% split
    @Test public void panelWindowOutOfSyncWithTheDivider() {
        assertTrue(SplitPlan.outOfSync(1012, 1359, 1920, 1920, true));
        assertFalse(SplitPlan.outOfSync(1012, 1020, 1920, 1920, true));
        assertFalse(SplitPlan.outOfSync(1012, 1050, 1920, 1920, true));
    }
    @Test public void panelOnTheFirstSideComparesItsRightEdge() {
        assertTrue(SplitPlan.outOfSync(900, 0, 560, 1920, false));
        assertFalse(SplitPlan.outOfSync(900, 0, 890, 1920, false));
    }

    @Test
    public void aFixOfTheSideWaitsHalfAMinuteAfterTheLastOne() {
        assertTrue(SplitPlan.sideFixDue(0L, 5_000L));                 // never fixed
        assertFalse(SplitPlan.sideFixDue(10_000L, 10_000L + 20_000L)); // the last fix is still settling
        assertTrue(SplitPlan.sideFixDue(10_000L, 10_000L + 31_000L));
    }

    @Test
    public void theLayoutWaitsForAWindowHelperThatIsOnButNotConnectedYetRightAfterBoot() {
        assertTrue(SplitPlan.waitForHelper(true, false, 30_000L));    // on, connecting: it lays the screen out itself
        assertFalse(SplitPlan.waitForHelper(false, false, 30_000L));  // off: nothing will come
        assertFalse(SplitPlan.waitForHelper(true, true, 30_000L));    // already connected
        assertFalse(SplitPlan.waitForHelper(true, false, 5 * 60_000L)); // long after boot it will not lay out by itself
    }

    @Test
    public void afterAWakeWithNoSplitTheScreenIsLaidOut() {
        assertEquals(SplitPlan.WAKE_LAYOUT, SplitPlan.wakeAction(true, false, false));
    }

    @Test
    public void afterAWakeWithTheMapOnTheWrongSideTheSideIsPutRight() {
        assertEquals(SplitPlan.WAKE_FIX_SIDE, SplitPlan.wakeAction(true, true, true));
    }

    @Test
    public void afterAWakeWithTheRightSplitNothingHappens() {
        assertEquals(SplitPlan.WAKE_NONE, SplitPlan.wakeAction(true, true, false));
    }

    @Test
    public void afterAWakeNothingOpensWhenTheMapIsNotOpenedAutomatically() {
        assertEquals(SplitPlan.WAKE_NONE, SplitPlan.wakeAction(false, false, false));
    }

    @Test
    public void aHelperThatNeverConnectedLeavesThePanelToOpenTheMapItself() {
        assertEquals(SplitPlan.FALLBACK_OPEN_BESIDE, SplitPlan.fallbackAfterWait(false));
        assertEquals(SplitPlan.FALLBACK_HELPER_LAYOUT, SplitPlan.fallbackAfterWait(true));
    }

    @Test
    public void aUnitThatRefusedTheSplitActionGetsThePanelRoute() {
        // the panel opening the map beside itself needs no split-screen action; a launch from the helper starts no split
        assertEquals(SplitPlan.ROUTE_PANEL_FIRST, SplitPlan.firstRoute(false, true));
        assertEquals(SplitPlan.ROUTE_PANEL_FIRST, SplitPlan.firstRoute(true, true));
    }

    @Test
    public void aUnitThatAcceptsTheSplitActionKeepsTheUsualRoute() {
        assertEquals(SplitPlan.firstRoute(false), SplitPlan.firstRoute(false, false));
        assertEquals(SplitPlan.firstRoute(true), SplitPlan.firstRoute(true, false));
    }

    @Test
    public void thePanelOpensTheMapItselfOnlyWhenThePanelBelongsFirst() {
        // the 12 Dec boot log: panel-on-left OFF, refusal remembered, the panel opened the map beside itself and the
        // unit put the map on the right. The panel must hand that to the helper instead.
        assertFalse(SplitPlan.panelOpensMap(true, false));
        assertFalse(SplitPlan.panelOpensMap(false, false));   // map first: the helper does it
        assertTrue(SplitPlan.panelOpensMap(false, true));     // panel first: the panel always opened the map
        assertTrue(SplitPlan.panelOpensMap(true, true));
    }

    @Test
    public void withTheRefusalRememberedAndThePanelOnTheRightThePanelHandsOffToTheHelper() {
        boolean panelOpens = SplitPlan.panelOpensMap(true, false);
        assertTrue(SplitPlan.panelHandsOff(true, !panelOpens, false, false));
    }

    @Test
    public void onlyATryToStartASplitRecordsARefusal() {
        assertTrue(SplitPlan.toggleTellsRefusal(false));    // not split: the toggle tried to start one
        assertFalse(SplitPlan.toggleTellsRefusal(true));    // split: the toggle tried to leave it (refused in the 12 Dec log)
    }

    @Test
    public void theMapsSideComesFromItsWindowWhenFound() {
        assertTrue(SplitPlan.mapAtEnd(false, 300f, 900f, false));
        assertFalse(SplitPlan.mapAtEnd(true, 1400f, 900f, true));
    }

    @Test
    public void beforeTheMapDrawsThePanelsWindowSaysWhereTheMapIs() {
        // the 12 Dec boot log: panel [0,1344], divider at 1013 px, map window not found yet, panel-on-left OFF.
        // The map is on the last side, so the divider goes to 45% (not 55% from the swap setting).
        assertTrue(SplitPlan.mapAtEnd(null, 672f, 1013f, false));
        assertEquals(0.45f, SplitPlan.dividerFraction(0.55f, SplitPlan.mapAtEnd(null, 672f, 1013f, false)), 0.001f);
        assertFalse(SplitPlan.mapAtEnd(null, 1400f, 900f, true));
    }

    @Test
    public void withNeitherWindowKnownTheSwapSettingStandsIn() {
        assertTrue(SplitPlan.mapAtEnd(null, null, 900f, true));
        assertFalse(SplitPlan.mapAtEnd(null, null, 900f, false));
    }

    @Test
    public void aWrongSidedSplitIsSwappedByRelaunchOnlyWhenTheUnitRefusesTheAction() {
        // the 12 Dec 17:01 boot: map last, panel first, wanted the other way, toggle refused
        assertTrue(SplitPlan.swapByRelaunch(true, true, 0));
        assertFalse(SplitPlan.swapByRelaunch(false, true, 0));   // already right
        assertFalse(SplitPlan.swapByRelaunch(true, false, 0));   // the split action works: it does the fixing
    }

    @Test
    public void theSwapTriesThreeWaysAtMostPerLayout() {
        assertFalse(SplitPlan.swapByRelaunch(true, true, SplitPlan.MAX_SWAPS));
        assertTrue(SplitPlan.swapByRelaunch(true, true, 1));
        assertTrue(SplitPlan.swapByRelaunch(true, true, 2));
        assertFalse(SplitPlan.swapByRelaunch(true, true, 3));
    }

    @Test
    public void aDoubleTapIsTwoShortTapsCloseTogether() {
        long[][] t = SplitPlan.doubleTapTimes();
        assertEquals(2, t.length);
        assertTrue(t[0][1] <= 100 && t[1][1] <= 100);
        long gap = t[1][0] - (t[0][0] + t[0][1]);
        assertTrue(gap > 0 && gap < 300);   // after the first tap lifts, well inside Android's double-tap window
    }

    // ---- after a nudge: do not give up while the panel's window is unknown (18 Dec log, 09:27) ----

    @Test public void aCancelledNudgeWithTheDividerStillThereGoesOnToTheSetting() {
        // Settings opened in the panel and cancelled the drag: the panel's window was unknown, the divider sat at 70%
        assertTrue(SplitPlan.moveAfterNudge(true, false, false));
    }
    @Test public void aNudgeIsFollowedByTheSettingWhenThePanelNowMeetsTheDivider() {
        assertTrue(SplitPlan.moveAfterNudge(true, true, false));
    }
    @Test public void aPanelStillOutOfStepIsLeftAloneSoTheHelperDoesNotFightTheUnit() {
        assertFalse(SplitPlan.moveAfterNudge(true, true, true));
    }
    @Test public void noDividerMeansNothingToMove() {
        assertFalse(SplitPlan.moveAfterNudge(false, false, false));
        assertFalse(SplitPlan.moveAfterNudge(false, true, false));
    }

    @Test public void theStartUpSideCheckIsHeldBackAfterOneCorrection() {
        // a correction at the check, then the check that its own layout schedules lands inside the gap: no second one
        assertTrue(SplitPlan.START_CHECK_MS < SplitPlan.SIDE_FIX_GAP_MS);
        assertFalse(SplitPlan.sideFixDue(1_000L, 1_000L + SplitPlan.START_CHECK_MS));
    }

    @Test public void theSplitActionWaitsAtMostAboutFiveSecondsForTheFirstApp() {
        assertEquals(4000L, SplitPlan.TOGGLE_WAIT_TRIES * SplitPlan.TOGGLE_WAIT_STEP_MS);
        assertTrue(SplitPlan.TOGGLE_WAIT_TRIES * SplitPlan.TOGGLE_WAIT_STEP_MS + SplitPlan.TOGGLE_RETRY_MS < 6000L);
    }

    @Test public void theSwapIsReadBackQuicklyButNotForever() {
        long worst = SplitPlan.SWAP_FIRST_READ_MS + SplitPlan.SWAP_POLL_TRIES * SplitPlan.SWAP_POLL_MS;
        assertTrue(SplitPlan.SWAP_FIRST_READ_MS < 1000L);   // was a flat 2.5 s
        assertTrue(worst <= 3200L);
    }
}

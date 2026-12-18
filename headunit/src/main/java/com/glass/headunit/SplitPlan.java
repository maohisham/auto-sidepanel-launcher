package com.glass.headunit;

/** The decisions behind turning on split-screen: which app goes first, and where the divider should end up. Pure. */
final class SplitPlan {

    private SplitPlan() { }

    /** Where the divider belongs, as a fraction of the screen from the left (or top). mapShare is the effective share. */
    static float dividerFraction(float mapShare, boolean swapSides) { return swapSides ? 1f - mapShare : mapShare; }

    /** True when the divider (centre position in px) has stopped moving between two reads, so a drag will really start on it. */
    static boolean isSettled(float previousCenter, float currentCenter) { return Math.abs(previousCenter - currentCenter) <= 2f; }

    /** True when the map's window lies before the divider (left, or top), judged by where the unit really put it. */
    static boolean mapIsFirst(float mapCenter, float dividerCenter) { return mapCenter < dividerCenter; }

    /** The two ways to lay the screen out at start. */
    static final int ROUTE_PANEL_FIRST = 0, ROUTE_MAP_FIRST = 1;

    /**
     * The route to try first. The panel-first route (the panel opens the map beside itself) leaves the map on whichever
     * side the unit gives a beside-launched app, which on the Carlinkit and Eonon is the last side. So when the map
     * should be on the first side (the default: panel on the right) the map is started first instead.
     */
    static int firstRoute(boolean swapSides) { return swapSides ? ROUTE_PANEL_FIRST : ROUTE_MAP_FIRST; }

    /**
     * The route for this unit: a unit that refused the split-screen action gets the panel route, which needs no such
     * action (the panel opens the map beside itself). The map then lands last; when it belongs first, the sides are
     * swapped afterwards by opening the map beside the panel once more (see swapByRelaunch). Opening the panel beside
     * the map from the helper does not work: with no split yet, a launch from a service does not start one (12 Dec log).
     */
    static int firstRoute(boolean swapSides, boolean splitRefused) { return splitRefused ? ROUTE_PANEL_FIRST : firstRoute(swapSides); }

    /**
     * True when the panel opens the map beside itself at start, rather than leaving it to the window helper: only when
     * the panel belongs first, because the map opened beside the panel lands last. A unit that refuses the split-screen
     * action is no exception any more: the helper opens the panel beside the map there instead.
     */
    static boolean panelOpensMap(boolean splitRefused, boolean swapSides) { return !wantedMapFirst(swapSides); }

    /**
     * Whether a toggle of split-screen says anything about the unit refusing it. Only a toggle that tries to START a split
     * does: some units refuse to leave a split through the same action but start one fine, and remembering that refusal
     * sent every later start down the route that puts the panel on the left.
     */
    static boolean toggleTellsRefusal(boolean wasSplit) { return !wasSplit; }

    /** The most swaps one layout tries: a double tap on the divider bar, the panel opening the map beside itself again, the helper opening the panel beside the map. */
    static final int MAX_SWAPS = 3;

    /**
     * True when the sides should be swapped by opening the map beside the panel once more: the screen is split with the
     * map on the wrong side, the unit won't leave the split with the split-screen action (so the usual fix can't run),
     * and this layout has not tried it yet. On Mau's unit (12 Dec, 16:57) that launch, made from the panel while the
     * split was on with the panel first, came back with the map first and the panel last.
     */
    static boolean swapByRelaunch(boolean wrongSide, boolean splitRefused, int swapsTried) {
        return wrongSide && splitRefused && swapsTried < MAX_SWAPS;
    }

    /**
     * Whether the map is on the last side, for the divider's target. The map's own window decides when it was found;
     * before the map has drawn, the panel's own window does (the map is on the other side of the divider); only when
     * neither is known does the swap setting (the wanted side) stand in. panelCentre is null when the panel is not shown.
     */
    static boolean mapAtEnd(Boolean mapFirst, Float panelCentre, float dividerCentre, boolean swapSides) {
        if (mapFirst != null) return !mapFirst;
        if (panelCentre != null) return panelCentre < dividerCentre;
        return swapSides;
    }

    /** True when the map should be on the first (left or top) side: the panel is not on the left. */
    static boolean wantedMapFirst(boolean swapSides) { return !swapSides; }

    /** One line for the log: where the two apps ended up, and whether that is what the user asked for. */
    static String layoutLine(boolean split, Boolean mapFirst, boolean wantedMapFirst, String route) {
        if (!split) return "layout: no split appeared (route: " + route + ")";
        if (mapFirst == null) return "layout: the split is on but the map window was not found (route: " + route + ")";
        String order = mapFirst ? "map first, panel last" : "map last, panel first";
        return "layout: " + order + (mapFirst == wantedMapFirst ? ", as wanted" : ", NOT as wanted") + " (route: " + route + ")";
    }

    /** Where the panel's own window is on the screen. */
    static final int POS_FULL = 0, POS_FIRST = 1, POS_LAST = 2;

    /** Full screen, or the first (left or top) or last side of a split, along the screen's long axis. */
    static int panelPosition(int left, int top, int w, int h, int screenW, int screenH) {
        if (w >= screenW * 0.9f && h >= screenH * 0.9f) return POS_FULL;
        boolean landscape = screenW >= screenH;
        float panelCentre = landscape ? left + w / 2f : top + h / 2f;
        float screenCentre = landscape ? screenW / 2f : screenH / 2f;
        return panelCentre < screenCentre ? POS_FIRST : POS_LAST;
    }

    /** Split-screen puts the app in front into the left (or top) slot, so that app goes first. */
    static String firstApp(boolean swapSides) { return swapSides ? "panel" : "maps"; }

    /** {x0, y0, x1, y1} of a drag from one divider position to another: along x in landscape, along y in portrait. */
    static float[] drag(int screenW, int screenH, float fromFraction, float toFraction) {
        if (screenW >= screenH) return new float[]{screenW * fromFraction, screenH / 2f, screenW * toFraction, screenH / 2f};
        return new float[]{screenW / 2f, screenH * fromFraction, screenW / 2f, screenH * toFraction};
    }

    /** Whether the divider is far enough from where it should be to be worth dragging (units snap to their own positions). */
    static boolean needsDrag(float currentFraction, float targetFraction) { return Math.abs(currentFraction - targetFraction) > 0.04f; }

    /**
     * True when the panel, about to open the map beside itself on a fresh start, should hand the layout to the window
     * helper instead: opening it beside the panel puts the map on the last side, which is wrong when it should be first.
     * Not when the helper itself started the panel (it asked for the map, or the map is already in place).
     */
    static boolean panelHandsOff(boolean helperRunning, boolean wantedMapFirst, boolean helperAsked, boolean mapReady) {
        return helperRunning && wantedMapFirst && !helperAsked && !mapReady;
    }

    /** True when the screen is split but the map is on the other side from the wanted one (null: the map window was not found). */
    static boolean wrongSide(Boolean mapFirst, boolean wantedMapFirst) { return mapFirst != null && mapFirst != wantedMapFirst; }

    /**
     * True when the panel's window doesn't meet the divider: the unit draws the divider in one place but gave the panel a
     * window sized for another split, so part of the panel's side shows black. The edge facing the divider is compared:
     * the left edge when the panel is on the last side, the right edge when it is first. Positions in px along x.
     */
    static boolean outOfSync(float dividerCenter, int panelLeft, int panelRight, int screenW, boolean panelLast) {
        int edge = panelLast ? panelLeft : panelRight;
        return Math.abs(edge - dividerCenter) > screenW * 0.05f;
    }

    /**
     * After a nudge (a small drag so the unit sizes the panel again): whether to go on to the ordinary move to the
     * setting. The divider must still be there. A panel window that is not known (the panel was covered, e.g. by Settings
     * opening in it, which also cancels the drag) is nothing to wait for: the divider's place is read fresh and moved.
     * Only a panel window that is known and still does not meet the divider is left alone, so the helper doesn't fight the unit.
     */
    static boolean moveAfterNudge(boolean dividerFound, boolean panelKnown, boolean panelOutOfSync) {
        return dividerFound && !(panelKnown && panelOutOfSync);
    }

    /**
     * How long after a layout starts (or the helper connects) the side is checked once more. Shorter than SIDE_FIX_GAP_MS,
     * so the check that follows a correction is held back and one start-up gives one correction at most.
     */
    static final long START_CHECK_MS = 20_000L;

    /** Waiting for the first app's window before the split-screen action: up to TOGGLE_WAIT_TRIES x TOGGLE_WAIT_STEP_MS, then one retry after TOGGLE_RETRY_MS. */
    static final int TOGGLE_WAIT_TRIES = 8;
    static final long TOGGLE_WAIT_STEP_MS = 500L, TOGGLE_RETRY_MS = 1500L;

    /** After a double tap on the divider bar: the first look at the layout, then a look every SWAP_POLL_MS (at most SWAP_POLL_TRIES) until it is right. */
    static final long SWAP_FIRST_READ_MS = 700L, SWAP_POLL_MS = 300L;
    static final int SWAP_POLL_TRIES = 8;

    /** {start ms, duration ms} of the two taps of a double tap: short taps, close enough together to count as a double tap. */
    static long[][] doubleTapTimes() { return new long[][]{{0L, 50L}, {130L, 50L}}; }

    /** A side fix is not started within this long of the last one: the unit is still moving the windows. */
    static final long SIDE_FIX_GAP_MS = 30_000L;

    /** True when enough time has passed since the last side fix (lastFixAt is 0 when there was none). */
    static boolean sideFixDue(long lastFixAt, long nowMs) { return lastFixAt == 0 || nowMs - lastFixAt >= SIDE_FIX_GAP_MS; }

    /**
     * True when the window helper is switched on but not connected yet within three minutes of start-up: it lays the
     * screen out itself the moment it connects, so opening the map beside the panel now would put the map on the wrong side.
     */
    static boolean waitForHelper(boolean helperEnabled, boolean helperConnected, long sinceBootMs) {
        return helperEnabled && !helperConnected && sinceBootMs < 3 * 60_000L;
    }

    /** What the window helper does after a wake from sleep. */
    static final int WAKE_NONE = 0, WAKE_LAYOUT = 1, WAKE_FIX_SIDE = 2;

    /**
     * After a wake: with the map opened automatically, no split means laying the screen out (the unit dropped it while
     * asleep), a split the wrong way round means putting it right, and a right split means nothing to do.
     */
    static int wakeAction(boolean autoOpenMaps, boolean split, boolean wrongSide) {
        if (!autoOpenMaps) return WAKE_NONE;
        if (!split) return WAKE_LAYOUT;
        return wrongSide ? WAKE_FIX_SIDE : WAKE_NONE;
    }

    /** What the panel does when it waited for the window helper at start and the helper has still not laid the screen out. */
    static final int FALLBACK_OPEN_BESIDE = 0, FALLBACK_HELPER_LAYOUT = 1;

    /** A helper that connected after all is asked to lay out; one that never connected leaves the panel to open the map beside itself. */
    static int fallbackAfterWait(boolean helperConnected) { return helperConnected ? FALLBACK_HELPER_LAYOUT : FALLBACK_OPEN_BESIDE; }
}

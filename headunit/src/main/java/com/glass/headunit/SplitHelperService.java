package com.glass.headunit;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.List;

/**
 * The window helper: turns split-screen on, opens the map app and the panel side by side, and moves the divider to the
 * user's ratio. It is an accessibility service because that is what lets an app press the system's split-screen action
 * and drag the divider. Every step is logged, and a failed step leaves the panel as it is (full-screen with its own
 * "Open Maps" button). Behaviour differs between units, so SplitProbeActivity measures each one.
 */
public class SplitHelperService extends AccessibilityService {

    /** After a drag, wait for the system's snap animation to end before reading where the divider is. */
    static final long SETTLE_MS = 1500;
    private static volatile SplitHelperService instance;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private long layoutStartedAt;
    private long sideFixAt;

    static boolean isRunning() { return instance != null; }
    static SplitHelperService get() { return instance; }

    /** Whether the window helper is switched on in Android's Accessibility settings (it may be on but not yet connected). */
    static boolean enabled(android.content.Context c) {
        String on = android.provider.Settings.Secure.getString(c.getContentResolver(), android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return on != null && on.contains(c.getPackageName());
    }

    /** Opens the window helper's own switch, or the Accessibility list when the unit has no page for one service. */
    static void openSwitch(android.app.Activity a) {
        try {
            Intent i = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                    .putExtra(Intent.EXTRA_COMPONENT_NAME, new android.content.ComponentName(a, SplitHelperService.class).flattenToString());
            a.startActivity(i);
            Spike.log("helper: opened its switch");
        } catch (Exception e) {
            Spike.log("helper: no page for its switch (" + e.getClass().getSimpleName() + "), opening the Accessibility list");
            Intents.safeStart(a, new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS), "accessibility settings");
        }
    }

    @Override
    protected void onServiceConnected() {
        instance = this;
        Spike.log("helper: connected");
        // a unit that refused to start a split stays remembered: the panel route plus the double-tap swap puts the sides
        // right, and trying the refused action again cost about 3 s at every start (18 Dec log)
        // Android starts an enabled accessibility service by itself at boot: if this is the boot, lay the screen out
        if (SystemClock.elapsedRealtime() < 3 * 60_000L) handler.postDelayed(this::startLayout, 12_000);
        // connecting later (an update restarted the app, the helper was switched on): the panel may already have opened the
        // map beside itself before the helper was there, which puts the panel on the wrong side. Only a wrong side is fixed.
        else handler.postDelayed(() -> checkSide("the helper connected", true), SplitPlan.START_CHECK_MS);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }

    @Override
    public boolean onUnbind(Intent i) {
        instance = null;
        return super.onUnbind(i);
    }

    // ---- the whole layout ----

    /** Runs the layout after a delay, on the service's own handler (the service stays alive, a receiver's process may not). */
    void startLayoutAfter(long ms) { handler.postDelayed(this::startLayout, ms); }

    /**
     * Panel and the map app side by side at the user's ratio, with the map on the side the user asked for. Does nothing
     * (and returns false) if it already ran in the last minute. The route depends on the wanted side: see SplitPlan.firstRoute.
     */
    boolean startLayout() {
        long now = SystemClock.elapsedRealtime();
        if (layoutStartedAt != 0 && now - layoutStartedAt < 60_000L) { Spike.log("helper: layout already started, skipping"); return false; }
        layoutStartedAt = now;
        swapsTried = 0;
        // the unit can still reshape the split after this layout (it restored the old one with the panel on the wrong side
        // at 09:16 on 18 Dec): look once more a little later and fix a wrong side, at most once (SplitPlan.START_CHECK_MS)
        checkSideLater(SplitPlan.START_CHECK_MS, "check after the start-up layout");
        final Settings s = Settings.of(this);
        String map = MapAppRepo.selected(this);
        if (!MapsAutoOpen.shouldOpen(s.autoOpenMaps(), map != null, true, false)) {
            Spike.log("helper: " + (map == null ? "no map app is installed" : "opening the map app is switched off in Settings") + "; opening only the panel");
            openPanel(false);
            return true;
        }
        Rect d = dividerBounds();
        if (d != null) {
            Boolean mapFirst = mapIsFirst(d, screen().width() >= screen().height());
            if (SplitPlan.wrongSide(mapFirst, SplitPlan.wantedMapFirst(s.swapSides()))) {
                // the split came up the other way round (the unit restored it, or the map was opened beside the panel): start it again
                Spike.log("helper: split-screen is on with the map on the wrong side; leaving it and laying the screen out again");
                if (!toggleSplit()) {
                    // laying it out again from inside the split only repeats the same layout and drags the divider about:
                    // ask the panel to open the map beside itself once more, which swaps the sides on this unit
                    swapByRelaunch("the unit would not leave the split");
                    return true;
                }
                handler.postDelayed(() -> runRoute(s), 1500);
                return true;
            }
            Spike.log("helper: split-screen already on");
            settleThenMove(-1f, 0, 0);
            handler.postDelayed(() -> logLayout("already split"), 3000);
            return true;
        }
        runRoute(s);
        return true;
    }

    /** Lays the screen out by the route for this unit and the wanted side (SplitPlan.firstRoute). */
    private void runRoute(final Settings s) {
        if (SplitPlan.firstRoute(s.swapSides(), s.splitRefused()) == SplitPlan.ROUTE_MAP_FIRST) {
            Spike.log("helper: the map should be on the first side, so starting with the map app and the split-screen action");
            toggleLayout(s, true);
        } else {
            panelRoute(s);
        }
    }

    /** The split-screen action was refused or showed no split: the panel opens the map beside itself instead. */
    private void routeWithoutToggle(final Settings s) { panelRoute(s); }

    private int swapsTried;

    /**
     * The map is on the wrong side and the split-screen action can't be used to start over. The panel opens the map
     * beside itself once more: on a split that is already on with the panel first, this unit answered with the map first
     * (12 Dec 16:57). Once per layout; the result is read back and logged either way.
     */
    private void swapByRelaunch(String why) {
        if (swapsTried >= SplitPlan.MAX_SWAPS) { Spike.log("helper: the sides were already swapped as often as allowed for this layout; leaving them"); return; }
        int attempt = swapsTried++;
        long wait = SplitPlan.SWAP_FIRST_READ_MS;
        if (attempt == 0) {
            // Mau's unit swaps the two apps when the divider bar is double-tapped (the unit refuses the split action and
            // opening the map beside the panel again does not swap them, 18 Dec): the same tap through the gesture API
            Spike.log("helper: " + why + ": double-tapping the divider bar, to swap the sides");
            if (!doubleTapDivider()) { Spike.log("helper: the double tap could not be sent"); wait = 500; }
        } else if (attempt == 1 && PanelActivity.relaunchMap != null) {
            Spike.log("helper: " + why + ": asking the panel to open the map beside itself again, to swap the sides");
            PanelActivity.relaunchMap.run();
            wait = 5000;
        } else {
            // the panel opened beside the map from here: the app opened beside goes to the last side, so this may put the
            // panel there. What happens is read back and logged.
            Spike.log("helper: " + why + ": opening the panel beside the map app, to swap the sides");
            openPanelBeside();
            wait = 5000;
        }
        readBackAfterSwap(attempt, 0, wait);
    }

    /** Looks again every SWAP_POLL_MS until the map is on the wanted side (or SWAP_POLL_TRIES looks), then moves the divider once. */
    private void readBackAfterSwap(int attempt, int tries, long delay) {
        handler.postDelayed(() -> {
            Rect d = dividerBounds();
            Boolean mapFirst = d == null ? null : mapIsFirst(d, screen().width() >= screen().height());
            boolean wrong = SplitPlan.wrongSide(mapFirst, SplitPlan.wantedMapFirst(Settings.of(this).swapSides()));
            if (wrong && tries < SplitPlan.SWAP_POLL_TRIES) { readBackAfterSwap(attempt, tries + 1, SplitPlan.SWAP_POLL_MS); return; }
            logLayout("after the swap " + (attempt + 1));
            settleThenMove(-1f, 0, 0);
        }, delay);
    }

    /**
     * The "Swap sides" button in Setup > Map: the same double tap on the divider bar as the automatic swap. Afterwards the
     * layout is read back and the "Panel on the left" setting follows what the unit really did, so a swap that did not
     * happen is not remembered as wanted. report gets one line for the person (a toast), on the main thread.
     */
    void swapSidesNow(java.util.function.Consumer<String> report) {
        Rect d = dividerBounds();
        final boolean landscape = screen().width() >= screen().height();
        final Boolean before = d == null ? null : mapIsFirst(d, landscape);
        if (d == null || before == null) { report.accept("Swap needs the panel and the map open side by side."); return; }
        Spike.log("helper: Swap sides pressed: double-tapping the divider bar");
        if (!doubleTapDivider()) { report.accept("The unit would not take the tap."); return; }
        pollSwapButton(landscape, before, 0, report);
    }

    private void pollSwapButton(boolean landscape, Boolean before, int tries, java.util.function.Consumer<String> report) {
        handler.postDelayed(() -> {
            Rect d2 = dividerBounds();
            Boolean after = d2 == null ? null : mapIsFirst(d2, landscape);
            if (after != null && after.equals(before) && tries < SplitPlan.SWAP_POLL_TRIES) { pollSwapButton(landscape, before, tries + 1, report); return; }
            logLayout("after the Swap sides button");
            if (after == null) { report.accept("The split went away; nothing changed."); return; }
            if (after.equals(before)) { report.accept("The unit did not swap them."); return; }
            Settings.of(this).setSwapSides(!after);   // map first means the panel is not on the left
            settleThenMove(-1f, 0, 0);
            report.accept(after ? "Swapped: the panel is on the right." : "Swapped: the panel is on the left.");
        }, tries == 0 ? SplitPlan.SWAP_FIRST_READ_MS : SplitPlan.SWAP_POLL_MS);
    }

    /** Two quick taps on the middle of the divider bar. False when there is no divider or the unit refuses the gesture. */
    boolean doubleTapDivider() {
        Rect d = dividerBounds();
        if (d == null) return false;
        float x = d.exactCenterX(), y = d.exactCenterY();
        GestureDescription.Builder b = new GestureDescription.Builder();
        for (long[] t : SplitPlan.doubleTapTimes()) {
            Path p = new Path();
            p.moveTo(x, y);
            b.addStroke(new GestureDescription.StrokeDescription(p, t[0], t[1]));
        }
        boolean sent = dispatchGesture(b.build(), new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription g) { Spike.log(String.format(java.util.Locale.US, "helper: double-tapped the divider bar at %.0f,%.0f", x, y)); }
            @Override public void onCancelled(GestureDescription g) { Spike.log("helper: the double tap on the divider bar was cancelled"); }
        }, null);
        if (!sent) Spike.log("helper: the unit refused the double-tap gesture");
        return sent;
    }

    /** After a layout by the panel route: a map on the wrong side is swapped when the unit can't do it with the split action. */
    private void fixSideAfterLayout(String why) {
        Settings s = Settings.of(this);
        Rect d = dividerBounds();
        if (d == null) return;
        Boolean mapFirst = mapIsFirst(d, screen().width() >= screen().height());
        boolean wrong = SplitPlan.wrongSide(mapFirst, SplitPlan.wantedMapFirst(s.swapSides()));
        if (SplitPlan.swapByRelaunch(wrong, s.splitRefused(), swapsTried)) swapByRelaunch(why);
    }

    /** The panel opens the map beside itself, which makes the system split the screen (the map lands on the unit's own side). */
    private void panelRoute(final Settings s) {
        Spike.log("helper: opening the panel, which opens the map app beside itself");
        Intent beside = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (beside != null) {
            beside.putExtra(PanelActivity.EXTRA_BESIDE, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { startActivity(beside); } catch (Exception e) { Spike.log("helper: could not open the panel (" + e.getClass().getSimpleName() + ")"); }
        }
        handler.postDelayed(() -> {
            if (dividerBounds() == null) toggleLayout(s, false);
            else logLayout("panel opens map");
        }, 6000);
        // later, once the first divider moves are over: the unit puts the map last, so a map that belongs first is swapped
        handler.postDelayed(() -> fixSideAfterLayout("the map landed on the wrong side"), 11_000);
    }

    /**
     * Put one app in front, press the system's split-screen action, then open the other beside it. The first app takes
     * the first side. With fallBack, a unit that refuses the action (or shows no split) gets the panel route instead.
     */
    private void toggleLayout(final Settings s, final boolean fallBack) {
        final boolean panelFirst = "panel".equals(SplitPlan.firstApp(s.swapSides()));
        final String route = (panelFirst ? "panel first" : "map first") + ", split action";
        Spike.log("helper: starting with " + (panelFirst ? "the panel" : "the map app") + " in the first slot");
        if (panelFirst) openPanel(false); else openMaps(false);
        final String firstPkg = panelFirst ? getPackageName() : MapAppRepo.selected(this);
        toggleWhenReady(firstPkg, 0, ok -> {
            if (!ok) {
                Spike.log("helper: the unit refused the split-screen action" + (fallBack ? "; using a route without it" : "; leaving the first app full-screen"));
                if (fallBack) routeWithoutToggle(s);
                return;
            }
            handler.postDelayed(() -> {
                if (panelFirst) openMaps(true); else openPanelBeside();
                settleThenMove(-1f, 0, 0);
                handler.postDelayed(() -> {
                    if (dividerBounds() == null && fallBack) { Spike.log("helper: no split after the split action; using a route without it"); routeWithoutToggle(s); }
                    else logLayout(route);
                }, 7000);
            }, 1200);
        });
    }

    /**
     * Presses the split-screen action once the first app's window is really in front (up to about 5 s; at 12:53 on
     * 18 Dec it was pressed 1 s after the launch and refused), and once more after a refusal. Only a refusal after both
     * is remembered as the unit not starting a split. What the windows looked like is logged with a refusal.
     */
    private void toggleWhenReady(String pkg, int tries, java.util.function.Consumer<Boolean> result) {
        handler.postDelayed(() -> {
            boolean ready = pkg == null || windowActive(pkg);
            if (!ready && tries < SplitPlan.TOGGLE_WAIT_TRIES) { toggleWhenReady(pkg, tries + 1, result); return; }
            if (!ready) Spike.log("helper: " + pkg + " is still not in front; pressing the split-screen action anyway");
            if (toggleSplit(false)) { result.accept(true); return; }
            Spike.log("helper: windows when the split-screen action was refused:\n" + describeWindows());
            handler.postDelayed(() -> {
                boolean ok = toggleSplit(true);
                if (!ok) Spike.log("helper: refused again, so the unit does not start a split this way");
                result.accept(ok);
            }, SplitPlan.TOGGLE_RETRY_MS);
        }, tries == 0 ? 1500 : SplitPlan.TOGGLE_WAIT_STEP_MS);
    }

    private boolean windowActive(String pkg) {
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                android.view.accessibility.AccessibilityNodeInfo root = w.getRoot();
                if (root != null && pkg.contentEquals(root.getPackageName() == null ? "" : root.getPackageName()) && w.isActive()) return true;
            }
        } catch (Exception e) { Spike.log("helper: could not read windows (" + e.getClass().getSimpleName() + ")"); }
        return false;
    }

    /** Opens the panel beside the other app. The map is already in place, so the panel is told not to open it again. */
    private void openPanelBeside() {
        Spike.log("launch: the window helper opens the panel beside the map app");
        Intent i = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (i == null) return;
        i.putExtra(PanelActivity.EXTRA_MAP_READY, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT);
        try { startActivity(i); } catch (Exception e) { Spike.log("helper: could not open the panel beside the map (" + e.getClass().getSimpleName() + ")"); }
    }

    /** Writes where the two apps ended up and whether that is what was asked for, plus every window the helper can see. */
    private void logLayout(String route) {
        Settings s = Settings.of(this);
        Rect d = dividerBounds();
        Boolean mapFirst = d == null ? null : mapIsFirst(d, screen().width() >= screen().height());
        Spike.log(SplitPlan.layoutLine(d != null, mapFirst, SplitPlan.wantedMapFirst(s.swapSides()), route));
        Spike.log("layout: windows\n" + describeWindows());
    }

    /** Waits (up to about 5 s) for a split to appear, then moves the divider to the user's ratio. Call after opening Maps beside the panel. */
    void applyRatioWhenSplit() { waitForDivider(0); }

    private void waitForDivider(int tries) {
        if (dividerBounds() != null) { settleThenMove(-1f, 0, 0); return; }
        if (tries >= 12) { Spike.log("helper: no split appeared, so the ratio was not set"); return; }
        handler.postDelayed(() -> waitForDivider(tries + 1), 400);
    }

    /** The system animates the divider as the split opens: wait until two reads agree, so the drag starts on the divider itself. */
    private void settleThenMove(float previous, int tries, int attempt) {
        // a fresh request (attempt 0, first read) supersedes any older chain still waiting: one chain moves the divider at a time
        final int gen = (previous == -1f && tries == 0 && attempt == 0) ? ++moveGen : moveGen;
        settleThenMove(previous, tries, attempt, gen);
    }

    private void settleThenMove(float previous, int tries, int attempt, int gen) {
        handler.postDelayed(() -> {
            if (gen != moveGen) { Spike.log("helper: a newer divider move replaced this one"); return; }
            Rect d = dividerBounds();
            if (d == null) { Spike.log("helper: the divider went away, so the ratio was not set"); return; }
            Rect screen = screen();
            float c = screen.width() >= screen.height() ? d.exactCenterX() : d.exactCenterY();
            if (!SplitPlan.isSettled(previous, c) && tries < 12) { settleThenMove(c, tries + 1, attempt, gen); return; }
            if (dragging) {
                // a drag is still in the air: do not start another on top of it, ask for one more when it ends
                moveAgain = true;
                Spike.log("helper: the divider is already being dragged; will check it again afterwards");
                return;
            }
            moveDivider(Settings.of(this), attempt);
        }, 500);
    }

    private int moveGen;
    private boolean dragging, moveAgain;

    private void moveDivider(Settings s) { moveDivider(s, 0); }

    private void moveDivider(Settings s, int attempt) {
        Rect screen = screen();
        float share = SplitMath.effective(s.mapShare(), screen.width(), getResources().getDisplayMetrics().density).mapShare;
        Rect d = dividerBounds();
        if (d == null) { Spike.log("helper: no divider found, cannot set the ratio"); return; }
        boolean landscape = screen.width() >= screen.height();
        // the unit decides which side the second app lands on, so the map's share goes to the side the map really is on
        Boolean mapFirst = mapIsFirst(d, landscape);
        // before the map has drawn its window, the panel's own window says which side the map is on
        Rect p0 = panelBounds;
        Float panelCentre = p0 == null || p0.width() >= screen.width() * 0.9f ? null : (landscape ? p0.exactCenterX() : p0.exactCenterY());
        float dividerCentre = landscape ? d.exactCenterX() : d.exactCenterY();
        boolean mapAtEnd = SplitPlan.mapAtEnd(mapFirst, panelCentre, dividerCentre, s.swapSides());
        // a wrong side is swapped before anything is dragged: the divider is moved once, after the swap (18 Dec: the drags
        // made while the map was on the wrong side were thrown away by the swap, and the swap itself waited 11 s)
        if (SplitPlan.swapByRelaunch(SplitPlan.wrongSide(mapFirst, SplitPlan.wantedMapFirst(s.swapSides())), s.splitRefused(), swapsTried)) {
            swapByRelaunch("the map is on the wrong side");
            return;
        }
        float target = SplitPlan.dividerFraction(share, mapAtEnd);
        float now = landscape ? d.exactCenterX() / screen.width() : d.exactCenterY() / screen.height();
        Spike.log(String.format(java.util.Locale.US, "helper: map share %.0f%%, map is %s, divider at %.0f%% -> target %.0f%%",
                share * 100, mapFirst != null ? (mapFirst ? "first" : "last")
                        : panelCentre != null ? (mapAtEnd ? "last (judged by the panel's window)" : "first (judged by the panel's window)")
                        : "on an unknown side (using the swap setting)", now * 100, target * 100));
        if (!SplitPlan.needsDrag(now, target)) {
            Rect p = panelBounds;
            if (attempt == 0 && landscape && p != null && p.width() < screen.width() * 0.9f
                    && SplitPlan.outOfSync(d.exactCenterX(), p.left, p.right, screen.width(), p.centerX() > d.exactCenterX())) {
                // the unit drew the divider here but sized the panel's window for another split (black beside the panel):
                // a small drag away and back makes it size both sides again
                float nudge = now + (target >= now ? 0.02f : -0.02f);   // a small drag towards the setting; the unit snaps it
                Spike.log(String.format(java.util.Locale.US, "helper: the panel's window (%d-%d px) doesn't meet the divider at %.0f px; nudging it so the unit sizes the panel again",
                        p.left, p.right, d.exactCenterX()));
                // no second drag afterwards: until the unit settles, the divider's reported place can be the stale one
                dragDivider(now, nudge, this::logSync);
                return;
            }
            Spike.log(String.format(java.util.Locale.US, "helper: divider already near %.0f%%, leaving it", now * 100));
            return;
        }
        // after the drag, check the divider really arrived; try again if it missed (twice at most: the unit can overshoot)
        dragDivider(now, target, attempt < 2 ? () -> settleThenMove(-1f, 0, attempt + 1) : null);
    }

    /** After a nudge: where the divider and the panel's window ended up, then the ratio once they agree. */
    private void logSync() {
        Rect d = dividerBounds();
        Rect p = panelBounds;
        Spike.log("helper: after the nudge, divider " + (d == null ? "gone" : d.toShortString()) + ", panel " + (p == null ? "not shown" : p.toShortString()));
        // once the divider and the panel agree (or the panel's window is not known, so there is nothing to compare), the
        // divider's place can be trusted: one ordinary move to the setting (attempt 1, so no second nudge)
        boolean panelOutOfSync = p != null && SplitPlan.outOfSync(d == null ? 0 : d.exactCenterX(), p.left, p.right, screen().width(), p.centerX() > (d == null ? 0 : d.exactCenterX()));
        if (SplitPlan.moveAfterNudge(d != null, p != null, panelOutOfSync))
            handler.postDelayed(() -> settleThenMove(-1f, 1, 1, moveGen), 1500);   // the unit is still settling right after the nudge
    }

    /** Moves the divider to the ratio right now when the screen is already split (used when Settings changes the ratio). */
    void applyRatioIfSplit() {
        swapsTried = 0;   // a changed "Panel on the left" setting may need the apps swapped again
        if (dividerBounds() != null) settleThenMove(-1f, 0, 0);
    }

    /** Whether the map app's window is before the divider (left or top); null when its window cannot be found. */
    private Boolean mapIsFirst(Rect divider, boolean landscape) {
        String map = MapAppRepo.selected(this);
        if (map == null) return null;
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                android.view.accessibility.AccessibilityNodeInfo root = w.getRoot();
                if (root == null) continue;
                boolean mine = map.contentEquals(root.getPackageName() == null ? "" : root.getPackageName());
                if (!mine) continue;
                Rect r = new Rect();
                w.getBoundsInScreen(r);
                return SplitPlan.mapIsFirst(landscape ? r.exactCenterX() : r.exactCenterY(), landscape ? divider.exactCenterX() : divider.exactCenterY());
            }
        } catch (Exception e) { Spike.log("helper: could not find the map window (" + e.getClass().getSimpleName() + ")"); }
        return null;
    }

    // ---- single steps (also used by SplitProbeActivity) ----

    boolean isSplit() { return dividerBounds() != null; }

    private final OnceGate fullScreenGate = new OnceGate(3000);

    /** Opens an app over the whole screen: leaves the split first when there is one (the app would otherwise take a half). */
    void openFullScreen(String pkg) {
        if (!fullScreenGate.tryStart(SystemClock.elapsedRealtime())) { Spike.log("helper: already opening full screen, ignoring the repeat"); return; }
        if (!isSplit()) { launch(pkg, false); fullScreenGate.done(); return; }
        Spike.log("helper: leaving the split to open " + pkg + " full screen");
        if (!toggleSplit()) {
            Spike.log("helper: the unit refused to leave the split; opening " + pkg + " as it is");
            launch(pkg, false);
            fullScreenGate.done();
            return;
        }
        handler.postDelayed(() -> { launch(pkg, false); fullScreenGate.done(); }, 1200);
    }

    /** Opens Settings over the whole screen: leaves the split first when there is one, as for the Android Auto app. */
    void openSettingsFullScreen() {
        if (!fullScreenGate.tryStart(SystemClock.elapsedRealtime())) { Spike.log("helper: already opening full screen, ignoring the repeat"); return; }
        boolean wasSplit = isSplit();
        if (wasSplit && !toggleSplit()) {
            Spike.log("helper: the unit refused to leave the split; opening Settings as it is");
            openSettings(false, false);
            return;
        }
        if (wasSplit) {
            Spike.log("helper: leaving the split to open Settings full screen");
            handler.postDelayed(() -> openSettings(true, true), 1200);
        } else openSettings(true, false);
    }

    private void openSettings(boolean full, boolean wasSplit) {
        Intent i = new Intent(this, SettingsActivity.class).putExtra(SettingsActivity.EXTRA_FULL, full)
                .putExtra(SettingsActivity.EXTRA_WAS_SPLIT, wasSplit).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { startActivity(i); Spike.log("helper: opened Settings" + (full ? " full screen" : "")); }
        catch (Exception e) { Spike.log("helper: could not open Settings (" + e.getClass().getSimpleName() + ")"); }
        fullScreenGate.done();
    }

    /**
     * After the unit wakes from sleep: if the split is gone (the unit dropped it while asleep) or came back with the map
     * on the wrong side, lay the screen out again. Does nothing when the split is right or Maps is not opened automatically.
     */
    void checkSideLater(long ms, String why) { handler.postDelayed(() -> checkSide(why, false), ms); }

    /** onlyIfWrong: a missing split is left alone (the helper just connected; nobody asked for a layout). */
    private void checkSide(String why, boolean onlyIfWrong) {
        Settings s = Settings.of(this);
        Rect d = dividerBounds();
        Boolean mapFirst = d == null ? null : mapIsFirst(d, screen().width() >= screen().height());
        boolean wrong = d != null && SplitPlan.wrongSide(mapFirst, SplitPlan.wantedMapFirst(s.swapSides()));
        if (onlyIfWrong && d == null) { Spike.log("helper: " + why + ": no split, leaving the screen as it is"); return; }
        int action = SplitPlan.wakeAction(s.autoOpenMaps(), d != null, wrong);
        if (action == SplitPlan.WAKE_NONE) { Spike.log("helper: " + why + ": " + (d == null ? "no split, and the map is not opened automatically" : "the panel is on the wanted side")); return; }
        long now = SystemClock.elapsedRealtime();
        if (!SplitPlan.sideFixDue(sideFixAt, now)) { Spike.log("helper: " + why + ": the screen was laid out a moment ago, waiting"); return; }
        sideFixAt = now;
        layoutStartedAt = 0;   // the one-minute guard is for a layout that just ran; this one is about a layout the unit changed
        Spike.log("helper: " + why + ": " + (action == SplitPlan.WAKE_LAYOUT ? "no split after the wake, laying the screen out" : "the map is on the wrong side, laying the screen out again"));
        startLayout();
    }

    /** Lays the panel and map out again after full-screen Settings closed, even within a minute of the last layout. */
    void restoreLayout() {
        layoutStartedAt = 0;
        startLayout();
    }

    boolean toggleSplit() { return toggleSplit(true); }

    /** record false: a refusal is not remembered yet (the caller will try once more). */
    boolean toggleSplit(boolean record) {
        boolean wasSplit = isSplit();
        boolean ok = performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN);
        Spike.log("helper: toggle split-screen" + (wasSplit ? " (to leave it)" : "") + " -> " + (ok ? "accepted" : "refused"));
        // a unit that refuses to START a split gets a route without the action from now on; refusing to leave one says nothing about that
        if (record && SplitPlan.toggleTellsRefusal(wasSplit)) Settings.of(this).setSplitRefused(!ok);
        return ok;
    }

    void openMaps(boolean adjacent) {
        String map = MapAppRepo.selected(this);
        if (map == null) { Spike.log("helper: no map app to open"); return; }
        launch(map, adjacent);
    }

    void openPanel(boolean adjacent) { launch(getPackageName(), adjacent); }

    private void launch(String pkg, boolean adjacent) {
        Spike.log("launch: the window helper opens " + pkg + (adjacent ? " beside the other app" : ""));
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) { Spike.log("helper: cannot launch " + pkg); return; }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | (adjacent ? Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT | Intent.FLAG_ACTIVITY_MULTIPLE_TASK : 0));
        try {
            startActivity(i);
            Spike.log("helper: launched " + pkg + (adjacent ? " beside the other app" : ""));
        } catch (Exception e) {
            Spike.log("helper: could not launch " + pkg + " (" + e.getClass().getSimpleName() + ")");
        }
    }

    /** The system's divider window, or null when the screen is not split. */
    Rect dividerBounds() {
        try {
            List<AccessibilityWindowInfo> ws = getWindows();
            for (AccessibilityWindowInfo w : ws) {
                if (w.getType() == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER) {
                    Rect r = new Rect();
                    w.getBoundsInScreen(r);
                    return r;
                }
            }
        } catch (Exception e) { Spike.log("helper: could not read windows (" + e.getClass().getSimpleName() + ")"); }
        return null;
    }

    /** Every window the helper can see, one line each, for the probe screen. */
    String describeWindows() {
        StringBuilder sb = new StringBuilder();
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                Rect r = new Rect();
                w.getBoundsInScreen(r);
                android.view.accessibility.AccessibilityNodeInfo root = w.getRoot();
                String pkg = root == null || root.getPackageName() == null ? "" : " " + root.getPackageName();
                sb.append("type ").append(w.getType()).append(" ").append(r.toShortString()).append(pkg).append(w.isActive() ? " active" : "").append('\n');
            }
        } catch (Exception e) { sb.append("error ").append(e.getMessage()); }
        return sb.toString();
    }

    /** The panel's own window as the system sized it (set by PanelActivity when shown or resized); null when not known. */
    static volatile Rect panelBounds;

    Rect screen() { return getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds(); }

    /**
     * Drags the divider from one position to another (fractions of the screen), then holds the finger still for a moment
     * before letting go: a release while still moving reads as a fling, and the unit carries the divider on to its next
     * snap position. done runs afterwards.
     */
    void dragDivider(float fromFraction, float toFraction, Runnable doneAfter) {
        dragging = true;
        // when something asked for a move while this drag was in the air, that newer request replaces the follow-up
        final Runnable done = () -> {
            dragging = false;
            if (moveAgain) { moveAgain = false; settleThenMove(-1f, 0, 0); return; }
            if (doneAfter != null) doneAfter.run();
        };
        Rect b = screen();
        float[] g = SplitPlan.drag(b.width(), b.height(), fromFraction, toFraction);
        Path p = new Path();
        p.moveTo(g[0], g[1]);
        p.lineTo(g[2], g[3]);
        GestureDescription.StrokeDescription move = new GestureDescription.StrokeDescription(p, 0, 600, true);
        GestureResultCallback finished = new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription d) {
                Spike.log(String.format(java.util.Locale.US, "helper: dragged the divider %.0f%% -> %.0f%%", fromFraction * 100, toFraction * 100));
                handler.postDelayed(done, SETTLE_MS);
            }
            @Override public void onCancelled(GestureDescription d) {
                Spike.log("helper: the divider drag was cancelled; reading where the divider is before going on");
                handler.postDelayed(done, SETTLE_MS);
            }
        };
        boolean sent = dispatchGesture(new GestureDescription.Builder().addStroke(move).build(), new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription d) {
                Path hold = new Path();
                hold.moveTo(g[2], g[3]);
                hold.lineTo(g[2] + 0.5f, g[3]);
                boolean held = dispatchGesture(new GestureDescription.Builder().addStroke(move.continueStroke(hold, 0, 350, false)).build(), finished, null);
                if (!held) finished.onCompleted(d);
            }
            @Override public void onCancelled(GestureDescription d) { finished.onCancelled(d); }
        }, null);
        if (!sent) { Spike.log("helper: the unit refused the divider gesture"); done.run(); }
    }
}

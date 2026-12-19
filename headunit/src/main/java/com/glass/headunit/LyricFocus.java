package com.glass.headunit;

/** Where the lyrics scroll to: the current line sits about a third of the way down the view, so the next lines are visible. Pure. */
final class LyricFocus {

    private LyricFocus() { }

    /** How far down the view the middle of the current line should be. */
    static final float FRACTION = 0.33f;

    /** True when a line is too tall for the view to show in one piece (a long ayah at a large text size). */
    static boolean tooTall(int lineHeightPx, int viewHeightPx) { return lineHeightPx > viewHeightPx * 0.85f; }

    /** For a line taller than the view: its top at the view's top at first, then sliding down to its bottom as the line is recited (progress 0..1). */
    static int scrollForTall(int lineTopPx, int lineHeightPx, int viewHeightPx, int contentHeightPx, float progress) {
        float p = Math.max(0f, Math.min(1f, progress));
        int travel = Math.max(0, lineHeightPx - viewHeightPx);
        int want = lineTopPx + Math.round(travel * p);
        int max = Math.max(0, contentHeightPx - viewHeightPx);
        return Math.max(0, Math.min(want, max));
    }

    /** The scroll offset that puts the middle of the line at a third of the view's height, kept inside the content. */
    static int scrollFor(int lineTopPx, int lineHeightPx, int viewHeightPx, int contentHeightPx) {
        int want = lineTopPx + lineHeightPx / 2 - Math.round(viewHeightPx * FRACTION);
        int max = Math.max(0, contentHeightPx - viewHeightPx);
        return Math.max(0, Math.min(want, max));
    }
}

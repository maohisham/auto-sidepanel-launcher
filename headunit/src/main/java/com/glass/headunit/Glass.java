package com.glass.headunit;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.widget.Button;

/**
 * The frosted look: a translucent fill that is lighter at the top, a thin light edge, and a visibly brighter fill while
 * pressed. A real blur behind a view is not possible inside a split-screen window, so this is translucency and an edge.
 */
final class Glass {

    private Glass() { }

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    /** A solid accent rounded rectangle (the selected tab): the same shape as an unselected glass button, filled with the accent. */
    static Drawable solidAccentRect(Context c, boolean dark, float radiusDp) {
        int a = PanelStyle.accent(dark);
        int dim = 0xFF000000 | ((((a >> 16) & 0xFF) * 85 / 100) << 16) | ((((a >> 8) & 0xFF) * 85 / 100) << 8) | ((a & 0xFF) * 85 / 100);
        GradientDrawable pressed = new GradientDrawable(), normal = new GradientDrawable();
        pressed.setCornerRadius(dp(c, radiusDp));
        pressed.setColor(dim);
        normal.setCornerRadius(dp(c, radiusDp));
        normal.setColor(0xFF000000 | (a & 0x00FFFFFF));
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, pressed);
        s.addState(new int[]{}, normal);
        return s;
    }

    /** The play button: a solid accent circle, a little darker while pressed. */
    static Drawable solidAccent(Context c, boolean dark) {
        int a = PanelStyle.accent(dark);
        GradientDrawable pressed = new GradientDrawable(), normal = new GradientDrawable();
        pressed.setShape(GradientDrawable.OVAL);
        pressed.setColor(0xFF000000 | ((((a >> 16) & 0xFF) * 85 / 100) << 16) | ((((a >> 8) & 0xFF) * 85 / 100) << 8) | ((a & 0xFF) * 85 / 100));
        normal.setShape(GradientDrawable.OVAL);
        normal.setColor(0xFF000000 | (a & 0x00FFFFFF));
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, pressed);
        s.addState(new int[]{}, normal);
        return s;
    }

    /** A glass background: a circle or a rounded rectangle, plain or tinted with the accent (for the main or switched-on button). */
    static Drawable button(Context c, boolean dark, boolean circle, boolean accent, float radiusDp) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, shape(c, dark, circle, accent, true, radiusDp));
        s.addState(new int[]{}, shape(c, dark, circle, accent, false, radiusDp));
        return s;
    }

    private static Drawable shape(Context c, boolean dark, boolean circle, boolean accent, boolean pressed, float radiusDp) {
        int fill, edge;
        if (accent) {
            int a = PanelStyle.accent(dark) & 0x00FFFFFF;
            fill = (pressed ? 0x66000000 : 0x47000000) | a;
            edge = 0x99000000 | a;
        } else {
            fill = pressed ? Palette.track(dark) : Palette.raised(dark);
            edge = 0;
        }
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        if (circle) g.setShape(GradientDrawable.OVAL); else g.setCornerRadius(dp(c, radiusDp));
        if (edge != 0) g.setStroke(Math.max(1, dp(c, 1)), edge);
        return g;
    }

    /** A transparent area that lights up softly while pressed, for tappable parts inside a glass card. */
    static Drawable pressOverlay(Context c, boolean dark, float radiusDp) {
        GradientDrawable pressed = new GradientDrawable();
        pressed.setCornerRadius(dp(c, radiusDp));
        pressed.setColor(dark ? 0x33FFFFFF : 0x2A0C1626);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, pressed);
        s.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(0));
        return s;
    }

    /** A rounded glass text button, for the few places that still need words. */
    static Button textButton(Context c, String label, boolean dark, Runnable onClick) {
        Button b = new Button(c);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextColor(PanelStyle.fg(dark));
        b.setBackground(button(c, dark, false, false, 14));
        b.setMinHeight(dp(c, 48));
        b.setOnClickListener(v -> onClick.run());
        return b;
    }
}

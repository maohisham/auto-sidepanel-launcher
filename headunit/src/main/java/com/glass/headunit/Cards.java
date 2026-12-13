package com.glass.headunit;

import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

/** The rounded cards the panel's content sits on, in the current theme and style. */
final class Cards {

    private Cards() { }

    /** A card's corner radius in dp. */
    static final float RADIUS_DP = 22f;

    /** A card on the panel's background. */
    static Drawable card(Context c, boolean dark) { return rounded(c, dark, Palette.card(dark), true); }

    /** A button or chip sitting on a card. */
    static Drawable raised(Context c, boolean dark) { return rounded(c, dark, Palette.raised(dark), false); }

    /** Makes a view a card: the card shape, and a soft shadow in the light theme. */
    static void apply(View v, boolean dark) {
        v.setBackground(card(v.getContext(), dark));
        v.setElevation(dark || Look.matte() ? 0f : Glass.dp(v.getContext(), 2));
    }

    /** The panel's background: a flat colour, or in Matte glass a soft gradient that the cards sit on. */
    static Drawable backdrop(boolean dark) {
        if (!Look.matte()) return new ColorDrawable(Palette.bg(dark));
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                dark ? new int[]{0xFF2A3340, 0xFF161A20, 0xFF0F1216} : new int[]{0xFFFFFFFF, 0xFFE6EBF1, 0xFFD9E0E8});
    }

    private static Drawable rounded(Context c, boolean dark, int color, boolean big) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(Glass.dp(c, RADIUS_DP));
        int edge = Palette.edge(dark);
        if (edge != 0 && big) g.setStroke(Math.max(1, Glass.dp(c, 1)), edge);
        else if (edge != 0 && Look.matte()) g.setStroke(Math.max(1, Glass.dp(c, 1)), Palette.edge(dark) & 0x00FFFFFF | 0x14000000);
        return g;
    }
}

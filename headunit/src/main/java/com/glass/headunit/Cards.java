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

    private static float radiusDp() { return Look.liquid() ? 26f : RADIUS_DP; }

    /** A card on the panel's background. */
    static Drawable card(Context c, boolean dark) { return rounded(c, dark, Palette.card(dark), true); }

    /** A button or chip sitting on a card. */
    static Drawable raised(Context c, boolean dark) { return rounded(c, dark, Palette.raised(dark), false); }

    /** Makes a view a card: the card shape, and a soft shadow in the light theme. */
    static void apply(View v, boolean dark) {
        v.setBackground(card(v.getContext(), dark));
        v.setElevation(dark || Look.gradientBackdrop() ? 0f : Glass.dp(v.getContext(), 2));
    }

    /** The panel's background: a flat colour, or in Frosted glass a hazy gradient that the cards sit on. */
    static Drawable backdrop(boolean dark) {
        if (Look.liquid()) {   // a soft blue glow at the top left, a violet one at the bottom right: the glass has something to catch
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    dark ? new int[]{0xFF2E4D75, 0xFF0F1218, 0xFF4A2D63} : new int[]{0xFFBCD7FF, 0xFFEEF2F8, 0xFFF0C8EE});
            return g;
        }
        if (Look.opaque()) return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                dark ? new int[]{0xFF1A1E24, 0xFF101317} : new int[]{0xFFF2F5F9, 0xFFE2E7EE});
        if (!Look.frosted()) return new ColorDrawable(Palette.bg(dark));
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                dark ? new int[]{0xFF475365, 0xFF2A313B, 0xFF1C2128} : new int[]{0xFFFFFFFF, 0xFFE9EDF2, 0xFFDCE2EA});
    }

    private static Drawable rounded(Context c, boolean dark, int color, boolean big) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        if (Look.frosted()) {   // milky: a pale haze across the top left that fades into the card
            g.setOrientation(GradientDrawable.Orientation.TL_BR);
            g.setColors(new int[]{lighten(color, big ? 0.10f : 0.12f), color, lighten(color, 0.03f)});
        } else if (Look.opaque()) {   // solid, with a lighter top and a darker bottom, like a glossy slab
            g.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
            g.setColors(new int[]{lighten(color, big ? 0.07f : 0.09f), color});
        } else if (Look.liquid()) {   // see-through: a diagonal sheen over what is behind it
            g.setOrientation(GradientDrawable.Orientation.TL_BR);
            int hi = dark ? 0x33FFFFFF : 0xD9FFFFFF, lo = dark ? 0x0DFFFFFF : 0x66FFFFFF;
            if (!big) { hi = dark ? 0x42FFFFFF : 0xF2FFFFFF; lo = dark ? 0x14FFFFFF : 0x99FFFFFF; }
            g.setColors(new int[]{hi, lo, (hi & 0x00FFFFFF) | ((hi >>> 24) * 3 / 5 << 24)});
        }
        g.setCornerRadius(Glass.dp(c, radiusDp()));
        int edge = Palette.edge(dark);
        if (edge != 0 && big) g.setStroke(Math.max(1, Glass.dp(c, 1)), edge);
        else if (edge != 0 && (Look.frosted() || Look.liquid())) g.setStroke(Math.max(1, Glass.dp(c, 1)), Palette.edge(dark) & 0x00FFFFFF | 0x14000000);
        return g;
    }

    private static int lighten(int argb, float by) {
        int r = (argb >> 16) & 0xFF, gr = (argb >> 8) & 0xFF, b = argb & 0xFF;
        r += Math.round((255 - r) * by); gr += Math.round((255 - gr) * by); b += Math.round((255 - b) * by);
        return 0xFF000000 | (r << 16) | (gr << 8) | b;
    }
}

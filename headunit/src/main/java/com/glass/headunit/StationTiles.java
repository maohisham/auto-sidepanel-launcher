package com.glass.headunit;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * One radio station as the logo itself: a white rounded square with the name under it and no card behind. The station
 * that plays has an accent outline, a small LIVE pill on its corner and its name in the accent colour. Shared by the Music
 * tab and the "Choose music" list.
 */
final class StationTiles {

    private StationTiles() { }

    /** The look of a tile; the caller sets the click handlers and the layout params. */
    static LinearLayout tile(Context ctx, RadioStations.Station st, boolean playing, boolean picked, boolean dark,
                             int accent, int picDp, int nameSp, boolean showName) {
        float d = ctx.getResources().getDisplayMetrics().density;
        LinearLayout t = new LinearLayout(ctx);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setPadding(0, Math.round(5 * d), 0, Math.round(3 * d));
        FrameLayout box = new FrameLayout(ctx);
        StationLogoView logo = new StationLogoView(ctx);
        logo.set(st.name, st.logo);
        logo.setRing(playing ? accent : picked ? 0xCCFFFFFF : 0);
        int pic = Math.round(picDp * d);
        box.addView(logo, new FrameLayout.LayoutParams(pic, pic));
        if (playing) {
            TextView pill = new TextView(ctx);
            pill.setText("LIVE");
            pill.setTextSize(picDp < 70 ? 8f : 10f);
            pill.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            pill.setTextColor(Accent.onAccent(accent));
            pill.setPadding(Math.round(6 * d), Math.round(2 * d), Math.round(6 * d), Math.round(2 * d));
            GradientDrawable g = new GradientDrawable();
            g.setColor(accent);
            g.setCornerRadius(10 * d);
            pill.setBackground(g);
            FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
            pl.gravity = Gravity.TOP | Gravity.END;
            pl.topMargin = Math.round(5 * d);
            pl.rightMargin = Math.round(5 * d);
            box.addView(pill, pl);
        }
        t.addView(box, new LinearLayout.LayoutParams(pic, pic));
        if (showName) {
            TextView name = new TextView(ctx);
            name.setText(st.name);
            name.setTextSize(nameSp);
            name.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            name.setTextColor(playing ? accent : PanelStyle.fg(dark));
            name.setSingleLine();
            name.setGravity(Gravity.CENTER);
            name.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            nl.topMargin = Math.round(6 * d);
            t.addView(name, nl);
        }
        return t;
    }
}

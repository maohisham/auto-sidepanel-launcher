package com.glass.headunit;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.Consumer;

/**
 * The bar under the panel with its five tabs: Music, Drive, Prayer, Weather and Apps. The tab for the screen showing is
 * lit with the accent colour. A narrow panel keeps only the icons (the labels stay as spoken descriptions).
 */
final class BottomBar extends LinearLayout {

    private static final Tab[] TABS = Tab.values();
    private static final Icon[] ICONS = {Icon.NOTE, Icon.GAUGE, Icon.MOON, Icon.SUN, Icon.APPS};
    private static final String[] LABELS = {"Music", "Drive", "Prayer", "Weather", "Apps"};

    private final TabView[] views = new TabView[TABS.length];
    private boolean dark;
    private int accent, widthDp;
    private boolean compact;   // a short screen: a slimmer bar, so the lyrics get the height
    private Tab active = Tab.MUSIC;

    BottomBar(Context ctx, boolean dark, int accent, int panelWidthDp, Consumer<Tab> onTab) {
        super(ctx);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        int pad = Glass.dp(ctx, 4);
        setPadding(pad, 0, pad, 0);
        for (int i = 0; i < TABS.length; i++) {
            final Tab t = TABS[i];
            views[i] = new TabView(ctx, ICONS[i], LABELS[i]);
            views[i].setOnClickListener(v -> onTab.accept(t));
            addView(views[i], new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
        }
        this.dark = dark;
        this.accent = accent;
        this.widthDp = panelWidthDp;
        apply();
    }

    /** Lights the tab for the screen that is showing. */
    void setActive(Tab t) {
        if (t == active) return;
        active = t;
        apply();
    }

    /** New colours or a new panel width; nothing is redrawn when they are the same as before. */
    private int look = -1;   // the style the bar was drawn in

    void setStyle(boolean dark, int accent, int panelWidthDp, boolean compact) {
        if (dark == this.dark && accent == this.accent && panelWidthDp == widthDp && compact == this.compact && look == Look.current) return;
        this.dark = dark;
        this.accent = accent;
        this.widthDp = panelWidthDp;
        this.compact = compact;
        this.look = Look.current;
        apply();
    }

    Tab active() { return active; }

    private void apply() {
        setBackgroundColor(Palette.card(dark));
        setMinimumHeight(Glass.dp(getContext(), PanelFit.barDp(compact)));
        boolean labels = BottomBarFit.labelsFit(widthDp);
        for (int i = 0; i < views.length; i++) views[i].style(TABS[i] == active, labels);
    }

    /** One tab: an icon over a label, on a rounded pill while it is the active one. */
    private final class TabView extends LinearLayout {
        private final IconDot icon;
        private final TextView label;

        TabView(Context ctx, Icon i, String text) {
            super(ctx);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER);
            setClickable(true);
            setFocusable(true);
            setContentDescription(text);
            icon = new IconDot(ctx, i);
            int s = Glass.dp(ctx, 24);
            addView(icon, new LayoutParams(s, s));
            label = new TextView(ctx);
            label.setText(text);
            label.setTextSize(11f);
            label.setGravity(Gravity.CENTER);
            label.setSingleLine();
            LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            lp.topMargin = Glass.dp(ctx, 2);
            addView(label, lp);
        }

        void style(boolean on, boolean showLabel) {
            int color = on ? accent : Palette.dim(dark);
            icon.setColor(color);
            label.setTextColor(color);
            label.setVisibility(showLabel ? VISIBLE : GONE);
            label.setTextSize(compact ? 10f : 11f);
            int s = Glass.dp(getContext(), compact ? 20 : 24);
            ViewGroup.LayoutParams ip = icon.getLayoutParams();
            if (ip != null && ip.height != s) { ip.width = s; ip.height = s; icon.setLayoutParams(ip); }
            GradientDrawable pill = new GradientDrawable();
            pill.setCornerRadius(Glass.dp(getContext(), 18));
            pill.setColor(on ? (0x38000000 | (accent & 0x00FFFFFF)) : 0);
            setBackground(pill);
            int m = Glass.dp(getContext(), 3);
            LayoutParams lp = (LayoutParams) getLayoutParams();
            int v = Glass.dp(getContext(), compact ? 4 : 8);
            if (lp != null) { lp.setMargins(m, v, m, v); setLayoutParams(lp); }
        }
    }

    /** A drawn icon in one colour. */
    private static final class IconDot extends View {
        private final Icon icon;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);

        IconDot(Context ctx, Icon icon) {
            super(ctx);
            this.icon = icon;
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(2f);   // on the icon's 24-unit grid
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
        }

        void setColor(int color) {
            fill.setColor(color);
            stroke.setColor(color);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) { Icons.draw(c, icon, Math.min(getWidth(), getHeight()), fill, stroke); }
    }
}

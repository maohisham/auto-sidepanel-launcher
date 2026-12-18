package com.glass.headunit;

import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The prayer table over the panel, opened by tapping the prayer strip. A round back button closes it. */
final class PrayerScreen extends LinearLayout {

    private final PrayerTableView table;
    private final Prayer.Data data;
    private final boolean dark;

    PrayerScreen(Context ctx, boolean dark, int textSize, PanelMode mode, Prayer.Data data, Weather.Data weather, java.util.function.Consumer<String> onSearch, Runnable onQuran, Runnable onClose) {
        super(ctx);
        this.data = data;
        setOrientation(VERTICAL);
        this.dark = dark;
        setBackground(Cards.backdrop(dark));
        setClickable(true); // swallow touches so the panel below is not pressed through it
        int pad = Glass.dp(ctx, mode == PanelMode.COMPACT ? 14 : 20);
        setPadding(pad, pad, pad, pad);
        int fg = PanelStyle.fg(dark), dim = PanelStyle.dim(dark);

        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(new IconView(ctx, Icon.BACK, "Back", dark, 44, IconView.Style.NORMAL, onClose));
        TextView title = new TextView(ctx);
        title.setText("Prayer times");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, PanelStyle.sp(20, textSize, mode));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(fg);
        LayoutParams tp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        tp.leftMargin = Glass.dp(ctx, 12);
        head.addView(title, tp);
        addView(head);

        String city = weather != null && !weather.city.isEmpty() ? weather.city : data.zoneName.split(" / ")[0];
        TextView sub = new TextView(ctx);
        sub.setText(city + (data.zoneCode.isEmpty() ? "" : " · " + data.zoneCode) + (data.hijri.isEmpty() ? "" : " · " + data.hijri));
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, PanelStyle.sp(13, textSize, mode));
        sub.setTextColor(dim);
        sub.setPadding(0, Glass.dp(ctx, 8), 0, Glass.dp(ctx, 4));
        addView(sub);

        table = new PrayerTableView(ctx, dark, textSize, mode);
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout inner = new LinearLayout(ctx);
        inner.setOrientation(VERTICAL);
        inner.addView(table);
        if (weather != null) {
            TextView foot = new TextView(ctx);
            foot.setText(weather.emoji + " " + Math.round(weather.tempC) + "°C  " + weather.desc);
            foot.setTextSize(TypedValue.COMPLEX_UNIT_SP, PanelStyle.sp(14, textSize, mode));
            foot.setTextColor(dim);
            foot.setPadding(Glass.dp(ctx, 4), Glass.dp(ctx, 14), 0, 0);
            inner.addView(foot);
        }
        if (onQuran != null) {
            TextView quran = new TextView(ctx);
            quran.setText("📖 Listen to Quran");
            quran.setTextSize(TypedValue.COMPLEX_UNIT_SP, PanelStyle.sp(16, textSize, mode));
            quran.setTypeface(Typeface.DEFAULT_BOLD);
            quran.setTextColor(PanelStyle.accent(dark));
            quran.setGravity(Gravity.CENTER);
            quran.setPadding(Glass.dp(ctx, 16), Glass.dp(ctx, 14), Glass.dp(ctx, 16), Glass.dp(ctx, 14));
            quran.setBackground(Glass.button(ctx, dark, false, false, 16));
            quran.setClickable(true);
            quran.setContentDescription("Listen to the Quran, recited by Mishary Alafasy");
            quran.setOnClickListener(v -> onQuran.run());
            LayoutParams ql = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            ql.topMargin = Glass.dp(ctx, 16);
            inner.addView(quran, ql);
        }
        if (onSearch != null) {
            TextView masjid = new TextView(ctx);
            masjid.setText("🕌 Find masjid nearby");
            masjid.setTextSize(TypedValue.COMPLEX_UNIT_SP, PanelStyle.sp(16, textSize, mode));
            masjid.setTypeface(Typeface.DEFAULT_BOLD);
            masjid.setTextColor(PanelStyle.accent(dark));
            masjid.setGravity(Gravity.CENTER);
            masjid.setPadding(Glass.dp(ctx, 16), Glass.dp(ctx, 14), Glass.dp(ctx, 16), Glass.dp(ctx, 14));
            masjid.setBackground(Glass.button(ctx, dark, false, false, 16));
            masjid.setClickable(true);
            masjid.setContentDescription("Find a masjid nearby in the map app");
            masjid.setOnClickListener(v -> onSearch.accept("masjid"));
            LayoutParams ml = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            ml.topMargin = Glass.dp(ctx, 16);
            inner.addView(masjid, ml);
        }
        sv.addView(inner);
        addView(sv, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        tick();
    }

    /** Once a second while the screen is open. */
    void tick() {
        table.bind(data, System.currentTimeMillis());
    }
}

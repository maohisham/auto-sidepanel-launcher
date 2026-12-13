package com.glass.headunit;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.function.Supplier;

/**
 * The trips of one week, a tap away from the Week page of the driving score: week totals with the cost, kilometres
 * by day, then each trip (when, how long, how far, how fast, what it cost) grouped by day. Arrows step between weeks.
 * Read only, built from the drive log; nothing is added to the main panel.
 */
final class TripLogView extends LinearLayout {

    private final boolean dark;
    private final int textSize;
    private final PanelMode mode;
    private final Supplier<List<DriveStats.Drive>> drives;
    private final LinearLayout body;
    private final ScrollView sv;
    private final TimeZone tz = TimeZone.getDefault();
    private long weekStart;   // Monday 00:00 of the week shown

    TripLogView(Context ctx, boolean dark, int textSize, PanelMode mode, Supplier<List<DriveStats.Drive>> drives, Runnable onBack) {
        super(ctx);
        this.dark = dark;
        this.textSize = textSize;
        this.mode = mode;
        this.drives = drives;
        setOrientation(VERTICAL);
        setBackground(Cards.backdrop(dark));
        setClickable(true);
        int pad = Glass.dp(ctx, mode == PanelMode.COMPACT ? 14 : 20);
        setPadding(pad, pad, pad, pad);
        weekStart = DriveStats.startOfWeek(System.currentTimeMillis(), tz);

        LinearLayout head = new LinearLayout(ctx);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(new IconView(ctx, Icon.BACK, "Back", dark, 44, IconView.Style.NORMAL, onBack));
        TextView title = text("Trip log", 20, true, PanelStyle.fg(dark));
        LayoutParams tp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        tp.leftMargin = Glass.dp(ctx, 12);
        head.addView(title, tp);
        addView(head);

        body = new LinearLayout(ctx);
        body.setOrientation(VERTICAL);
        sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(body);
        LayoutParams sp = new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        sp.topMargin = Glass.dp(ctx, 12);
        addView(sv, sp);
        refresh();
    }

    private TextView text(String s, float baseSp, boolean bold, int color) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, PanelStyle.sp(baseSp, textSize, mode));
        t.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
        t.setTextColor(color);
        return t;
    }

    private LayoutParams gap(int topDp) {
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = Glass.dp(getContext(), topDp);
        return lp;
    }

    private void step(int weeks) {
        weekStart = DriveStats.addDays(weekStart, 7 * weeks, tz);
        // addDays at 00:00 can land an hour off across a clock change; snap back to the Monday
        weekStart = DriveStats.startOfWeek(weekStart + 12 * 3_600_000L, tz);
        refresh();
        sv.scrollTo(0, 0);
    }

    /** Rebuilds the page: call when opened and now and then while open. */
    void refresh() {
        Context ctx = getContext();
        long now = System.currentTimeMillis();
        EcoScore trip = DriveTrip.trip();
        List<DriveStats.Drive> all = drives.get();
        long liveStart = trip.tripStartMs();
        all.removeIf(d -> d.start == liveStart);   // the running trip counts with its latest numbers
        if (trip.isTripActive()) {
            EcoScore.Stats live = trip.calculate(now);
            if (live.distanceKm >= DriveStats.MIN_KM) all.add(DriveStats.Drive.of(live, liveStart, now));
        }
        List<DriveStats.Drive> week = DriveStats.week(all, weekStart, tz);
        DriveStats.Summary sum = DriveStats.summarize(week);
        double[] price = Settings.of(ctx).fuelPrices();
        int fg = PanelStyle.fg(dark), dim = PanelStyle.dim(dark);

        body.removeAllViews();
        boolean thisWeek = weekStart >= DriveStats.startOfWeek(now, tz);

        LinearLayout nav = new LinearLayout(ctx);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        nav.addView(new IconView(ctx, Icon.PREV, "Earlier week", dark, 44, IconView.Style.NORMAL, () -> step(-1)));
        TextView range = text(rangeLabel(), 17, true, fg);
        range.setGravity(Gravity.CENTER);
        nav.addView(range, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        IconView next = new IconView(ctx, Icon.NEXT, "Later week", dark, 44, IconView.Style.NORMAL, thisWeek ? null : () -> step(1));
        next.setAlpha(thisWeek ? 0.25f : 1f);   // no weeks ahead
        nav.addView(next);
        body.addView(nav);

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(VERTICAL);
        int pad = Glass.dp(ctx, 14);
        card.setPadding(pad, pad, pad, pad);
        Cards.apply(card, dark);
        if (sum.trips == 0) {
            card.addView(text("No drives this week", 17, true, fg));
            card.addView(text("Drives of at least " + Math.round(DriveStats.MIN_KM * 1000) + " m are kept while the panel is open.", 14, false, dim), gap(6));
        } else {
            card.addView(text(km(sum.km) + " · " + EcoScore.duration(sum.sec) + " · avg " + Math.round(sum.avgKmh) + " km/h", 16, true, fg));
            card.addView(text(sum.trips + (sum.trips == 1 ? " drive" : " drives"), 14, false, dim), gap(2));
            double budi = 0, ron = 0;
            for (DriveStats.Drive d : week) { budi += DriveStats.cost(d.costBudi, d.fuelL, price[0]); ron += DriveStats.cost(d.costRon, d.fuelL, price[1]); }
            if (budi > 0) {
                String c = "Fuel ≈ RM " + rm(budi) + " with BUDI95" + (ron > budi ? " · RM " + rm(ron) + " without" : "");
                card.addView(text(c, 15, true, fg), gap(8));
            } else {
                card.addView(text("Choose your car in Settings → Car to see fuel and cost.", 14, false, dim), gap(8));
            }
            card.addView(new Bars(ctx, DriveStats.dailyKm(all, weekStart, tz)), new LayoutParams(LayoutParams.MATCH_PARENT, Glass.dp(ctx, 96)));
        }
        body.addView(card, gap(10));

        int lastDay = -1;
        for (int i = week.size() - 1; i >= 0; i--) {   // newest first
            DriveStats.Drive d = week.get(i);
            Calendar c = Calendar.getInstance(tz, Locale.US);
            c.setTimeInMillis(d.start);
            int day = c.get(Calendar.YEAR) * 400 + c.get(Calendar.DAY_OF_YEAR);
            if (day != lastDay) {
                lastDay = day;
                body.addView(text(String.format(Locale.US, "%ta %<te %<tb", c).toUpperCase(Locale.US), 12, true, dim), gap(14));
            }
            body.addView(tripRow(d, c, price), gap(6));
        }
    }

    private View tripRow(DriveStats.Drive d, Calendar start, double[] price) {
        Context ctx = getContext();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(VERTICAL);
        int p = Glass.dp(ctx, 12);
        row.setPadding(p, p, p, p);
        Cards.apply(row, dark);
        String when = String.format(Locale.US, "%tl:%<tM %<Tp", start);
        row.addView(text(when + " · " + EcoScore.duration(d.sec) + " · " + km(d.km), 16, true, PanelStyle.fg(dark)));
        double cost = DriveStats.cost(d.costBudi, d.fuelL, price[0]);
        String line = Math.round(d.avgKmh) + " km/h avg" + (cost > 0 ? " · RM " + rm(cost) : "") + " · score " + d.score;
        row.addView(text(line, 13, false, PanelStyle.dim(dark)), gap(2));
        return row;
    }

    private String rangeLabel() {
        Calendar a = Calendar.getInstance(tz, Locale.US), b = Calendar.getInstance(tz, Locale.US);
        a.setTimeInMillis(weekStart);
        b.setTimeInMillis(DriveStats.addDays(weekStart, 6, tz));
        return a.get(Calendar.MONTH) == b.get(Calendar.MONTH)
                ? String.format(Locale.US, "%te – %te %<tb", a, b)
                : String.format(Locale.US, "%te %tb – %te %tb", a, a, b, b);
    }

    private static String km(float km) { return String.format(Locale.US, km >= 100 ? "%.0f km" : "%.1f km", km); }

    private static String rm(double v) { return String.format(Locale.US, "%.2f", v); }

    /** Kilometres by day, Monday first, with the day letters under the bars. */
    private final class Bars extends View {
        private final float[] km;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private static final String LETTERS = "MTWTFSS";

        Bars(Context ctx, float[] km) { super(ctx); this.km = km; }

        @Override
        protected void onDraw(Canvas c) {
            float max = 1f;
            for (float v : km) max = Math.max(max, v);
            float w = getWidth(), h = getHeight(), label = Glass.dp(getContext(), 18), slot = w / 7f, bar = slot * 0.6f;
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(Glass.dp(getContext(), 12));
            for (int i = 0; i < 7; i++) {
                float cx = slot * i + slot / 2f, top = Math.max(h - label - (h - label - 8f) * km[i] / max, 0f);
                paint.setColor(km[i] > 0 ? PanelStyle.accent(dark) : PanelStyle.dim(dark));
                paint.setAlpha(km[i] > 0 ? 255 : 90);
                float barTop = km[i] > 0 ? top : h - label - 4f;
                r.set(cx - bar / 2f, barTop, cx + bar / 2f, h - label);
                c.drawRoundRect(r, 6f, 6f, paint);
                paint.setColor(PanelStyle.dim(dark));
                c.drawText(String.valueOf(LETTERS.charAt(i)), cx, h - 3f, paint);
            }
        }
    }
}

package com.glass.headunit;

import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * The surah list over the panel, opened from the prayer page. Tap a surah to select it (several play in surah order),
 * tap its star to make it a favourite, switch between All and Favourites, and play. Lives only inside this screen:
 * the bar with Play exists while it is open, so nothing stays on the main panel. Mishary Alafasy's recitation.
 */
final class QuranScreen extends LinearLayout {

    private final Context ctx;
    private final boolean dark;
    private final int textSize;
    private final PanelMode mode;
    private final Settings settings;
    private final Runnable onClose;
    private final Runnable onPlaying;
    private final int fg, dim, accent;

    private final TreeSet<Integer> selected = new TreeSet<>();
    private boolean favouritesView;
    private final TextView[] numberViews = new TextView[Surahs.COUNT + 1];
    private final TextView[] nameViews = new TextView[Surahs.COUNT + 1];
    private final TextView[] subViews = new TextView[Surahs.COUNT + 1];
    private final TextView[] starViews = new TextView[Surahs.COUNT + 1];
    private final View[] rowViews = new View[Surahs.COUNT + 1];
    private TextView tabAll, tabFav, playBar, clearBar;
    private LinearLayout chipRow, listBox;
    private TextView emptyNote;

    QuranScreen(Context ctx, boolean dark, int textSize, PanelMode mode, Runnable onClose, Runnable onPlaying) {
        super(ctx);
        this.ctx = ctx;
        this.dark = dark;
        this.textSize = textSize;
        this.mode = mode;
        this.onClose = onClose;
        this.onPlaying = onPlaying;
        this.settings = Settings.of(ctx);
        fg = PanelStyle.fg(dark);
        dim = PanelStyle.dim(dark);
        accent = PanelStyle.accent(dark);
        setOrientation(VERTICAL);
        setBackground(Cards.backdrop(dark));
        setClickable(true);   // swallow touches so the screens below are not pressed through it
        int pad = Glass.dp(ctx, mode == PanelMode.COMPACT ? 14 : 20);
        setPadding(pad, pad, pad, pad);

        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(new IconView(ctx, Icon.BACK, "Back", dark, 44, IconView.Style.NORMAL, onClose));
        TextView title = text("Quran · Mishary Alafasy", 20, true, fg);
        LayoutParams tp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        tp.leftMargin = Glass.dp(ctx, 12);
        head.addView(title, tp);
        addView(head);

        buildContinue();

        LinearLayout tabs = new LinearLayout(ctx);
        tabs.setOrientation(HORIZONTAL);
        tabAll = tab("All", false);
        tabFav = tab("★ Favourites", true);
        tabs.addView(tabAll, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        tabs.addView(tabFav, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        LayoutParams tl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tl.topMargin = Glass.dp(ctx, 10);
        addView(tabs, tl);

        HorizontalScrollView chipScroll = new HorizontalScrollView(ctx);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipRow = new LinearLayout(ctx);
        chipRow.setOrientation(HORIZONTAL);
        chipScroll.addView(chipRow);
        LayoutParams cl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        cl.topMargin = Glass.dp(ctx, 8);
        addView(chipScroll, cl);

        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        listBox = new LinearLayout(ctx);
        listBox.setOrientation(VERTICAL);
        sv.addView(listBox);
        LayoutParams sl = new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        sl.topMargin = Glass.dp(ctx, 8);
        addView(sv, sl);

        emptyNote = text("Tap ☆ on a surah to add it here.", 14, false, dim);
        emptyNote.setPadding(Glass.dp(ctx, 4), Glass.dp(ctx, 16), 0, 0);

        LinearLayout bottom = new LinearLayout(ctx);
        bottom.setOrientation(HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        playBar = bar("", true);
        clearBar = bar("Clear", false);
        bottom.addView(playBar, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        LayoutParams cb = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        cb.leftMargin = Glass.dp(ctx, 8);
        bottom.addView(clearBar, cb);
        LayoutParams bl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        bl.topMargin = Glass.dp(ctx, 10);
        addView(bottom, bl);

        buildRows();
        refresh();
        loadMeanings();
    }

    // ---- building ----

    private TextView text(String s, float baseSp, boolean bold, int color) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, PanelStyle.sp(baseSp, textSize, mode));
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView tab(String label, boolean fav) {
        TextView t = text(label, 15, true, fg);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Glass.dp(ctx, 12), 0, Glass.dp(ctx, 12));
        t.setClickable(true);
        t.setOnClickListener(v -> { favouritesView = fav; refresh(); });
        return t;
    }

    private TextView bar(String label, boolean main) {
        TextView t = text(label, 16, true, main ? accent : fg);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Glass.dp(ctx, 16), Glass.dp(ctx, 14), Glass.dp(ctx, 16), Glass.dp(ctx, 14));
        t.setBackground(Glass.button(ctx, dark, false, false, 16));
        t.setClickable(true);
        return t;
    }

    /** "Continue: Al-Kahf 12:40" when a queue was left unfinished. */
    private void buildContinue() {
        List<Integer> saved = QuranList.parse(settings.quranQueue());
        if (saved.isEmpty()) return;
        int idx = Math.min(settings.quranIndex(), saved.size() - 1);
        TextView cont = text("▶  Continue: " + Surahs.name(saved.get(idx)) + "  " + QuranList.clock(settings.quranPosMs()), 16, true, accent);
        cont.setPadding(Glass.dp(ctx, 16), Glass.dp(ctx, 12), Glass.dp(ctx, 16), Glass.dp(ctx, 12));
        cont.setBackground(Glass.button(ctx, dark, false, false, 16));
        cont.setClickable(true);
        cont.setContentDescription("Continue the last recitation");
        cont.setOnClickListener(v -> { QuranService.resume(ctx); onPlaying.run(); });
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = Glass.dp(ctx, 10);
        addView(cont, lp);
    }

    private void buildRows() {
        boolean wide = mode != PanelMode.COMPACT;
        LinearLayout pair = null;
        for (int n = 1; n <= Surahs.COUNT; n++) {
            View row = row(n);
            rowViews[n] = row;
            if (wide) {
                if (pair == null) { pair = new LinearLayout(ctx); pair.setOrientation(HORIZONTAL); listBox.addView(pair); }
                LayoutParams lp = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
                lp.topMargin = Glass.dp(ctx, 6);
                if (pair.getChildCount() == 1) lp.leftMargin = Glass.dp(ctx, 8);
                pair.addView(row, lp);
                if (pair.getChildCount() == 2) pair = null;
            } else {
                LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                lp.topMargin = Glass.dp(ctx, 6);
                listBox.addView(row, lp);
            }
        }
    }

    private View row(final int n) {
        LinearLayout r = new LinearLayout(ctx);
        r.setOrientation(HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(Glass.dp(ctx, 56));
        r.setPadding(Glass.dp(ctx, 10), 0, 0, 0);
        r.setBackground(Glass.button(ctx, dark, false, false, 14));
        r.setClickable(true);
        r.setOnClickListener(v -> { if (!selected.remove(n)) selected.add(n); updateRow(n); updateBars(); });
        TextView num = text(String.valueOf(n), 13, true, dim);
        num.setGravity(Gravity.CENTER);
        numberViews[n] = num;
        r.addView(num, new LayoutParams(Glass.dp(ctx, 34), LayoutParams.WRAP_CONTENT));
        LinearLayout names = new LinearLayout(ctx);
        names.setOrientation(VERTICAL);
        TextView nm = text(Surahs.name(n), 16, true, fg);
        nameViews[n] = nm;
        names.addView(nm);
        TextView sub = text(subLine(n), 12, false, dim);
        sub.setSingleLine();
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        subViews[n] = sub;
        names.addView(sub);
        LayoutParams np = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        np.leftMargin = Glass.dp(ctx, 8);
        r.addView(names, np);
        r.addView(text(Surahs.arabic(n), 18, false, fg));
        TextView star = text("☆", 22, false, dim);
        star.setGravity(Gravity.CENTER);
        star.setClickable(true);
        star.setContentDescription("Favourite " + Surahs.name(n));
        star.setOnClickListener(v -> toggleFavourite(n));
        starViews[n] = star;
        r.addView(star, new LayoutParams(Glass.dp(ctx, 52), Glass.dp(ctx, 52)));
        return r;
    }

    // ---- state ----

    private void toggleFavourite(int n) {
        settings.setQuranFavs(QuranList.toggle(settings.quranFavs(), n));
        updateRow(n);
        buildChips();
        updateTabs();
        updateBars();
        if (favouritesView) applyFilter();
    }

    /** "Pembukaan · 7 ayah": the Malay meaning of the name (once it has been fetched) and the number of ayahs. */
    private String subLine(int n) {
        String m = QuranText.meaning(ctx, n);
        return (m.isEmpty() ? "" : m + " · ") + Surahs.ayahs(n) + " ayah";
    }

    /** The first time, the Malay names are fetched from Home Assistant in the background and the rows are filled in. */
    private void loadMeanings() {
        final Context app = ctx.getApplicationContext();
        new Thread(() -> QuranText.ensureIndex(app, () -> post(() -> {
            for (int n = 1; n <= Surahs.COUNT; n++) if (subViews[n] != null) subViews[n].setText(subLine(n));
        })), "quran-names").start();
    }

    private void updateRow(int n) {
        boolean sel = selected.contains(n);
        boolean fav = QuranList.contains(settings.quranFavs(), n);
        numberViews[n].setText(sel ? "✓" : String.valueOf(n));
        numberViews[n].setTextColor(sel ? accent : dim);
        nameViews[n].setTextColor(sel ? accent : fg);
        starViews[n].setText(fav ? "★" : "☆");
        starViews[n].setTextColor(fav ? 0xFFF2C14E : dim);
    }

    private void refresh() {
        for (int n = 1; n <= Surahs.COUNT; n++) updateRow(n);
        buildChips();
        updateTabs();
        applyFilter();
        updateBars();
    }

    private void applyFilter() {
        String favs = settings.quranFavs();
        int shown = 0;
        for (int n = 1; n <= Surahs.COUNT; n++) {
            boolean show = !favouritesView || QuranList.contains(favs, n);
            rowViews[n].setVisibility(show ? View.VISIBLE : View.GONE);   // gone, not invisible: no gaps, and a pair's second row takes the room
            if (show) shown++;
        }
        if (emptyNote.getParent() != null) ((android.view.ViewGroup) emptyNote.getParent()).removeView(emptyNote);
        if (favouritesView && shown == 0) listBox.addView(emptyNote, 0);
    }

    private void updateTabs() {
        int favCount = QuranList.parse(settings.quranFavs()).size();
        tabFav.setText("★ Favourites (" + favCount + ")");
        tabAll.setBackground(favouritesView ? Glass.button(ctx, dark, false, false, 12) : Glass.solidAccentRect(ctx, dark, 12));
        tabFav.setBackground(favouritesView ? Glass.solidAccentRect(ctx, dark, 12) : Glass.button(ctx, dark, false, false, 12));
        tabAll.setTextColor(favouritesView ? fg : (dark ? 0xFF06251C : 0xFFFFFFFF));
        tabFav.setTextColor(favouritesView ? (dark ? 0xFF06251C : 0xFFFFFFFF) : fg);
    }

    /** One-tap chips: Juz 30 first, then the favourites, or a few well-known surahs until there are favourites. */
    private void buildChips() {
        chipRow.removeAllViews();
        List<Integer> favs = QuranList.parse(settings.quranFavs());
        TextView juz = text("Juz 30", 14, true, fg);
        juz.setPadding(Glass.dp(ctx, 14), Glass.dp(ctx, 10), Glass.dp(ctx, 14), Glass.dp(ctx, 10));
        juz.setBackground(Glass.button(ctx, dark, false, false, 20));
        juz.setClickable(true);
        juz.setContentDescription("Play Juz 30, surahs 78 to 114");
        juz.setOnClickListener(v -> play(Surahs.juz30()));
        LayoutParams jlp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        jlp.rightMargin = Glass.dp(ctx, 8);
        chipRow.addView(juz, jlp);
        int[] picks = favs.isEmpty() ? Surahs.DEFAULT_SHORTCUTS : QuranList.order(favs);
        for (final int n : picks) {
            TextView c = text((favs.isEmpty() ? "" : "★ ") + Surahs.name(n), 14, true, fg);
            c.setPadding(Glass.dp(ctx, 14), Glass.dp(ctx, 10), Glass.dp(ctx, 14), Glass.dp(ctx, 10));
            c.setBackground(Glass.button(ctx, dark, false, false, 20));
            c.setClickable(true);
            c.setContentDescription("Play " + Surahs.name(n));
            c.setOnClickListener(v -> play(new int[]{n}));
            LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Glass.dp(ctx, 8);
            chipRow.addView(c, lp);
        }
    }

    /** The bottom bar: Play N surahs while some are selected; in Favourites with nothing selected, Play favourites; else hidden. */
    private void updateBars() {
        List<Integer> favs = QuranList.parse(settings.quranFavs());
        if (!selected.isEmpty()) {
            playBar.setText("▶  Play " + selected.size() + (selected.size() == 1 ? " surah" : " surahs"));
            playBar.setOnClickListener(v -> play(QuranList.order(selected)));
            playBar.setVisibility(View.VISIBLE);
            clearBar.setVisibility(View.VISIBLE);
            clearBar.setOnClickListener(v -> { selected.clear(); refresh(); });
        } else if (favouritesView && !favs.isEmpty()) {
            playBar.setText("▶  Play favourites  ·  " + favs.size());
            playBar.setOnClickListener(v -> play(QuranList.order(favs)));
            playBar.setVisibility(View.VISIBLE);
            clearBar.setVisibility(View.GONE);
        } else {
            playBar.setVisibility(View.GONE);
            clearBar.setVisibility(View.GONE);
        }
        ((View) playBar.getParent()).setVisibility(playBar.getVisibility() == View.VISIBLE ? View.VISIBLE : View.GONE);
    }

    private void play(int[] surahs) {
        Spike.log("quran: asked to play " + java.util.Arrays.toString(surahs));
        QuranService.play(ctx, surahs);
        onPlaying.run();
    }
}

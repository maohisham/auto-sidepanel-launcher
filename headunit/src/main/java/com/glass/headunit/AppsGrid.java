package com.glass.headunit;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The apps grid: a screen over the panel with a search bar on top and every launchable app below. Tapping one opens
 * it on the panel's side of the split (through OpenInPanel), so the map stays visible.
 */
final class AppsGrid extends LinearLayout {

    private final Context ctx;
    private final boolean dark;
    private final Runnable onClose;
    private final List<String[]> all;
    private final List<String[]> shown = new ArrayList<>();
    private final Map<String, Drawable> icons = new HashMap<>();
    private final BaseAdapter adapter;
    private final TextView empty;
    private java.util.List<Shortcut> front = java.util.Collections.emptyList();
    private IconView settingsBtn;
    private Runnable onSettings;
    private boolean searching;
    private final LinearLayout recentRow;
    private int recentCols;
    private String query = "";
    private java.util.Set<String> pinned = new java.util.HashSet<>();

    /** One shortcut tile: the map app or Android Auto. */
    static final class Shortcut {
        final ShortcutTiles.Id id;
        final String label;
        final Drawable appIcon;
        final Runnable action;

        Shortcut(ShortcutTiles.Id id, String label, Drawable appIcon, Runnable action) {
            this.id = id;
            this.label = label;
            this.appIcon = appIcon;
            this.action = action;
        }
    }

    /** The tiles before the apps. They hide while the search box has words in it. */
    void setShortcuts(java.util.List<Shortcut> front) {
        this.front = front;
        adapter.notifyDataSetChanged();
    }

    /** Shows the Settings button at the right of the header, and what it does (the grid closes first). */
    void setOnSettings(Runnable r) {
        onSettings = r;
        settingsBtn.setVisibility(r == null ? GONE : VISIBLE);
    }

    AppsGrid(Context ctx, boolean dark, Runnable onClose) {
        super(ctx);
        this.ctx = ctx;
        this.dark = dark;
        this.onClose = onClose;
        setOrientation(VERTICAL);
        setBackground(Cards.backdrop(dark));
        int pad = Glass.dp(ctx, 16);
        setPadding(pad, pad, pad, pad);
        setClickable(true); // swallow touches so the panel below is not pressed through it

        all = MapApps.order(MapAppRepo.installed(ctx));
        all.sort((a, b) -> a[1].compareToIgnoreCase(b[1]));
        pinned = PinnedApps.all(ctx);
        shown.addAll(PinnedApps.pinnedFirst(all, pinned));

        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(new IconView(ctx, Icon.BACK, "Back", dark, 44, IconView.Style.NORMAL, onClose));
        TextView title = label("Apps", 20, true, PanelStyle.fg(dark));
        LayoutParams tp = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        tp.leftMargin = Glass.dp(ctx, 12);
        head.addView(title, tp);
        settingsBtn = new IconView(ctx, Icon.SETTINGS, "Settings", dark, 44, IconView.Style.NORMAL, () -> { onClose.run(); if (onSettings != null) onSettings.run(); });
        settingsBtn.setVisibility(GONE);
        head.addView(settingsBtn);
        addView(head);

        final EditText q = new EditText(ctx);
        q.setHint("Search apps");
        q.setSingleLine();
        q.setInputType(InputType.TYPE_CLASS_TEXT);
        q.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        q.setTextColor(PanelStyle.fg(dark));
        q.setHintTextColor(PanelStyle.dim(dark));
        q.setBackground(Cards.card(ctx, dark));
        int qp = Glass.dp(ctx, 14);
        q.setPadding(qp, qp, qp, qp);
        LayoutParams ql = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        ql.topMargin = Glass.dp(ctx, 12);
        addView(q, ql);

        empty = label("No app matches that.", 14, false, PanelStyle.dim(dark));
        empty.setVisibility(GONE);
        LayoutParams el = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        el.topMargin = Glass.dp(ctx, 14);
        addView(empty, el);

        recentRow = new LinearLayout(ctx);
        recentRow.setOrientation(HORIZONTAL);
        recentRow.setVisibility(GONE);
        LayoutParams rl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        rl.topMargin = Glass.dp(ctx, 10);
        addView(recentRow, rl);

        GridView grid = new GridView(ctx);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(Glass.dp(ctx, 92));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setVerticalSpacing(Glass.dp(ctx, 10));
        grid.setVerticalScrollBarEnabled(false);
        adapter = new BaseAdapter() {
            private int frontCount() { return searching ? 0 : front.size(); }
            @Override public int getCount() { return frontCount() + shown.size(); }
            @Override public Object getItem(int i) { return i; }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View convert, ViewGroup parent) {
                if (i < frontCount()) return shortcutCell(front.get(i));
                return cell(shown.get(i - frontCount()));
            }
        };
        grid.setAdapter(adapter);
        LayoutParams gl = new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        gl.topMargin = Glass.dp(ctx, 10);
        addView(grid, gl);

        q.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                query = s.toString();
                searching = s.length() > 0;
                showRecent();
                refreshShown();
            }
        });
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        int cols = Math.max(1, Math.min(8, (w - getPaddingLeft() - getPaddingRight()) / Glass.dp(ctx, 92)));
        if (cols != recentCols) { recentCols = cols; rebuildRecent(); }
    }

    private void refreshShown() {
        shown.clear();
        shown.addAll(PinnedApps.pinnedFirst(AppFilter.filter(all, query), pinned));
        empty.setVisibility(shown.isEmpty() ? VISIBLE : GONE);
        adapter.notifyDataSetChanged();
    }

    private void togglePin(String[] app) {
        boolean now = PinnedApps.toggle(ctx, app[0]);
        pinned = PinnedApps.all(ctx);
        refreshShown();
        rebuildRecent();
        android.widget.Toast.makeText(ctx, (now ? "Pinned " : "Unpinned ") + app[1], android.widget.Toast.LENGTH_SHORT).show();
    }

    private void rebuildRecent() {
        recentRow.removeAllViews();
        List<String> pkgs = new ArrayList<>();
        for (String[] a : all) pkgs.add(a[0]);
        Map<String, String[]> byPkg = new HashMap<>();
        for (String[] a : all) byPkg.put(a[0], a);
        pkgs.removeAll(pinned); // pinned apps lead the grid, so the frequent row does not repeat them
        for (String pkg : FrequentApps.top(ctx, pkgs, recentCols)) {
            recentRow.addView(cell(byPkg.get(pkg)), new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        }
        showRecent();
    }

    private void showRecent() {
        recentRow.setVisibility(!searching && recentRow.getChildCount() > 0 ? VISIBLE : GONE);
    }

    private View cell(final String[] app) {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Glass.dp(ctx, 6);
        c.setPadding(pad, pad, pad, pad);
        c.setBackground(Glass.pressOverlay(ctx, dark, 12));
        c.setClickable(true);
        c.setContentDescription(app[1]);
        c.setOnClickListener(v -> open(app));
        c.setOnLongClickListener(v -> { togglePin(app); return true; });
        android.widget.ImageView icon = new android.widget.ImageView(ctx);
        icon.setImageDrawable(iconOf(app[0]));
        c.addView(icon, new LayoutParams(Glass.dp(ctx, 48), Glass.dp(ctx, 48)));
        TextView t = label((pinned.contains(app[0]) ? "\u2605 " : "") + app[1], 12, false, PanelStyle.fg(dark));
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        LayoutParams tl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tl.topMargin = Glass.dp(ctx, 4);
        c.addView(t, tl);
        return c;
    }

    private View shortcutCell(final Shortcut s) {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Glass.dp(ctx, 6);
        c.setPadding(pad, pad, pad, pad);
        c.setBackground(Glass.pressOverlay(ctx, dark, 12));
        c.setClickable(true);
        c.setContentDescription(s.label);
        c.setOnClickListener(v -> { onClose.run(); s.action.run(); });
        android.widget.ImageView icon = new android.widget.ImageView(ctx);
        icon.setImageDrawable(s.appIcon);
        c.addView(icon, new LayoutParams(Glass.dp(ctx, 48), Glass.dp(ctx, 48)));
        TextView t = label(s.label, 12, false, PanelStyle.fg(dark));
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        LayoutParams tl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tl.topMargin = Glass.dp(ctx, 4);
        c.addView(t, tl);
        return c;
    }

    private Drawable iconOf(String pkg) {
        Drawable d = icons.get(pkg);
        if (d == null) {
            try { d = ctx.getPackageManager().getApplicationIcon(pkg); } catch (Exception e) { d = null; }
            if (d != null) icons.put(pkg, d);
        }
        return d;
    }

    private void open(String[] app) {
        FrequentApps.record(ctx, app[0]);
        int[] at = new int[2];
        getLocationOnScreen(at);
        OpenInPanel.request(ctx, app[0], app[1], new int[]{at[0], at[1], getWidth(), getHeight()});
        onClose.run();
    }

    private TextView label(String s, float sp, boolean bold, int color) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(sp);
        t.setTypeface(android.graphics.Typeface.DEFAULT, bold ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        t.setTextColor(color);
        return t;
    }
}

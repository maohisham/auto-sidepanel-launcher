package com.glass.headunit;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.RelativeSizeSpan;
import android.text.style.TypefaceSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * The right-hand panel, built from plain views over a soft glass backdrop: the prayer strip on top (tap it for the full
 * table), then the song, its progress bar, one line of round media buttons, a small row of round shortcut buttons,
 * then the lyrics. When nothing is playing the prayer table fills the space. The views are rebuilt only when the width
 * class, text size or theme changes; ordinary updates only change text, and the lyrics list scrolls only when the lit
 * line changes.
 */
final class PanelView extends LinearLayout {

    interface Controls { void play(); void pause(); void next(); void previous(); void toggleShuffle(); void toggleRepeat(); void seekTo(long ms); void pinNowPlaying(); }


    private PanelMode mode = PanelMode.REGULAR;
    private int textSize = 1;
    private int lyricsSize = -1;   // -1 follows textSize
    private boolean dark = true;
    private int look = -1;   // the style (Flat, Frosted glass, ...) the views were built in: a new one rebuilds them too
    private Controls controls;
    private Runnable onPlayer, onPrayer, onDrive, onWeather, onSwitchMap;
    private boolean scoreEnabled = true;
    private EcoScore.Stats score;
    private TextView scoreChip, speedChip, tyreTag;
    private TpmsTyres.Tag tyreNow = TpmsTyres.Tag.NONE_TAG;
    private float speedKmh;
    private boolean speedFix;

    private Prayer.Data prayer;
    private Weather.Data weather;
    private boolean offline, locationMissing;
    private NowPlaying now = NowPlaying.idle();
    private long nowReceivedAt;

    private LinearLayout weatherBox, prayerBox;
    private boolean swipeEnabled = true, swipeTracking, held;
    private float downX, downY;
    private long downAt, heldMs, releasedAt;
    private LinearLayout headerBlock, topRow, stripBox, banners, nowBox, songRow, mediaRow, progRow, barBox, lyricList, idleBox;
    private CoverView coverView, radioCover;
    private LinearLayout radioBox, radioArea;
    private boolean shortPanel;   // the panel is under 600 dp tall: the compact player card
    private ScrollView radioScroll;
    private LinearLayout radioMain, heroBox;   // the radio screen: the playing station's card beside the scrolling grid
    private StationLogoView heroLogo;
    private TextView heroName, heroLabel;
    private EqualizerView heroEq;
    private String stationsPkg;   // the radio app the chips were picked for
    private String skyShown = "";
    private TextView radioTitle, radioInfo, radioPlayer;
    private LinearLayout ownBar;   // the built-in radio's bottom row: picture, station name, song text, controls
    private CoverView ownCover;
    private TextView ownTitle, ownInfo, ownLive, ownLiveDot;
    private MaxHeightScrollView headerScroll;
    private TextView weatherTemp, weatherPlace, prayerText, title, artist, bigText, header, elapsedText, durationText, idleNote;
    private IconView shuffleBtn, repeatBtn, prevBtn, mainBtn, nextBtn;
    private BarView mediaBar;
    private PrayerTableView idleTable;
    private TextView idleWeather;
    private ScrollView scroll;
    private Lyrics shownLyrics;
    private final List<TextView> lineViews = new ArrayList<>();
    private int litLine = -2;
    private int tickCount;

    PanelView(Context ctx) {
        super(ctx);
        build();
    }

    // ---- configuration from the activity ----

    void setControls(Controls c) { controls = c; }
    void setOnPlayer(Runnable r) { onPlayer = r; build(); }

    /** The round map button beside the Music button: opens the map switcher. Shown only when there are two map apps or more. */
    void setOnSwitchMap(Runnable r) { onSwitchMap = r; build(); }

    /** A tap on a station chip: play that pinned station. */
    void setOnPlayPin(java.util.function.Consumer<Pin> c) { onPlayPin = c; }

    /** The pins changed (one was added or removed): load the station chips again. */
    void refreshStations() {
        stations = null;
        stationsFor = null;
        if (now != null && now.pkg != null && ControlsPolicy.isRadio(now.pkg)) bindStations();
    }

    /** True when the station playing already has a chip (or nothing is playing). */
    private boolean stationShown(String title) {
        if (title == null || title.trim().isEmpty() || stations == null) return true;
        for (Pin p : stations) if (p.name != null && p.name.equalsIgnoreCase(title.trim())) return true;
        return false;
    }

    /** The row of stations under the radio picture (pinned first, then recently played): the one playing is filled with the accent. Hidden when none are pinned. */
    private void bindStations() {
        if (stationRow == null || stationGrid == null) return;
        String playingTitle = RadioText.lines(now.station, now.title, now.artist)[0];   // the station's name, not the song text
        boolean own = Proxy.OWN.equals(now.pkg);
        if (!own && heroBox != null) heroBox.setVisibility(GONE);   // the card is the built-in radio's only
        if (own) {
            // the built-in radio's chips are the first stations of the user's own list, so a change in Setup shows at once
            stations = RadioChips.fromList(Settings.of(getContext()).radioStations(), playingTitle, Proxy.OWN, 4);
            stationsFor = playingTitle;
        } else if (stations == null || stationsPkg == null || !stationsPkg.equals(now.pkg) || (!stationShown(playingTitle) && !playingTitle.equals(stationsFor))) {
            // first time, pins changed, or a station that is not in the row started playing: pick the row again.
            // Tapping a chip that is already in the row leaves the order as it was, so the chips do not jump around.
            stations = RadioChips.pick(Pins.all(getContext()), History.recent(getContext(), 30), Proxy.VRADIO, 4);
            stationsPkg = now.pkg;
            stationsFor = playingTitle;   // a station that still has no chip (the row is full) does not pick the row again and again
        }
        StringBuilder key = new StringBuilder(playingTitle).append('|').append(now.title).append('|').append(now.artist).append('|').append(now.playing).append('|').append(arranging).append(arrangePick).append(panelWidthDp()).append('|').append(dark).append('|').append(PanelStyle.accent(dark));
        for (Pin p : stations) key.append('|').append(p.name);
        if (own) { Settings cs = Settings.of(getContext()); key.append("|g").append(cs.radioTileSize()).append(cs.radioShowNames()).append(cs.radioHeroCard()).append(cs.radioPanelHidden()); }
        if (own) for (RadioStations.Station st : Settings.of(getContext()).radioStations()) key.append('|').append(st.name).append('=').append(st.logo);
        if (!Changed.key(stationsKey, key.toString())) return;
        stationsKey = key.toString();
        stationRow.removeAllViews();
        stationGrid.removeAllViews();
        stationScroll.setVisibility(stations.isEmpty() || own ? GONE : VISIBLE);
        stationGrid.setVisibility(own ? VISIBLE : GONE);
        if (own) { bindGrid(playingTitle); return; }
        for (final Pin p : stations) {
            boolean playing = p.name != null && p.name.equalsIgnoreCase(playingTitle);
            TextView chip = text(14, true, playing ? Accent.onAccent(PanelStyle.accent(dark)) : PanelStyle.fg(dark));
            chip.setText(p.name);
            chip.setSingleLine();
            chip.setPadding(dp(14), dp(8), dp(14), dp(8));
            if (playing) {
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setColor(PanelStyle.accent(dark));
                g.setCornerRadius(dp(20));
                chip.setBackground(g);
            } else {
                chip.setBackground(Cards.raised(getContext(), dark));
            }
            chip.setClickable(true);
            chip.setContentDescription("Play " + p.name);
            chip.setOnClickListener(v -> { if (onPlayPin != null) onPlayPin.accept(p); });
            stationRow.addView(chip, gapped(stationRow.getChildCount() == 0 ? 0 : 8));
        }
    }

    /**
     * The built-in radio: the playing station on a card at the left (wide panels) and every other station as a tile, one
     * tap tunes it. A narrow panel has no card: all stations are tiles, the playing one ringed with an equalizer.
     */
    private void bindGrid(String playingTitle) {
        final java.util.List<RadioStations.Station> list = Settings.of(getContext()).radioStations();
        final int widthDp = panelWidthDp();
        final int playingAt = RadioStations.indexOf(list, playingTitle);
        final Settings cfg = Settings.of(getContext());
        final java.util.Set<String> hidden = cfg.radioPanelHidden();
        final boolean hero = !arranging && cfg.radioHeroCard() && !RadioGridFit.dense(widthDp) && playingAt >= 0;
        final int accent = PanelStyle.accent(dark);
        heroBox.setVisibility(hero ? VISIBLE : GONE);
        if (hero) {
            RadioStations.Station hs = list.get(playingAt);
            heroLogo.set(hs.name, hs.logo);
            String[] bar = RadioText.barLines(hs.name, now.title, now.artist, hs.name);   // the song is the main line, the station is small under it
            heroName.setText(bar[0]);
            heroLabel.setText(bar[1].isEmpty() ? "Now playing" : "LIVE \u00b7 " + bar[1]);
            heroName.setTextColor(PanelStyle.fg(dark));
            heroLabel.setTextColor(accent);
            heroEq.setColor(accent);
            heroEq.setMoving(now.playing);
            android.graphics.drawable.GradientDrawable hg = new android.graphics.drawable.GradientDrawable();
            hg.setColor((accent & 0x00FFFFFF) | 0x24000000);
            hg.setCornerRadius(dp(22));
            hg.setStroke(dp(2), accent);
            heroBox.setBackground(hg);
        }
        final RadioGridLook look = RadioGridLook.resolve(cfg.radioTileSize(), widthDp, hero, cfg.radioShowNames());
        final int perRow = look.columns;
        if (!RadioGridLook.plausible(widthDp, look)) {
            Spike.log("radio grid: implausible tile size: width " + widthDp + "dp (config " + getResources().getConfiguration().screenWidthDp
                    + "dp, view " + stationGrid.getWidth() + "px), " + look.columns + " columns, picture " + look.pictureDp + "dp, size " + cfg.radioTileSize());
        }
        if (arranging) {
            // a short line and one button: it can never stay on screen, it ends by itself after a while
            LinearLayout head = new LinearLayout(getContext());
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView hint = text(15, false, PanelStyle.dim(dark));
            String pickedName = arrangePick >= 0 && arrangePick < list.size() ? list.get(arrangePick).name : "";
            hint.setText(pickedName.isEmpty() ? "Tap a station to move" : "Moving " + pickedName + ": tap where it goes");
            hint.setSingleLine();
            hint.setEllipsize(TextUtils.TruncateAt.END);
            head.addView(hint, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            head.addView(sizeChip("\u2212", "Smaller tiles", -1, accent));
            TextView sz = text(13, false, PanelStyle.dim(dark));
            sz.setText(RadioGridLook.label(cfg.radioTileSize()));
            sz.setGravity(Gravity.CENTER);
            sz.setMinWidth(dp(56));
            head.addView(sz);
            head.addView(sizeChip("+", "Bigger tiles", 1, accent));
            View gap = new View(getContext());
            head.addView(gap, new LayoutParams(dp(10), 1));
            TextView done = text(15, true, Accent.onAccent(accent));
            done.setText("Done");
            done.setPadding(dp(22), dp(10), dp(22), dp(10));
            android.graphics.drawable.GradientDrawable dg = new android.graphics.drawable.GradientDrawable();
            dg.setColor(accent);
            dg.setCornerRadius(dp(22));
            done.setBackground(dg);
            done.setClickable(true);
            done.setContentDescription("Done arranging");
            done.setOnClickListener(v -> setArranging(false));
            head.addView(done);
            LayoutParams hl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            hl.bottomMargin = dp(6);
            stationGrid.addView(head, hl);
        }
        LinearLayout row = null;
        int shown = 0;
        for (int i = 0; i < list.size(); i++) {
            if (hero && i == playingAt) continue;   // it is on the card
            if (i != playingAt && RadioGridLook.isHidden(hidden, list.get(i).name)) continue;   // kept off this screen in Setup
            if (shown % perRow == 0) {
                row = new LinearLayout(getContext());
                stationGrid.addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            }
            shown++;
            row.addView(stationTile(list.get(i), i, i == playingAt, accent, look), tileParams(look));
        }
        // the last row keeps its tiles the same width
        if (row != null) for (int k = row.getChildCount(); k < perRow; k++) row.addView(new View(getContext()), new LayoutParams(0, 0, 1f));
        // stations without a logo look theirs up by name once; the grid redraws when they arrive
        RadioLogoFill.run(getContext(), () -> post(() -> { stationsKey = null; if (now != null) bindStations(); }));
    }

    /** A round "-" or "+" button in the arrange header: one step smaller or bigger tiles, shown at once. */
    private View sizeChip(String label, String description, final int delta, int accent) {
        TextView c = text(20, true, PanelStyle.fg(dark));
        c.setText(label);
        c.setGravity(Gravity.CENTER);
        c.setBackground(Cards.raised(getContext(), dark));
        c.setClickable(true);
        c.setContentDescription(description);
        c.setOnClickListener(v -> {
            removeCallbacks(arrangeTimeout);
            postDelayed(arrangeTimeout, 30000);
            Settings cs = Settings.of(getContext());
            cs.setRadioTileSize(RadioGridLook.step(cs.radioTileSize(), delta));
            stationsKey = null;
            if (now != null) bindStations();
        });
        c.setLayoutParams(new LayoutParams(dp(44), dp(40)));
        return c;
    }

    private LayoutParams tileParams(RadioGridLook look) {
        LayoutParams tl = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        int m = look.marginDp;
        tl.setMargins(dp(m), dp(m), dp(m), dp(m));
        return tl;
    }

    /** One station tile: the logo as a rounded square with the name under it (see StationTiles). */
    private View stationTile(final RadioStations.Station st, final int at, boolean playing, int accent, RadioGridLook look) {
        LinearLayout tile = StationTiles.tile(getContext(), st, playing, arranging && arrangePick == at, dark, accent,
                look.pictureDp, look.nameSp, look.names);
        tile.setClickable(true);
        tile.setContentDescription("Play " + st.name);
        tile.setOnClickListener(v -> {
            if (arranging) { arrangeTap(at); return; }
            Pin p = new Pin();
            p.pkg = Proxy.OWN;
            p.kind = Pin.STATION;
            p.name = st.name;
            if (onPlayPin != null) onPlayPin.accept(p);
        });
        tile.setOnLongClickListener(v -> {   // hold a station to start arranging; not while the car is moving
            if (arranging) { arrangeTap(at); return true; }   // a slow tap counts as a tap, so moving can go on
            if (speedFix && speedKmh > 5f) return true;
            setArranging(true);
            arrangeTap(at);
            return true;
        });
        return tile;
    }

    /** Starts or ends arranging the grid; it ends by itself after 30 seconds without a tap. */
    private void setArranging(boolean on) {
        Spike.log("radio grid: arranging " + (on ? "on" : "off"));
        removeCallbacks(arrangeTimeout);
        arranging = on;
        arrangePick = -1;
        if (on) postDelayed(arrangeTimeout, 30000);
        stationsKey = null;
        if (now != null) bindStations();
    }

    /** A tap while arranging: the first picks a station, the second moves it to that place (a tap on the same one lets go). */
    private void arrangeTap(int at) {
        removeCallbacks(arrangeTimeout);
        postDelayed(arrangeTimeout, 30000);
        Settings s = Settings.of(getContext());
        final int scrollY = radioScroll == null ? 0 : radioScroll.getScrollY();
        if (arrangePick < 0) arrangePick = at;
        else if (arrangePick == at) arrangePick = -1;
        else {
            s.setRadioStations(RadioStations.moveTo(s.radioStations(), arrangePick, at));
            Spike.log("radio grid: moved " + arrangePick + " to " + at + ", still arranging");
            arrangePick = -1;   // the mode stays on: the next tap picks another station
        }
        stationsKey = null;
        if (now != null) bindStations();
        if (radioScroll != null) radioScroll.post(() -> radioScroll.scrollTo(0, scrollY));   // the grid is rebuilt: stay where it was
    }

    /** The live dot pulses only while the radio view shows, and always on the dot that exists now (a rebuild makes a new one). */
    private void updatePulse(boolean on) {
        // the dot that shows: the built-in radio's bottom row has its own, VRadio's sits on the station card
        TextView dot = now != null && Proxy.OWN.equals(now.pkg) ? ownLiveDot : liveDot;
        if (!on || dot == null || getWindowToken() == null) {
            if (livePulse != null) { livePulse.cancel(); livePulse = null; }
            return;
        }
        if (livePulse != null && livePulse.getTarget() == dot) return;
        if (livePulse != null) livePulse.cancel();
        livePulse = android.animation.ObjectAnimator.ofFloat(dot, "alpha", 1f, 0.25f);
        livePulse.setDuration(700);
        livePulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
        livePulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        livePulse.start();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        removeCallbacks(regrid);
        post(regrid);   // back from Setup or another tab: measure again, do not trust what was drawn before
        updatePulse(now != null && now.pkg != null && ControlsPolicy.isRadio(now.pkg));
    }

    @Override
    protected void onDetachedFromWindow() {
        if (livePulse != null) { livePulse.cancel(); livePulse = null; }
        super.onDetachedFromWindow();
    }

    /** A tap on the app chip: open that player's own app. */
    void setOnOpenQuran(Runnable r) { onOpenQuran = r; }
    void setOnOpenPlayerApp(java.util.function.Consumer<String> c) { onOpenPlayerApp = c; }

    void setOnPrayer(Runnable r) { onPrayer = r; }
    void setOnDrive(Runnable r) { onDrive = r; }
    void setOnWeather(Runnable r) { onWeather = r; }

    /** Shows or hides the driving score chip (the setting). */
    void setScoreEnabled(boolean on) {
        if (on == scoreEnabled) return;
        scoreEnabled = on;
        build();
    }

    /**
     * The tyre tag beside the speed: amber for a low tyre, red for a fast leak (it blinks three times, then stays steady).
     * An empty tag hides it. Not a button, nothing to tap: it clears itself when the pressure recovers.
     */
    void showTyres(TpmsTyres.Tag t) {
        if (tyreTag == null) return;
        if (t.text.equals(tyreNow.text) && t.level == tyreNow.level) return;
        boolean wasRed = tyreNow.level == TpmsTyres.LEAK;
        tyreNow = t;
        if (t.level == TpmsTyres.NONE) {
            tyreTag.animate().cancel();
            tyreTag.setAlpha(1f);
            tyreTag.setVisibility(GONE);
            if (!scoreEnabled) topRow.setVisibility(topRow.getChildCount() <= 2 ? GONE : VISIBLE);
            return;
        }
        boolean red = t.level == TpmsTyres.LEAK;
        tyreTag.setText(t.text);
        tyreTag.setContentDescription(t.description);
        tyreTag.setTextColor(red ? (dark ? 0xFFFF6B6B : 0xFFB3261E) : (dark ? 0xFFFFB454 : 0xFF8A5A00));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(red ? (dark ? 0xFF3B1C1C : 0xFFFADAD7) : (dark ? 0xFF3A2C14 : 0xFFFFE9C2));
        tyreTag.setBackground(bg);
        tyreTag.setVisibility(VISIBLE);
        topRow.setVisibility(VISIBLE);
        tyreTag.animate().cancel();
        tyreTag.setAlpha(1f);
        if (red && !wasRed) blink(tyreTag, 3);
    }

    private void blink(View v, int times) {
        if (times <= 0) return;
        v.animate().alpha(0.35f).setDuration(350).withEndAction(() -> v.animate().alpha(1f).setDuration(350).withEndAction(() -> blink(v, times - 1)).start()).start();
    }

    /** The current speed for the chip; pass hasFix false when there is no reading. */
    void showSpeed(float kmh, boolean hasFix) {
        speedKmh = kmh;
        speedFix = hasFix;
        bindSpeed();
    }

    /** The latest score, or null when there is no trip yet. */
    void showScore(EcoScore.Stats s) {
        score = s;
        bindScore();
    }

    /** Rebuilds only when something that changes the views changed. */
    void setStyle(PanelMode m, int textSize, int lyricsSize, boolean dark) {
        // a new width only matters when it moves the speed and Score chip to or from their own row
        int[] fit = scoreEnabled ? TopRowFit.fit(getResources().getConfiguration().screenWidthDp, builtIcons, m == PanelMode.COMPACT ? 12 : 20) : new int[]{44, 12, 0};
        if (m == mode && textSize == this.textSize && lyricsSize == this.lyricsSize && dark == this.dark && look == Look.current && java.util.Arrays.equals(fit, builtFit)) return;
        this.mode = m;
        this.textSize = textSize;
        this.lyricsSize = lyricsSize;
        this.dark = dark;
        this.look = Look.current;
        build();
    }

    PanelMode mode() { return mode; }
    int textSize() { return textSize; }
    boolean isDark() { return dark; }
    Prayer.Data prayer() { return prayer; }
    Weather.Data weather() { return weather; }

    // ---- data in ----

    void showData(Prayer.Data p, Weather.Data w, boolean offline, boolean locationMissing) {
        prayer = p;
        weather = w;
        this.offline = offline;
        this.locationMissing = locationMissing;
        bindTop();
        bindBanners();
        bindLyricsArea();
    }

    void showNowPlaying(NowPlaying n) {
        now = n == null ? NowPlaying.idle() : n;
        bindAppChip();
        nowReceivedAt = SystemClock.elapsedRealtime();
        bindNow();
        bindLyricsArea();
    }

    /** Once a second: the countdown and the song's bar move; banners are re-checked every 5 s (permissions can change while it runs). */
    void tick() {
        if (prayer != null) Prayer.recompute(prayer);
        bindTop();
        bindProgress();
        followLongAyah();
        if (now.pkg == null) bindLyricsArea();
        if (++tickCount % 5 == 0) bindBanners();
    }

    // ---- building ----

    private float sp(float base) { return PanelStyle.sp(base, textSize, mode); }

    private float lyricSp(float base) { return PanelStyle.lyricSp(base, lyricsSize, textSize, mode); }

    private int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    /** A small A− or A+ that makes the Quran's Arabic and Malay text smaller or larger, and is remembered. */
    private TextView sizeButton(String label, String description, final boolean arabic, final int delta) {
        TextView b = text(13, true, PanelStyle.fg(dark));
        b.setText(label);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding(dp(10), dp(6), dp(10), dp(6));
        b.setBackground(Cards.raised(getContext(), dark));
        b.setClickable(true);
        b.setContentDescription(description);
        b.setVisibility(GONE);
        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(arabic && delta > 0 ? 14 : 6);   // a little more room between the Arabic pair and the Malay pair
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> {
            Settings s = Settings.of(getContext());
            if (arabic) s.setQuranArabicStep(s.quranArabicStep() + delta);
            else s.setQuranMalayStep(s.quranMalayStep() + delta);
            shownLyrics = null;   // rebuild the lines at the new size
            if (now != null) bindLyricsArea();
        });
        return b;
    }

    /** What the ayah lines depend on: the saved text size and whether tajwid colours are on. A change rebuilds the lines. */
    private int quranKey() {
        Settings s = Settings.of(getContext());
        return (s.quranArabicStep() * 7 + s.quranMalayStep()) * 2 + (s.quranTajwid() ? 1 : 0);
    }

    /** One ayah as it shows in the list: the Arabic in the Amiri Quran font, larger, then the Malay beneath, both scaled by the saved size. */
    private CharSequence ayahText(String arabic, String malay, int[] marks) {
        if (amiriQuran == null) {
            try { amiriQuran = Typeface.createFromAsset(getContext().getAssets(), "fonts/AmiriQuran.ttf"); }
            catch (RuntimeException e) { amiriQuran = Typeface.DEFAULT; }
        }
        Settings qs = Settings.of(getContext());
        float fa = QuranText.scale(qs.quranArabicStep()), fm = QuranText.scale(qs.quranMalayStep());
        SpannableStringBuilder sb = new SpannableStringBuilder(arabic);
        sb.setSpan(new TypefaceSpan(amiriQuran), 0, arabic.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new RelativeSizeSpan(1.6f * fa), 0, arabic.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (marks != null && Settings.of(getContext()).quranTajwid()) {
            for (int k = 0; k + 2 < marks.length; k += 3) {
                int c = TajwidMarkup.color(marks[k + 2]);
                if (c != 0 && marks[k] >= 0 && marks[k + 1] <= arabic.length() && marks[k] < marks[k + 1])
                    sb.setSpan(new android.text.style.ForegroundColorSpan(c), marks[k], marks[k + 1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        if (!malay.isEmpty()) {
            int from = sb.length() + 1;
            sb.append('\n').append(malay);
            sb.setSpan(new RelativeSizeSpan(0.9f * fm), from, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return sb;
    }

    /** Text for the lyrics list: sized by the lyrics' own setting. */
    private TextView lyricText(float baseSp, boolean bold, int color) {
        TextView t = new TextView(getContext());
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, lyricSp(baseSp));
        t.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
        t.setTextColor(color);
        return t;
    }

    private TextView text(float baseSp, boolean bold, int color) {
        TextView t = new TextView(getContext());
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(baseSp));
        t.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
        t.setTextColor(color);
        return t;
    }

    /** The player button shows the app playing now (or the last one used), with the drawn note when there is none. */
    /** Shows the player's own app on the chip at the top of the player card, or hides the chip. */
    private void bindAppChip() {
        if (appChip == null) return;
        String pkg = TopIcons.player(now.pkg, Settings.of(getContext()).lastPlayer());
        boolean quran = quranCard();
        if (java.util.Objects.equals(pkg, chipPkg) && quran == chipQuran && appChip.getVisibility() == VISIBLE) return;
        chipPkg = pkg;
        chipQuran = quran;
        if (quran) {
            appChip.setText("Quran ›");
            appChip.setContentDescription("Open the Quran surah list");
            appChip.setCompoundDrawables(null, null, null, null);
            appChip.setVisibility(VISIBLE);
            return;
        }
        boolean installed = false;
        if (pkg != null) {
            try { installed = getContext().getPackageManager().getLaunchIntentForPackage(pkg) != null; } catch (Exception ignored) { }
        }
        String text = AppChip.label(pkg == null ? null : Proxy.label(getContext(), pkg), installed);
        boolean iconOnly = shortPanel && mode == PanelMode.COMPACT;   // a narrow, short panel: the app's icon and the arrow are enough
        appChip.setText(text.isEmpty() ? "" : iconOnly ? "›" : text);
        appChip.setContentDescription(text.isEmpty() ? "Open the player's own app" : "Open " + text.replace(" ›", ""));
        appChip.setVisibility(text.isEmpty() ? GONE : VISIBLE);
        android.graphics.drawable.Drawable d = pkg == null ? null : AppIcons.get(getContext(), pkg);
        if (d != null && d.getConstantState() != null) {
            d = d.getConstantState().newDrawable().mutate();   // its own copy: the shared one keeps its size
            d.setBounds(0, 0, dp(18), dp(18));
        }
        appChip.setCompoundDrawables(text.isEmpty() ? null : d, null, null, null);
        appChip.setCompoundDrawablePadding(dp(6));
    }

    /** Icon size in dp, a little smaller on a narrow panel but never below a comfortable tap target. */
    private int iconDp(int base) { return Math.max(34, Math.round(base * (mode == PanelMode.COMPACT ? 0.92f : 1f))); }

    private IconView icon(Icon i, String description, int sizeDp, IconView.Style style, Runnable r) {
        return new IconView(getContext(), i, description, dark, iconDp(sizeDp), style, r);
    }

    /** A tappable area inside a glass card that lights up while pressed. */
    private LinearLayout tapArea(String description, View content, Runnable onClick) {
        LinearLayout box = new LinearLayout(getContext());
        box.setOrientation(VERTICAL);
        box.setPadding(dp(10), dp(PanelFit.cardRowPadDp(shortPanel)), dp(10), dp(PanelFit.cardRowPadDp(shortPanel)));
        box.setBackground(Glass.pressOverlay(getContext(), dark, 12));
        box.setClickable(true);
        box.setContentDescription(description);
        box.setOnClickListener(v -> onClick.run());
        box.addView(content);
        return box;
    }

    private LayoutParams gapped(int leftDp) {
        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(leftDp);
        return lp;
    }

    private TextView arriveText, masjidChip, breakRow;
    private String tripArrive, tripBreak;
    private boolean tripMasjid, tripNavigating;
    private java.util.function.Consumer<String> onSearch;
    private Runnable onBreakDismissed;

    /** The trip helper's map searches ("masjid", "R&R") and the break row being closed by a tap. */
    void setOnSearch(java.util.function.Consumer<String> search, Runnable breakDismissed) { onSearch = search; onBreakDismissed = breakDismissed; }

    /** What the trip helper shows: "arrive …" and Find masjid under the prayer line, and the break row; nulls hide them. */
    void setTrip(String arrive, boolean masjid, String breakLine, boolean navigating) {
        tripNavigating = navigating;   // the break row then only closes on a tap: a search would be ignored
        if (java.util.Objects.equals(arrive, tripArrive) && masjid == tripMasjid && java.util.Objects.equals(breakLine, tripBreak)) return;
        tripArrive = arrive;
        tripMasjid = masjid;
        tripBreak = breakLine;
        bindTrip();
    }

    private void bindTrip() {
        if (arriveText == null) return;
        Changed.set(arriveText, tripArrive == null ? "" : tripArrive);
        arriveText.setVisibility(tripArrive == null ? GONE : VISIBLE);
        masjidChip.setVisibility(tripMasjid ? VISIBLE : GONE);
        if (tripBreak != null) Changed.set(breakRow, tripBreak);
        breakRow.setVisibility(tripBreak == null ? GONE : VISIBLE);
        if (stripBox != null) updateStrip();
    }

    private int builtIcons;
    private boolean scoreOwnRow;
    private int[] builtFit;
    private TextView appChip, liveDot;
    private android.widget.HorizontalScrollView stationScroll;
    private LinearLayout stationRow;
    private LinearLayout stationGrid;
    private static final int HERO_DP = 250;   // the playing station's card is this wide
    private boolean arranging;      // the grid is being rearranged: a tap picks a station, the next tap says where it goes
    private int arrangePick = -1;
    private final Runnable arrangeTimeout = () -> setArranging(false);
    private java.util.List<Pin> stations;
    private String stationsKey, stationsFor;
    private java.util.function.Consumer<Pin> onPlayPin;
    private android.animation.ObjectAnimator livePulse;
    private LinearLayout chipRow;
    private TextView repeatBtn2;   // Quran repeat: off, ayah, surah, all (the whole list)
    private TextView speedBtn;   // Quran playback speed: tap steps 0.5x, 0.75x, 1x, 1.25x, 1.5x, 2x, hold goes back to 1x
    private TextView[] sizeButtons;   // Arabic smaller and larger, Malay smaller and larger: in the player card's top row, for the Quran
    private int shownQuranStep = -1;
    private static Typeface amiriQuran;
    private String chipPkg;
    private java.util.function.Consumer<String> onOpenPlayerApp;
    private Runnable onOpenQuran;      // the Quran card's chip opens the surah list
    private boolean chipQuran;
    private final GestureGate gate = new GestureGate();   // a swipe that skipped, or a hold that pinned, is not also a tap

    private void build() {
        removeAllViews();
        lineViews.clear();
        shownLyrics = null;
        litLine = -2;
        setOrientation(VERTICAL);
        int pad = dp(mode == PanelMode.COMPACT ? 12 : 20);
        int vpad = shortPanel ? dp(8) : pad;   // a short panel keeps its height for the lyrics
        setPadding(pad, vpad, pad, vpad);
        skyShown = "";
        setBackground(Cards.backdrop(dark));
        int fg = PanelStyle.fg(dark), dim = PanelStyle.dim(dark), accent = PanelStyle.accent(dark);

        // everything above the lyrics scrolls if the panel is short, so the controls are never clipped
        headerBlock = new LinearLayout(getContext());
        headerBlock.setOrientation(VERTICAL);
        headerScroll = new MaxHeightScrollView(getContext());
        headerScroll.setVerticalScrollBarEnabled(false);
        headerScroll.addView(headerBlock);
        headerScroll.setMaxHeightPx(HeaderCap.maxPx(getHeight(), dp(PanelFit.belowHeaderMinDp(shortPanel))));
        addView(headerScroll, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // top row: the three round shortcuts (the driving score chip joins them on the right)
        topRow = new LinearLayout(getContext());
        topRow.setOrientation(HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        topRow.setPadding(0, 0, 0, dp(10));
        int icons = 0;   // no round buttons any more: the app chip and the bottom bar took their places
        builtIcons = icons;
        // full-size buttons when there is room; smaller ones keep the speed and Score on this row; only a narrow split
        // gives them a row of their own
        int[] fit = scoreEnabled ? TopRowFit.fit(getResources().getConfiguration().screenWidthDp, icons, mode == PanelMode.COMPACT ? 12 : 20) : new int[]{44, 12, 0};
        int size = fit[0], gap = fit[1];
        scoreOwnRow = fit[2] == 1;
        builtFit = fit;
        java.util.List<View> buttons = new java.util.ArrayList<>();
        for (View b : buttons) topRow.addView(b, gapped(topRow.getChildCount() == 0 ? 0 : gap));
        LinearLayout scoreRow = topRow;
        if (scoreOwnRow) {
            topRow.setPadding(0, 0, 0, dp(6));
            scoreRow = new LinearLayout(getContext());
            scoreRow.setOrientation(HORIZONTAL);
            scoreRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
            scoreRow.setPadding(0, 0, 0, dp(10));
        }
        scoreChip = null;
        speedChip = null;
        // the tyre tag: nothing at all (GONE) until a tyre is low or leaking; not a button
        tyreTag = text(13, true, fg);
        tyreTag.setGravity(Gravity.CENTER);
        tyreTag.setSingleLine();
        tyreTag.setPadding(dp(9), dp(3), dp(9), dp(3));
        tyreTag.setVisibility(GONE);
        // a round Music button beside the Score chip: opens Choose music (the same as tapping the song)
        IconView musicBtn = onPlayer == null ? null : icon(Icon.PLAYER, "Choose music", shortPanel ? 36 : 44, IconView.Style.NORMAL, () -> { if (onPlayer != null) onPlayer.run(); });
        LayoutParams mb = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        mb.rightMargin = dp(8);
        // a round Map button before it: opens the map switcher (only worth its place with a second map app to switch to)
        IconView mapBtn = onSwitchMap == null || !canSwitchMap() ? null : icon(Icon.MAPS, "Change the map app", shortPanel ? 36 : 44, IconView.Style.NORMAL, () -> { if (onSwitchMap != null) onSwitchMap.run(); });
        LayoutParams mpb = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        mpb.rightMargin = dp(8);
        if (scoreEnabled) {
            speedChip = text(PanelFit.speedSp(shortPanel), true, fg);
            speedChip.setGravity(Gravity.CENTER);
            speedChip.setPadding(dp(4), dp(shortPanel ? 2 : 10), dp(4), dp(shortPanel ? 2 : 10));   // plain text: it is not a button
            speedChip.setContentDescription("Current speed");
            LayoutParams sp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            sp.rightMargin = dp(6);
            scoreRow.addView(speedChip, sp);
            LayoutParams tp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            tp.rightMargin = dp(6);
            scoreRow.addView(tyreTag, tp);
            if (scoreRow == topRow) topRow.addView(new View(getContext()), new LayoutParams(0, 1, 1f));   // speed on the left, Score on the right
            scoreChip = text(16, true, dim);
            scoreChip.setGravity(Gravity.CENTER);
            scoreChip.setPadding(dp(16), dp(shortPanel ? 6 : 10), dp(16), dp(shortPanel ? 6 : 10));
            scoreChip.setBackground(Glass.button(getContext(), dark, false, false, 22));
            scoreChip.setClickable(true);
            scoreChip.setContentDescription("Open the driving score");
            scoreChip.setOnClickListener(v -> { if (onDrive != null) onDrive.run(); });
            if (mapBtn != null) scoreRow.addView(mapBtn, mpb);
            if (musicBtn != null) scoreRow.addView(musicBtn, mb);
            scoreRow.addView(scoreChip);
        }
        if (!scoreEnabled) topRow.addView(tyreTag);   // no speed chip to sit beside: the tag leads the row
        if (scoreRow != topRow || !scoreEnabled) topRow.addView(new View(getContext()), new LayoutParams(0, 1, 1f));
        if (!scoreEnabled && mapBtn != null) topRow.addView(mapBtn, mpb);
        if (!scoreEnabled && musicBtn != null) topRow.addView(musicBtn, mb);   // no speed and Score: the row still carries the Music button
        topRow.setVisibility(topRow.getChildCount() <= (scoreEnabled ? 1 : 2) ? GONE : VISIBLE);   // the hidden tyre tag is not content
        headerBlock.addView(topRow);
        if (scoreRow != topRow && scoreRow.getChildCount() > 0) headerBlock.addView(scoreRow);
        { TpmsTyres.Tag again = tyreNow; tyreNow = TpmsTyres.Tag.NONE_TAG; showTyres(again); }   // a rebuild keeps a tyre warning that is showing

        // prayer strip: tap for the full table
        stripBox = new LinearLayout(getContext());
        // room above and below so a two-line prayer or weather never touches the pill's edge; Liquid glass has rounder corners, so more at the sides
        int stripSide = Look.liquid() ? 12 : 4, stripVert = shortPanel ? 4 : 6;
        stripBox.setPadding(dp(stripSide), dp(stripVert), dp(stripSide), dp(stripVert));
        stripBox.setMinimumHeight(dp(shortPanel ? 48 : 60));
        Cards.apply(stripBox, dark);
        // the weather half: the temperature, then the place (or a rain note) on the same line when it fits, else under it
        weatherTemp = text(PanelFit.weatherTempSp(shortPanel), true, fg);
        weatherPlace = text(PanelFit.placeSp(shortPanel), false, dim);
        weatherPlace.setMaxLines(2);
        weatherPlace.setEllipsize(TextUtils.TruncateAt.END);
        FlowRow weatherFlow = new FlowRow(getContext(), dp(6), dp(0), true);
        weatherFlow.addView(weatherTemp, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        weatherFlow.addView(weatherPlace, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        prayerText = text(PanelFit.prayerSp(shortPanel), true, accent);
        // two tappable halves: the prayer (left) opens the table, the weather (right) opens the forecast
        weatherBox = tapArea("Open the weather", weatherFlow, () -> { if (onWeather != null) onWeather.run(); });
        weatherBox.setGravity(Gravity.CENTER_VERTICAL);
        stripBox.setGravity(Gravity.CENTER_VERTICAL);
        // the prayer half: the mosque icon and the prayer, then (while driving) the Find masjid button and when you
        // arrive, all on one line when they fit, else on the next
        LinearLayout prayerLine = new LinearLayout(getContext());
        prayerLine.setOrientation(HORIZONTAL);
        prayerLine.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        TextView mosque = text(PanelFit.mosqueSp(shortPanel), false, fg);      // the emoji keeps its own colours
        mosque.setText("🕌");
        mosque.setContentDescription("Prayer");
        prayerLine.addView(mosque);
        LayoutParams pl = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        pl.leftMargin = dp(8);
        prayerLine.addView(prayerText, pl);
        FlowRow prayerFlow = new FlowRow(getContext(), dp(10), dp(6), false);
        prayerFlow.addView(prayerLine, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        masjidChip = text(shortPanel ? 14 : 15, true, accent);
        masjidChip.setText("🕌 Find masjid");
        masjidChip.setPadding(dp(12), dp(shortPanel ? 4 : 6), dp(12), dp(shortPanel ? 4 : 6));
        masjidChip.setBackground(Glass.button(getContext(), dark, false, false, 16));
        masjidChip.setClickable(true);
        masjidChip.setContentDescription("Find a masjid nearby in the map app");
        masjidChip.setOnClickListener(v -> { if (onSearch != null) onSearch.accept("masjid"); });
        prayerFlow.addView(masjidChip, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        arriveText = text(shortPanel ? 14 : 15, false, dim);
        prayerFlow.addView(arriveText, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        prayerBox = tapArea("Open the prayer times", prayerFlow, () -> { if (onPrayer != null) onPrayer.run(); });
        prayerBox.setGravity(Gravity.CENTER_VERTICAL);
        stripBox.setOrientation(HORIZONTAL);
        stripBox.addView(prayerBox, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.25f));
        View divider = new View(getContext());
        divider.setBackgroundColor(Palette.line(dark));
        LayoutParams dl = new LayoutParams(dp(1), LayoutParams.MATCH_PARENT);
        dl.topMargin = dp(8);
        dl.bottomMargin = dp(8);
        stripBox.addView(divider, dl);
        stripBox.addView(weatherBox, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 0.75f));
        LinearLayout.LayoutParams stripLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        stripLp.bottomMargin = dp(shortPanel ? 8 : 10);   // a gap under the strip, like between other stacked cards: what sits below never touches it
        headerBlock.addView(stripBox, stripLp);
        // a long drive: a break suggestion, tap to search for an R&R. On a wide strip it sits under the weather, as a
        // chip like Find masjid, so the panel doesn't grow; otherwise it is a slim row of its own under the strip
        breakRow = text(16, true, accent);
        breakRow.setPadding(dp(14), dp(10), dp(14), dp(10));
        breakRow.setBackground(Glass.button(getContext(), dark, false, false, 14));
        breakRow.setClickable(true);
        breakRow.setContentDescription("Find an R&R nearby in the map app");
        breakRow.setOnClickListener(v -> {
            breakRow.setVisibility(GONE);   // at once, so a second tap can't search again
            if (onSearch != null && !tripNavigating) onSearch.accept("R&R");
            if (onBreakDismissed != null) onBreakDismissed.run();
        });
        LayoutParams br = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        br.topMargin = 0;   // the strip above has its own gap
        headerBlock.addView(breakRow, br);
        bindTrip();

        banners = new LinearLayout(getContext());
        bannersShown = null;   // a new, empty notice area: fill it on the next bind
        banners.setOrientation(VERTICAL);
        headerBlock.addView(banners);

        // the player card: song, lyrics, progress, then the buttons
        nowBox = new LinearLayout(getContext());
        nowBox.setOrientation(VERTICAL);
        if (shortPanel) nowBox.setPadding(dp(10), dp(8), dp(10), dp(6));
        else nowBox.setPadding(dp(14), dp(14), dp(14), dp(10));
        Cards.apply(nowBox, dark);
        title = text(17, true, fg);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        artist = text(13, false, dim);
        artist.setMaxLines(1);
        artist.setEllipsize(TextUtils.TruncateAt.END);
        songRow = new LinearLayout(getContext());
        songRow.setOrientation(HORIZONTAL);
        songRow.setGravity(Gravity.CENTER_VERTICAL);
        coverView = new CoverView(getContext(), dark, shortPanel ? 40 : Math.round(48 * (mode == PanelMode.COMPACT ? 0.92f : 1f)));
        songRow.addView(coverView);
        LinearLayout words = new LinearLayout(getContext());
        words.setOrientation(VERTICAL);
        words.addView(title);
        words.addView(artist);
        LayoutParams wl = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        wl.leftMargin = dp(10);
        songRow.addView(words, wl);
        songRow.setClickable(true);
        songRow.setContentDescription("Choose music");
        songRow.setOnClickListener(v -> { if (gate.tapAllowed() && onPlayer != null) onPlayer.run(); });
        chipRow = new LinearLayout(getContext());
        chipRow.setGravity(Gravity.END);
        appChip = text(13, true, fg);
        appChip.setGravity(Gravity.CENTER_VERTICAL);
        appChip.setPadding(dp(12), dp(6), dp(12), dp(6));
        appChip.setBackground(Cards.raised(getContext(), dark));
        appChip.setClickable(true);
        appChip.setContentDescription("Open the player's own app");
        appChip.setVisibility(GONE);
        appChip.setOnClickListener(v -> {
            if (quranCard()) { if (onOpenQuran != null) onOpenQuran.run(); return; }   // the Quran has no app of its own: the chip is its surah list
            if (chipPkg != null && onOpenPlayerApp != null) onOpenPlayerApp.accept(chipPkg);
        });
        sizeButtons = new TextView[]{
                sizeButton("\u202Dع−\u202C", "Smaller Arabic", true, -1), sizeButton("\u202Dع+\u202C", "Larger Arabic", true, 1),
                sizeButton("A−", "Smaller Malay translation", false, -1), sizeButton("A+", "Larger Malay translation", false, 1)};
        for (TextView b : sizeButtons) chipRow.addView(b);
        chipRow.addView(appChip);
        nowBox.addView(chipRow, 0, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        nowBox.addView(songRow);

        scroll = new ScrollView(getContext());
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);   // the lyrics fade out at the top and bottom of the card
        scroll.setFadingEdgeLength(dp(PanelFit.fadeDp(shortPanel)));
        lyricList = new LinearLayout(getContext());
        lyricList.setOrientation(VERTICAL);
        scroll.addView(lyricList);
        LayoutParams scrollLp = new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        scrollLp.topMargin = dp(6);
        nowBox.addView(scroll, scrollLp);

        bigText = text(26, true, fg);
        bigText.setGravity(Gravity.CENTER);
        nowBox.addView(bigText, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        // second row: elapsed, bar with a knob, length
        progRow = new LinearLayout(getContext());
        progRow.setOrientation(HORIZONTAL);
        progRow.setGravity(Gravity.CENTER_VERTICAL);
        progRow.setPadding(0, dp(shortPanel ? 4 : 8), 0, 0);
        shuffleBtn = icon(Icon.SHUFFLE, "Shuffle", PanelFit.buttonDp(shortPanel), IconView.Style.NORMAL, () -> { if (controls != null) controls.toggleShuffle(); });
        repeatBtn = icon(Icon.REPEAT, "Repeat off", PanelFit.buttonDp(shortPanel), IconView.Style.NORMAL, () -> { if (controls != null) controls.toggleRepeat(); });
        elapsedText = text(12, false, dim);
        durationText = text(12, false, dim);
        mediaBar = new BarView(getContext(), dark, true);
        barBox = new LinearLayout(getContext());
        barBox.setOrientation(HORIZONTAL);
        barBox.setGravity(Gravity.CENTER_VERTICAL);
        barBox.addView(elapsedText);
        LayoutParams barLp = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        barLp.leftMargin = dp(8);
        barLp.rightMargin = dp(8);
        barBox.addView(mediaBar, barLp);
        barBox.addView(durationText);
        progRow.addView(barBox, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        nowBox.addView(progRow);

        // previous, play or pause, next: at the right end of the song row when there is room, else on a line of their own
        // (placeControls puts them where they belong; for radio they sit under the station card)
        mediaRow = new LinearLayout(getContext());
        mediaRow.setOrientation(HORIZONTAL);
        mediaRow.setGravity(Gravity.CENTER);
        prevBtn = icon(Icon.PREV, "Previous", PanelFit.buttonDp(shortPanel) + 4, IconView.Style.NORMAL, () -> { if (controls != null) controls.previous(); });
        mainBtn = icon(Icon.PLAY, "Play", PanelFit.playDp(shortPanel), IconView.Style.MAIN, () -> { if (controls != null) { if (now.playing) controls.pause(); else controls.play(); } });
        nextBtn = icon(Icon.NEXT, "Next", PanelFit.buttonDp(shortPanel) + 4, IconView.Style.NORMAL, () -> { if (controls != null) controls.next(); });
        speedBtn = text(14, true, fg);
        speedBtn.setGravity(Gravity.CENTER);
        speedBtn.setPadding(dp(10), dp(6), dp(10), dp(6));
        speedBtn.setMinWidth(dp(54));
        speedBtn.setBackground(Cards.raised(getContext(), dark));
        speedBtn.setClickable(true);
        speedBtn.setVisibility(GONE);
        speedBtn.setContentDescription("Playback speed");
        speedBtn.setOnClickListener(v -> {
            if (!gate.tapAllowed()) return;
            QuranService.setSpeed(getContext(), QuranSpeed.next(Settings.of(getContext()).quranSpeed()));
            bindQuranSpeed();
        });
        speedBtn.setOnLongClickListener(v -> {
            QuranService.setSpeed(getContext(), 1f);
            bindQuranSpeed();
            return true;
        });
        repeatBtn2 = text(13, true, fg);
        repeatBtn2.setGravity(Gravity.CENTER);
        repeatBtn2.setPadding(dp(10), dp(6), dp(10), dp(6));
        repeatBtn2.setBackground(Cards.raised(getContext(), dark));
        repeatBtn2.setClickable(true);
        repeatBtn2.setVisibility(GONE);
        repeatBtn2.setOnClickListener(v -> {
            if (!gate.tapAllowed()) return;
            QuranService.setRepeat(getContext(), QuranRepeat.next(Settings.of(getContext()).quranRepeat()));
            bindQuranRepeat();
        });
        LayoutParams rpl = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        rpl.leftMargin = dp(6);
        mediaRow.addView(speedBtn);
        mediaRow.addView(repeatBtn2, rpl);
        mediaRow.addView(shuffleBtn);
        mediaRow.addView(new View(getContext()), new LayoutParams(0, 1, 1f));
        mediaRow.addView(prevBtn);
        mediaRow.addView(new View(getContext()), new LayoutParams(0, 1, 1f));
        mediaRow.addView(mainBtn);
        mediaRow.addView(new View(getContext()), new LayoutParams(0, 1, 1f));
        mediaRow.addView(nextBtn);
        mediaRow.addView(new View(getContext()), new LayoutParams(0, 1, 1f));
        mediaRow.addView(repeatBtn);

        addView(nowBox, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // radio has no lyrics: the station's picture, name and song info use that space instead
        boolean compact = mode == PanelMode.COMPACT;
        radioBox = new LinearLayout(getContext());
        radioBox.setOrientation(compact ? VERTICAL : HORIZONTAL);
        radioBox.setGravity(Gravity.CENTER);
        radioBox.setPadding(0, dp(8), 0, dp(8));
        radioBox.setClickable(true);
        radioBox.setContentDescription("Choose music");
        radioBox.setOnClickListener(v -> { if (gate.tapAllowed() && onPlayer != null) onPlayer.run(); });
        radioCover = new CoverView(getContext(), dark, compact ? (scoreOwnRow ? 96 : 120) : 148);   // smaller when the Score chip takes a row
        radioBox.addView(radioCover);
        LinearLayout radioWords = new LinearLayout(getContext());
        radioWords.setOrientation(VERTICAL);
        radioTitle = text(24, true, fg);
        radioTitle.setMaxLines(3);
        radioTitle.setEllipsize(TextUtils.TruncateAt.END);
        radioInfo = text(16, false, dim);
        radioInfo.setMaxLines(4);
        radioInfo.setEllipsize(TextUtils.TruncateAt.END);
        radioInfo.setPadding(0, dp(6), 0, 0);
        radioPlayer = text(13, false, accent);
        radioPlayer.setPadding(0, dp(10), 0, 0);
        if (compact) {
            radioTitle.setGravity(Gravity.CENTER);
            radioInfo.setGravity(Gravity.CENTER);
            radioPlayer.setGravity(Gravity.CENTER);
        }
        radioWords.addView(radioTitle);
        radioWords.addView(radioInfo);
        LinearLayout liveRow = new LinearLayout(getContext());
        liveRow.setOrientation(HORIZONTAL);
        liveRow.setGravity((compact ? Gravity.CENTER_HORIZONTAL : Gravity.START) | Gravity.CENTER_VERTICAL);
        liveDot = text(13, true, 0xFFFF5252);
        liveDot.setText("●");
        liveDot.setPadding(0, dp(10), dp(6), 0);
        liveRow.addView(liveDot);
        liveRow.addView(radioPlayer);
        radioWords.addView(liveRow);
        LayoutParams rw = compact ? new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT) : new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        if (compact) rw.topMargin = dp(12); else rw.leftMargin = dp(18);
        radioBox.addView(radioWords, rw);
        // the card and, under it, the player controls (they move here while radio plays)
        radioArea = new LinearLayout(getContext());
        radioArea.setOrientation(VERTICAL);
        radioArea.setGravity(Gravity.CENTER);
        radioArea.addView(radioBox, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        // the pinned stations, one tap each (the controls are added between the picture and this row)
        stationScroll = new android.widget.HorizontalScrollView(getContext());
        stationScroll.setHorizontalScrollBarEnabled(false);
        stationRow = new LinearLayout(getContext());
        stationRow.setOrientation(HORIZONTAL);
        stationScroll.addView(stationRow);
        stationScroll.setVisibility(GONE);
        LayoutParams stl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        stl.topMargin = dp(12);
        radioArea.addView(stationScroll, stl);
        stationGrid = new LinearLayout(getContext());
        stationGrid.setOrientation(VERTICAL);
        stationGrid.setVisibility(GONE);
        radioArea.addView(stationGrid, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        stationsKey = null;
        // a short panel scrolls the picture, controls and chips instead of clipping them; a tall one centres them
        radioScroll = new ScrollView(getContext());
        radioScroll.setVerticalScrollBarEnabled(false);
        radioScroll.setFillViewport(true);
        radioScroll.addView(radioArea, new android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));
        // the playing station's card stays put at the left while the other stations scroll beside it (wide panels only)
        radioMain = new LinearLayout(getContext());
        radioMain.setOrientation(HORIZONTAL);
        heroBox = new LinearLayout(getContext());
        heroBox.setOrientation(VERTICAL);
        heroBox.setGravity(Gravity.CENTER);
        heroBox.setPadding(dp(14), dp(14), dp(14), dp(14));
        heroBox.setVisibility(GONE);
        heroLogo = new StationLogoView(getContext());
        heroBox.addView(heroLogo, new LayoutParams(dp(112), dp(112)));
        heroName = text(22, true, fg);
        heroName.setGravity(Gravity.CENTER);
        heroName.setMaxLines(2);
        heroName.setEllipsize(TextUtils.TruncateAt.END);
        LayoutParams hnl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        hnl.topMargin = dp(12);
        heroBox.addView(heroName, hnl);
        LinearLayout heroTag = new LinearLayout(getContext());
        heroTag.setGravity(Gravity.CENTER);
        heroLabel = text(13, true, accent);
        heroLabel.setText("Now playing");
        heroLabel.setPadding(0, 0, dp(8), 0);
        heroLabel.setSingleLine();
        heroLabel.setEllipsize(TextUtils.TruncateAt.END);
        heroLabel.setMaxWidth(dp(HERO_DP - 60));   // a long station name leaves the equalizer its place
        heroEq = new EqualizerView(getContext(), accent);
        heroTag.addView(heroLabel);
        heroTag.addView(heroEq, new LayoutParams(dp(16), dp(14)));
        LayoutParams htl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        htl.topMargin = dp(6);
        heroBox.addView(heroTag, htl);
        LayoutParams hbl = new LayoutParams(dp(HERO_DP), LayoutParams.MATCH_PARENT);
        hbl.rightMargin = dp(10);
        radioMain.addView(heroBox, hbl);
        radioMain.addView(radioScroll, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
        addView(radioMain, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        // built-in radio: the stations fill the top, and one row at the bottom holds what plays and the controls
        ownBar = new LinearLayout(getContext());
        ownBar.setOrientation(HORIZONTAL);
        ownBar.setGravity(Gravity.CENTER_VERTICAL);
        final boolean narrowBar = RadioGridFit.dense(panelWidthDp());
        ownBar.setPadding(dp(narrowBar ? 8 : 10), dp(narrowBar ? 6 : 8), dp(narrowBar ? 8 : 10), dp(narrowBar ? 6 : 8));
        Cards.apply(ownBar, dark);
        ownBar.setVisibility(GONE);
        ownCover = new CoverView(getContext(), dark, narrowBar ? 40 : 48);
        ownBar.addView(ownCover);
        LinearLayout ownWords = new LinearLayout(getContext());
        ownWords.setOrientation(VERTICAL);
        ownTitle = text(17, true, fg);
        ownTitle.setSingleLine();
        ownTitle.setEllipsize(TextUtils.TruncateAt.END);
        ownInfo = text(13, false, dim);
        ownInfo.setSingleLine();
        ownInfo.setEllipsize(TextUtils.TruncateAt.END);
        ownWords.addView(ownTitle);
        // the same live mark as VRadio: a red dot that pulses and an accent "LIVE", then the station name
        LinearLayout ownLiveRow = new LinearLayout(getContext());
        ownLiveRow.setOrientation(HORIZONTAL);
        ownLiveRow.setGravity(Gravity.CENTER_VERTICAL);
        ownLiveDot = text(13, true, 0xFFFF5252);
        ownLiveDot.setText("●");
        ownLiveDot.setPadding(0, 0, dp(6), 0);
        ownLive = text(13, true, accent);
        ownLive.setText("LIVE");
        ownLive.setPadding(0, 0, dp(10), 0);
        ownLiveRow.addView(ownLiveDot);
        ownLiveRow.addView(ownLive);
        ownLiveRow.addView(ownInfo, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        ownWords.addView(ownLiveRow);
        LayoutParams owl = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        owl.leftMargin = dp(10);
        ownBar.addView(ownWords, owl);
        addView(ownBar, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // nothing playing: the prayer table fills the space
        idleBox = new LinearLayout(getContext());
        idleBox.setOrientation(VERTICAL);
        idleTable = new PrayerTableView(getContext(), dark, textSize, mode);
        idleNote = text(15, false, dim);
        idleWeather = text(15, false, dim);
        idleWeather.setPadding(dp(10), dp(14), dp(10), dp(10));
        idleWeather.setBackground(Glass.pressOverlay(getContext(), dark, 12));
        idleWeather.setClickable(true);
        idleWeather.setContentDescription("Open the weather");
        idleWeather.setOnClickListener(v -> { if (onWeather != null) onWeather.run(); });
        idleBox.addView(idleNote);
        idleBox.addView(idleTable);
        idleBox.addView(idleWeather);
        ScrollView idleScroll = new ScrollView(getContext());
        idleScroll.setVerticalScrollBarEnabled(false);
        idleScroll.addView(idleBox);
        idleScroll.setTag("idle");
        addView(idleScroll, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        bindTop();
        bindBanners();
        bindAppChip();
        bindNow();
        bindLyricsArea();
        bindScore();
        bindSpeed();
    }

    private void bindSpeed() {
        if (speedChip == null) return;
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(SpeedFormat.text(speedKmh, speedFix));
        int numberEnd = sb.length();
        sb.append(" km/h");
        sb.setSpan(new android.text.style.RelativeSizeSpan(0.45f), numberEnd, sb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new android.text.style.ForegroundColorSpan(PanelStyle.dim(dark)), numberEnd, sb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        speedChip.setText(sb);
        Settings st = Settings.of(getContext());
        speedChip.setTextColor(SpeedLook.isOver(speedKmh, st.speedAlert() && speedFix, st.speedLimit()) ? SpeedLook.overColor(dark) : PanelStyle.fg(dark));
    }

    private void bindScore() {
        if (scoreChip == null) return;
        if (score == null || score.grade.isEmpty()) {
            scoreChip.setText("Score  --");
            scoreChip.setTextColor(PanelStyle.dim(dark));
        } else {
            scoreChip.setText("Score  " + score.score);
            scoreChip.setTextColor(PanelStyle.scoreColor(score.score));
        }
    }

    private View idleScroll() { return (View) idleBox.getParent(); }

    // ---- binding ----

    private void bindTop() {
        bindWeather();
        if (prayer == null) Changed.set(prayerText, "");
        else if (prayer.justStarted) Changed.set(prayerText, "● " + prayer.currentName + " time now");
        else {
            // the countdown drops to its own line when the strip is too narrow for one line, and has no hour part under an hour
            String line = StripText.build(prayer.nextName, Prayer.to12(prayer.nextTime), Prayer.untilNext(prayer));
            if (!Changed.text(prayerText.getText(), line)) { updateStrip(); return; }   // the countdown moves once a minute
            android.text.SpannableString sp = new android.text.SpannableString(line);
            int cut = line.indexOf(' ') + 1;
            sp.setSpan(new android.text.style.ForegroundColorSpan(PanelStyle.fg(dark)), cut, line.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            prayerText.setText(sp);
        }
        updateStrip();
    }

    private String rainLine;

    /**
     * Where the lyrics area (or the idle prayer table) starts, below the song and its buttons, in the panel's own
     * coordinates; 0 before layout or for a radio station, whose buttons sit inside that area.
     */
    int lyricsTop() {
        if (radioMain != null && radioMain.getVisibility() == VISIBLE) return 0;
        for (View v : new View[]{scroll, bigText, idleBox == null ? null : idleScroll()}) if (v != null && v.getVisibility() == VISIBLE && v.getHeight() > 0) return v.getTop();
        return 0;
    }

    /** A rain heads-up shown in place of the place name, or null for the usual line. */
    void setRainLine(String line) {
        if (java.util.Objects.equals(line, rainLine)) return;
        rainLine = line;
        bindWeather();
    }

    /** The weather half of the card: the temperature with its icon, and under it the place (or the rain note). */
    private void bindWeather() {
        if (weatherTemp == null) return;
        if (weather == null) { weatherTemp.setText(""); weatherPlace.setText(""); return; }
        String place = rainLine != null ? rainLine : weather.city;
        String old = offline ? DataAge.note(weather.at, System.currentTimeMillis()) : "";   // only when it could not be refreshed
        if (!old.isEmpty()) place = place.isEmpty() ? old : place + " · " + old;
        String[] p = WeatherLine.parts(Math.round(weather.tempC) + "°C", place);
        String temp = weather.emoji + " " + p[0];
        if (!temp.contentEquals(weatherTemp.getText())) weatherTemp.setText(temp);
        if (!p[1].contentEquals(weatherPlace.getText())) weatherPlace.setText(p[1]);
        weatherPlace.setVisibility(p[1].isEmpty() ? GONE : VISIBLE);
    }

    /** The top card: hidden while nothing plays (the prayer table below has the times), unless the trip helper has something to show. */
    private void updateStrip() {
        boolean idle = now.pkg == null;
        boolean haveRight = prayer != null || weather != null;
        boolean trip = tripArrive != null || tripMasjid || tripBreak != null;
        stripBox.setVisibility((!idle || trip) && haveRight ? VISIBLE : GONE);
    }

    /** Forget the cached map-app lookup (call when the panel comes back to the front: an app may have been installed). */
    void refreshApps() {
        boolean couldSwitch = canSwitchMap();
        mapsCached = null; bannersShown = null; switchCached = null;
        if (onSwitchMap != null && canSwitchMap() != couldSwitch) build();   // a second map app was installed or removed
    }

    private Boolean mapsCached, switchCached;

    /** True when the map switcher has something to offer: two map apps or more. */
    boolean canSwitchMap() {
        if (switchCached == null) switchCached = MapAppRepo.switchable(getContext()).size() >= 2;
        return switchCached;
    }
    private String bannersShown;

    private void bindBanners() {
        boolean access = MediaFollower.hasMediaAccess(getContext());
        String key = access + "|" + mapsInstalled() + "|" + locationMissing + "|" + (prayer == null) + "|" + offline + "|" + dark;
        if (!Changed.key(bannersShown, key)) return;
        bannersShown = key;
        banners.removeAllViews();
        if (!access) {
            Button b = Glass.textButton(getContext(), "Allow media access (to show lyrics)", dark,
                    () -> Intents.safeStart(getContext(), new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"), "notification access"));
            LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(8);
            banners.addView(b, lp);
        }
        if (!mapsInstalled()) {
            TextView t = text(14, false, PanelStyle.accent(dark));
            t.setText("No map app found. Install one, or choose it in Settings.");
            banners.addView(t);
        }
        if (locationMissing) {
            TextView t = text(13, false, PanelStyle.dim(dark));
            t.setText("Location unavailable" + (prayer == null ? "" : " — showing the last known place"));
            banners.addView(t);
        }
        if (offline) {
            TextView t = text(13, false, PanelStyle.dim(dark));
            t.setText("Offline — showing saved data");
            banners.addView(t);
        }
    }

    /** The installed Android Auto bridge app (AutoKit, Xlink, ZLink) as {package, label}, or null. */
    String[] androidAutoApp() {
        android.content.pm.PackageManager pm = getContext().getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        java.util.List<String[]> apps = new java.util.ArrayList<>();
        for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(launcher, 0))
            apps.add(new String[]{r.activityInfo.packageName, String.valueOf(r.loadLabel(pm))});
        return AndroidAutoApp.pick(apps);
    }

    /** Opens Android Auto full screen: the window helper leaves the split first; without it the unit may give it the panel's half. */
    void openAndroidAuto(String pkg) {
        SplitHelperService helper = SplitHelperService.get();
        if (helper != null) { helper.openFullScreen(pkg); return; }
        Intent i = getContext().getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) { Spike.log("android auto: cannot open " + pkg); return; }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Spike.log("android auto: no window helper, so " + pkg + " may open in the panel's half");
        Intents.safeStart(getContext(), i, "Android Auto");
    }

    /** One tap to the map app: beside the panel when the screen is split, full-screen when the split did not start. */
    void openMaps() { openMaps(true); }

    /** explain is true for a tap on the button; the automatic start passes false. The ratio is applied by the window helper when it is on. */
    void openMaps(boolean explain) { openMaps(MapAppRepo.selected(getContext())); }

    /**
     * Opens this map app beside the panel. When the screen is already split, the launch lands in the other half, so it
     * takes the place of the map app showing there (that one keeps running behind it).
     */
    void openMaps(String pkg) {
        Intent i = pkg == null ? null : getContext().getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) return;
        i.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT);
        Spike.log("launch: the panel opens the map app " + pkg);
        Intents.safeStart(getContext(), i, MapAppRepo.label(getContext(), pkg));
        // The system splits the screen 50:50: the window helper moves the divider to the user's ratio
        SplitHelperService helper = SplitHelperService.get();
        if (helper != null) helper.applyRatioWhenSplit();
        else Spike.log("ratio not applied: the window helper is off");
    }

    /**
     * The width the panel really has now, in dp. The configuration's screenWidthDp can be stale or the whole screen's
     * after a split change or a return from Setup, which made the radio grid count too many columns; the laid-out
     * view is the truth, the configuration only the answer before the first layout.
     */
    private int panelWidthDp() {
        float d = getResources().getDisplayMetrics().density;
        int px = stationGrid != null && stationGrid.getWidth() > 0 ? stationGrid.getWidth() + dp(24) : getWidth();
        if (px <= 0) return getResources().getConfiguration().screenWidthDp;
        return Math.max(1, Math.round(px / d));
    }

    private int lastGridWidthDp;
    private final Runnable regrid = () -> {
        stationsKey = null;
        if (now != null) bindStations();
    };

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (stationGrid != null && stationGrid.getVisibility() == VISIBLE) {
            int e = Math.round(w / getResources().getDisplayMetrics().density);
            if (e != lastGridWidthDp) {
                lastGridWidthDp = e;
                removeCallbacks(regrid);
                postDelayed(regrid, 150);   // a split drag fires many sizes: draw the grid once it settles
            }
        }
        post(this::relayoutPlayer);   // the Quran card lays out differently on a wide panel
        boolean s = PanelFit.isShort(Math.round(h / getResources().getDisplayMetrics().density));
        if (s != shortPanel) { shortPanel = s; post(this::build); return; }   // a short panel: the compact player, so its buttons fit
        if (headerScroll != null) headerScroll.setMaxHeightPx(HeaderCap.maxPx(h, dp(PanelFit.belowHeaderMinDp(shortPanel))));
    }

    boolean mapsInstalled() {
        if (mapsCached == null) mapsCached = MapAppRepo.selected(getContext()) != null;
        return mapsCached;
    }

    private android.graphics.Bitmap accentCover;   // the cover the accent was last taken from

    /** The accent drawn right now (the cover's colour made readable, or the default green). */
    int accent() { return PanelStyle.accent(dark); }

    /** Takes the accent from the cover when the cover changes, and recolours what is already drawn. */
    private void updateAccent(android.graphics.Bitmap cover) {
        if (cover == accentCover) return;
        accentCover = cover;
        int dominant = 0;
        if (cover != null && !cover.isRecycled()) {
            android.graphics.Bitmap small = android.graphics.Bitmap.createScaledBitmap(cover, 32, 32, true);
            int[] px = new int[32 * 32];
            small.getPixels(px, 0, 32, 0, 0, 32, 32);
            dominant = Accent.dominant(px);
        }
        PanelStyle.setCoverAccent(dominant);
        int a = accent();
        for (TextView t : new TextView[]{prayerText, masjidChip, breakRow, radioPlayer, ownLive}) if (t != null) t.setTextColor(a);
        for (IconView v : new IconView[]{mainBtn, shuffleBtn, repeatBtn, prevBtn, nextBtn}) if (v != null) v.refresh();
        if (mediaBar != null) mediaBar.invalidate();
        if (Look.liquid()) setBackground(Cards.backdrop(dark));   // the backdrop follows the accent
    }

    private void bindNow() {
        boolean idle = now.pkg == null;
        updateAccent(idle ? null : now.cover);
        coverView.setCover(now.cover);
        coverView.setVisibility(idle ? GONE : VISIBLE);
        mainBtn.setIcon(now.playing ? Icon.PAUSE : Icon.PLAY);
        mainBtn.setContentDescription(now.playing ? "Pause" : "Play");
        boolean radio = !idle && ControlsPolicy.isRadio(now.pkg);
        boolean showShuffle = !idle && !radio && now.shuffleAvailable;
        boolean showRepeat = !idle && !radio && now.repeatAvailable;
        boolean showProgress = !idle && ControlsPolicy.showProgress(now.pkg, now.durationMs);
        shuffleBtn.setVisibility(showShuffle ? VISIBLE : GONE);
        repeatBtn.setVisibility(showRepeat ? VISIBLE : GONE);
        repeatBtn.setIcon(now.repeatMode == android.support.v4.media.session.PlaybackStateCompat.REPEAT_MODE_ONE ? Icon.REPEAT_ONE : Icon.REPEAT);
        repeatBtn.setStyle(RepeatMode.isOn(now.repeatMode) ? IconView.Style.ON : IconView.Style.NORMAL);
        repeatBtn.setContentDescription(RepeatMode.label(now.repeatMode));
        shuffleBtn.setStyle(now.shuffleOn ? IconView.Style.ON : IconView.Style.NORMAL);
        shuffleBtn.setContentDescription(now.shuffleOn ? "Shuffle on" : "Shuffle off");
        mediaRow.setVisibility(idle ? GONE : VISIBLE);
        // the bar keeps its room (INVISIBLE) when only shuffle or repeat is offered, so those stay at the two ends
        progRow.setVisibility(showProgress ? VISIBLE : GONE);
        mediaBar.setSeekable(now.seekable && showProgress, this::onSeek);
        barBox.setVisibility(VISIBLE);
        if (idle) {
            title.setText("Nothing playing");
            artist.setText("");
        } else {
            title.setText(now.title.isEmpty() ? now.playerLabel : now.title);
            artist.setText(now.artist);
        }
        artist.setVisibility(artist.getText().length() == 0 ? GONE : VISIBLE);
        placeControls(radio);
        placeChip(radio);
        songRow.setVisibility(radio ? GONE : VISIBLE);
        chipRow.setVisibility(VISIBLE);   // the built-in radio hides it below; it must come back when something else (the Quran) plays next
        if (radio) {
            radioCover.setCover(now.cover);
            String[] words = RadioText.lines(now.station, now.title, now.artist);   // the station's name, then what it is playing
            radioTitle.setText(words[0].isEmpty() ? now.playerLabel : words[0]);
            radioInfo.setText(words[1]);
            radioInfo.setVisibility(words[1].isEmpty() ? GONE : VISIBLE);
            radioPlayer.setText(now.playerLabel + " · LIVE");
            boolean own = Proxy.OWN.equals(now.pkg);
            radioBox.setVisibility(own ? GONE : VISIBLE);
            chipRow.setVisibility(own ? GONE : VISIBLE);   // the grid is the radio's own screen: no "Radio ›" button
            radioArea.setGravity(own ? Gravity.TOP : Gravity.CENTER);
            ownBar.setVisibility(own ? VISIBLE : GONE);
            if (own) {
                ownCover.setCover(now.cover);
                String[] bar = RadioText.barLines(now.station, now.title, now.artist, now.playerLabel);   // song on top, station by the LIVE mark
                ownTitle.setText(bar[0]);
                ownInfo.setText(bar[1]);
            }
            bindStations();
        }
        bindProgress();
    }

    /** True while the Quran is what the card shows. */
    private boolean quranCard() { return now != null && now.pkg != null && Proxy.OWN.equals(now.pkg) && QuranState.active(); }

    /** The repeat button's text: "Repeat off", "Repeat ayah", "Repeat surah" or "Repeat all", in the accent colour when on. */
    private void bindQuranRepeat() {
        int m = Settings.of(getContext()).quranRepeat();
        repeatBtn2.setText(QuranRepeat.label(m));
        repeatBtn2.setContentDescription(QuranRepeat.label(m) + ". Tap to change");
        repeatBtn2.setTextColor(m == QuranRepeat.OFF ? PanelStyle.fg(dark) : PanelStyle.accent(dark));
    }

    /** The speed button's text: the speed now, in the accent colour when it is not normal. */
    private void bindQuranSpeed() {
        float v = Settings.of(getContext()).quranSpeed();
        speedBtn.setText(QuranSpeed.label(v));
        speedBtn.setTextColor(v == 1f ? PanelStyle.fg(dark) : PanelStyle.accent(dark));
    }

    /** The Quran card is laid out tighter than a song's, so the ayahs get the room: the size buttons sit in the song row, and on a wide panel the bar and the buttons share one row. */
    private boolean quranWide() { return quranCard() && panelWidthDp() >= 700; }

    /** Puts the controls and the chip where they belong again, after the panel's width or the player changed. */
    private void relayoutPlayer() {
        if (now == null || now.pkg == null) return;
        boolean radio = ControlsPolicy.isRadio(now.pkg);
        placeControls(radio);
        placeChip(radio);
    }

    /** The app chip rides at the top right of the player card, or of the station picture for radio. */
    private void placeChip(boolean radio) {
        // on a short panel it sits at the end of the song row, so it costs no row of its own
        ViewGroup want = radio ? radioArea : shortPanel || quranWide() ? songRow : nowBox;
        if (chipRow == null || chipRow.getParent() == want) return;
        if (chipRow.getParent() != null) ((ViewGroup) chipRow.getParent()).removeView(chipRow);
        if (want == songRow) {
            LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            lp.leftMargin = dp(8);
            songRow.addView(chipRow, lp);
        } else {
            want.addView(chipRow, 0, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }
    }

    /** Where the buttons live: at the bottom of the player card, or under the station card for radio. */
    private void placeControls(boolean radio) {
        boolean own = radio && Proxy.OWN.equals(now.pkg);
        boolean quran = !radio && quranCard(), wide = quran && quranWide();
        speedBtn.setVisibility(quran ? VISIBLE : GONE);
        repeatBtn2.setVisibility(quran ? VISIBLE : GONE);
        if (quran) { bindQuranSpeed(); bindQuranRepeat(); }
        // the Quran card: small buttons (the short-panel sizes), and the bar and the buttons share a row when there is width
        prevBtn.setSizeDp(iconDp(PanelFit.buttonDp(shortPanel || quran) + (quran ? 0 : 4)));
        nextBtn.setSizeDp(iconDp(PanelFit.buttonDp(shortPanel || quran) + (quran ? 0 : 4)));
        mainBtn.setSizeDp(iconDp(PanelFit.playDp(shortPanel || quran)));
        progRow.setPadding(0, dp(quran ? 2 : shortPanel ? 4 : 8), 0, 0);
        LayoutParams bl = (LayoutParams) barBox.getLayoutParams();
        if (bl != null) {
            bl.width = wide ? 0 : LayoutParams.MATCH_PARENT;
            bl.weight = wide ? 1f : 0f;
            barBox.setLayoutParams(bl);
        }
        ViewGroup want = own ? ownBar : wide ? progRow : radio ? radioArea : nowBox;
        if (mediaRow.getParent() == want) return;
        if (mediaRow.getParent() != null) ((ViewGroup) mediaRow.getParent()).removeView(mediaRow);
        if (own) {
            // the buttons share the one row with the station name and song text
            want.addView(mediaRow, new LayoutParams(dp(RadioGridFit.dense(panelWidthDp()) ? 190 : 240), LayoutParams.WRAP_CONTENT));
            return;
        }
        if (wide) {
            LayoutParams wp = new LayoutParams(dp(360), LayoutParams.WRAP_CONTENT);
            wp.leftMargin = dp(12);
            want.addView(mediaRow, wp);
            return;
        }
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(radio ? 16 : quran ? 0 : shortPanel ? 4 : 10);
        want.addView(mediaRow, radio ? want.indexOfChild(radioBox) + 1 : want.getChildCount(), lp);
    }

    /** The song's bar moves between updates: the position we were told plus the time since, while it plays. */
    private void bindProgress() {
        if (progRow.getVisibility() != VISIBLE || barBox.getVisibility() != VISIBLE) return;
        if (mediaBar.isDragging()) return;                      // the finger owns the bar while it is down
        long nowMs = SystemClock.elapsedRealtime();
        long pos = MediaProgress.extrapolate(now.positionMs, nowReceivedAt, nowMs, now.playing, now.durationMs, QuranState.speed());
        if (held) {
            // just released: keep the dragged spot until the player reports it (or a couple of seconds pass)
            if (SeekRule.holdDragged(releasedAt, nowMs) && !SeekRule.caughtUp(heldMs, pos)) pos = heldMs;
            else held = false;
        }
        mediaBar.setFraction(MediaProgress.fraction(pos, now.durationMs));
        Changed.set(elapsedText, MediaProgress.format(pos));
        Changed.set(durationText, MediaProgress.format(now.durationMs));
    }

    /** A drag on the song's bar: the bar and the elapsed time follow the finger, and the player seeks on release. */
    private void onSeek(float fraction, boolean done) {
        long ms = SeekRule.positionMs(fraction, now.durationMs);
        elapsedText.setText(MediaProgress.format(ms));
        if (!done) return;
        held = true;
        heldMs = ms;
        releasedAt = SystemClock.elapsedRealtime();
        if (controls != null) controls.seekTo(ms);
    }

    /**
     * Swipe to change track. Every touch is watched, and buttons, scrolling and the bar work as before. A touch that
     * starts on plain text (the song, the radio card) is not taken by any child, and Android only sends the rest of a
     * touch to a view that took its start: so onTouchEvent below takes it, or the end of the swipe would never arrive.
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) gate.onDown();
        watchHold(e);
        if (swipeEnabled && controls != null && now.pkg != null) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    swipeTracking = inSwipeArea(e.getX(), e.getY());
                    downX = e.getX(); downY = e.getY(); downAt = e.getEventTime();
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    swipeTracking = false;                      // a second finger is a pinch or a mistake, not a swipe
                    break;
                case MotionEvent.ACTION_UP:
                    if (swipeTracking) {
                        int r = SwipeRule.classify(e.getX() - downX, e.getY() - downY, e.getEventTime() - downAt, getResources().getDisplayMetrics().density);
                        if (Math.abs(e.getX() - downX) > 60) Spike.log("swipe: dx " + Math.round(e.getX() - downX) + " dy " + Math.round(e.getY() - downY) + " in " + (e.getEventTime() - downAt) + " ms -> " + (r == SwipeRule.NEXT ? "next" : r == SwipeRule.PREVIOUS ? "previous" : "nothing"));
                        if (r == SwipeRule.NEXT) { gate.consume(); controls.next(); }
                        else if (r == SwipeRule.PREVIOUS) { gate.consume(); controls.previous(); }
                    }
                    swipeTracking = false;
                    break;
                case MotionEvent.ACTION_CANCEL:
                    swipeTracking = false;
                    break;
                default:
                    break;
            }
        }
        return super.dispatchTouchEvent(e);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) { return swipeTracking || super.onTouchEvent(e); }

    /**
     * Holding the song (or the radio card) still for a second pins it. Any movement, a second finger or lifting the
     * finger cancels the hold, so a swipe or a scroll never pins anything (see HoldRule).
     */
    private void watchHold(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                removeCallbacks(holdFired);
                if (controls != null && now.pkg != null && inHoldArea(e.getX(), e.getY())) {
                    holdX = e.getX(); holdY = e.getY();
                    postDelayed(holdFired, HoldRule.MS);
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (HoldRule.moved(e.getX() - holdX, e.getY() - holdY, getResources().getDisplayMetrics().density)) removeCallbacks(holdFired);
                break;
            default:   // up, cancel, a second finger
                if (e.getActionMasked() != MotionEvent.ACTION_POINTER_UP) removeCallbacks(holdFired);
                break;
        }
    }

    private float holdX, holdY;

    private final Runnable holdFired = () -> {
        swipeTracking = false;   // the finger stayed still: this touch was a hold, not a swipe
        gate.consume();
        Spike.log("pins: the song was held");
        if (controls != null) controls.pinNowPlaying();
    };

    /** On the song row or the radio card, where they are showing. */
    private boolean inHoldArea(float x, float y) {
        for (View v : new View[]{songRow, radioBox}) {
            if (v == null || !v.isShown()) continue;
            android.graphics.Rect r = new android.graphics.Rect();
            v.getDrawingRect(r);
            offsetDescendantRectToMyCoords(v, r);
            if (r.contains((int) x, (int) y)) return true;
        }
        return false;
    }

    /** The song area (or the radio card) and everything below it, but not the song's own bar or any top button. */
    private boolean inSwipeArea(float x, float y) {
        View top = ControlsPolicy.isRadio(now.pkg) ? radioArea : songRow;
        if (top == null || top.getVisibility() != VISIBLE) return false;
        android.graphics.Rect r = new android.graphics.Rect(0, 0, top.getWidth(), top.getHeight());
        try { offsetDescendantRectToMyCoords(top, r); } catch (IllegalArgumentException ex) { return false; }
        if (y < r.top) return false;
        if (progRow.getVisibility() == VISIBLE && mediaBar.isSeekable()) {
            android.graphics.Rect b = new android.graphics.Rect(0, 0, mediaBar.getWidth(), mediaBar.getHeight());
            try { offsetDescendantRectToMyCoords(mediaBar, b); } catch (IllegalArgumentException ex) { return true; }
            if (b.contains(Math.round(x), Math.round(y))) return false;
        }
        return true;
    }

    void setSwipeEnabled(boolean on) { swipeEnabled = on; }

    /** Decides what fills the space under the controls: lyrics, the song large, or the prayer table when nothing plays. */
    private void bindLyricsArea() {
        boolean idle = now.pkg == null;
        boolean ayahs = !idle && !now.lyricsLoading && now.lyrics != null && now.lyrics.sub != null;
        if (sizeButtons != null) for (TextView b : sizeButtons) b.setVisibility(ayahs ? VISIBLE : GONE);
        updateStrip();
        boolean radio = !idle && ControlsPolicy.isRadio(now.pkg);
        radioMain.setVisibility(radio ? VISIBLE : GONE);
        if (!radio && ownBar != null) ownBar.setVisibility(GONE);
        updatePulse(radio);
        if (radio) {
            scroll.setVisibility(GONE);
            bigText.setVisibility(GONE);
            idleScroll().setVisibility(GONE);
            nowBox.setVisibility(GONE);   // its only content, the controls, sits under the station card now
            return;
        }
        boolean haveLyrics = !idle && !now.lyricsLoading && now.lyrics != null;
        scroll.setVisibility(haveLyrics ? VISIBLE : GONE);
        bigText.setVisibility(!idle && !haveLyrics ? VISIBLE : GONE);
        idleScroll().setVisibility(idle ? VISIBLE : GONE);
        nowBox.setVisibility(VISIBLE);
        LayoutParams cardLp = (LayoutParams) nowBox.getLayoutParams();
        boolean fill = !idle;   // a song plays: the card takes the height, the lyrics inside it scroll
        if (cardLp != null && (fill != (cardLp.weight > 0f))) {
            cardLp.height = fill ? 0 : LayoutParams.WRAP_CONTENT;
            cardLp.weight = fill ? 1f : 0f;
            nowBox.setLayoutParams(cardLp);
        }
        applySky(idle);
        if (idle) {
            title.setVisibility(VISIBLE);
            bindIdle();
            return;
        }
        if (!haveLyrics) {
            // no lyrics (yet): the song stays up top with its cover, and the space says what is going on
            title.setVisibility(VISIBLE);
            artist.setVisibility(artist.getText().length() == 0 ? GONE : VISIBLE);
            bigText.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(24));
            Changed.set(bigText, now.lyricsLoading ? "Finding lyrics…" : "No lyrics for this track");
            return;
        }
        title.setVisibility(VISIBLE);
        artist.setVisibility(artist.getText().length() == 0 ? GONE : VISIBLE);
        if (now.lyrics != shownLyrics || (now.lyrics.sub != null && shownQuranStep != quranKey())) rebuildLines();
        int idx = now.lyrics.lastNonEmptyAtOrBefore(now.line);
        light(idx, idx < 0);
    }

    /** Nothing playing: the backdrop takes the look of the current prayer. Otherwise the usual night blue. Swapped only when it changes. */
    private void applySky(boolean idle) {
        String name = "";
        if (idle && prayer != null) {
            java.util.Calendar c = java.util.Calendar.getInstance();
            name = PrayerSky.skyName(prayer.currentName, prayer.syuruk, c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE));
        }
        if (!skyShown.isEmpty()) return;
        skyShown = "flat";   // the panel's background is one flat colour now; the prayer sky is no longer drawn here
        setBackground(Cards.backdrop(dark));
    }

    private void bindIdle() {
        if (prayer == null) {
            idleNote.setVisibility(VISIBLE);
            Changed.set(idleNote, "Prayer times appear once the unit is online and has a location.");
            idleTable.setVisibility(GONE);
        } else {
            idleNote.setVisibility(GONE);
            idleTable.setVisibility(VISIBLE);
            idleTable.bind(prayer, System.currentTimeMillis());
        }
        Changed.set(idleWeather, weather == null ? "" : weather.emoji + " " + Math.round(weather.tempC) + "°C  " + weather.city + "  ·  forecast");
        idleWeather.setVisibility(weather == null ? GONE : VISIBLE);
    }

    private void rebuildLines() {
        lyricList.removeAllViews();
        lineViews.clear();
        shownLyrics = now.lyrics;
        litLine = -2;
        header = lyricText(20, true, PanelStyle.fg(dark));
        header.setText(now.title + (now.artist.isEmpty() ? "" : "\n" + now.artist));
        header.setPadding(0, dp(8), 0, dp(16));
        lyricList.addView(header);
        final List<String> subs = now.lyrics.sub;
        shownQuranStep = quranKey();
        for (int i = 0; i < now.lyrics.lines.size(); i++) {
            String l = now.lyrics.lines.get(i);
            TextView t = lyricText(PanelFit.lyricSp(shortPanel), false, PanelStyle.dim(dark));
            if (subs != null) {
                t.setText(ayahText(l, i < subs.size() ? subs.get(i) : "", now.lyrics.marks == null ? null : now.lyrics.marks.get(i)));
                t.setGravity(Gravity.CENTER_HORIZONTAL);
            } else {
                t.setText(l.isEmpty() ? " " : l);
            }
            t.setPadding(0, dp(PanelFit.lyricPadDp(shortPanel)), 0, dp(PanelFit.lyricPadDp(shortPanel)));
            lyricList.addView(t);
            lineViews.add(t);
        }
        // room at the end so the last line can be centred too
        View pad = new View(getContext());
        lyricList.addView(pad, new LayoutParams(1, dp(160)));
    }

    /** Lights one line (or the header while the song has not reached its first line) and scrolls to it, only when it changed. */
    private void light(int idx, boolean headerLit) {
        int key = headerLit ? -1 : idx;
        if (key == litLine) return;
        litLine = key;
        int fg = PanelStyle.fg(dark), dim = PanelStyle.dim(dark);
        header.setAlpha(headerLit ? 1f : 0.5f);
        for (int i = 0; i < lineViews.size(); i++) {
            TextView t = lineViews.get(i);
            boolean lit = !headerLit && i == idx;
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, lyricSp(lit ? PanelFit.lyricLitSp(shortPanel) : PanelFit.lyricSp(shortPanel)));
            t.setTypeface(Typeface.DEFAULT, lit ? Typeface.BOLD : Typeface.NORMAL);
            t.setTextColor(lit ? fg : dim);
            if (now.lyrics != null && now.lyrics.sub != null) t.setAlpha(lit ? 1f : 0.55f);   // the coloured letters of the lines around stay quieter
        }
        final View target = headerLit || idx < 0 ? header : lineViews.get(idx);
        final boolean ayah = now.lyrics != null && now.lyrics.sub != null && !headerLit && idx >= 0;
        scroll.post(() -> {
            int vh = scroll.getHeight();
            boolean tall = ayah && LyricFocus.tooTall(target.getHeight(), vh);   // a long ayah: show it from its first line, then slide down as it is recited
            scroll.smoothScrollTo(0, tall ? LyricFocus.scrollForTall(target.getTop(), target.getHeight(), vh, lyricList.getHeight(), 0f)
                    : LyricFocus.scrollFor(target.getTop(), target.getHeight(), vh, lyricList.getHeight()));
        });
    }

    /** Once a second: an ayah too tall for the view slides up as it is recited, so none of it is cut off. Done a little before the end so the Malay at the bottom can be read. */
    private void followLongAyah() {
        if (now == null || now.lyrics == null || now.lyrics.sub == null || scroll.getVisibility() != VISIBLE) return;
        if (litLine < 0 || litLine >= lineViews.size() || litLine >= now.lyrics.times.size()) return;
        TextView t = lineViews.get(litLine);
        int vh = scroll.getHeight();
        if (vh <= 0 || !LyricFocus.tooTall(t.getHeight(), vh)) return;
        long pos = MediaProgress.extrapolate(now.positionMs, nowReceivedAt, SystemClock.elapsedRealtime(), now.playing, now.durationMs, QuranState.speed());
        long start = now.lyrics.times.get(litLine);
        long end = litLine + 1 < now.lyrics.times.size() ? now.lyrics.times.get(litLine + 1) : now.durationMs;
        float frac = end > start ? (pos - start) / (float) (end - start) : 0f;
        scroll.smoothScrollTo(0, LyricFocus.scrollForTall(t.getTop(), t.getHeight(), vh, lyricList.getHeight(), frac / 0.85f));
    }
}

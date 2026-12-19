package com.glass.headunit;

import android.app.Activity;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import java.util.Arrays;

/**
 * The panel the user opens beside Google Maps. It follows the media and refreshes prayer and weather only while it
 * is visible (between onStart and onStop). `--ez demo true` shows made-up data so the layout can be checked
 * without a car, a player or a network.
 */
public class PanelActivity extends Activity {

    /** Set by the window helper at boot: open the map app beside this panel as soon as it is up. */
    static final String EXTRA_BESIDE = "beside";
    /** Set while the panel is in front: opens the map beside the panel again (the helper uses it to swap the sides). */
    static volatile Runnable relaunchMap;
    /** Set by the window helper when it has already put the map in place and opened the panel beside it: do not open the map again. */
    static final String EXTRA_MAP_READY = "map_ready";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private PanelView panel;
    private android.widget.FrameLayout root;   // the panel and the screens laid over it
    private BottomBar bar;
    private NowPlaying lastNow;   // what the panel shows now, for pinning it
    private PlayerPicker picker;
    private MapSwitcher mapSwitcher;
    private AppsGrid appsGrid;
    private PrayerScreen prayerScreen;
    private QuranScreen quranScreen;   // opened from the prayer page, over it
    private DriveScreen driveScreen;
    private WeatherScreen weatherScreen;
    private Forecast forecast;
    private final DriveRecorder.Listener speedShown = kmh -> { lastSpeedAt = System.currentTimeMillis(); panel.showSpeed(kmh, true); };
    private int tickCount;
    private Prayer.Data lastPrayer;
    private Weather.Data lastWeather;
    private int lookApplied = -1;   // the style applyStyle last used; a new one redraws every screen, as a new theme does
    private Boolean darkApplied;   // what applyStyle last used, so the Sun theme switches when the time comes
    private boolean freshStart;   // true until the first start of this new panel has been handled
    private long lastSpeedAt;   // when the last GPS speed arrived (0 = none yet)
    private MediaFollower follower;
    private PanelController controller;
    private boolean demo;
    private int demoLine;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (lookApplied != -1 && lookApplied != Look.current) applyStyle(getResources().getConfiguration());   // Settings picked a new Style: draw it here at once
            panel.tick();
            bar.setStyle(panel.isDark(), panel.accent(), getResources().getConfiguration().screenWidthDp, PanelFit.isShortScreen(getResources().getConfiguration().screenHeightDp));   // the accent follows the cover
            // a speed that stops being refreshed (GPS lost its fix) turns to dashes rather than staying frozen
            if (!demo && SpeedFormat.isStale(lastSpeedAt, System.currentTimeMillis())) panel.showSpeed(0f, false);
            if (!demo) tyres();
            if (prayerScreen != null) prayerScreen.tick();
            if (++tickCount % 5 == 0) {
                EcoScore trip = DriveTrip.trip();
                panel.showScore(trip.isTripActive() ? trip.calculate(System.currentTimeMillis()) : null);
                if (driveScreen != null) driveScreen.refresh();
                if (!demo) updateTrip();
            }
            if (!demo && tickCount % 30 == 0) DriveLog.save(PanelActivity.this, DriveTrip.trip());   // the running trip, into the drive log
            if (tickCount % 60 == 0) everyMinute();
            if (!demo && controller != null) checkSummary();   // a wake can arrive after onStart, or with no onStart at all
            handler.postDelayed(this, 1000);
        }
    };

    private final Runnable demoStep = new Runnable() {
        @Override public void run() {
            panel.showNowPlaying(demoNow(demoLine));
            demoLine = (demoLine + 1) % 12;
            handler.postDelayed(this, 3000);
        }
    };

    /** Tells the floating bubble where this window really is on screen. */
    private void publishBounds() {
        int[] at = new int[2];
        panel.getLocationOnScreen(at);
        if (panel.getWidth() > 0) PanelBounds.set(at[0], at[1], panel.getWidth(), panel.getHeight());
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        demo = getIntent().getBooleanExtra("demo", false);
        if (!demo) History.forgetOnce(this, Proxy.VRADIO, "vradioStationNames");   // song text an earlier build saved as stations
        DriveLog.paused = demo;   // the made-up demo trip never goes into the real drive log
        PrayerSky.demoName = demo ? getIntent().getStringExtra("sky") : null;   // --es sky Zohor shows that prayer's look
        freshStart = b == null;
        panel = new PanelView(this);
        panel.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> publishBounds());
        applyStyle(getResources().getConfiguration());
        panel.setOnPlayer(this::showPicker);
        panel.setOnSwitchMap(this::showMapSwitcher);
        panel.setOnOpenPlayerApp(this::openPlayerApp);
        panel.setOnOpenQuran(this::showQuran);
        panel.setOnPlayPin(p -> { if (!Proxy.OWN.equals(p.pkg)) follower.expectStation(p.name); new PlayerSwitcher(this, follower).playPin(p); });
        panel.setOnPrayer(this::showPrayer);
        panel.setOnDrive(this::showDrive);
        panel.setOnWeather(this::showWeather);
        panel.setOnSearch(this::searchNearby, () -> breakDismissed = TripHelper.breakSlot(DriveRecorder.drivingSince(), System.currentTimeMillis(), -1));
        root = new android.widget.FrameLayout(this);
        root.addView(panel, new android.widget.FrameLayout.LayoutParams(-1, -1));
        bar = new BottomBar(this, panel.isDark(), panel.accent(), getResources().getConfiguration().screenWidthDp, this::onTab);
        android.widget.LinearLayout content = new android.widget.LinearLayout(this);
        content.setOrientation(android.widget.LinearLayout.VERTICAL);
        content.addView(root, new android.widget.LinearLayout.LayoutParams(-1, 0, 1f));
        content.addView(bar, new android.widget.LinearLayout.LayoutParams(-1, -2));
        setContentView(content);
        if (!demo && checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
        }
    }

    private void applyStyle(Configuration c) {
        Settings s = Settings.of(this);
        boolean night = (c.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        boolean dark = Themes.dark(this, night);
        darkApplied = dark;
        boolean lookChanged = lookApplied != -1 && lookApplied != Look.current;
        lookApplied = Look.current;
        panel.setStyle(PanelMode.forWidthDp(c.screenWidthDp), s.textSize(), s.lyricsSize(), dark);
        panel.setSwipeEnabled(s.swipeTrack());
        getWindow().getDecorView().setBackgroundColor(PanelStyle.bg(dark));
        if (bar != null) bar.setStyle(dark, panel.accent(), c.screenWidthDp, PanelFit.isShortScreen(c.screenHeightDp));
        if (lookChanged) {   // a new Style in Settings: the open full-panel screens and the bubbles were drawn in the old one
            Spike.log("theme: style " + Look.current + ", drawing the screens again");
            redrawScreens();
        }
    }

    /** New prayer and weather data: kept for the start summary, and Syuruk and Maghrib saved for the Sun theme. */
    private void onData(Prayer.Data p, Weather.Data w) {
        lastPrayer = p;
        lastWeather = w;
        if (p == null || p.syuruk == null || p.syuruk.isEmpty() || p.times.get("Maghrib") == null) return;
        int sy = Prayer.hhmm(p.syuruk), mg = Prayer.hhmm(p.times.get("Maghrib"));
        if (sy <= 0 || mg <= sy) return;
        int[] had = Settings.of(this).sunTimes();
        if (had[0] != sy || had[1] != mg) {
            Settings.of(this).setSunTimes(sy, mg);
            Spike.log("theme: sun times saved (Syuruk " + p.syuruk + ", Maghrib " + p.times.get("Maghrib") + ")");
        }
    }

    /** Once a minute: the Sun theme switches at Maghrib and Syuruk. */
    private String rainShown = "";

    private boolean summaryPending;
    private Runnable summaryTimeout;

    @Override
    protected void onDestroy() {
        if (summaryTimeout != null) handler.removeCallbacks(summaryTimeout);
        super.onDestroy();
    }
    private final Runnable showSummary = this::showSummary;

    /** The weekly RON95 prices for the last drive's cost: at most once a week, kept on the unit for offline use. */
    private static long fuelLastAttempt;   // an unreachable server is tried at most once an hour

    private void fetchFuelPricesIfDue() {
        final Settings st = Settings.of(this);
        long now = System.currentTimeMillis();
        if (!FuelPrice.due(st.fuelFetchedAt(), st.fuelPriceDate(), now) || !FuelPrice.mayTry(fuelLastAttempt, now)) return;
        fuelLastAttempt = now;
        new Thread(() -> {
            FuelPrice.Result r = FuelPrice.parseFull(Prayer.get(FuelPrice.URL));
            if (r == null || r.budi95 <= 0) {
                Spike.log("fuel price: could not fetch, keeping RM " + String.format(java.util.Locale.US, "%.2f", st.fuelPrices()[0]) + "; trying again in an hour at most");
                return;
            }
            st.setFuelPrices(r.budi95, r.ron95, System.currentTimeMillis());
            st.setFuelPriceDate(r.date);
            Spike.log(String.format(java.util.Locale.US, "fuel price: RON95 BUDI95 RM %.2f, unsubsidised RM %.2f (prices from %s)", r.budi95, r.ron95, r.date));
        }, "fuel-price").start();
    }

    /** Shows the start-of-drive card once after a new start, a moment later so the weather and prayer data can arrive. */
    private void checkSummary() {
        if (summaryPending || !StartSummary.takeIfOn(Settings.of(this).startSummary())) return;
        summaryPending = true;
        handler.postDelayed(showSummary, 4000);
    }

    /** The start-of-drive card over the panel: it fades after 10 seconds, a tap closes it sooner. */
    private void showSummary() {
        summaryPending = false;
        java.util.Calendar now = java.util.Calendar.getInstance();
        int hour = now.get(java.util.Calendar.HOUR_OF_DAY);
        String weatherNow = lastWeather == null ? null : lastWeather.emoji + " " + Math.round(lastWeather.tempC) + "°C";
        String rainLater = null;
        if (forecast != null) {
            int i = RainSoon.firstWet(forecast.hours, hour, 23 - hour);
            if (i >= 0) rainLater = forecast.hours.get(i).label;
        }
        String prayerLine = lastPrayer == null || lastPrayer.nextName.isEmpty() ? null
                : lastPrayer.nextName + " " + Prayer.to12(lastPrayer.nextTime) + " · in " + Prayer.untilNext(lastPrayer);
        DriveStats.Drive last = null;
        for (DriveStats.Drive d : DriveLog.all(this)) if (last == null || d.start > last.start) last = d;
        double[] price = Settings.of(this).fuelPrices();
        String driveLine = last == null ? null : StartSummary.driveLine(last.score, last.km, last.sec);
        String fuelLine = last == null ? null : FuelPrice.costLine(last.fuelL, price[0], price[1]);
        String serviceLine = Mileage.cardLine(CarStatus.status(this));
        java.util.List<String> lines = StartSummary.lines(hour, weatherNow, rainLater, prayerLine, serviceLine, driveLine, fuelLine);

        boolean dark = Themes.dark(this);
        final android.widget.LinearLayout card = new android.widget.LinearLayout(this);
        card.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = Glass.dp(this, 20);
        card.setPadding(pad, pad, pad, pad);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(PanelStyle.bg(dark));
        bg.setCornerRadius(Glass.dp(this, 20));
        bg.setStroke(Glass.dp(this, 1), dark ? 0x4DFFFFFF : 0x330A1226);
        card.setBackground(bg);
        card.setElevation(Glass.dp(this, 8));
        for (int i = 0; i < lines.size(); i++) {
            android.widget.TextView t = new android.widget.TextView(this);
            t.setText(lines.get(i));
            t.setTextColor(PanelStyle.fg(dark));
            t.setTextSize(i == 0 ? 22f : 18f);
            if (i == 0) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            t.setPadding(0, i == 0 ? 0 : Glass.dp(this, 6), 0, 0);
            card.addView(t);
        }
        // over the lyrics area only, so the song's buttons above stay free
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(-1, -2, android.view.Gravity.TOP | android.view.Gravity.CENTER_HORIZONTAL);
        int m = Glass.dp(this, 16);
        card.measure(android.view.View.MeasureSpec.makeMeasureSpec(Math.max(0, root.getWidth() - 2 * m), android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED));
        lp.setMargins(m, SummaryPlace.top(panel.lyricsTop(), root.getHeight(), card.getMeasuredHeight(), Glass.dp(this, 8), m), m, m);
        final Runnable close = () -> {
            if (card.getParent() == null) return;
            card.animate().alpha(0f).setDuration(600).withEndAction(() -> root.removeView(card)).start();
        };
        card.setOnClickListener(v -> { if (card.getParent() != null) { Spike.log("summary: closed (tap)"); root.removeView(card); } });
        root.addView(card, lp);
        Spike.log("summary: shown (" + lines.size() + " lines)");
        if (summaryTimeout != null) handler.removeCallbacks(summaryTimeout);
        summaryTimeout = () -> { if (card.getParent() != null) { Spike.log("summary: closed (timeout)"); close.run(); } };
        handler.postDelayed(summaryTimeout, 10_000);
    }

    // ---- tyres ----

    /** Once a second: feeds the test mode if it is on, and shows or clears the tyre tag. */
    private void tyres() {
        Settings st = Settings.of(this);
        long now = System.currentTimeMillis();
        Tpms.simTick(st, now);
        if (st.tyresOn() && !Tpms.scanning() && tickCount % 30 == 0) Tpms.start(this);   // Bluetooth may have come on since
        panel.showTyres(Tpms.tag(st, now));
    }

    // ---- incoming call card ----

    private android.view.View callCard;
    private Runnable callTimeout;

    private void onCallChanged(boolean showing, String name) {
        if (showing) showCall(name); else hideCall();
    }

    /**
     * A card over the top of the panel while the phone rings: "Incoming call" and the caller's name when the unit tells us.
     * No buttons (answering needs the dialer role, which this app never takes). It leaves by itself when the ringing
     * stops, after 60 seconds at most; a tap closes it sooner. Nothing is left behind.
     */
    private void showCall(String name) {
        hideCall();
        boolean dark = Themes.dark(this);
        final android.widget.LinearLayout card = new android.widget.LinearLayout(this);
        card.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = Glass.dp(this, 18);
        card.setPadding(pad, pad, pad, pad);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(PanelStyle.bg(dark));
        bg.setCornerRadius(Glass.dp(this, 22));
        bg.setStroke(Glass.dp(this, 1), dark ? 0x4DFFFFFF : 0x330A1226);
        card.setBackground(bg);
        card.setElevation(Glass.dp(this, 10));
        android.widget.TextView small = new android.widget.TextView(this);
        small.setText("Incoming call");
        small.setTextColor(PanelStyle.dim(dark));
        small.setTextSize(14f);
        card.addView(small);
        if (name != null && !name.isEmpty()) {
            android.widget.TextView who = new android.widget.TextView(this);
            who.setText(name);
            who.setTextColor(PanelStyle.fg(dark));
            who.setTextSize(24f);
            who.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            who.setSingleLine();
            who.setEllipsize(android.text.TextUtils.TruncateAt.END);
            card.addView(who);
        }
        card.setContentDescription("Incoming call" + (name == null || name.isEmpty() ? "" : " from " + name));
        card.setOnClickListener(v -> { Spike.log("call: card closed (tap)"); CallWatch.STATE.stop(); hideCall(); });
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(-1, -2, android.view.Gravity.TOP | android.view.Gravity.CENTER_HORIZONTAL);
        int m = Glass.dp(this, 12);
        lp.setMargins(m, m, m, m);
        root.addView(card, lp);
        callCard = card;
        callTimeout = this::hideCall;
        handler.postDelayed(callTimeout, CallHeadsUp.MAX_MS);
    }

    private void hideCall() {
        if (callTimeout != null) handler.removeCallbacks(callTimeout);
        callTimeout = null;
        if (callCard != null && callCard.getParent() != null) root.removeView(callCard);
        callCard = null;
    }

    private long breakDismissed = -1;
    private String tripShown = "";

    /** The trip helper: Find masjid (and when you arrive) on the prayer line, and the break row, while driving. */
    private void updateTrip() {
        long now = System.currentTimeMillis();
        java.util.TimeZone tz = java.util.TimeZone.getDefault();
        long began = DriveRecorder.drivingSince();
        Prayer.Data p = panel.prayer();
        long eta = NavState.MAPS.eta(now);
        TripHelper.Line line = new TripHelper.Line(false, null);
        if (p != null && !p.nextName.isEmpty()) {
            java.util.Calendar c = java.util.Calendar.getInstance(tz);
            c.setTimeInMillis(now);
            int since = c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE) - Prayer.hhmm(p.currentTime);
            if (since < 0) since += 24 * 60;   // before Subuh the current prayer is last night's Isyak
            line = TripHelper.masjid(began > 0, p.nextName, p.nextMs, since, eta, now, tz);
        }
        long slot = TripHelper.breakSlot(began, now, breakDismissed);
        String brk = slot > 0 ? TripHelper.breakLine(began, now, eta > 0) : null;
        panel.setTrip(line.arrive, line.button, brk, eta > 0);
        String shown = (line.button ? "masjid" : "") + (line.arrive != null ? " " + line.arrive : "") + (brk != null ? " break" : "");
        if (!shown.equals(tripShown)) { tripShown = shown; Spike.log("trip: " + (shown.isEmpty() ? "nothing shown" : shown.trim())); }
    }

    /** Opens the map app beside the panel with a search near the car ("masjid", "R&R"). */
    private void searchNearby(String query) {
        String pkg = MapAppRepo.selected(this);
        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(TripHelper.searchUri(pkg, query)));
        if (pkg != null) i.setPackage(pkg);
        i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT);
        Spike.log("trip: searching " + (pkg == null ? "the map app" : pkg) + " for " + query);
        Intents.safeStart(this, i, "the map app");
    }

    /** The rain heads-up in the weather line: from the forecast, from the current hour. */
    private void updateRain() {
        String line = forecast == null ? null : RainSoon.line(forecast.hours, java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY), RainSoon.currentCode(lastWeather, forecast));
        String shown = line == null ? "none" : line;
        if (!shown.equals(rainShown)) { rainShown = shown; Spike.log("rain: " + shown); }
        panel.setRainLine(line);
    }

    private void everyMinute() {
        if (!demo) updateRain();
        if (!demo) DriveRecorder.start(this);   // recording stopped while parked: back on before the next leg
        boolean dark = Themes.dark(this);
        if (lookApplied != -1 && lookApplied != Look.current) {   // Settings (in another window) picked a new Style: draw it here too
            applyStyle(getResources().getConfiguration());
        } else if (darkApplied != null && dark != darkApplied) {
            Spike.log("theme: sun switches to " + (dark ? "dark" : "light"));
            applyStyle(getResources().getConfiguration());
            redrawScreens();   // full-panel screens and the bubbles were drawn in the old colours
        }
    }

    private void redrawScreens() {
        if (picker != null) { hidePicker(); showPicker(); }
        if (appsGrid != null) { hideApps(); showApps(); }
        if (weatherScreen != null) { hideWeather(); showWeather(); }
        if (driveScreen != null) { hideDrive(); showDrive(); }
        if (prayerScreen != null) { hidePrayer(); showPrayer(); }
        if (!demo) BubbleService.apply(this);   // redraws the bubbles in the new colours
    }

    /** Writes where the panel's own window is on the screen: the one place the layout can be read without the window helper. */
    private void logOwnSide() {
        int[] b = PanelBounds.get();
        if (b == null) return;
        android.graphics.Rect screen = getSystemService(android.view.WindowManager.class).getMaximumWindowMetrics().getBounds();
        int pos = SplitPlan.panelPosition(b[0], b[1], b[2], b[3], screen.width(), screen.height());
        Spike.log("layout: the panel is " + (pos == SplitPlan.POS_FULL ? "full screen" : pos == SplitPlan.POS_FIRST ? "on the first side (left or top)" : "on the last side (right or bottom)")
                + ", the panel's wish is " + (Settings.of(this).swapSides() ? "first" : "last"));
    }

    /** Held the song or station: pin it, or ask first when it could be the playlist it came from. */
    private void pinNowPlaying() {
        NowPlaying n = lastNow;
        boolean radioNow = n != null && n.pkg != null && ControlsPolicy.isRadio(n.pkg);
        String pinTitle = n == null ? "" : radioNow && !n.station.isEmpty() ? n.station : n.title;   // a station pins under its own name, not the song text
        if (n == null || n.pkg == null || pinTitle.isEmpty()) { Spike.log("pins: nothing playing to pin"); return; }
        if (DriveLog.paused) { Spike.log("pins: demo data is showing, so nothing is pinned"); return; }
        java.util.List<Pin> options = PinChoice.options(n.pkg, pinTitle, n.artist, n.queueTitle, radioNow);
        if (options.size() == 1) { pinAndSay(options.get(0), n.cover); return; }
        showPinChoice(options, n.cover);
    }

    private void pinAndSay(Pin p, android.graphics.Bitmap cover) {
        boolean added = Pins.pin(this, p, cover);
        android.widget.Toast.makeText(this, (added ? "Pinned " : "Already pinned: ") + p.name, android.widget.Toast.LENGTH_SHORT).show();
    }

    /** A small box over the panel: "Playlist: <name>" or "Just this song". Tapping outside it cancels. */
    private android.view.View pinChoice;   // the "Pin to Quick picks" choice, while it is open

    /** A playlist shared to the panel while the picker is open shows up at once (in split screen the panel never pauses). */
    /** The radio grid choices in Setup (size, names, card, hidden stations, the list itself) show on the Music tab at once. */
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener gridPrefsChanged = (prefs, key) -> {
        if ("radioTileSize".equals(key) || "radioShowNames".equals(key) || "radioHeroCard".equals(key)
                || "radioPanelHidden".equals(key) || "radioStationList".equals(key)) panel.refreshStations();
    };
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener pinsChanged =
            (prefs, key) -> { if (picker != null) picker.refresh(); panel.refreshStations(); };

    private void showPinChoice(java.util.List<Pin> options, android.graphics.Bitmap cover) {
        Settings s = Settings.of(this);
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        boolean dark = Themes.dark(this, night);
        final android.widget.FrameLayout shade = new android.widget.FrameLayout(this);
        pinChoice = shade;
        shade.setBackgroundColor(0x99000000);
        shade.setOnClickListener(v -> root.removeView(shade));
        android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        Cards.apply(box, dark);
        int pad = Glass.dp(this, 18);
        box.setPadding(pad, pad, pad, pad);
        box.setClickable(true);   // a tap inside the box does not cancel
        android.widget.TextView head = new android.widget.TextView(this);
        head.setText("Pin to Quick picks");
        head.setTextSize(18);
        head.setTextColor(PanelStyle.fg(dark));
        box.addView(head);
        for (final Pin p : options) {
            String label = Pin.PLAYLIST.equals(p.kind) ? "Playlist: " + p.name : "Just this song";
            android.widget.Button b = Glass.textButton(this, label, dark, () -> { root.removeView(shade); pinAndSay(p, cover); });
            b.setMinHeight(Glass.dp(this, 56));
            android.widget.LinearLayout.LayoutParams bl = new android.widget.LinearLayout.LayoutParams(-1, -2);
            bl.topMargin = Glass.dp(this, 12);
            box.addView(b, bl);
        }
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(-1, -2, android.view.Gravity.CENTER);
        lp.leftMargin = lp.rightMargin = Glass.dp(this, 24);
        shade.addView(box, lp);
        root.addView(shade, new android.widget.FrameLayout.LayoutParams(-1, -1));
    }

    /** Settings opens inside the panel, or over the whole screen when that is chosen and the window helper can leave the split. */
    private void openSettings() {
        Settings s = Settings.of(this);
        SplitHelperService helper = SplitHelperService.get();
        if (SettingsOpen.fullScreen(s.settingsFullScreen(), helper != null)) {
            Spike.log("settings: opening full screen");
            helper.openSettingsFullScreen();
            return;
        }
        Spike.log("settings: opening in the panel" + (s.settingsFullScreen() ? " (full screen is on but the window helper is off)" : ""));
        startActivity(new android.content.Intent(this, SettingsActivity.class));
    }

    /**
     * 25 s after the panel waited for the window helper at start: if the screen is still not split, a helper that
     * connected after all lays it out, and without one the panel opens the map beside itself as it used to.
     */
    private void mapFallback() {
        if (isFinishing() || demo) return;
        SplitHelperService h = SplitHelperService.get();
        if (h != null && h.isSplit()) return;   // the helper did its job
        if (SplitPlan.fallbackAfterWait(h != null) == SplitPlan.FALLBACK_HELPER_LAYOUT) {
            Spike.log("panel start: still no split 25 s later, asking the window helper to lay the screen out");
            h.startLayout();
        } else {
            Spike.log("panel start: the window helper never connected, so the panel opens the map beside itself");
            panel.openMaps(false);
        }
    }

    /** Opens a player's own app on the panel's side of the split, as the picker's tiles do: Back returns to the panel. */
    private void openPlayerApp(String pkg) {
        int[] at = new int[2];
        panel.getLocationOnScreen(at);
        OpenInPanel.request(this, pkg, Proxy.label(this, pkg), new int[]{at[0], at[1], panel.getWidth(), panel.getHeight()});
    }

    private void showPicker() {
        if (picker != null) return;
        Settings s = Settings.of(this);
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        picker = new PlayerPicker(this, follower, Themes.dark(this, night), this::hidePicker);
        root.addView(picker, new android.widget.FrameLayout.LayoutParams(-1, -1));
        syncBar();
    }

    /** The map switcher over the panel: tapping an app saves it as the map app and opens it in the map's half. */
    private void showMapSwitcher() {
        if (mapSwitcher != null) return;
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        java.util.List<String[]> apps = MapAppRepo.switchable(this);
        Spike.log("map switcher: offering " + apps.size() + " map apps");
        mapSwitcher = new MapSwitcher(this, Themes.dark(this, night), apps, MapAppRepo.selected(this), this::switchMapTo, this::hideMapSwitcher);
        root.addView(mapSwitcher, new android.widget.FrameLayout.LayoutParams(-1, -1));
    }

    private void hideMapSwitcher() {
        if (mapSwitcher == null) return;
        root.removeView(mapSwitcher);
        mapSwitcher = null;
    }

    /** The chosen app becomes the map app everywhere (the Apps tile, trip searches, the window helper) and opens in the split. */
    private void switchMapTo(String pkg) {
        Settings.of(this).setMapApp(pkg);
        panel.refreshApps();
        panel.openMaps(pkg);
        // some units put an app launched beside the panel on the far side: the helper puts the map back where it belongs
        SplitHelperService helper = SplitHelperService.get();
        if (helper != null) helper.checkSideLater(4_000, "map switch");
    }

    private void showApps() {
        if (appsGrid != null) return;
        Settings s = Settings.of(this);
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        appsGrid = new AppsGrid(this, Themes.dark(this, night), this::hideApps);
        appsGrid.setShortcuts(frontShortcuts());
        appsGrid.setOnSettings(this::openSettings);
        root.addView(appsGrid, new android.widget.FrameLayout.LayoutParams(-1, -1));
        syncBar();
    }

    /** The map app and Android Auto tiles, in the order ShortcutTiles gives, each only when it is installed. */
    private java.util.List<AppsGrid.Shortcut> frontShortcuts() {
        String mapPkg = panel.mapsInstalled() ? MapAppRepo.selected(this) : null;
        final String[] aa = panel.androidAutoApp();
        java.util.List<AppsGrid.Shortcut> l = new java.util.ArrayList<>();
        for (ShortcutTiles.Id id : ShortcutTiles.front(mapPkg != null, aa != null)) {
            if (id == ShortcutTiles.Id.MAP) l.add(new AppsGrid.Shortcut(id, MapAppRepo.label(this, mapPkg), AppIcons.get(this, mapPkg), panel::openMaps));
            else l.add(new AppsGrid.Shortcut(id, aa[1], AppIcons.get(this, aa[0]), () -> panel.openAndroidAuto(aa[0])));
        }
        return l;
    }

    private void hideApps() {
        if (appsGrid == null) return;
        root.removeView(appsGrid);
        appsGrid = null;
        syncBar();
    }

    private void showWeather() {
        if (weatherScreen != null) return;
        Weather.Data w = panel.weather();
        weatherScreen = new WeatherScreen(this, panel.isDark(), panel.textSize(), panel.mode(), w == null ? "" : w.city, forecast, forecastOld(), this::hideWeather);
        root.addView(weatherScreen, new android.widget.FrameLayout.LayoutParams(-1, -1));
        syncBar();
    }

    /** "" for a fresh forecast, else how old the saved one is. */
    private String forecastOld() { return DataAge.note(Cache.forecastAt(this), System.currentTimeMillis()); }

    private void hideWeather() {
        if (weatherScreen == null) return;
        root.removeView(weatherScreen);
        weatherScreen = null;
        syncBar();
    }

    private void showDrive() {
        if (driveScreen != null) return;
        driveScreen = new DriveScreen(this, panel.isDark(), panel.textSize(), panel.mode(),
                demo ? DemoData::drives : () -> DriveLog.all(this), this::hideDrive);
        root.addView(driveScreen, new android.widget.FrameLayout.LayoutParams(-1, -1));
        syncBar();
    }

    private void hideDrive() {
        if (driveScreen == null) return;
        root.removeView(driveScreen);
        driveScreen = null;
        syncBar();
    }

    /** For the demo only: a made-up ten-minute trip so the score screen has something to show. */
    private static void seedDemoTrip() {
        EcoScore e = DriveTrip.trip();
        if (e.isTripActive()) return;
        long t = System.currentTimeMillis() - 600_000L;
        for (int i = 0; i < 600; i++) e.onSpeed(i < 40 ? 0f + i * 2 : (i > 560 ? 20f : 62f + (float) Math.sin(i / 20.0) * 14f), t + i * 1000L);
    }

    private void showPrayer() {
        if (prayerScreen != null || panel.prayer() == null) return;
        prayerScreen = new PrayerScreen(this, panel.isDark(), panel.textSize(), panel.mode(), panel.prayer(), panel.weather(), this::searchNearby, this::showQuran, this::hidePrayer);
        root.addView(prayerScreen, new android.widget.FrameLayout.LayoutParams(-1, -1));
        syncBar();
    }

    private void showQuran() {
        if (quranScreen != null) return;
        quranScreen = new QuranScreen(this, panel.isDark(), panel.textSize(), panel.mode(), this::hideQuran, () -> { hideQuran(); navigate(Screen.MAIN); });
        root.addView(quranScreen, new android.widget.FrameLayout.LayoutParams(-1, -1));
    }

    private void hideQuran() {
        if (quranScreen == null) return;
        root.removeView(quranScreen);
        quranScreen = null;
    }

    private void hidePrayer() {
        hideQuran();
        if (prayerScreen == null) return;
        root.removeView(prayerScreen);
        prayerScreen = null;
        syncBar();
    }

    private void hidePicker() {
        if (picker == null) return;
        root.removeView(picker);
        picker = null;
        syncBar();
    }

    /** The screen showing now: the topmost overlay, in the order Back closes them, else the main screen. */
    private Screen currentScreen() {
        if (weatherScreen != null) return Screen.WEATHER;
        if (driveScreen != null) return Screen.DRIVE;
        if (prayerScreen != null) return Screen.PRAYER;
        if (picker != null) return Screen.PICKER;
        if (appsGrid != null) return Screen.APPS;
        return Screen.MAIN;
    }

    /** Lights the bottom bar's tab for the screen showing. */
    private void syncBar() {
        if (bar != null) bar.setActive(TabPolicy.tabFor(currentScreen()));
    }

    /** Closes every screen laid over the panel, then opens the one asked for (MAIN opens none). */
    private void navigate(Screen target) {
        hideWeather();
        hideDrive();
        hidePrayer();
        hidePicker();
        hideApps();
        switch (target) {
            case DRIVE: showDrive(); break;
            case PRAYER:
                showPrayer();
                if (prayerScreen == null) android.widget.Toast.makeText(this, "Prayer times are not loaded yet", android.widget.Toast.LENGTH_SHORT).show();
                break;
            case WEATHER: showWeather(); break;
            case APPS: showApps(); break;
            default: break;
        }
        syncBar();
    }

    /** A bottom bar tab was tapped. Tapping the tab of the screen already showing goes back to the main screen. */
    private void onTab(Tab t) {
        if (t != Tab.MUSIC && TabPolicy.tabFor(currentScreen()) == t) navigate(Screen.MAIN);
        else navigate(TabPolicy.screenFor(t));
    }

    @Override
    public void onBackPressed() {
        if (pinChoice != null && pinChoice.getParent() != null) { root.removeView(pinChoice); pinChoice = null; return; }
        if (mapSwitcher != null) { hideMapSwitcher(); return; }
        if (quranScreen != null) { hideQuran(); return; }
        if (weatherScreen != null) { hideWeather(); return; }
        if (driveScreen != null) { hideDrive(); return; }
        if (prayerScreen != null) { hidePrayer(); return; }
        if (picker != null) { if (!picker.handleBack()) hidePicker(); return; }
        if (appsGrid != null) { hideApps(); return; }
        super.onBackPressed();
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        SplitHelperService.panelBounds = getWindowManager().getCurrentWindowMetrics().getBounds();
        applyStyle(c);
    }

    @Override
    protected void onStart() {
        super.onStart();
        Updater.get(this).checkIfDue();   // a dot on Settings → Setup and one Android notification per version: nothing is drawn on the panel
        if (!demo) PanelFront.set(true);   // the floating bubbles stay off the panel itself
        SplitHelperService.panelBounds = getWindowManager().getCurrentWindowMetrics().getBounds();   // the helper checks it meets the divider
        if (!demo) relaunchMap = () -> handler.post(() -> { Spike.log("swap: opening the map beside the panel again"); panel.openMaps(false); });
        ReturnButton.hide(this);   // the panel is back in front: the floating way back is no longer needed
        getSharedPreferences("pins", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(pinsChanged);
        getSharedPreferences("settings", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(gridPrefsChanged);
        panel.refreshApps();       // a map app may have been installed or chosen while the panel was away
        applyStyle(getResources().getConfiguration());
        handler.post(tick);
        if (!demo) BubbleService.apply(this);
        DriveTrip.configure(Settings.of(this));   // the trip is for the car chosen in Settings
        panel.setScoreEnabled(Settings.of(this).driveScore());
        lastSpeedAt = 0;
        panel.showSpeed(0f, false);
        if (!demo) {
            Tpms.start(this);   // tyre sensors: only if switched on in Settings > Car > Tyres
            CallWatch.start(this, this::onCallChanged);   // the incoming-call card: only if switched on in Settings > Setup
        }
        if (demo) {
            forecast = DemoData.forecast();
            panel.showSpeed(64f, true);
            seedDemoTrip();
            panel.showScore(DriveTrip.trip().calculate(System.currentTimeMillis()));
            panel.showData(demoPrayer(), demoWeather(), false, false);
            // --ez trip true: the trip helper as it looks on a long drive with a prayer before arrival
            // (--ez nav true: the same while Google Maps navigates: no buttons, only what is coming)
            if (getIntent().getBooleanExtra("trip", false)) {
                boolean nav = getIntent().getBooleanExtra("nav", false);
                panel.setTrip(nav ? "Asar before you arrive (4:40 PM)" : null, !nav, nav ? "☕ 2 h driving · time for a break" : "☕ 2 h driving · Find R&R", nav);
            }
            // --ez idle true shows the nothing-playing screen (the prayer table) instead of a song
            if (getIntent().getBooleanExtra("idle", false)) panel.showNowPlaying(NowPlaying.idle());
            else if (getIntent().getBooleanExtra("radio", false)) panel.showNowPlaying(demoRadio());   // --ez radio true: a station instead of a song
            else handler.post(demoStep);
            return;
        }
        follower = new MediaFollower(this, n -> { lastNow = n; panel.showNowPlaying(n); });
        controller = new PanelController(this, (p, w, off, loc) -> { onData(p, w); panel.showData(p, w, off, loc); });
        checkSummary();
        fetchFuelPricesIfDue();
        controller.setForecastListener(f -> { forecast = f; if (weatherScreen != null) weatherScreen.setForecast(f, forecastOld()); updateRain(); });
        panel.setControls(new PanelView.Controls() {
            @Override public void play() { follower.play(); }
            @Override public void pause() { follower.pause(); }
            @Override public void next() { Spike.log("skip: next sent to " + follower.currentPackage()); follower.next(); }
            @Override public void previous() { Spike.log("skip: previous sent to " + follower.currentPackage()); follower.previous(); }
            @Override public void toggleShuffle() { follower.toggleShuffle(); }
            @Override public void toggleRepeat() { follower.toggleRepeat(); }
            @Override public void seekTo(long ms) { follower.seekTo(ms); }
            @Override public void pinNowPlaying() { PanelActivity.this.pinNowPlaying(); }
        });
        follower.start();
        controller.start();
        AutoPlay.schedule(this, 5000, "panel started");   // once per process: a reboot also triggers it from the media listener
        // the GPS is followed by the drive recorder, which keeps going behind other apps; the panel just shows the speed
        DriveRecorder.setPanelVisible(!demo);
        DriveRecorder.start(this);
        if (Settings.of(this).driveScore()) DriveRecorder.listen(speedShown);
        // open the map app beside the panel: when the window helper asked for it at boot, or on every fresh start of the panel
        boolean helperAsked = getIntent().getBooleanExtra(EXTRA_BESIDE, false);
        getIntent().removeExtra(EXTRA_BESIDE);
        boolean mapReady = getIntent().getBooleanExtra(EXTRA_MAP_READY, false);
        getIntent().removeExtra(EXTRA_MAP_READY);
        boolean wizard = WizardPlan.shouldAutoShow(Settings.of(this).wizardDone(), freshStart, demo);
        boolean auto = !wizard && MapsAutoOpen.shouldOpen(Settings.of(this).autoOpenMaps(), panel.mapsInstalled(), freshStart, demo, mapReady);
        if (mapReady) Spike.log("the window helper already placed the map, so the panel does not open it");
        if (!demo && freshStart) handler.postDelayed(this::logOwnSide, 6000);
        freshStart = false;
        if (wizard) {   // first run: set things up before anything opens beside the panel
            Spike.log("wizard: first start, opening the setup wizard");
            startActivity(new android.content.Intent(this, WizardActivity.class));
            return;
        }
        SplitHelperService helper = SplitHelperService.get();
        boolean panelOpens = SplitPlan.panelOpensMap(Settings.of(this).splitRefused(), Settings.of(this).swapSides());
        if (auto && SplitPlan.panelHandsOff(helper != null, !panelOpens, helperAsked, mapReady)) {
            // opened beside the panel, the map would land on the last side: let the helper start the map first instead
            Spike.log("panel start: the map should be on the first side, so the window helper lays the screen out");
            if (!helper.startLayout()) Spike.log("panel start: the window helper is already laying the screen out");
            return;
        }
        if (auto && !helperAsked && !panelOpens
                && SplitPlan.waitForHelper(SplitHelperService.enabled(this), helper != null, android.os.SystemClock.elapsedRealtime())) {
            Spike.log("panel start: the window helper is on but not connected yet, so it lays the screen out when it connects");
            handler.postDelayed(this::mapFallback, 25_000);   // in case it never does
            return;
        }
        if (helperAsked || auto) {
            if (auto && !helperAsked && SplitPlan.wantedMapFirst(Settings.of(this).swapSides()))
                Spike.log("panel start: the window helper is " + (SplitHelperService.enabled(this) ? "on but has not connected for minutes" : "off")
                        + ", so the map opens beside the panel and the unit puts it on the last side");
            Spike.log("opening the map app beside the panel" + (helperAsked ? " (window helper)" : " (panel start)"));
            handler.postDelayed(() -> panel.openMaps(false), 800);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (!demo) { PanelFront.set(false); BubbleService.apply(this); }   // the bubbles come back over other apps
        SplitHelperService.panelBounds = null;
        relaunchMap = null;
        handler.removeCallbacks(tick);
        handler.removeCallbacks(demoStep);
        Tpms.stop();
        CallWatch.stop();
        hideCall();
        getSharedPreferences("pins", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(pinsChanged);
        getSharedPreferences("settings", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(gridPrefsChanged);
        if (summaryPending) {   // went away before the card showed: keep it for the next time the panel is in front
            handler.removeCallbacks(showSummary);
            summaryPending = false;
            StartSummary.arm("not shown yet");
        }
        hidePicker();
        hideApps();
        hidePrayer();
        hideDrive();
        hideWeather();
        if (!demo) DriveLog.save(this, DriveTrip.trip());
        DriveRecorder.unlisten(speedShown);
        DriveRecorder.setPanelVisible(false);
        if (follower != null) { follower.stop(); follower = null; }
        if (controller != null) { controller.stop(); controller = null; }
    }

    // ---- demo data ----

    private static Prayer.Data demoPrayer() {
        Prayer.Data d = new Prayer.Data();
        d.times.put("Subuh", "05:48");
        d.times.put("Zohor", "13:10");
        d.times.put("Asar", "16:25");
        d.times.put("Maghrib", "19:15");
        d.times.put("Isyak", "20:27");
        d.syuruk = "07:00";
        d.hijri = "demo";
        return Prayer.recompute(d);
    }

    private static Weather.Data demoWeather() {
        Weather.Data w = new Weather.Data();
        w.tempC = 31f;
        w.emoji = "🌦";
        w.desc = "Drizzle";
        w.city = "Sepang";
        w.code = 53;
        return w;
    }

    private static NowPlaying demoRadio() {
        return new NowPlaying(Proxy.VRADIO, "VRadio", "Hot FM", "Now playing: Sesaat Cuma Kamu", true, 0, 0, null, false, -1,
                false, false, false, 0, null, "", false, "");
    }

    private static NowPlaying demoNow(int line) {
        Lyrics l = new Lyrics();
        String[] lines = {"Senja turun perlahan di kota", "Kita duduk, tak mahu pulang dulu", "", "Biar lampu jalan jadi saksi",
                "Stay a while, we're parked here tonight", "Dengar radio, dengar hujan", "", "Di antara dua lorong yang sunyi",
                "Kau senyum, aku lupa jalan pulang", "Biar malam yang tentukan", "Satu lagu lagi, satu lagi saja", "Dan kita pulang bila pagi"};
        l.lines.addAll(Arrays.asList(lines));
        for (int i = 0; i < lines.length; i++) l.times.add(i * 3000L);
        return new NowPlaying("demo.player", "Demo", "Stay a while, we're parked", "Senja Sessions", true,
                line * 3000L, 36000, l, false, line, true, true, true, android.support.v4.media.session.PlaybackStateCompat.REPEAT_MODE_ALL, null, "", true, "Senja Sessions");
    }
}

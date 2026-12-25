package com.glass.headunit;

import android.content.Context;
import android.content.SharedPreferences;

/** Everything the user can customize, kept in one place. */
final class Settings {

    private final SharedPreferences sp;

    private Settings(Context ctx) { sp = ctx.getApplicationContext().getSharedPreferences("settings", Context.MODE_PRIVATE); }

    static Settings of(Context ctx) { return new Settings(ctx); }

    /** The map's share of the screen, 0.5 to 0.8. Default 70:30. */
    float mapShare() { return sp.getFloat("mapShare", 0.70f); }
    void setMapShare(float v) { sp.edit().putFloat("mapShare", Math.max(0.5f, Math.min(0.8f, v))).apply(); }

    /** 0 small, 1 medium, 2 large. */
    int textSize() { return sp.getInt("textSize", 1); }
    void setTextSize(int v) { sp.edit().putInt("textSize", Math.max(0, Math.min(2, v))).apply(); }

    /** 0 follow the unit, 1 light, 2 dark, 3 sun (dark from Maghrib to Syuruk). */
    /** Surah numbers marked as favourites, like "18,36,67". */
    String quranFavs() { return sp.getString("quranFavs", ""); }
    void setQuranFavs(String csv) { sp.edit().putString("quranFavs", csv == null ? "" : csv).apply(); }
    /** The queue last played, the place in it and the position there, so the player can carry on after a restart. */
    String quranQueue() { return sp.getString("quranQueue", ""); }
    int quranIndex() { return sp.getInt("quranIndex", 0); }
    long quranPosMs() { return sp.getLong("quranPosMs", 0L); }
    void setQuranResume(String queueCsv, int index, long posMs) { sp.edit().putString("quranQueue", queueCsv).putInt("quranIndex", index).putLong("quranPosMs", Math.max(0, posMs)).apply(); }
    /** True when the built-in player that played last was the Quran (not the radio), so "resume" carries on with it. */
    boolean quranLast() { return sp.getBoolean("quranLast", false); }
    void setQuranLast(boolean v) { sp.edit().putBoolean("quranLast", v).apply(); }
    /** Where the audio files are (a folder address), when it differs from the built-in one. Not shown in Settings. */
    String quranBase() { return sp.getString("quranBase", ""); }
    /** How much Quran audio the unit keeps for replay, in megabytes (see QuranCacheSize). Takes effect the next time the app starts. */
    int quranCacheMb() { return QuranCacheSize.clean(sp.getInt("quranCacheMb", QuranCacheSize.DEFAULT_MB)); }
    void setQuranCacheMb(int mb) { sp.edit().putInt("quranCacheMb", QuranCacheSize.clean(mb)).apply(); }
    /** Play the azan when a prayer time arrives (on by default). */
    boolean azan() { return sp.getBoolean("azan", true); }
    void setAzan(boolean v) { sp.edit().putBoolean("azan", v).apply(); }
    /** Whether that prayer (Subuh, Zohor, Asar, Maghrib, Isyak) gets an azan; all on by default. */
    boolean azanPrayer(String name) { return sp.getBoolean("azan_" + name, true); }
    void setAzanPrayer(String name, boolean v) { sp.edit().putBoolean("azan_" + name, v).apply(); }
    /** How loud the azan plays, as a share of the media volume range: 10 to 100, 50 by default. Never lowers the volume. */
    int azanVolume() { return sp.getInt("azanVolume", 50); }
    void setAzanVolume(int pct) { sp.edit().putInt("azanVolume", Math.max(10, Math.min(100, pct))).apply(); }

    /** The radio station last seen and its logo's id, kept so the name survives a restart of the app. */
    String radioStation() { return sp.getString("radioStation", ""); }
    String radioStationLogo() { return sp.getString("radioStationLogo", ""); }
    void setRadioStation(String name, String logo) { sp.edit().putString("radioStation", name).putString("radioStationLogo", logo).apply(); }

    /** The unit refused the split-screen action the last time the window helper pressed it. */
    // Whether the unit refused to START split-screen through the helper's action. A new key: the old "splitRefused" was
    // also set when a unit only refused to LEAVE a split, and that stale value put the panel on the left at every start.
    boolean splitRefused() { return sp.getBoolean("splitRefusedStart", false); }
    void setSplitRefused(boolean v) { if (v != splitRefused()) sp.edit().putBoolean("splitRefusedStart", v).apply(); }

    int theme() {
        // the redesign moves everyone to Auto once; after that the choice is theirs again
        if (ThemeDefault.needsMove(sp.getBoolean("themeMovedToAuto", false))) {
            sp.edit().putInt("theme", ThemeDefault.AUTO).putBoolean("themeMovedToAuto", true).apply();
            return ThemeDefault.AUTO;
        }
        return sp.getInt("theme", ThemeDefault.AUTO);
    }
    /** The look of the cards and background: 0 Flat (today's), 1 Frosted glass, 2 OLED (true black at night). */
    int style() { return Look.clamp(sp.getInt("style", Look.FLAT)); }
    void setStyle(int v) { Look.current = Look.clamp(v); sp.edit().putInt("style", Look.clamp(v)).apply(); }

    void setTheme(int v) { sp.edit().putInt("theme", Math.max(0, Math.min(3, v))).apply(); }

    /** The last known Syuruk and Maghrib, in minutes since midnight, for the Sun theme; -1 while unknown. */
    int[] sunTimes() { return new int[]{sp.getInt("sunSyuruk", -1), sp.getInt("sunMaghrib", -1)}; }
    void setSunTimes(int syurukMin, int maghribMin) { sp.edit().putInt("sunSyuruk", syurukMin).putInt("sunMaghrib", maghribMin).apply(); }

    /** True puts the panel on the left and the map on the right. */
    boolean swapSides() { return sp.getBoolean("swapSides", false); }
    void setSwapSides(boolean v) { sp.edit().putBoolean("swapSides", v).apply(); }

    /** A JAKIM zone code chosen by hand, or empty for "follow the GPS". */
    String manualZone() { return sp.getString("manualZone", ""); }
    void setManualZone(String code) { sp.edit().putString("manualZone", code == null ? "" : code).apply(); }

    /** The floating player bubble. Off by default. */
    boolean bubble() { return sp.getBoolean("bubble", false); }
    void setBubble(boolean v) { sp.edit().putBoolean("bubble", v).apply(); }

    /** Where the user left the bubble (top-left corner in pixels), or -1 when it has not been moved yet. */
    int bubbleX() { return sp.getInt("bubbleX", -1); }
    int bubbleY() { return sp.getInt("bubbleY", -1); }
    void setBubble(int x, int y) { sp.edit().putInt("bubbleX", x).putInt("bubbleY", y).apply(); }
    void resetBubble() { sp.edit().remove("bubbleX").remove("bubbleY").apply(); }

    /** Resume the last player at start-up, when the unit wakes from sleep, or when the panel opens (on by default). */
    boolean autoPlayLast() { return sp.getBoolean("autoPlayLast", true); }
    void setAutoPlayLast(boolean v) { sp.edit().putBoolean("autoPlayLast", v).apply(); }

    /** The package of the last player that was actually playing, or empty. */
    /** Seconds to wait after the unit starts or wakes before the last player is resumed. */
    int autoPlayDelaySec() { return AutoPlayPolicy.cleanDelaySec(sp.getInt("autoPlayDelaySec", AutoPlayPolicy.DEFAULT_DELAY_SEC)); }
    void setAutoPlayDelaySec(int v) { sp.edit().putInt("autoPlayDelaySec", AutoPlayPolicy.cleanDelaySec(v)).apply(); }
    String lastPlayer() { return sp.getString("lastPlayer", ""); }
    void setLastPlayer(String pkg) { sp.edit().putString("lastPlayer", pkg == null ? "" : pkg).apply(); }

    /** The driving score (uses the unit's GPS while the panel is open). On by default. */
    boolean driveScore() { return sp.getBoolean("driveScore", true); }
    void setDriveScore(boolean v) { sp.edit().putBoolean("driveScore", v).apply(); }

    /** Beep once when the speed goes over the limit below (off by default). */
    boolean speedAlert() { return sp.getBoolean("speedAlert", false); }
    void setSpeedAlert(boolean v) { sp.edit().putBoolean("speedAlert", v).apply(); }

    /** The shuffle mode last seen for a player (0 off, above 0 on), or null when never seen. */
    Integer shuffleFor(String pkg) { return sp.contains("shuffle_" + pkg) ? sp.getInt("shuffle_" + pkg, 0) : null; }
    void setShuffleFor(String pkg, int mode) { sp.edit().putInt("shuffle_" + pkg, mode).apply(); }

    /** How loud the speed alert beeps, as a share of the media volume range: 10 to 100, 70 by default. */
    int beepVolume() { return sp.getInt("beepVolume", 70); }
    void setBeepVolume(int pct) { sp.edit().putInt("beepVolume", Math.max(10, Math.min(100, pct))).apply(); }

    /** The speed limit for the alert in km/h, 40 to 180. */
    int speedLimit() { return sp.getInt("speedLimit", 110); }
    void setSpeedLimit(int kmh) { sp.edit().putInt("speedLimit", Math.max(40, Math.min(180, kmh))).apply(); }

    /** Colour the Quran's ayahs by tajwid rule. On by default. */
    boolean quranTajwid() { return sp.getBoolean("quranTajwid", true); }
    void setQuranTajwid(boolean v) { sp.edit().putBoolean("quranTajwid", v).apply(); }

    /** How large the Quran's ayah text is, 0 to 6 (the Arabic and the Malay together); 2 is the normal size. */
    int quranRepeat() { return QuranRepeat.clean(sp.getInt("quranRepeat", QuranRepeat.OFF)); }
    void setQuranRepeat(int v) { sp.edit().putInt("quranRepeat", QuranRepeat.clean(v)).apply(); }

    float quranSpeed() { return QuranSpeed.clean(sp.getFloat("quranSpeed", 1f)); }
    void setQuranSpeed(float v) { sp.edit().putFloat("quranSpeed", QuranSpeed.clean(v)).apply(); }

    int quranTextStep() { return sp.getInt("quranTextStep", 2); }
    void setQuranTextStep(int v) { sp.edit().putInt("quranTextStep", Math.max(0, Math.min(6, v))).apply(); }

    /** The Arabic and the Malay sizes are set apart, 0 to 6 each; they start from the one size saved before they were split. */
    int quranArabicStep() { return sp.getInt("quranArabicStep", quranTextStep()); }
    void setQuranArabicStep(int v) { sp.edit().putInt("quranArabicStep", Math.max(0, Math.min(6, v))).apply(); }
    int quranMalayStep() { return sp.getInt("quranMalayStep", quranTextStep()); }
    void setQuranMalayStep(int v) { sp.edit().putInt("quranMalayStep", Math.max(0, Math.min(6, v))).apply(); }

    /** The lyrics' own text size: -1 follows the panel's text size, 0 small, 1 medium, 2 large, 3 extra large. */
    int lyricsSize() { return sp.getInt("lyricsSize", -1); }
    void setLyricsSize(int v) { sp.edit().putInt("lyricsSize", Math.max(-1, Math.min(3, v))).apply(); }

    /** The map app to open (a package name), or empty for automatic: Google Maps when it is installed, else the best navigation app. */
    String mapApp() { return sp.getString("mapApp", ""); }
    void setMapApp(String pkg) { sp.edit().putString("mapApp", pkg == null ? "" : pkg).apply(); }



    /** Home launcher option: the Home entry is switched on and the Apps button shows in the panel. */
    boolean homeLauncher() { return sp.getBoolean("homeLauncher", false); }
    void setHomeLauncher(boolean v) { sp.edit().putBoolean("homeLauncher", v).apply(); }

    /** Show the floating apps bubble. Off by default. */
    boolean appsBubble() { return sp.getBoolean("appsBubble", false); }
    void setAppsBubble(boolean v) { sp.edit().putBoolean("appsBubble", v).apply(); }

    /** The setup wizard was finished (or the user closed it with Finish); it opens by itself only until then. */
    boolean wizardDone() { return sp.getBoolean("wizardDone", false); }
    void setWizardDone(boolean v) { sp.edit().putBoolean("wizardDone", v).apply(); }

    /** Swipe left or right on the song area to change track (on by default). */
    boolean swipeTrack() { return sp.getBoolean("swipeTrack", true); }
    void setSwipeTrack(boolean v) { sp.edit().putBoolean("swipeTrack", v).apply(); }

    /** The car the driving score is for: CarProfile.MYVI, TIGGO, or OTHER (the generic score, the default). */
    String car() { return sp.getString("car", CarProfile.OTHER); }
    void setCar(String id) { sp.edit().putString("car", id == null ? CarProfile.OTHER : id).apply(); }

    /** The user's own fuel average for that car in L/100 km, or 0 when not given. */
    float realAverage(String carId) { return sp.getFloat("realAvg_" + carId, 0f); }
    void setRealAverage(String carId, float v) {
        float clean = v >= 2f && v <= 30f ? v : 0f;     // anything else counts as "not given"
        sp.edit().putFloat("realAvg_" + carId, clean).apply();
    }

    /** Open the map app beside the panel when the panel starts (on by default); off launches only the panel. */
    boolean autoOpenMaps() { return sp.getBoolean("autoOpenMaps", true); }
    void setAutoOpenMaps(boolean v) { sp.edit().putBoolean("autoOpenMaps", v).apply(); }

    /** The Settings group shown last (a SettingsGroups key), or empty before Settings was first opened. */
    String settingsGroup() { return sp.getString("settingsGroup", ""); }
    void setSettingsGroup(String key) { sp.edit().putString("settingsGroup", key == null ? "" : key).apply(); }

    /** Open Settings over the whole screen instead of inside the panel (needs the window helper). Off by default. */
    boolean settingsFullScreen() { return sp.getBoolean("settingsFullScreen", false); }
    void setSettingsFullScreen(boolean v) { sp.edit().putBoolean("settingsFullScreen", v).apply(); }

    /** Looks for a newer release on GitHub by itself, twice a day. On by default; it only puts a dot on Settings → Setup. */
    boolean autoUpdateCheck() { return sp.getBoolean("autoUpdateCheck", true); }
    void setAutoUpdateCheck(boolean v) { sp.edit().putBoolean("autoUpdateCheck", v).apply(); }

    /** The short card shown once each time the car starts. On by default. */
    boolean startSummary() { return sp.getBoolean("startSummary", true); }
    void setStartSummary(boolean v) { sp.edit().putBoolean("startSummary", v).apply(); }

    /** Raise the music a step at 80 km/h and another at 100, for road noise. Off by default. */
    boolean speedVolume() { return sp.getBoolean("speedVolume", false); }
    void setSpeedVolume(boolean v) { sp.edit().putBoolean("speedVolume", v).apply(); }

    /** The user's radio stations, as saved text (see RadioStations); the default list until it is first changed. */
    java.util.List<RadioStations.Station> radioStations() {
        java.util.List<RadioStations.Station> list = RadioStations.parse(sp.getString("radioStationList", RadioStations.DEFAULT_TEXT));
        if (!sp.getBoolean("radioZayanAdded", false)) {
            // one time: Zayan FM joins a list saved before it was a default; deleting it later sticks
            java.util.List<RadioStations.Station> next = RadioStations.withZayan(list);
            sp.edit().putBoolean("radioZayanAdded", true).apply();
            if (next != list) { setRadioStations(next); list = next; }
        }
        if (!sp.getBoolean("radioY2kAdded", false)) {
            // one time, like Zayan FM: Y2K Rewind joins the saved list; deleting it later sticks
            java.util.List<RadioStations.Station> next = RadioStations.withY2k(list);
            sp.edit().putBoolean("radioY2kAdded", true).apply();
            if (next != list) { setRadioStations(next); list = next; }
        }
        if (!sp.getBoolean("radioHitzAdded", false)) {
            // one time, like Zayan FM: Hitz FM joins the saved list; deleting it later sticks
            java.util.List<RadioStations.Station> next = RadioStations.withHitz(list);
            sp.edit().putBoolean("radioHitzAdded", true).apply();
            if (next != list) { setRadioStations(next); list = next; }
        }
        return list;
    }
    void setRadioStations(java.util.List<RadioStations.Station> list) { sp.edit().putString("radioStationList", RadioStations.serialize(list)).apply(); }

    /** The radio grid on the Music tab: tile size ("auto", "small", "medium", "large"), names on tiles, the playing-station card, stations kept off it. */
    String radioTileSize() { return RadioGridLook.clean(sp.getString("radioTileSize", "auto")); }
    void setRadioTileSize(String v) { sp.edit().putString("radioTileSize", RadioGridLook.clean(v)).apply(); }
    boolean radioShowNames() { return sp.getBoolean("radioShowNames", true); }
    void setRadioShowNames(boolean v) { sp.edit().putBoolean("radioShowNames", v).apply(); }
    boolean radioHeroCard() { return sp.getBoolean("radioHeroCard", false); }
    void setRadioHeroCard(boolean v) { sp.edit().putBoolean("radioHeroCard", v).apply(); }
    java.util.Set<String> radioPanelHidden() { return RadioGridLook.parseHidden(sp.getString("radioPanelHidden", "")); }
    void setRadioPanelHidden(java.util.Set<String> v) { sp.edit().putString("radioPanelHidden", RadioGridLook.joinHidden(v)).apply(); }

    /** The built-in radio is offered as a player ("Radio") in the player list. Off by default. */
    boolean builtInRadio() { return sp.getBoolean("builtInRadio", false); }
    void setBuiltInRadio(boolean v) { sp.edit().putBoolean("builtInRadio", v).apply(); }

    /** The name of the station the built-in radio played last, or empty. */
    String radioLast() { return sp.getString("radioLast", ""); }
    void setRadioLast(String name) { sp.edit().putString("radioLast", name == null ? "" : name).apply(); }

    /** The last fetched RON95 prices in RM: {BUDI95, unsubsidised}; RM 1.99 and 0 (unknown) before any fetch worked. */
    double[] fuelPrices() {
        return new double[]{Double.longBitsToDouble(sp.getLong("fuelBudi95", Double.doubleToLongBits(FuelPrice.FALLBACK_BUDI95))),
                Double.longBitsToDouble(sp.getLong("fuelRon95", Double.doubleToLongBits(0)))};
    }
    long fuelFetchedAt() { return sp.getLong("fuelFetchedAt", 0); }
    /** The date the saved prices apply from, "yyyy-MM-dd", or empty. */
    String fuelPriceDate() { return sp.getString("fuelPriceDate", ""); }
    void setFuelPriceDate(String d) { sp.edit().putString("fuelPriceDate", d == null ? "" : d).apply(); }
    void setFuelPrices(double budi95, double ron95, long fetchedAt) {
        sp.edit().putLong("fuelBudi95", Double.doubleToLongBits(budi95)).putLong("fuelRon95", Double.doubleToLongBits(ron95))
                .putLong("fuelFetchedAt", fetchedAt).apply();
    }

    /** The speed volume's {userLevel, lastSet, extra} while it has added steps, so a restarted app can put the level back. */
    int[] speedVolumeState() { return new int[]{sp.getInt("svUser", -1), sp.getInt("svSet", -1), sp.getInt("svExtra", 0)}; }
    void setSpeedVolumeState(int[] s) { sp.edit().putInt("svUser", s[0]).putInt("svSet", s[1]).putInt("svExtra", s[2]).apply(); }

    /** Send the car's events to the Home Assistant webhook. Off by default. */
    boolean haOn() { return sp.getBoolean("haOn", false); }
    void setHaOn(boolean v) { sp.edit().putBoolean("haOn", v).apply(); }

    /** The Home Assistant webhook address (https only), or empty. */
    String haUrl() { return sp.getString("haUrl", ""); }
    void setHaUrl(String v) { sp.edit().putString("haUrl", v == null ? "" : v.trim()).putString("haError", "").apply(); }

    /** The car's name in Home Assistant; empty means "from the car chosen in Settings". */
    String haCar() { return sp.getString("haCar", ""); }
    void setHaCar(String v) { sp.edit().putString("haCar", v == null ? "" : v.trim()).apply(); }

    /** The car name actually sent: the one typed, else the chosen car's name, made safe for Home Assistant. */
    String haCarName() {
        String typed = haCar();
        return HaRules.carName(typed.isEmpty() ? CarProfile.choiceLabel(car()) : typed);
    }

    /** Also send the song now playing. Off by default. */
    boolean haNowPlaying() { return sp.getBoolean("haNowPlaying", false); }
    void setHaNowPlaying(boolean v) { sp.edit().putBoolean("haNowPlaying", v).apply(); }

    long haLastSentAt() { return sp.getLong("haLastSentAt", 0); }
    void setHaLastSentAt(long t) { sp.edit().putLong("haLastSentAt", t).apply(); }

    /** Why sending stopped (a refusal a retry won't fix), or empty. */
    String haError() { return sp.getString("haError", ""); }
    void setHaError(String e) { sp.edit().putString("haError", e == null ? "" : e).apply(); }

    /** Keep the odometer in step with a Home Assistant number helper, both ways (see OdoSync). Off by default. */
    boolean odoSyncOn() { return sp.getBoolean("odoSyncOn", false); }
    void setOdoSyncOn(boolean v) { sp.edit().putBoolean("odoSyncOn", v).apply(); }

    /** A Home Assistant long-lived access token, or empty. Only ever sent to the webhook address's own host. */
    String haToken() { return sp.getString("haToken", ""); }
    void setHaToken(String v) { sp.edit().putString("haToken", v == null ? "" : v.trim()).apply(); }

    /** The number helper holding the odometer; empty means input_number.<car>_odometer. */
    String odoEntity() { String v = sp.getString("odoEntity", ""); return v.isEmpty() ? OdoSyncRules.defaultEntity(haCarName()) : v; }
    void setOdoEntity(String v) { sp.edit().putString("odoEntity", v == null ? "" : v.trim().toLowerCase(java.util.Locale.US)).apply(); }

    String odoSyncNote() { return sp.getString("odoSyncNote", ""); }
    void setOdoSyncNote(String v) { sp.edit().putString("odoSyncNote", v == null ? "" : v).apply(); }

    /** The odometer, service and road tax details entered on the unit (see Mileage). */
    Mileage.State mileageState() { return Mileage.State.fromJson(sp.getString("mileage", "")); }
    void setMileageState(Mileage.State m) { sp.edit().putString("mileage", m.toJson()).apply(); }

    /** Play the speed beep on the alarm volume, separate from the music (on by default), or with the music as before. */
    boolean beepSeparate() { return sp.getBoolean("beepSeparate", true); }
    void setBeepSeparate(boolean v) { sp.edit().putBoolean("beepSeparate", v).apply(); }

    // ---- tyre sensors (Settings > Car > Tyres): off by default, never validated against real sensors ----

    boolean tyresOn() { return sp.getBoolean("tyresOn", false); }
    void setTyresOn(boolean v) { sp.edit().putBoolean("tyresOn", v).apply(); }

    /** The four sensors' MACs on FL, FR, RL, RR, comma separated (see TpmsPairing). */
    String tyreSensors() { return sp.getString("tyreSensors", ""); }
    void setTyreSensors(String v) { sp.edit().putString("tyreSensors", v == null ? "" : v).apply(); }

    /** Low pressure limit in bar: one of 1.8, 2.0, 2.2, 2.4 (default 2.0). */
    float tyreLowBar() { return sp.getInt("tyreLowTenths", 20) / 10f; }
    void setTyreLowTenths(int v) { sp.edit().putInt("tyreLowTenths", Math.max(10, Math.min(35, v))).apply(); }

    /** Test mode with made-up readings: 0 off, 1 all fine, 2 one low, 3 fast leak; ends by itself at tyreSimUntil. */
    int tyreSim() { return sp.getInt("tyreSim", 0); }
    long tyreSimUntil() { return sp.getLong("tyreSimUntil", 0); }
    void setTyreSim(int mode, long until) { sp.edit().putInt("tyreSim", mode).putLong("tyreSimUntil", until).apply(); }

    // ---- incoming call card: off by default, untested on the units ----

    boolean callCard() { return sp.getBoolean("callCard", false); }
    void setCallCard(boolean v) { sp.edit().putBoolean("callCard", v).apply(); }
}

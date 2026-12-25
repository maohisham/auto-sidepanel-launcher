package com.glass.headunit;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

/**
 * Builds the content of each Settings group. Every setting of the old single page is here, with the same effect;
 * only the controls are bigger and the settings you set once sit in folds that start closed.
 */
final class SettingsPages {

    private final SettingsActivity a;
    private final Settings s;
    private final SettingsWidgets w;
    private final boolean dark;
    private final Map<String, Boolean> folds = new HashMap<>();   // open or closed, while this screen lives
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable applyRatio;

    SettingsPages(SettingsActivity a, Settings s, SettingsWidgets w, boolean dark) {
        this.a = a;
        this.s = s;
        this.w = w;
        this.dark = dark;
        applyRatio = a::applyRatioNow;
    }

    /** The open or closed folds, to keep through a rebuild of the screen (a theme change, for example). */
    android.os.Bundle saveFolds() {
        android.os.Bundle b = new android.os.Bundle();
        for (Map.Entry<String, Boolean> e : folds.entrySet()) b.putBoolean(e.getKey(), e.getValue());
        return b;
    }

    void restoreFolds(android.os.Bundle b) {
        if (b == null) return;
        for (String k : b.keySet()) folds.put(k, b.getBoolean(k));
    }

    View build(String key) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        switch (key) {
            case SettingsGroups.MUSIC: music(box); break;
            case SettingsGroups.MAP: map(box); break;
            case SettingsGroups.DISPLAY: display(box); break;
            case SettingsGroups.CAR: car(box); break;
            case SettingsGroups.BUBBLES: bubbles(box); break;
            case SettingsGroups.SETUP: setup(box); break;
            case SettingsGroups.HA: homeAssistant(box); break;
            default: drive(box); break;
        }
        return box;
    }

    // ---- Drive ----

    private void drive(LinearLayout box) {
        box.addView(w.switchRow("Speed alert", "Beeps once when over the limit, while the panel is open", s.speedAlert(), s::setSpeedAlert));
        box.addView(w.stepper("Alert above", null, s.speedLimit(), " km/h", 5, 40, 180, s::setSpeedLimit));
        box.addView(w.segments("Beep sound", new String[]{"Separate", "With the music"}, s.beepSeparate() ? 0 : 1, i -> {
            s.setBeepSeparate(i == 0);
            Spike.log("speed alert: beep " + (i == 0 ? "on the alarm volume, separate from the music" : "on the media volume, with the music"));
        }));
        box.addView(w.note("Separate: the beep uses the alarm volume, so the music isn't turned up with it. With the music: the beep raises the media volume for a moment, as before."));
        box.addView(w.stepper("Beep volume", "Raised for the beep, then put back. Music keeps playing.", s.beepVolume(), "%", 5, 10, 100, s::setBeepVolume));
        box.addView(w.bigButton("Test the alert sound", () -> new SpeedAlert(a).play()));
        box.addView(w.switchRow("Raise the volume with speed", "One step at 80 km/h, two at 100. Touch the volume and it stops for the drive.", s.speedVolume(), s::setSpeedVolume));
        box.addView(w.switchRow("Driving score and speed", "Uses the GPS while the panel is open", s.driveScore(), s::setDriveScore));
    }

    // ---- Music ----

    private LinearLayout gridBody;

    private void music(LinearLayout box) {
        box.addView(w.switchRow("Swipe to change track", "Left or right on the song", s.swipeTrack(), s::setSwipeTrack));
        box.addView(w.switchRow("Auto-play the last player", "When the unit starts or wakes up", s.autoPlayLast(), s::setAutoPlayLast));
        String[] waits = new String[AutoPlayPolicy.DELAYS_SEC.length];
        int waitAt = 0;
        for (int i = 0; i < waits.length; i++) {
            int d = AutoPlayPolicy.DELAYS_SEC[i];
            waits[i] = d >= 60 ? d / 60 + " min" : d + " s";
            if (d == s.autoPlayDelaySec()) waitAt = i;
        }
        box.addView(w.segments("Wait before auto-play", waits, waitAt, i -> s.setAutoPlayDelaySec(AutoPlayPolicy.DELAYS_SEC[i])));
        box.addView(w.switchRow("Built-in radio", "Offers \u201cRadio\u201d in the player list, with your stations below", s.builtInRadio(), s::setBuiltInRadio));
        final LinearLayout body = fold(box, "radio", "Radio stations", false);
        radioList(body, -2, null);
        gridBody = fold(box, "radiogrid", "Radio grid", false);
        radioGrid(gridBody);
        quranCache(box);
    }

    /** The Quran audio kept on the unit: each surah downloads once, then replays with no data. */
    private void quranCache(LinearLayout box) {
        final LinearLayout body = fold(box, "quran", "Quran audio", false);
        body.addView(w.note("Each surah is downloaded once while it plays and kept here, so playing it again uses no data. The oldest surahs go first when the space is full."));
        final TextView used = w.note("Kept now: " + QuranCacheSize.format(QuranCache.usedBytes(a)));
        String[] labels = new String[QuranCacheSize.MB_OPTIONS.length];
        int at = 0;
        for (int i = 0; i < labels.length; i++) {
            labels[i] = QuranCacheSize.label(QuranCacheSize.MB_OPTIONS[i]);
            if (QuranCacheSize.MB_OPTIONS[i] == s.quranCacheMb()) at = i;
        }
        body.addView(w.segments("Space to keep", labels, at, i -> s.setQuranCacheMb(QuranCacheSize.MB_OPTIONS[i])));
        body.addView(w.note("A new size applies the next time the app starts."));
        body.addView(w.switchRow("Tajwid colours", "Colours the Arabic ayahs by rule while a surah plays (as on your Home Assistant pages)", s.quranTajwid(), s::setQuranTajwid));
        body.addView(w.note("The Quran text is shown in the Amiri Quran font by the Amiri Project Authors (SIL Open Font License 1.1). The words come from your Home Assistant; the ayah times from mp3quran.net."));
        body.addView(used);
        body.addView(w.bigButton("Clear downloaded surahs", () -> {
            QuranCache.clear(a);
            used.setText("Kept now: " + QuranCacheSize.format(QuranCache.usedBytes(a)));
        }));
    }

    /** How the stations look on the Music tab: tile size, names, the playing-station card, and which stations show. */
    private void radioGrid(final LinearLayout body) {
        body.removeAllViews();
        body.addView(w.note("How the built-in radio looks on the Music tab. Changes show at once. You can also hold a station there to arrange them and change the size."));
        String[] sizes = {"Auto", "Small", "Medium", "Large"};
        String[] keys = {RadioGridLook.AUTO, RadioGridLook.SMALL, RadioGridLook.MEDIUM, RadioGridLook.LARGE};
        int cur = 0;
        for (int i = 0; i < keys.length; i++) if (keys[i].equals(s.radioTileSize())) cur = i;
        body.addView(w.segments("Tile size", sizes, cur, i -> s.setRadioTileSize(keys[i])));
        body.addView(w.switchRow("Show station names", "Under each picture", s.radioShowNames(), s::setRadioShowNames));
        body.addView(w.switchRow("Playing-station card", "A big card for the station that plays, on a wide panel", s.radioHeroCard(), s::setRadioHeroCard));
        body.addView(w.note("Stations on the Music tab"));
        for (final RadioStations.Station st : s.radioStations()) {
            boolean shown = !RadioGridLook.isHidden(s.radioPanelHidden(), st.name);
            body.addView(w.switchRow(st.name, null, shown, on -> s.setRadioPanelHidden(RadioGridLook.withShown(s.radioPanelHidden(), st.name, on))));
        }
    }

    /** What the radio editor is doing: -2 nothing open, -1 adding a station, 0 and up editing that station. */
    private void radioList(final LinearLayout body, final int editing, final String note) {
        body.removeAllViews();
        if (gridBody != null) radioGrid(gridBody);   // the list may have changed
        final java.util.List<RadioStations.Station> list = s.radioStations();
        body.addView(w.note("Your own stations, for the built-in radio. The address is the stream link (http or https; .mp3, .aac or .m3u8). "
                + "Play tries a station now; the line below says what happened."));
        final TextView status = w.note(RadioService.status());
        body.addView(status);
        h.postDelayed(new Runnable() {
            @Override public void run() {
                if (!status.isAttachedToWindow()) return;
                status.setText(RadioService.status());
                h.postDelayed(this, 1000);
            }
        }, 1000);
        if (note != null) body.addView(w.note(note));
        if (list.isEmpty()) body.addView(w.note("No stations yet."));
        for (int i = 0; i < list.size(); i++) {
            final int at = i;
            RadioStations.Station st = list.get(i);
            // two lines so nothing is cut off on a narrow screen: the logo and name above, the buttons below
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, w.dp(6), 0, w.dp(10));
            LinearLayout top = new LinearLayout(a);
            top.setGravity(android.view.Gravity.CENTER_VERTICAL);
            View logoView = radioLogo(st);
            logoView.setClickable(true);
            logoView.setContentDescription("Change logo of " + st.name);
            logoView.setOnClickListener(v -> radioList(body, at, null));   // opens the editor, where "Change logo: find by name" is
            top.addView(logoView, new LinearLayout.LayoutParams(w.dp(44), w.dp(44)));
            LinearLayout words = new LinearLayout(a);
            words.setOrientation(LinearLayout.VERTICAL);
            words.addView(w.title(st.name));
            TextView url = w.note(st.url);
            url.setSingleLine();
            url.setEllipsize(android.text.TextUtils.TruncateAt.END);
            words.addView(url);
            top.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout buttons = new LinearLayout(a);
            buttons.setGravity(android.view.Gravity.CENTER_VERTICAL);
            View play = radioButton("Play", "Play " + st.name, true, () -> RadioService.play(a, st.name));
            View up = radioButton("▲", "Move " + st.name + " up", at > 0, () -> { s.setRadioStations(RadioStations.move(s.radioStations(), at, -1)); radioList(body, -2, null); });
            View down = radioButton("▼", "Move " + st.name + " down", at < list.size() - 1, () -> { s.setRadioStations(RadioStations.move(s.radioStations(), at, 1)); radioList(body, -2, null); });
            View edit = radioButton("Edit", "Edit " + st.name, true, () -> radioList(body, at, null));
            // Play and Edit share the width; the two arrows are narrow: all four always fit, so the minimum widths go
            for (View v : new View[]{play, up, down, edit}) { ((android.widget.Button) v).setMinWidth(0); ((android.widget.Button) v).setMinimumWidth(0); }
            buttons.addView(play, rowButton(0, 1f, 0));
            buttons.addView(up, rowButton(w.dp(56), 0f, 6));
            buttons.addView(down, rowButton(w.dp(56), 0f, 6));
            buttons.addView(edit, rowButton(0, 1f, 6));
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bl.topMargin = w.dp(4);
            row.addView(buttons, bl);
            body.addView(row);
            if (editing == at) radioEditor(body, at, st.name, st.url, st.logo);
        }
        if (editing == -1) radioEditor(body, -1, "", "", "");
        if (editing == -2) {
            if (list.size() < RadioStations.MAX) body.addView(w.bigButton("Add a station", () -> radioList(body, -1, null)));
            body.addView(w.bigButton("Find a station by name", () -> radioFind(body)));
            body.addView(w.bigButton("Add suggested stations", () -> radioSuggest(body)));
            body.addView(w.bigButton("Paste a list", () -> radioPaste(body)));
        }
    }

    /** The station's logo as a small rounded picture on white (or its coloured initials when it has none). */
    private View radioLogo(RadioStations.Station st) {
        StationLogoView iv = new StationLogoView(a);
        iv.set(st.name, st.logo);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w.dp(44), w.dp(44));
        lp.rightMargin = w.dp(12);
        iv.setLayoutParams(lp);
        return iv;
    }

    /** Layout of one button in a station row: a fixed width (0 with a weight shares what is left). */
    private LinearLayout.LayoutParams rowButton(int width, float weight, int leftDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        lp.leftMargin = w.dp(leftDp);
        return lp;
    }

    private View radioButton(String label, String description, boolean enabled, Runnable r) {
        android.widget.Button b = Glass.textButton(a, label, dark, r);
        b.setTextSize(16f);
        b.setMinWidth(w.dp(label.length() > 1 ? 76 : 48));
        b.setMinHeight(w.dp(48));
        b.setContentDescription(description);
        b.setEnabled(enabled);
        b.setAlpha(enabled ? 1f : 0.35f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = w.dp(6);
        b.setLayoutParams(lp);
        return b;
    }

    private void radioEditor(final LinearLayout body, final int index, String name, String address, String logo) {
        body.addView(w.title("Name"));
        final EditText nameField = field(name, "Kool 101", android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        body.addView(nameField);
        body.addView(w.title("Stream address"));
        final EditText urlField = field(address, "https://…", android.text.InputType.TYPE_TEXT_VARIATION_URI);
        body.addView(urlField);
        body.addView(w.title("Logo address (optional)"));
        final EditText logoField = field(logo, "https://…/logo.png", android.text.InputType.TYPE_TEXT_VARIATION_URI);
        body.addView(logoField);
        body.addView(w.note("A picture link for the station. Left empty, a radio symbol is shown."));
        final TextView msg = w.note("");
        body.addView(msg);
        final LinearLayout logos = new LinearLayout(a);
        logos.setOrientation(LinearLayout.VERTICAL);
        body.addView(w.bigButton("Change logo: find by name", () -> radioLogoPicker(logos, msg, nameField.getText().toString(), logoField)));
        body.addView(logos);
        body.addView(w.bigButton("Save", () -> {
            java.util.List<RadioStations.Station> next = RadioStations.save(s.radioStations(), index, nameField.getText().toString(), urlField.getText().toString(), logoField.getText().toString());
            if (next == null) {
                msg.setText(RadioStations.cleanName(nameField.getText().toString()).isEmpty() ? "Give the station a name."
                        : RadioStations.cleanUrl(urlField.getText().toString()).isEmpty() ? "The address must start with http:// or https://."
                        : "That name is already in the list, or the list is full.");
                return;
            }
            s.setRadioStations(next);
            radioList(body, -2, "Saved.");
        }));
        if (index >= 0) body.addView(w.bigButton("Delete this station", () -> { s.setRadioStations(RadioStations.remove(s.radioStations(), index)); radioList(body, -2, "Deleted."); }));
        body.addView(w.bigButton("Cancel", () -> radioList(body, -2, null)));
    }

    /** Search the public radio directory by name; Add fills in the stream address and the logo. */
    private void radioFind(final LinearLayout body) {
        body.removeAllViews();
        body.addView(w.note("Type part of a station's name. Needs a signal. Tap Add to put it in your list with its stream and logo."));
        final EditText q = field("", "Kool", android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        body.addView(q);
        final LinearLayout results = new LinearLayout(a);
        results.setOrientation(LinearLayout.VERTICAL);
        final TextView msg = w.note("");
        body.addView(w.bigButton("Search", () -> {
            final String text = q.getText().toString().trim();
            if (text.isEmpty()) { msg.setText("Type a name first."); return; }
            msg.setText("Searching…");
            results.removeAllViews();
            new Thread(() -> {
                java.util.List<RadioPick.Cand> found = null;
                String err = null;
                try { found = RadioPick.rank(text, RadioBrowser.search(text, false), 40); }
                catch (Exception e) { err = "Could not reach the radio directory (" + e.getClass().getSimpleName() + "). Check the signal."; }
                final java.util.List<RadioPick.Cand> list = found;
                final String error = err;
                h.post(() -> {
                    if (!body.isAttachedToWindow()) return;
                    if (error != null) { msg.setText(error); return; }
                    if (list.isEmpty()) { msg.setText("Nothing found for \u201c" + text + "\u201d. Try fewer letters."); return; }
                    msg.setText(Math.min(list.size(), 12) + " found.");
                    for (int i = 0; i < list.size() && i < 12; i++) results.addView(candRow(list.get(i), null, msg, null));
                });
            }).start();
        }));
        body.addView(msg);
        body.addView(results);
        body.addView(w.bigButton("Done", () -> radioList(body, -2, null)));
    }

    /** Looks the station's name up in the directory (Malaysian stations first, the world after) and lists the logos found; tap Use on one to fill the logo address, or Load more. Needs a signal. */
    private void radioLogoPicker(final LinearLayout box, final TextView msg, final String name, final EditText logoField) {
        final String q = RadioStations.cleanName(name);
        box.removeAllViews();
        if (q.isEmpty()) { msg.setText("Type the station's name first."); return; }
        msg.setText("Looking for logos for \u201c" + q + "\u201d…");
        final RadioLogoSearch search = new RadioLogoSearch(q);
        loadLogos(box, msg, q, logoField, search, 0);
    }

    /** Fetches the next logos in the background and adds them under the ones shown; shown is how many there are already. */
    private void loadLogos(final LinearLayout box, final TextView msg, final String q, final EditText logoField, final RadioLogoSearch search, final int shown) {
        new Thread(() -> {
            java.util.List<RadioPick.Cand> found = null;
            String err = null;
            try { found = search.next((my, off) -> RadioBrowser.search(q, my, off), 12); }
            catch (Exception e) { err = "Could not reach the radio directory. Check the signal."; }
            final java.util.List<RadioPick.Cand> list = found;
            final String error = err;
            h.post(() -> {
                if (!box.isAttachedToWindow()) return;
                if (error != null) { msg.setText(error); return; }
                View old = box.findViewWithTag("more");
                if (old != null) box.removeView(old);
                if (list.isEmpty() && shown == 0) { msg.setText("No logos found for \u201c" + q + "\u201d. Try a shorter name, or paste a link."); return; }
                int total = shown + list.size();
                msg.setText(total + " logos so far" + (search.inMalaysia() ? " (Malaysia first)" : search.exhausted() ? "" : " (worldwide)") + ". Tap Use on the one you want, then Save.");
                for (final RadioPick.Cand c : list) {
                    LinearLayout row = new LinearLayout(a);
                    row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                    row.setMinimumHeight(w.dp(72));
                    StationLogoView iv = new StationLogoView(a);
                    iv.set(c.name, c.logo);
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(w.dp(56), w.dp(56));
                    ilp.rightMargin = w.dp(12);
                    row.addView(iv, ilp);
                    LinearLayout words = new LinearLayout(a);
                    words.setOrientation(LinearLayout.VERTICAL);
                    words.addView(w.title(c.name));
                    words.addView(w.note(c.country));
                    row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    row.addView(radioButton("Use", "Use this logo for " + q, true, () -> {
                        logoField.setText(c.logo);
                        box.removeAllViews();
                        msg.setText("Logo chosen. Tap Save to keep it.");
                    }));
                    box.addView(row);
                }
                if (!search.exhausted()) {
                    View more = w.bigButton("Load more logos", () -> { msg.setText("Loading more…"); loadLogos(box, msg, q, logoField, search, total); });
                    more.setTag("more");
                    box.addView(more);
                } else if (list.isEmpty()) {
                    msg.setText("That is all the directory has for \u201c" + q + "\u201d (" + shown + " logos). Try a shorter name, or paste a link.");
                }
            });
        }).start();
    }

    /** One directory result: logo, name, what it is, and an Add button (or, with a box, a tick). */
    private View candRow(final RadioPick.Cand c, final String useName, final TextView msg, final android.widget.CheckBox box) {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(w.dp(64));
        if (box != null) row.addView(box);
        final StationLogoView iv = new StationLogoView(a);
        iv.set(c.name, c.logo);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(w.dp(44), w.dp(44));
        ilp.rightMargin = w.dp(12);
        row.addView(iv, ilp);
        LinearLayout words = new LinearLayout(a);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(w.title(useName != null ? useName : c.name));
        TextView sub = w.note(c.describe());
        sub.setSingleLine();
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        words.addView(sub);
        row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (box == null) {
            row.addView(radioButton("Add", "Add " + c.name, true, () -> {
                java.util.List<RadioStations.Station> next = RadioStations.save(s.radioStations(), -1, c.name, c.url, c.logo);
                if (next == null) { msg.setText("\u201c" + c.name + "\u201d is already in your list, or the list is full."); return; }
                s.setRadioStations(next);
                msg.setText("Added \u201c" + c.name + "\u201d.");
                row.setVisibility(View.GONE);
            }));
        }
        return row;
    }

    /** Looks each suggested name up in the directory, then lets you tick which to add. A name it cannot match is flagged. */
    private void radioSuggest(final LinearLayout body) {
        body.removeAllViews();
        final java.util.List<String> names = RadioSuggest.missing(s.radioStations());
        if (names.isEmpty()) {
            body.addView(w.note("All the suggested stations are already in your list."));
            body.addView(w.bigButton("Done", () -> radioList(body, -2, null)));
            return;
        }
        final TextView msg = w.note("Looking up " + names.size() + " stations… (needs a signal)");
        body.addView(msg);
        final LinearLayout rows = new LinearLayout(a);
        rows.setOrientation(LinearLayout.VERTICAL);
        body.addView(rows);
        new Thread(() -> {
            final java.util.List<RadioPick.Cand> picked = new java.util.ArrayList<>();
            final java.util.List<String> failed = new java.util.ArrayList<>();
            final java.util.List<String> logos = new java.util.ArrayList<>();   // the logo to save for each: his Home Assistant one when it still loads
            boolean offline = false;
            for (String n : names) {
                RadioPick.Cand best = null;
                try {
                    String id = RadioSuggest.directoryId(n);
                    if (id != null) { RadioPick.Cand c = RadioBrowser.byUuid(id); if (c != null && c.ok) best = c; }   // the exact station first
                    for (String q : best != null ? java.util.Collections.<String>emptyList() : RadioSuggest.queries(n)) {
                        best = RadioPick.best(q, RadioBrowser.search(q, true));
                        if (best == null) best = RadioPick.best(q, RadioBrowser.search(q, false));
                        if (best != null) break;
                    }
                } catch (Exception e) { offline = true; }
                picked.add(best);
                if (best == null) failed.add(n);
                String seed = RadioLogoSeed.forName(n);
                logos.add(best == null ? "" : seed != null && RadioLogos.works(a, seed) ? seed : best.logo);
            }
            final boolean off = offline && failed.size() == names.size();
            h.post(() -> {
                if (!body.isAttachedToWindow()) return;
                if (off) { msg.setText("Could not reach the radio directory. Check the signal and try again."); body.addView(w.bigButton("Done", () -> radioList(body, -2, null))); return; }
                msg.setText((names.size() - failed.size()) + " of " + names.size() + " found. Untick any you do not want.");
                final java.util.List<android.widget.CheckBox> boxes = new java.util.ArrayList<>();
                for (int i = 0; i < names.size(); i++) {
                    RadioPick.Cand c = picked.get(i);
                    if (c == null) { rows.addView(w.note("\u201c" + names.get(i) + "\u201d: not found. Use Find a station by name."));
                        boxes.add(null); continue; }
                    android.widget.CheckBox box = new android.widget.CheckBox(a);
                    box.setChecked(true);
                    box.setContentDescription("Add " + names.get(i));
                    boxes.add(box);
                    rows.addView(candRow(c, names.get(i), msg, box));
                }
                body.addView(w.bigButton("Add the ticked stations", () -> {
                    java.util.List<RadioStations.Station> list = s.radioStations();
                    int added = 0;
                    for (int i = 0; i < names.size(); i++) {
                        android.widget.CheckBox b = boxes.get(i);
                        if (b == null || !b.isChecked()) continue;
                        java.util.List<RadioStations.Station> next = RadioStations.save(list, -1, names.get(i), picked.get(i).url, logos.get(i));
                        if (next != null) { list = next; added++; }
                    }
                    s.setRadioStations(list);
                    radioList(body, -2, added + " added.");
                }));
                body.addView(w.bigButton("Cancel", () -> radioList(body, -2, null)));
            });
        }).start();
    }

    private void radioPaste(final LinearLayout body) {
        body.removeAllViews();
        body.addView(w.note("One station per line: name | address, or name | address | logo. Stations whose name is already in the list are skipped."));
        final EditText box = field("", "Kool 101 | https://…", android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        box.setSingleLine(false);
        box.setMinLines(4);
        body.addView(box);
        body.addView(w.bigButton("Add these", () -> {
            int before = s.radioStations().size();
            java.util.List<RadioStations.Station> next = RadioStations.addAll(s.radioStations(), box.getText().toString());
            s.setRadioStations(next);
            radioList(body, -2, (next.size() - before) + " added.");
        }));
        body.addView(w.bigButton("Cancel", () -> radioList(body, -2, null)));
    }

    // ---- Map and split ----

    private void map(LinearLayout box) {
        final java.util.List<String[]> apps = MapAppRepo.installed(a);
        final MapApps.Split split = MapApps.split(apps, MapAppRepo.geoHandlers(a));
        String chosen = s.mapApp();
        String using = MapApps.choose(chosen, apps);
        final java.util.List<String> pkgs = new java.util.ArrayList<>();
        final java.util.List<String> names = new java.util.ArrayList<>();
        pkgs.add(""); names.add("Automatic (Google Maps if installed)");
        for (String[] app : split.navigation) { pkgs.add(app[0]); names.add(app[1]); }
        box.addView(w.list("Map app", names.toArray(new String[0]), pkgs.indexOf(chosen), i -> { s.setMapApp(pkgs.get(i)); a.rebuildBody(); }));
        box.addView(w.note(using == null ? "No map app found on this unit." : "Opens: " + MapAppRepo.label(a, using)));
        if (!split.other.isEmpty()) {
            box.addView(w.bigButton("Another app…", () -> {
                final String[] labels = new String[split.other.size()];
                for (int i = 0; i < labels.length; i++) labels[i] = split.other.get(i)[1];
                new android.app.AlertDialog.Builder(a).setTitle("Choose the map app")
                        .setItems(labels, (d, i) -> { s.setMapApp(split.other.get(i)[0]); a.rebuildBody(); }).show();
            }));
        }
        box.addView(w.switchRow("Open the map beside the panel", "When the panel starts (off: only the panel opens)", s.autoOpenMaps(), s::setAutoOpenMaps));
        final View[] share = new View[1];
        share[0] = w.stepper("Map share", ratioText(), Math.round(s.mapShare() * 100), "%", 1, 50, 80, pct -> {
            s.setMapShare(pct / 100f);
            w.subOf(share[0]).setText(ratioText());
            h.removeCallbacks(applyRatio);
            h.postDelayed(applyRatio, 600);     // move the divider once, after the presses stop
        });
        box.addView(share[0]);
        box.addView(w.switchRow("Panel on the left", "Needs the window helper to put the map on the other side", s.swapSides(), on -> { s.setSwapSides(on); a.applyRatioNow(); }));
        box.addView(w.bigButton("Swap sides now", () -> {
            SplitHelperService helper = SplitHelperService.get();
            if (helper == null) { android.widget.Toast.makeText(a, "Needs the window helper switched on.", android.widget.Toast.LENGTH_LONG).show(); return; }
            helper.swapSidesNow(msg -> { android.widget.Toast.makeText(a, msg, android.widget.Toast.LENGTH_LONG).show(); a.rebuildBody(); });
        }));
        box.addView(w.note("Does what a double tap on the divider bar does. The setting above follows what the unit really did."));
    }

    /** The ratio that will really be used on this screen, and whether it was widened. */
    private String ratioText() {
        android.graphics.Rect bounds = a.getSystemService(android.view.WindowManager.class).getMaximumWindowMetrics().getBounds();
        float density = a.getResources().getDisplayMetrics().density;
        SplitMath.Result r = SplitMath.effective(s.mapShare(), bounds.width(), density);
        int map = Math.round(r.mapShare * 100);
        return "Map " + map + "% · Panel " + (100 - map) + "%"
                + (r.widened ? "\nWidened for this screen: the panel needs about " + Math.round(SplitMath.MIN_PANEL_DP) + " dp to read well." : "");
    }

    // ---- Display ----

    private void display(LinearLayout box) {
        box.addView(w.segments("Theme", new String[]{"Unit", "Light", "Dark", "Auto"}, s.theme(), i -> {
            if (i == s.theme()) return;
            s.setTheme(i);
            Spike.log("settings: theme " + i + ", restyling the page");
            a.recreate();
        }));
        // shown as Flat, OLED, Frosted, Opaque, Liquid; the saved values stay as they were (Look's constants)
        final int[] styleOrder = {Look.FLAT, Look.OLED, Look.FROSTED, Look.OPAQUE, Look.LIQUID};
        int styleShown = 0;
        for (int k = 0; k < styleOrder.length; k++) if (styleOrder[k] == s.style()) styleShown = k;
        box.addView(w.list("Style", new String[]{"Flat", "OLED", "Frosted glass", "Opaque glass", "Liquid glass"}, styleShown, pos -> {
            int i = styleOrder[Math.max(0, Math.min(styleOrder.length - 1, pos))];
            if (i == s.style()) return;
            s.setStyle(i);
            Spike.log("settings: style " + i + ", restyling the page");
            a.recreate();
        }));
        box.addView(w.note("OLED is true black at night and the normal light look by day. Frosted glass is milky and softly lit, Opaque glass is solid and glossy, Liquid glass is see-through with bright edges."));
        box.addView(w.note("Auto: light from sunrise to Maghrib, dark after, by the prayer times where the car is."));
        box.addView(w.segments("Text size", new String[]{"Small", "Medium", "Large"}, s.textSize(), s::setTextSize));
        box.addView(w.list("Lyrics text size", new String[]{"Same as the panel", "Small", "Medium", "Large", "Extra large"}, s.lyricsSize() + 1, i -> s.setLyricsSize(i - 1)));
        LinearLayout zone = new LinearLayout(a);
        zone.setOrientation(LinearLayout.VERTICAL);
        zone.setPadding(0, w.dp(10), 0, w.dp(10));
        zone.addView(w.title("Prayer zone"));
        zone.addView(w.note(s.manualZone().isEmpty() ? "Automatic: follows the GPS" : "Manual: " + s.manualZone()));
        zone.addView(w.bigButton("Choose a zone…", () -> a.startActivity(new Intent(a, ZonePickerActivity.class))));
        box.addView(zone);
        azan(box);
        box.addView(w.switchRow("Start-of-drive summary", "A short card when the car starts; it goes away by itself", s.startSummary(), s::setStartSummary));
        box.addView(w.switchRow("Open Settings full screen", "Off: Settings opens in the panel. Needs the window helper.", s.settingsFullScreen(), s::setSettingsFullScreen));
    }

    /** The azan: on or off, which prayers, how loud, and a test. Audio only; nothing shows on the panel. */
    private void azan(LinearLayout box) {
        final LinearLayout body = fold(box, "azan", "Azan", false);
        final TextView next = w.note(AzanAlarm.statusLine(a));
        body.addView(w.switchRow("Play azan", "A short call when each prayer time arrives. Music pauses for it, then carries on.", s.azan(), on -> {
            s.setAzan(on);
            AzanAlarm.schedule(a);
            next.setText(AzanAlarm.statusLine(a));
        }));
        for (final String name : AzanSchedule.PRAYERS) {
            body.addView(w.switchRow(name, null, s.azanPrayer(name), on -> {
                s.setAzanPrayer(name, on);
                AzanAlarm.schedule(a);
                next.setText(AzanAlarm.statusLine(a));
            }));
        }
        body.addView(w.stepper("Azan volume", "Raised for the azan, then put back. Never turns the music down.", s.azanVolume(), "%", 5, 10, 100, s::setAzanVolume));
        body.addView(w.bigButton("Play test azan", () -> AzanService.start(a, "Test", System.currentTimeMillis(), true)));
        body.addView(next);
        body.addView(w.note("It plays only while the unit is on, and is skipped during a call."));
    }

    // ---- Car ----

    private void car(LinearLayout box) {
        final String current = s.car();
        String[] labels = new String[CarProfile.CHOICES.length];
        int selected = 0;
        for (int i = 0; i < labels.length; i++) {
            labels[i] = CarProfile.choiceLabel(CarProfile.CHOICES[i]);
            if (CarProfile.CHOICES[i].equals(current)) selected = i;
        }
        box.addView(w.list("Car", labels, selected, i -> {
            s.setCar(CarProfile.CHOICES[i]);
            DriveTrip.configure(s);          // another car ends the current trip
            a.rebuildBody();
        }));
        mileage(box);
        tyres(box);
        final CarProfile p = CarProfile.byId(current);
        if (p == null) {
            box.addView(w.note("The generic score: it judges speed only. Choose a car for a fuel estimate and its own speed band."));
            return;
        }
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = w.dp(8);
        box.addView(new CarCardView(a, true, p, CarPicture.load(a, p.id)), cardLp);

        LinearLayout details = fold(box, "car", "Car details", false);
        details.addView(w.note("Your real fuel average in L/100 km (optional). It corrects the estimate to your own car. Leave it empty to use the claimed figure plus 25%."));
        final EditText real = new EditText(a);
        real.setHint("e.g. " + String.format(java.util.Locale.US, "%.1f", p.claimedLPer100 * Calibration.UPLIFT));
        real.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        real.setSingleLine();
        real.setTextSize(18f);
        real.setTextColor(PanelStyle.fg(dark));
        real.setHintTextColor(PanelStyle.dim(dark));
        real.setMinHeight(w.dp(52));
        float saved = s.realAverage(p.id);
        if (saved > 0) real.setText(String.format(java.util.Locale.US, "%.1f", saved));
        real.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence x, int b, int c, int d) { }
            @Override public void onTextChanged(CharSequence x, int b, int c, int d) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                float v = 0f;
                try { v = Float.parseFloat(e.toString().trim()); } catch (NumberFormatException ignored) { }
                s.setRealAverage(p.id, v);
                DriveTrip.configure(s);
            }
        });
        details.addView(real);
        details.addView(w.bigButton("Use my own picture", () -> a.choosePhoto(p.id)));
        if (CarPicture.has(a, p.id)) {
            details.addView(w.bigButton("Remove my picture (back to the drawn car)", () -> { CarPicture.remove(a, p.id); a.rebuildBody(); }));
        }
        details.addView(w.note("Fuel figures are estimates from the GPS speed, not measurements. Changing the car ends the current trip."));
    }

    // ---- Tyres ----

    private static final float[] LOW_CHOICES = {1.8f, 2.0f, 2.2f, 2.4f};

    /**
     * Tyre pressure from Bluetooth tyre sensors. Off by default. Reads the generic sensor format documented by the Theengs
     * decoder ("TPMS"); it has never been tried against real sensors, so the test mode below feeds made-up readings.
     */
    private void tyres(LinearLayout box) {
        final LinearLayout f = fold(box, "tyres", "Tyres", false);
        final long now = System.currentTimeMillis();
        f.addView(w.switchRow("Tyre pressure warnings", "A small tag beside the speed, only when a tyre is low or losing air. Needs Bluetooth tyre sensors.", s.tyresOn(), on -> {
            s.setTyresOn(on);
            if (on && !Tpms.permitted(a)) a.requestPermissions(new String[]{Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.ACCESS_FINE_LOCATION}, 9);
            if (!on) Tpms.stop();
            a.rebuildBody();
        }));
        if (s.tyresOn()) Tpms.start(a);
        final TextView live = w.note("");
        f.addView(live);
        final Runnable refresh = new Runnable() {
            @Override public void run() {
                if (!live.isAttachedToWindow()) return;
                live.setText(tyreLines(System.currentTimeMillis()));
                live.postDelayed(this, 2000);
            }
        };
        live.setText(tyreLines(now));
        live.post(refresh);
        int at = 1;
        for (int i = 0; i < LOW_CHOICES.length; i++) if (Math.abs(LOW_CHOICES[i] - s.tyreLowBar()) < 0.05f) at = i;
        f.addView(w.segments("Low pressure warning below", new String[]{"1.8 bar", "2.0 bar", "2.2 bar", "2.4 bar"}, at, i -> s.setTyreLowTenths(Math.round(LOW_CHOICES[i] * 10))));
        f.addView(w.note("A tyre that loses 0.2 bar or more within 10 minutes shows red as a fast leak. Both clear by themselves when the pressure recovers."));

        f.addView(w.title("Sensors"));
        final String[] macs = TpmsPairing.parse(s.tyreSensors());
        java.util.List<TpmsDecoder.Reading> heard = Tpms.heard();
        if (heard.isEmpty()) {
            f.addView(w.note(s.tyresOn() ? "No sensor heard yet. Keep this page open with the car on, near the tyres. The Setup > Bluetooth scan page shows every Bluetooth device if you need to look."
                    : "Switch the warnings on, then the sensors found nearby are listed here for you to place on a tyre."));
        }
        for (final TpmsDecoder.Reading r : heard) {
            int placed = TpmsPairing.posOf(macs, r.mac);
            f.addView(w.segments("Sensor " + TpmsPairing.shortMac(r.mac) + " (no. " + r.number + ", " + String.format(java.util.Locale.US, "%.1f", r.bar) + " bar)",
                    new String[]{"FL", "FR", "RL", "RR", "None"}, placed < 0 ? 4 : placed, i -> {
                        s.setTyreSensors(TpmsPairing.join(TpmsPairing.assign(TpmsPairing.parse(s.tyreSensors()), r.mac, i < 4 ? i : -1)));
                        Tpms.TYRES.clear();
                    }));
        }
        if (!heard.isEmpty()) {
            f.addView(w.bigButton("Place them by sensor number (1 FL, 2 FR, 3 RL, 4 RR)", () -> {
                String[] m = {"", "", "", ""};
                for (TpmsDecoder.Reading r : Tpms.heard()) m = TpmsPairing.assign(m, r.mac, r.number - 1);
                s.setTyreSensors(TpmsPairing.join(m));
                Tpms.TYRES.clear();
                a.rebuildBody();
            }));
            f.addView(w.note("That is a guess: the number is the sensor's own, and may not match where it sits. Check one tyre by letting a little air out, or by the pressure you know."));
        }
        f.addView(w.bigButton("Refresh the sensor list", a::rebuildBody));

        int sim = s.tyreSim() > 0 && now < s.tyreSimUntil() ? s.tyreSim() - 1 : -1;
        f.addView(w.segments("Test mode (made-up readings, 10 minutes)", new String[]{"All fine", "One low", "Fast leak", "Off"}, sim < 0 ? 3 : sim, i -> {
            Tpms.startSim(s, i < 3 ? i + 1 : 0, System.currentTimeMillis());
            a.rebuildBody();
        }));
        f.addView(w.note("Test mode shows the tag and this page with made-up numbers so you can see how it looks. It switches itself off after 10 minutes. These are not real tyres."));
        f.addView(w.note("Not tested with real sensors yet. It reads the common Bluetooth tyre sensor format; sensors that use another format are not recognised."));
    }

    private String tyreLines(long now) {
        StringBuilder sb = new StringBuilder();
        boolean sim = Tpms.simActive(s, now);
        sb.append(sim ? "TEST MODE: made-up readings, ends in " + Math.max(1, (s.tyreSimUntil() - now) / 60000) + " min\n" : Tpms.status() + "\n");
        for (int i = 0; i < 4; i++) {
            sb.append(TpmsTyres.LONG_NAMES[i]).append(": ");
            if (!Tpms.TYRES.hasData(i, now)) { sb.append("no reading\n"); continue; }
            int lvl = Tpms.TYRES.level(i, now, s.tyreLowBar());
            sb.append(String.format(java.util.Locale.US, "%.1f bar, %.0f°C", Tpms.TYRES.bar(i), Tpms.TYRES.tempC(i)));
            if (Tpms.TYRES.battery(i) >= 0) sb.append(", battery ").append(Tpms.TYRES.battery(i)).append('%');
            if (lvl == TpmsTyres.LEAK) sb.append("  LOSING AIR");
            else if (lvl == TpmsTyres.LOW) sb.append("  LOW");
            if (Tpms.TYRES.alarm(i)) sb.append("  (sensor alarm)");
            sb.append("  ").append(TpmsTyres.ago(Tpms.TYRES.ageMs(i, now))).append('\n');
        }
        return sb.toString().trim();
    }

    // ---- Incoming call card ----

    private void callCard(LinearLayout box) {
        LinearLayout f = fold(box, "callcard", "Incoming call card", false);
        f.addView(w.switchRow("Show a card when the phone rings", "A card over the top of the panel with the caller's name; it leaves when the ringing stops. Off until you switch it on.", s.callCard(), on -> {
            s.setCallCard(on);
            if (on) {
                java.util.List<String> miss = new java.util.ArrayList<>();
                for (String p : new String[]{Manifest.permission.READ_PHONE_STATE, Manifest.permission.BLUETOOTH_CONNECT})
                    if (a.checkSelfPermission(p) != android.content.pm.PackageManager.PERMISSION_GRANTED) miss.add(p);
                if (!miss.isEmpty()) a.requestPermissions(miss.toArray(new String[0]), 10);
            }
            Spike.log("call card: " + (on ? "on" : "off"));
        }));
        f.addView(w.note("It only looks: there are no Answer or Reject buttons, because that needs this app to become the phone's dialer, which it never does. "
                + "The caller's name comes from the call notification, so Media access (the checklist above) must be on. Without a name it just says Incoming call."));
        f.addView(w.note("Not tested on the units yet. Use Calls and messages check below to see what a unit shows when a call comes in."));
    }

    // ---- Mileage and service ----

    private void mileage(LinearLayout box) {
        LinearLayout f = fold(box, "mileage", "Mileage and service", false);
        Mileage.State m = s.mileageState();
        Mileage.Status st = CarStatus.status(a);
        // everything here is a draft until "Save mileage and service": picking a date doesn't rebuild, so typed km stay
        if (a.mileageDraft == null) a.mileageDraft = MileageDraft.of(m, st.odometerKm);
        final MileageDraft d = a.mileageDraft;
        final TextView saved = w.note(a.mileageSaved ? "Saved." : d.differs(m) ? "Not saved yet" : "");
        a.mileageSaved = false;
        final Runnable changed = () -> saved.setText(d.differs(s.mileageState()) ? "Not saved yet" : "");

        f.addView(w.title("Odometer now"));
        final EditText odo = draftField(d.odometerText, "84312", t -> d.odometerText = t, changed);
        f.addView(odo);
        // the estimate is close, so tap the difference instead of typing the whole number; it all stays one draft until Save
        java.util.function.IntConsumer nudge = step -> odo.setText(MileageDraft.nudged(odo.getText().toString(), step));
        f.addView(w.nudgeRow(new int[]{-1000, -100, -10, -1}, nudge));
        f.addView(w.nudgeRow(new int[]{1, 10, 100, 1000}, nudge));
        f.addView(w.note(m.enteredAt > 0 ? String.format(java.util.Locale.US, "≈ %,d km (estimated from the GPS since your last reading)", st.odometerKm)
                : "Enter the reading from the car's dashboard. The panel keeps it up to date from then on."));

        f.addView(w.title("Last service"));
        f.addView(draftDate(d.lastServiceDate, "Last service date", x -> d.lastServiceDate = x, changed));
        f.addView(draftField(d.lastServiceKmText, "at km, e.g. 74312", t -> d.lastServiceKmText = t, changed));

        f.addView(w.title("Next service"));
        f.addView(draftField(d.nextServiceKmText, "at km, e.g. 94312", t -> d.nextServiceKmText = t, changed));
        f.addView(draftDate(d.nextServiceDate, "Next service date", x -> d.nextServiceDate = x, changed));
        String due = Mileage.cardLine(st);
        f.addView(w.note(st.dueEstimate != null ? "Estimated due " + st.dueEstimate + (due != null ? " · " + due : "")
                : due != null ? due : "Due date estimate after a week of drives."));

        f.addView(w.title("Road tax and insurance renewal"));
        f.addView(draftDate(d.roadTaxDate, "Renewal date", x -> d.roadTaxDate = x, changed));
        if (st.roadTaxDaysLeft != null) f.addView(w.note(st.roadTaxDaysLeft >= 0 ? st.roadTaxDaysLeft + " days left" : "Overdue by " + (-st.roadTaxDaysLeft) + " days"));

        f.addView(w.bigButton("Save mileage and service", () -> {
            Mileage.State x = s.mileageState();
            long nowMs = System.currentTimeMillis();
            double[] live = CarStatus.liveTrip(nowMs);
            if (!MileageDraft.apply(d, x, nowMs, (long) live[0], live[1])) { saved.setText("Nothing to save."); return; }
            s.setMileageState(x);
            a.mileageDraft = null;
            a.mileageSaved = true;
            Spike.log("mileage: saved, odometer ≈ " + Mileage.odometer(x) + " km");
            CarStatus.send(a);
            OdoSync.kick(a);
            a.rebuildBody();
        }));
        f.addView(saved);

        f.addView(w.bigButton("Service done today", () -> {
            Mileage.State x = s.mileageState();
            long nowMs = System.currentTimeMillis();
            double[] live = CarStatus.liveTrip(nowMs);
            MileageDraft.serviceDone(d, x, nowMs, java.util.TimeZone.getDefault(), (long) live[0], live[1]);
            s.setMileageState(x);
            a.mileageDraft = null;
            a.mileageSaved = true;
            Spike.log("mileage: service done, next suggested at " + x.nextServiceKm + " km or " + x.nextServiceDate);
            CarStatus.send(a);
            OdoSync.kick(a);
            a.rebuildBody();
        }));
    }

    /** A number field whose text goes into the draft as it is typed. */
    private EditText draftField(String value, String hint, java.util.function.Consumer<String> set, Runnable changed) {
        EditText e = field(value, hint, android.text.InputType.TYPE_CLASS_NUMBER);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        e.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence t, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence t, int st, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable t) { set.accept(t.toString()); changed.run(); }
        });
        return e;
    }

    /** A big button showing a date ("yyyy-MM-dd") that opens Android's date picker; the pick goes into the draft and the button. */
    private View draftDate(String date, String label, java.util.function.Consumer<String> set, Runnable changed) {
        final String[] now = {date};
        final android.widget.Button[] b = new android.widget.Button[1];
        View v = w.bigButton(label + ": " + (date == null ? "choose" : date), () -> {
            java.time.LocalDate d;
            try { d = now[0] == null ? java.time.LocalDate.now() : java.time.LocalDate.parse(now[0]); } catch (Exception e) { d = java.time.LocalDate.now(); }
            new android.app.DatePickerDialog(a, (p, y, mo, day) -> {
                now[0] = java.time.LocalDate.of(y, mo + 1, day).toString();
                set.accept(now[0]);
                b[0].setText(label + ": " + now[0]);
                changed.run();
            }, d.getYear(), d.getMonthValue() - 1, d.getDayOfMonth()).show();
        });
        b[0] = (android.widget.Button) v;
        return v;
    }

    // ---- Bubbles ----

    private void bubbles(LinearLayout box) {
        box.addView(w.switchRow("Media bubble", null, s.bubble(), on -> {
            s.setBubble(on);
            a.askOverlayIfNeeded(on);
            BubbleService.apply(a);
        }));
        box.addView(w.switchRow("Apps bubble", "Stacked under the media bubble; they move together", s.appsBubble(), on -> {
            s.setAppsBubble(on);
            a.askOverlayIfNeeded(on);
            BubbleService.apply(a);
        }));
        LinearLayout more = fold(box, "bubbles", "More", false);
        more.addView(w.bigButton("Reset the bubbles' position", () -> {
            s.resetBubble();
            a.stopService(new Intent(a, BubbleService.class));
            BubbleService.apply(a);
        }));
    }

    // ---- Home Assistant ----

    private void homeAssistant(LinearLayout box) {
        box.addView(w.switchRow("Send to Home Assistant", "Car started and stopped, positions while driving, each drive's results, mileage and service",
                s.haOn(), on -> { s.setHaOn(on); if (on) HaSender.get(a).retryNow(); Spike.log("ha: " + (on ? "on" : "off")); }));

        box.addView(w.title("Webhook address"));
        final EditText url = field(s.haUrl(), "https://…/api/webhook/…", android.text.InputType.TYPE_TEXT_VARIATION_URI);
        box.addView(url);
        final TextView urlNote = w.note(HaRules.validUrl(s.haUrl()) || s.haUrl().isEmpty() ? "Paste the address from your Home Assistant webhook automation." : "Must start with https://");
        box.addView(urlNote);
        box.addView(w.bigButton("Save the address", () -> {
            String v = url.getText().toString().trim();
            if (!HaRules.validUrl(v)) { urlNote.setText("Must start with https://"); return; }
            s.setHaUrl(v);
            urlNote.setText("Saved.");
            HaSender.get(a).retryNow();
            Spike.log("ha: address saved");
        }));

        box.addView(w.title("Car name"));
        final EditText car = field(s.haCar(), s.haCarName(), android.text.InputType.TYPE_CLASS_TEXT);
        box.addView(car);
        final TextView carNote = w.note("Sent as \"" + s.haCarName() + "\". Use a different name for each car.");
        box.addView(carNote);
        box.addView(w.bigButton("Save the car name", () -> {
            s.setHaCar(car.getText().toString());
            carNote.setText("Sent as \"" + s.haCarName() + "\". Use a different name for each car.");
        }));

        odometerSync(box);

        box.addView(w.switchRow("Send what's playing", "The song and the player, when the song changes", s.haNowPlaying(), s::setHaNowPlaying));

        final TextView testNote = w.note("");
        box.addView(w.bigButton("Send a test message", () -> { testNote.setText("Sending…"); HaSender.get(a).test(testNote::setText); }));
        box.addView(testNote);

        final TextView status = w.note(HaSender.get(a).status());
        box.addView(status);
        Runnable refresh = new Runnable() {
            @Override public void run() {
                if (!status.isAttachedToWindow()) return;
                status.setText(HaSender.get(a).status());
                h.postDelayed(this, 1000);
            }
        };
        h.postDelayed(refresh, 1000);
        box.addView(w.note("Only sent to this address, and only while this is on. Saved on the unit first, and sent when there's a signal."));
    }

    /** Two-way odometer sync with a Home Assistant number helper. */
    private void odometerSync(LinearLayout box) {
        LinearLayout f = fold(box, "odoSync", "Odometer sync (both ways)", false);
        f.addView(w.switchRow("Keep the odometer in step", "Set it in Home Assistant from your phone and the unit takes it; the unit's own estimate is written back",
                s.odoSyncOn(), on -> { s.setOdoSyncOn(on); if (on) OdoSync.kick(a); Spike.log("odo sync: " + (on ? "on" : "off")); }));
        f.addView(w.title("Access token"));
        final EditText token = field(s.haToken(), "long-lived access token", android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        f.addView(token);
        f.addView(w.note("Created in Home Assistant under your profile, Security, Long-lived access tokens. It is kept on this unit and only sent to your Home Assistant address. Revoke it there if the unit is lost."));
        f.addView(w.title("Number helper"));
        final EditText entity = field(s.odoEntity(), "input_number.car_odometer", android.text.InputType.TYPE_CLASS_TEXT);
        f.addView(entity);
        f.addView(w.note("An input_number helper (min 0, max 999999, step 1) that you create in Home Assistant."));
        final TextView result = w.note(s.odoSyncNote());
        f.addView(w.bigButton("Save and sync now", () -> {
            s.setHaToken(token.getText().toString());
            s.setOdoEntity(entity.getText().toString());
            result.setText("Syncing…");
            OdoSync.now(a, false, result::setText);
        }));
        f.addView(w.bigButton("Take Home Assistant's number", () -> {
            result.setText("Syncing…");
            OdoSync.now(a, true, result::setText);
        }));
        f.addView(w.note("Each car needs its own helper. A number far from the unit's estimate is held back, in case it's the other car's; this button takes it anyway."));
        f.addView(result);
    }

    private EditText field(String value, String hint, int type) {
        EditText e = new EditText(a);
        e.setText(value);
        e.setHint(hint);
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | type);
        e.setSingleLine();
        e.setTextSize(18f);
        e.setTextColor(PanelStyle.fg(dark));
        e.setHintTextColor(PanelStyle.dim(dark));
        e.setMinHeight(w.dp(52));
        return e;
    }

    // ---- Setup ----

    private void setup(LinearLayout box) {
        int missing = missingPermissions();
        LinearLayout list = fold(box, "checklist", ChecklistSummary.line(missing), missing > 0);
        list.addView(check("Media access (lyrics and now playing)", MediaFollower.hasMediaAccess(a),
                () -> Intents.safeStart(a, new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"), "notification access")));
        list.addView(check("Location (prayer zone and weather)", hasLocation(),
                () -> a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 1)));
        list.addView(check("Display over other apps (floating bubble)", android.provider.Settings.canDrawOverlays(a),
                () -> Intents.safeStart(a, new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + a.getPackageName())), "display over other apps")));
        list.addView(check("Window helper (auto split-screen at start)", a.accessibilityOn(),
                () -> SplitHelperService.openSwitch(a)));
        list.addView(w.note("The Android Auto button opens full screen only while the window helper is on."));

        updates(box);

        boolean homeOn = HomeLauncher.isEnabled(a);
        if (homeOn != s.homeLauncher()) s.setHomeLauncher(homeOn);
        box.addView(w.switchRow("Use Auto Panel Launcher as a home launcher", "Adds an Apps button", homeOn, on -> {
            HomeLauncher.setEnabled(a, on);
            a.rebuildBody();
        }));
        box.addView(w.note(HomeLauncher.isDefaultHome(a) ? "✔ Auto Panel Launcher is the home app now." : "Not the home app yet. The button below opens Android's own chooser."));
        box.addView(w.bigButton("Set as the default home app", () -> { HomeLauncher.requestDefault(a); a.rebuildBody(); }));
        box.addView(w.bigButton("Setup wizard (permissions and first settings)", () -> a.startActivity(new Intent(a, WizardActivity.class))));
        box.addView(w.bigButton("Split-screen test (for setting up a unit)", () -> a.startActivity(new Intent(a, SplitProbeActivity.class))));
        callCard(box);
        box.addView(w.bigButton("Bluetooth scan (for tyre sensors)", () -> a.startActivity(new Intent(a, BleScanActivity.class))));
        box.addView(w.bigButton("Calls and messages check (phone heads-up test)", () -> a.startActivity(new Intent(a, CallMsgCheckActivity.class))));
        box.addView(w.bigButton("Karaoke test (can vocals be removed from streaming apps?)", () -> a.startActivity(new Intent(a, VocalProbeActivity.class))));
        box.addView(w.bigButton("Open the log", () -> a.startActivity(new Intent(a, LogActivity.class))));
        box.addView(w.bigButton("Send log to Home Assistant", () -> HaSender.get(a).sendLog(msg -> android.widget.Toast.makeText(a, msg, android.widget.Toast.LENGTH_LONG).show())));
    }

    /** App updates from the GitHub Releases page: check, download, install. Open by itself when an update is waiting. */
    private void updates(LinearLayout box) {
        final Updater u = Updater.get(a);
        final UpdateCheck.Release r = u.available();
        String installed = UpdateCheck.clean(u.installedVersion());
        LinearLayout f = fold(box, "updates", r != null ? "Update available: " + r.version : "App updates (" + installed + ")", r != null);
        f.addView(w.note("Running version: " + installed + ". Updates come from the project's GitHub Releases page; Android's installer asks before anything changes."));
        u.seen(r);   // this page shows the update, so its notice is no longer needed
        if (r != null) {
            boolean ready = u.ready(r);
            f.addView(w.bigButton(ready ? "Install " + r.version : "Download and install " + r.version, () -> {
                if (u.busy()) return;
                if (u.ready(r)) { u.install(a); a.rebuildBody(); return; }
                u.download(r, ok -> {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    if (ok) u.install(a);
                    a.rebuildBody();
                });
                a.rebuildBody();
            }));
        }
        f.addView(w.bigButton("Check for updates", () -> {
            if (u.busy()) return;
            u.check(() -> { if (!a.isFinishing() && !a.isDestroyed()) a.rebuildBody(); });
            a.rebuildBody();
        }));
        final TextView status = w.note(u.status());
        f.addView(status);
        Runnable refresh = new Runnable() {
            @Override public void run() {
                if (!status.isAttachedToWindow()) return;
                status.setText(u.status());
                if (u.busy()) h.postDelayed(this, 500);
            }
        };
        h.postDelayed(refresh, 500);
        f.addView(w.switchRow("Check for updates by itself",
                "Twice a day. A new version shows once as an Android notification (never during a drive) and a dot on Setup.",
                s.autoUpdateCheck(), on -> {
                    s.setAutoUpdateCheck(on);
                    if (on && UpdateNotice.needsPermission(a)) askNotifications();
                    if (on) u.checkIfDue();
                    a.rebuildBody();
                }));
        if (s.autoUpdateCheck() && UpdateNotice.needsPermission(a)) {
            f.addView(w.note("Notifications are off for this app, so a new version only shows as the dot on Setup."));
            f.addView(w.bigButton("Allow update notifications", this::askNotifications));
        }
    }

    /** Android 13+ asks before an app may post notifications; the answer comes back in SettingsActivity. */
    private void askNotifications() {
        if (android.os.Build.VERSION.SDK_INT < 33) return;
        a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, SettingsActivity.REQ_NOTIFY);
    }

    /** How many of the four permissions the panel needs are still missing (the red dot on the Setup icon). */
    int missingPermissions() {
        int n = 0;
        if (!MediaFollower.hasMediaAccess(a)) n++;
        if (!hasLocation()) n++;
        if (!android.provider.Settings.canDrawOverlays(a)) n++;
        if (!a.accessibilityOn()) n++;
        return n;
    }

    private boolean hasLocation() {
        return a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || a.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private View check(String label, boolean ok, Runnable fix) {
        LinearLayout l = new LinearLayout(a);
        l.setGravity(android.view.Gravity.CENTER_VERTICAL);
        l.setMinimumHeight(w.dp(56));
        TextView t = w.title((ok ? "✔ " : "✘ ") + label);
        t.setTextSize(16f);
        l.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (!ok) {
            View allow = w.bigButton("Allow", fix);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w.dp(110), ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = w.dp(8);
            l.addView(allow, lp);
        }
        return l;
    }

    /** A fold that remembers whether it was opened while this screen lives; returns its body. */
    private LinearLayout fold(LinearLayout box, String id, String title, boolean openByDefault) {
        boolean open = folds.containsKey(id) ? folds.get(id) : openByDefault;
        LinearLayout f = w.fold(title, open, now -> folds.put(id, now));
        box.addView(f);
        return w.bodyOf(f);
    }
}

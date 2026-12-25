package com.glass.headunit;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The words of the Quran player: the Malay meaning of each surah's name, and, for the surah that plays, its ayahs
 * (Arabic and Malay) with the second each one starts in Mishary Alafasy's recitation, so they can be shown like song
 * lyrics. Nothing is bundled: the text is fetched once from the owner's Home Assistant (the same host as the webhook,
 * /local/quran/...) and the timings once from mp3quran.net (reciter 123, the same recording as the audio), then kept
 * on the unit. The parsing is pure; the fetching is blocking, so call it off the main thread.
 */
final class QuranText {

    /** mp3quran.net's id for Mishary Alafasy's "r1" recitation: the one the audio URL serves. */
    static final int READ_ID = 123;

    private QuranText() { }

    /** The ayah text's size factor for a step 0 to 6: 0.7 to 1.6, 1.0 at the normal step 2. */
    static float scale(int step) { return 0.7f + 0.15f * Math.max(0, Math.min(6, step)); }

    // ---- pure parsing ----

    /** "https://host[:port]" from the webhook address, or "" when it is not https. */
    static String haBase(String webhook) {
        if (webhook == null) return "";
        String w = webhook.trim();
        if (!w.startsWith("https://")) return "";
        int slash = w.indexOf('/', 8);
        String base = slash < 0 ? w : w.substring(0, slash);
        return base.length() > 8 ? base : "";
    }

    /** The Malay meanings by surah number (index 1 to 114; "" when unknown) from HA's index.json. */
    static String[] parseMeanings(String json) {
        String[] out = new String[115];
        Arrays.fill(out, "");
        try {
            JSONArray a = new JSONObject(json).getJSONArray("surahs");
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                int n = o.optInt("n", 0);
                if (n >= 1 && n <= 114) out[n] = o.optString("mean_ms", "").trim();
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** One surah's ayahs from HA: {Arabic, Malay} for each, in order. A leading byte-order mark is dropped. */
    static List<String[]> parseAyahs(String json) {
        List<String[]> out = new ArrayList<>();
        try {
            JSONArray a = new JSONObject(json).getJSONArray("ayahs");
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new String[]{clean(o.optString("ar", "")), clean(o.optString("ms", ""))});
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** Ayah 1 of every surah but Al-Fatihah and At-Tawbah starts with the Bismillah's four words in the Home Assistant text: it is not part of the ayah, so it is dropped (as on the Home Assistant Quran pages). */
    static String withoutBismillah(String arabic, int surah, int ayah) {
        if (ayah != 1 || surah == 1 || surah == 9) return arabic;
        String[] w = arabic.split(" ");
        if (w.length <= 4) return arabic;
        StringBuilder sb = new StringBuilder();
        for (int i = 4; i < w.length; i++) sb.append(i > 4 ? " " : "").append(w[i]);
        return sb.toString();
    }

    private static String clean(String s) { return s.replace("\uFEFF", "").trim(); }

    /** The start time in ms of each ayah from mp3quran.net's ayat_timing answer, in ayah order; empty when it makes no sense. */
    static long[] parseStarts(String json) {
        try {
            JSONArray a = new JSONArray(json);
            long[] by = new long[a.length() + 1];
            Arrays.fill(by, -1);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                int ayah = o.optInt("ayah", 0);
                if (ayah >= 1 && ayah < by.length) by[ayah] = o.optLong("start_time", -1);
            }
            long[] out = new long[a.length()];
            long last = -1;
            for (int i = 0; i < out.length; i++) {
                if (by[i + 1] < 0 || by[i + 1] < last) return new long[0];   // a gap or a time going back
                out[i] = by[i + 1];
                last = out[i];
            }
            return out;
        } catch (Exception e) { return new long[0]; }
    }

    /** The start of each ayah of surah n in ms, from the unit's copy (fetched when missing); empty when there are none. */
    static long[] starts(Context ctx, int n) {
        if (n < 1 || n > 114) return new long[0];
        File time = new File(dir(ctx), "t" + three(n) + ".json");
        String ti = read(time);
        if (ti == null) {
            ti = fetch("https://mp3quran.net/api/v3/ayat_timing?surah=" + n + "&read=" + READ_ID);
            if (ti == null || parseStarts(ti).length == 0) return new long[0];
            write(time, ti);
        }
        return parseStarts(ti);
    }

    /** The lyrics for one surah, or null when the ayahs and the times do not match one for one. */
    static Lyrics lyrics(List<String[]> ayahs, long[] starts) {
        if (ayahs == null || starts == null || ayahs.isEmpty() || ayahs.size() != starts.length) return null;
        Lyrics l = new Lyrics();
        l.source = "Quran";
        l.sub = new ArrayList<>();
        for (int i = 0; i < starts.length; i++) {
            l.times.add(starts[i]);
            l.lines.add(ayahs.get(i)[0]);
            l.sub.add(ayahs.get(i)[1]);
        }
        return l;
    }

    // ---- kept on the unit, fetched when missing ----

    private static File dir(Context ctx) {
        File d = new File(ctx.getApplicationContext().getFilesDir(), "quran");
        if (!d.isDirectory()) d.mkdirs();
        return d;
    }

    private static String read(File f) {
        if (f == null || !f.isFile()) return null;
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return new String(bo.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) { return null; }
    }

    private static void write(File f, String s) {
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(s.getBytes(StandardCharsets.UTF_8)); } catch (Exception ignored) { }
    }

    private static String fetch(String url) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestProperty("User-Agent", "AutoPanel/1.0");
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            if (c.getResponseCode() != 200) { c.disconnect(); return null; }
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            }
            c.disconnect();
            return new String(bo.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) { return null; }
    }

    private static String three(int n) { return String.format(java.util.Locale.US, "%03d", n); }

    private static volatile String[] meanings;

    /** The Malay meaning of a surah's name from what is kept now ("" until the index has been fetched once). Fast: no network. */
    static String meaning(Context ctx, int n) {
        if (n < 1 || n > 114) return "";
        String[] m = meanings;
        if (m == null) {
            String s = read(new File(dir(ctx), "index.json"));
            if (s == null) return "";
            m = parseMeanings(s);
            meanings = m;
        }
        return m[n];
    }

    /** Fetches the index once when it is not kept yet; onDone runs on the calling (background) thread after a new fetch. Blocking. */
    static void ensureIndex(Context ctx, Runnable onDone) {
        File f = new File(dir(ctx), "index.json");
        if (f.isFile()) return;
        String base = haBase(Settings.of(ctx).haUrl());
        if (base.isEmpty()) { Spike.log("quran: no Home Assistant address, no Malay names"); return; }
        String body = fetch(base + "/local/quran/index.json");
        if (body == null || parseMeanings(body)[1].isEmpty()) { Spike.log("quran: could not fetch the surah names"); return; }
        write(f, body);
        meanings = null;
        Spike.log("quran: Malay surah names kept");
        if (onDone != null) onDone.run();
    }

    /** Tajwid colours from alquran.cloud (kept once fetched). An ayah whose words do not match the plain text stays plain. */
    private static void addTajwid(Context ctx, int n, List<String[]> ayahs, Lyrics l) {
        File f = new File(dir(ctx), "j" + three(n) + ".json");
        String j = read(f);
        if (j == null) {
            j = fetch("https://api.alquran.cloud/v1/surah/" + n + "/quran-tajweed");
            if (j == null || TajwidMarkup.parseSurah(j).isEmpty()) { Spike.log("quran: no tajwid colours for surah " + n); return; }
            write(f, j);
        }
        java.util.Map<Integer, String> raw = TajwidMarkup.parseSurah(j);
        List<int[]> marks = new ArrayList<>();
        int fitted = 0;
        for (int i = 0; i < ayahs.size(); i++) {
            TajwidMarkup.Parsed p = TajwidMarkup.fit(raw.get(i + 1), n, i + 1, ayahs.get(i)[0]);
            if (p == null) { marks.add(null); continue; }
            l.lines.set(i, p.text);   // the tajwid edition's own text, so the colours land on the right letters
            marks.add(p.marks);
            fitted++;
        }
        if (fitted > 0) l.marks = marks;
        Spike.log("quran: tajwid fits " + fitted + " of " + ayahs.size() + " ayahs of surah " + n);
    }

    /** The lyrics for surah n, from what is kept or fetched now; null when either the words or the times are not available. Blocking. */
    static Lyrics lyrics(Context ctx, int n) {
        if (n < 1 || n > 114) return null;
        File text = new File(dir(ctx), "s" + three(n) + ".json"), time = new File(dir(ctx), "t" + three(n) + ".json");
        String t = read(text);
        if (t == null) {
            String base = haBase(Settings.of(ctx).haUrl());
            if (base.isEmpty()) { Spike.log("quran: no Home Assistant address, no ayah text"); return null; }
            t = fetch(base + "/local/quran/s/" + three(n) + ".json");
            if (t == null || parseAyahs(t).isEmpty()) { Spike.log("quran: could not fetch the text of surah " + n); return null; }
            write(text, t);
        }
        String ti = read(time);
        if (ti == null) {
            ti = fetch("https://mp3quran.net/api/v3/ayat_timing?surah=" + n + "&read=" + READ_ID);
            if (ti == null || parseStarts(ti).length == 0) { Spike.log("quran: could not fetch the ayah times of surah " + n); return null; }
            write(time, ti);
        }
        List<String[]> ayahs = parseAyahs(t);
        if (!ayahs.isEmpty()) ayahs.get(0)[0] = withoutBismillah(ayahs.get(0)[0], n, 1);
        Lyrics l = lyrics(ayahs, parseStarts(ti));
        if (l == null) { Spike.log("quran: the text and the times of surah " + n + " do not match"); return null; }
        addTajwid(ctx, n, ayahs, l);
        Spike.log("quran: " + l.lines.size() + " ayahs ready for surah " + n + (l.marks == null ? "" : " with tajwid"));
        return l;
    }
}

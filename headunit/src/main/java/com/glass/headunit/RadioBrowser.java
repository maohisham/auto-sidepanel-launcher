package com.glass.headunit;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/** Looks stations up by name in the public radio-browser.info directory (a few mirrors, tried in turn). Blocking: call it off the main thread. */
final class RadioBrowser {

    private static final String[] MIRRORS = {"https://de1.api.radio-browser.info", "https://at1.api.radio-browser.info", "https://nl1.api.radio-browser.info"};

    static final int PAGE = 40;

    private RadioBrowser() { }

    /** Stations whose name contains these words, most listened first; malaysiaOnly narrows it to that country. Throws when no mirror answers. */
    static List<RadioPick.Cand> search(String name, boolean malaysiaOnly) throws IOException { return search(name, malaysiaOnly, 0); }

    /** The same, starting at the given place in the list (a page is 40 stations), for "load more". */
    static List<RadioPick.Cand> search(String name, boolean malaysiaOnly, int offset) throws IOException {
        String path;
        try {
            path = "/json/stations/search?name=" + URLEncoder.encode(name.trim(), "UTF-8") + "&hidebroken=true&limit=" + PAGE + "&offset=" + Math.max(0, offset) + "&order=clickcount&reverse=true"
                    + (malaysiaOnly ? "&countrycode=MY" : "");
        } catch (java.io.UnsupportedEncodingException e) { throw new IOException(e); }
        IOException last = null;
        for (String mirror : MIRRORS) {
            try { return parse(get(mirror + path)); }
            catch (IOException | org.json.JSONException e) { last = e instanceof IOException ? (IOException) e : new IOException(e); }
        }
        throw last == null ? new IOException("no mirror") : last;
    }

    /** The one station with this directory id (his Home Assistant uses these ids), or null. Throws when no mirror answers. */
    static RadioPick.Cand byUuid(String uuid) throws IOException {
        IOException last = null;
        for (String mirror : MIRRORS) {
            try {
                List<RadioPick.Cand> l = parse(get(mirror + "/json/stations/byuuid/" + URLEncoder.encode(uuid, "UTF-8")));
                return l.isEmpty() ? null : l.get(0);
            } catch (IOException | org.json.JSONException e) { last = e instanceof IOException ? (IOException) e : new IOException(e); }
        }
        throw last == null ? new IOException("no mirror") : last;
    }

    private static String get(String address) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(10000);
        c.setRequestProperty("User-Agent", "AutoPanelLauncher/1.0");
        if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); if (out.size() > 2_000_000) throw new IOException("too big"); }
            return out.toString("UTF-8");
        } finally { c.disconnect(); }
    }

    /** Reads the directory's answer (a JSON list). Stations without a usable name or http(s) address are left out. */
    static List<RadioPick.Cand> parse(String json) throws org.json.JSONException {
        List<RadioPick.Cand> out = new ArrayList<>();
        JSONArray a = new JSONArray(json);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            String name = RadioStations.cleanName(o.optString("name", ""));
            String url = RadioStations.cleanUrl(o.optString("url_resolved", ""));
            if (url.isEmpty()) url = RadioStations.cleanUrl(o.optString("url", ""));
            if (name.isEmpty() || url.isEmpty()) continue;
            out.add(new RadioPick.Cand(name, url, RadioStations.cleanLogo(o.optString("favicon", "")), o.optString("codec", ""),
                    o.optString("countrycode", ""), o.optInt("bitrate", 0), o.optInt("hls", 0) == 1, o.optInt("lastcheckok", 1) == 1, o.optString("homepage", "").trim()));
        }
        return out;
    }
}

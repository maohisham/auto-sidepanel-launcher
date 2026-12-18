package com.glass.headunit;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The user's own radio stations (name, stream address and an optional logo address), kept as plain text, one
 * "name | address" or "name | address | logo" per line, which is also what the paste-a-list box takes. Pure: no Android classes, so it can be tested on the JVM.
 */
final class RadioStations {

    private RadioStations() { }

    /** One station. */
    static final class Station {
        final String name, url, logo;   // logo is the address of a picture, or "" for none (the radio glyph is shown then)
        Station(String name, String url) { this(name, url, ""); }
        Station(String name, String url, String logo) { this.name = name; this.url = url; this.logo = logo == null ? "" : logo; }
        @Override public boolean equals(Object o) { return o instanceof Station && ((Station) o).name.equals(name) && ((Station) o).url.equals(url) && ((Station) o).logo.equals(logo); }
        @Override public int hashCode() { return (name.hashCode() * 31 + url.hashCode()) * 31 + logo.hashCode(); }
    }

    /** What a new install starts with. */
    static final String ZAYAN_URL = "https://stream.rcs.revma.com/7ww2a4tbv4uvv/hls.m3u8";

    static final String HITZ_URL = "https://n06-us.rcs.revma.com/488kt4sbv4uvv/6_modj1zi88bs002/playlist.m3u8";

    static final String Y2K_URL = "https://2000.streeemer.com/listen/2000s/radio.mp3";

    static final String DEFAULT_TEXT =
            "Kool 101 | https://stream.rcs.revma.com/3930238mtd3vv/hls.m3u8\n"
            + "Fly FM | https://stream.rcs.revma.com/q17aka9mtd3vv/6_gzh29r7xxr3902/playlist.m3u8\n"
            + "Zayan FM | " + ZAYAN_URL + "\n"
            + "Y2K Rewind | " + Y2K_URL;

    static final int MAX = 40;

    /**
     * Makes a stream address from what was typed or pasted: trimmed, and with the wrapper Music Assistant puts in front
     * of a custom radio (builtin--xxxx://radio/ then the address) taken off. Returns "" unless the rest is a usable
     * http or https address.
     */
    static String cleanUrl(String raw) {
        if (raw == null) return "";
        String u = raw.trim();
        int w = u.indexOf("://radio/");
        if (w > 0 && u.substring(0, w).indexOf("--") > 0) u = u.substring(w + "://radio/".length()).trim();
        String lower = u.toLowerCase(Locale.ROOT);
        String rest;
        if (lower.startsWith("https://")) rest = u.substring(8);
        else if (lower.startsWith("http://")) rest = u.substring(7);
        else return "";
        if (rest.isEmpty() || rest.charAt(0) == '/' || rest.charAt(0) == ':' || rest.indexOf(' ') >= 0) return "";
        return u;
    }

    /** A logo address: http or https, or "" for none or anything else. */
    static String cleanLogo(String raw) { return cleanUrl(raw); }

    /** A name for the list: trimmed, one line, at most 40 characters. */
    static String cleanName(String raw) {
        if (raw == null) return "";
        String n = raw.replace('\n', ' ').replace('\r', ' ').replace('|', ' ').trim().replaceAll("\\s+", " ");
        return n.length() > 40 ? n.substring(0, 40).trim() : n;
    }

    /**
     * Reads a list. Each line is "name | address". Lines without a usable name or address are skipped, and so is a
     * second station with a name that is already there. Never null; at most MAX stations.
     */
    static List<Station> parse(String text) {
        List<Station> out = new ArrayList<>();
        if (text == null) return out;
        for (String line : text.split("\n")) {
            String[] f = line.split("\\|", 3);
            if (f.length < 2) continue;
            String name = cleanName(f[0]), url = cleanUrl(f[1]), logo = f.length > 2 ? cleanLogo(f[2]) : "";
            if (name.isEmpty() || url.isEmpty() || indexOf(out, name) >= 0) continue;
            out.add(new Station(name, url, logo));
            if (out.size() >= MAX) break;
        }
        return out;
    }

    static String serialize(List<Station> list) {
        StringBuilder sb = new StringBuilder();
        for (Station s : list) sb.append(sb.length() > 0 ? "\n" : "").append(s.name).append(" | ").append(s.url).append(s.logo.isEmpty() ? "" : " | " + s.logo);
        return sb.toString();
    }

    /** The place of the station with this name (ignoring case), or -1. */
    static int indexOf(List<Station> list, String name) {
        String n = name == null ? "" : name.trim();
        for (int i = 0; i < list.size(); i++) if (list.get(i).name.equalsIgnoreCase(n)) return i;
        return -1;
    }

    /**
     * Adds a station, or replaces the one at index (index -1 adds at the end). Returns the new list, or null when the
     * name or address is not usable (a logo address that is not usable is simply left out), the name is already used by another station, or the list is full.
     */
    static List<Station> save(List<Station> list, int index, String name, String url, String logo) {
        String n = cleanName(name), u = cleanUrl(url), lg = cleanLogo(logo);
        if (n.isEmpty() || u.isEmpty()) return null;
        int same = indexOf(list, n);
        if (same >= 0 && same != index) return null;
        List<Station> out = new ArrayList<>(list);
        if (index >= 0 && index < out.size()) out.set(index, new Station(n, u, lg));
        else if (out.size() >= MAX) return null;
        else out.add(new Station(n, u, lg));
        return out;
    }

    static List<Station> remove(List<Station> list, int index) {
        List<Station> out = new ArrayList<>(list);
        if (index >= 0 && index < out.size()) out.remove(index);
        return out;
    }

    /** Moves the station at index one place up (delta -1) or down (+1); the list is returned as it was at the ends. */
    static List<Station> move(List<Station> list, int index, int delta) {
        List<Station> out = new ArrayList<>(list);
        int to = index + delta;
        if (index < 0 || index >= out.size() || to < 0 || to >= out.size()) return out;
        Station s = out.remove(index);
        out.add(to, s);
        return out;
    }

    /** Takes the station at from out and puts it where to is (the others shift); the list as it was when either place is outside it. */
    static List<Station> moveTo(List<Station> list, int from, int to) {
        List<Station> out = new ArrayList<>(list);
        if (from < 0 || from >= out.size() || to < 0 || to >= out.size() || from == to) return out;
        out.add(to, out.remove(from));
        return out;
    }

    /** Adds the stations of a pasted list to the end of this one; names already there are skipped. */
    static List<Station> addAll(List<Station> list, String pasted) {
        List<Station> out = new ArrayList<>(list);
        for (Station s : parse(pasted)) {
            if (out.size() >= MAX) break;
            if (indexOf(out, s.name) < 0) out.add(s);
        }
        return out;
    }

    /** The list with the station of that name given this logo, but only while it still has none; same list when nothing changes. */
    static List<Station> withLogo(List<Station> list, String name, String logo) {
        int i = indexOf(list, name);
        String clean = cleanLogo(logo);
        if (i < 0 || clean.isEmpty() || !list.get(i).logo.isEmpty()) return list;
        List<Station> out = new ArrayList<>(list);
        Station o = list.get(i);
        out.set(i, new Station(o.name, o.url, clean));
        return out;
    }

    /** The list with Zayan FM added at the end, unless a station of that name or address is already there or the list is full. Same list when nothing changes. */
    static List<Station> withZayan(List<Station> list) {
        if (list.size() >= MAX) return list;
        for (Station st : list) if (st.name.equalsIgnoreCase("Zayan FM") || st.url.equals(ZAYAN_URL)) return list;
        List<Station> out = new ArrayList<>(list);
        out.add(new Station("Zayan FM", ZAYAN_URL));
        return out;
    }

    /** The list with Y2K Rewind added at the end, unless a station of that name or address is already there or the list is full. Same list when nothing changes. */
    static List<Station> withY2k(List<Station> list) {
        if (list.size() >= MAX) return list;
        for (Station st : list) if (st.name.equalsIgnoreCase("Y2K Rewind") || st.url.equals(Y2K_URL)) return list;
        List<Station> out = new ArrayList<>(list);
        out.add(new Station("Y2K Rewind", Y2K_URL));
        return out;
    }

    /** The list with Hitz FM added at the end, unless a station of that name or address is already there or the list is full. Same list when nothing changes. */
    static List<Station> withHitz(List<Station> list) {
        if (list.size() >= MAX) return list;
        for (Station st : list) if (st.name.equalsIgnoreCase("Hitz FM") || st.url.equals(HITZ_URL)) return list;
        List<Station> out = new ArrayList<>(list);
        out.add(new Station("Hitz FM", HITZ_URL));
        return out;
    }
}

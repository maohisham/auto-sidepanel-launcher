package com.glass.headunit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Matching a station name to the stations of the public radio directory, and ordering the answers. Pure. */
final class RadioPick {

    private RadioPick() { }

    /** One station as the directory describes it. */
    static final class Cand {
        final String name, url, logo, codec, country, homepage;
        final int bitrate;
        final boolean hls, ok;

        Cand(String name, String url, String logo, String codec, String country, int bitrate, boolean hls, boolean ok) {
            this(name, url, logo, codec, country, bitrate, hls, ok, "");
        }

        Cand(String name, String url, String logo, String codec, String country, int bitrate, boolean hls, boolean ok, String homepage) {
            this.homepage = homepage == null ? "" : homepage;
            this.name = name == null ? "" : name;
            this.url = url == null ? "" : url;
            this.logo = logo == null ? "" : logo;
            this.codec = codec == null ? "" : codec;
            this.country = country == null ? "" : country;
            this.bitrate = bitrate;
            this.hls = hls;
            this.ok = ok;
        }

        /** The line under the name in a list: country, bit rate, format. */
        String describe() {
            StringBuilder sb = new StringBuilder(country.isEmpty() ? "" : country);
            if (bitrate > 0) sb.append(sb.length() > 0 ? " · " : "").append(bitrate).append(" kbps");
            String fmt = hls ? "HLS" : codec;
            if (!fmt.isEmpty()) sb.append(sb.length() > 0 ? " · " : "").append(fmt);
            return sb.toString();
        }
    }

    /** Words that say little about which station it is. */
    private static final Set<String> NOISE = new HashSet<>(Arrays.asList("fm", "radio", "malaysia", "my", "the", "online", "live", "stream"));

    /** Lower-case words and numbers of a name; every other character separates them. */
    static List<String> tokens(String s) {
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        for (String t : s.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) if (!t.isEmpty()) out.add(t);
        return out;
    }

    private static List<String> significant(List<String> tokens) {
        List<String> out = new ArrayList<>();
        for (String t : tokens) if (!NOISE.contains(t)) out.add(t);
        return out.isEmpty() ? tokens : out;
    }

    /**
     * How well a directory name fits what was asked for: 100 for the same words, 90 when it only adds filler words
     * ("Hitz FM (Malaysia)"), down to 50 as it adds more of its own, and 0 when a word asked for is missing.
     */
    static int score(String query, String candidate) {
        List<String> q = tokens(query), c = tokens(candidate);
        if (q.isEmpty() || c.isEmpty()) return 0;
        if (q.equals(c)) return 100;
        List<String> qs = significant(q), cs = significant(c);
        if (!new HashSet<>(c).containsAll(qs)) return 0;
        int extra = 0;
        for (String t : cs) if (!qs.contains(t)) extra++;
        return extra == 0 ? 90 : Math.max(50, 80 - extra * 5);
    }

    /** The directory's answers that fit the name at least minScore, best first: closer name, then Malaysian, working, higher bit rate. Each stream once. */
    static List<Cand> rank(final String query, List<Cand> cands, int minScore) {
        final List<Cand> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (cands != null) {
            for (Cand c : cands) {
                if (c.url.isEmpty() || score(query, c.name) < minScore) continue;
                if (seen.add(c.url.toLowerCase(Locale.ROOT))) out.add(c);
            }
        }
        Collections.sort(out, (a, b) -> {
            int s = Integer.compare(score(query, b.name), score(query, a.name));
            if (s != 0) return s;
            int my = Boolean.compare("MY".equalsIgnoreCase(b.country), "MY".equalsIgnoreCase(a.country));
            if (my != 0) return my;
            int ok = Boolean.compare(b.ok, a.ok);
            if (ok != 0) return ok;
            return Integer.compare(b.bitrate, a.bitrate);
        });
        return out;
    }

    /** Logos to choose from for a station name: answers that have a picture and fit the name at least a little, best first, each picture once, at most max. */
    static List<Cand> logos(String query, List<Cand> cands, int max) {
        List<Cand> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        List<Cand> ranked = rank(query, cands, 40);
        for (Cand c : ranked) {
            if (c.logo.isEmpty() || !seen.add(c.logo.toLowerCase(Locale.ROOT))) continue;
            out.add(c);
            if (out.size() >= max) return out;
        }
        // no picture in the directory: use the icon of the station's own website
        for (Cand c : ranked) {
            String icon = siteIcon(c.homepage);
            if (c.logo.isEmpty() && !icon.isEmpty() && seen.add(icon)) {
                out.add(new Cand(c.name, c.url, icon, c.codec, c.country, c.bitrate, c.hls, c.ok, c.homepage));
                if (out.size() >= max) break;
            }
        }
        return out;
    }

    /** The address of a 128 px icon for a website (from a public icon service), or "" when the address is not a usable web address. */
    static String siteIcon(String homepage) {
        if (homepage == null) return "";
        try {
            String h = new java.net.URI(homepage.trim()).getHost();
            if (h == null || h.indexOf('.') < 0) return "";
            return "https://www.google.com/s2/favicons?sz=128&domain=" + h.toLowerCase(Locale.ROOT);
        } catch (java.net.URISyntaxException e) {
            return "";
        }
    }

    /** The answer to use for a name, or null when nothing fits well enough (score 60). */
    static Cand best(String query, List<Cand> cands) {
        List<Cand> r = rank(query, cands, 60);
        return r.isEmpty() ? null : r.get(0);
    }
}

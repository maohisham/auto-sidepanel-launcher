package com.glass.headunit;

/** The song text of a radio stream: split "Artist - Title" (ICY sends one line), and join an artist and a title for one line. Pure. */
final class StreamText {

    private StreamText() { }

    /** {artist, title} from one line. "Artist - Title" (a hyphen or dash with spaces) is split at the first one; any other line is the title alone. */
    static String[] split(String line) {
        String s = line == null ? "" : line.trim();
        int at = -1, len = 0;
        for (String sep : new String[]{" - ", " – ", " — "}) {
            int i = s.indexOf(sep);
            if (i > 0 && (at < 0 || i < at)) { at = i; len = sep.length(); }
        }
        if (at < 0 || at + len >= s.length()) return new String[]{"", s};
        return new String[]{s.substring(0, at).trim(), s.substring(at + len).trim()};
    }

    /** One line for the player: "Artist - Title" when both are there and different, else whichever there is. */
    static String line(String artist, String title) {
        String a = artist == null ? "" : artist.trim(), t = title == null ? "" : title.trim();
        if (a.isEmpty()) return t;
        if (t.isEmpty() || a.equalsIgnoreCase(t) || t.toLowerCase(java.util.Locale.ROOT).contains(a.toLowerCase(java.util.Locale.ROOT))) return t.isEmpty() ? a : t;
        return a + " - " + t;
    }

    /**
     * The song text from the fields a stream can fill (artist, title, subtitle, description; empty or the station's own name
     * left out): artist and title first, and the other fields only when those say nothing. Returns {artist, title}.
     */
    static String[] fromFields(String station, String artist, String title, String subtitle, String description) {
        String s = station == null ? "" : station.trim();
        String a = clean(artist, s), t = clean(title, s);
        if (a.isEmpty() && t.isEmpty()) {
            t = clean(subtitle, s);
            if (t.isEmpty()) t = clean(description, s);
        }
        if (a.isEmpty()) return split(t);   // ICY: the whole text in one field
        return new String[]{a, t};
    }

    private static String clean(String v, String station) {
        String x = v == null ? "" : v.trim();
        return x.equalsIgnoreCase(station) ? "" : x;
    }
}

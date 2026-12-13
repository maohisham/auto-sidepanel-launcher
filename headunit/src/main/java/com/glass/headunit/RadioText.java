package com.glass.headunit;

/** What the radio view writes: the station's name large, and under it what the station is playing. Pure. */
final class RadioText {

    private RadioText() { }

    /**
     * {name, info}. With a station known, the name is the station, and the info is the title (the RDS song text) and the
     * artist on its own line, left out when the title is only the station again. Without one, the title is the name
     * and the artist is the info, as before. Never null.
     */
    static String[] lines(String station, String title, String artist) {
        String s = station == null ? "" : station.trim(), t = title == null ? "" : title.trim(), a = artist == null ? "" : artist.trim();
        if (s.isEmpty()) return new String[]{t, a};
        StringBuilder info = new StringBuilder();
        if (!t.isEmpty() && !t.equalsIgnoreCase(s)) info.append(t);
        if (!a.isEmpty() && !a.equalsIgnoreCase(s) && !a.equalsIgnoreCase(t)) info.append(info.length() > 0 ? "\n" : "").append(a);
        return new String[]{s, info.toString()};
    }

    /** The built-in radio's one line under the name: "Artist - Title" (or whichever the stream sent). Empty when it is only the station again. */
    static String oneLine(String station, String title, String artist) {
        String s = station == null ? "" : station.trim();
        String t = title == null ? "" : title.trim(), a = artist == null ? "" : artist.trim();
        if (t.equalsIgnoreCase(s)) t = "";
        if (a.equalsIgnoreCase(s)) a = "";
        return StreamText.line(a, t);
    }
}

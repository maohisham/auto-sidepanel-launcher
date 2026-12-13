package com.glass.headunit;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The song text from the raw metadata entries of a stream, as their text (Media3 prints each entry: an ICY line, or an ID3
 * text frame "TIT2: description=null: values=[Song]"). Read from the text so it needs no other class. Pure.
 */
final class StreamMeta {

    private StreamMeta() { }

    private static final Pattern ICY = Pattern.compile("^ICY: title=\"(.*?)\", url=.*$", Pattern.DOTALL);
    private static final Pattern FRAME = Pattern.compile("^([A-Z0-9]{3,4}): description=(.*?): values=\\[(.*)\\]$", Pattern.DOTALL);
    private static final java.util.Set<String> TITLE_NAMES = new java.util.HashSet<>(java.util.Arrays.asList(
            "title", "song", "songtitle", "song title", "streamtitle", "track", "tracktitle", "trackname", "name"));

    /** {artist, title} from the entries of one metadata block; both empty when there is nothing usable. */
    static String[] parse(List<String> entries, String station) {
        String artist = "", title = "", title3 = "", txxx = "", icy = "";
        for (String e : entries) {
            if (e == null) continue;
            Matcher m = ICY.matcher(e.trim());
            if (m.matches()) { String t = m.group(1).trim(); if (!t.isEmpty() && !t.equals("null")) icy = t; continue; }
            m = FRAME.matcher(e.trim());
            if (!m.matches()) continue;
            String id = m.group(1), desc = m.group(2).trim().toLowerCase(Locale.ROOT), v = m.group(3).trim();
            if (v.isEmpty()) continue;
            switch (id) {
                case "TPE1": case "TP1": if (artist.isEmpty()) artist = v; break;
                case "TIT2": case "TT2": if (title.isEmpty()) title = v; break;
                case "TIT3": case "TT3": if (title3.isEmpty()) title3 = v; break;
                case "TXXX": case "TXX": if (txxx.isEmpty() && TITLE_NAMES.contains(desc)) txxx = v; break;
                default: break;
            }
        }
        if (title.isEmpty()) title = !txxx.isEmpty() ? txxx : title3;
        if (artist.isEmpty() && title.isEmpty() && !icy.isEmpty()) return StreamText.split(icy);   // ICY: "Artist - Title" in one
        return StreamText.fromFields(station, artist, title, "", "");
    }
}

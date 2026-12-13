package com.glass.headunit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The stations offered in one go (Malaysian ones first, a few from abroad), looked up by name (they are the favourites in Mau's Music Assistant). Pure. */
final class RadioSuggest {

    private RadioSuggest() { }

    static final List<String> NAMES = Arrays.asList("BFM 89.9", "ERA FM", "FLY FM", "Hitz FM", "Hot FM", "Kool 101", "Mix FM",
            "Nasional FM", "Sinar FM", "Smooth R&B", "The Beat", "Today's R&B", "Traxx FM", "Zayan FM",
            "IKIM FM", "Lite FM", "Totally Radio 00s", "Capital FM UK", "Heart UK");

    /** The directory's own id for a station, taken from his Home Assistant radio page, or null: the exact station, no name guessing. */
    static String directoryId(String name) {
        if (name == null) return null;
        switch (name.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "ikim fm": return "7297d926-c866-4fb3-87eb-11703ae8d108";
            case "mix fm": return "f06d626d-da8a-49e6-a29e-94f534319c81";
            case "traxx fm": return "86486fe1-ce06-41ed-bc32-3667ef351ce9";
            case "capital fm uk": return "57a76f0a-8f41-419e-9001-ecdbb19886e0";
            case "heart uk": return "5d1e38ab-b0f0-4292-b486-8fe76cbc39b2";
            default: return null;
        }
    }

    /** What to ask the directory for, in order: the name itself, then spellings the directory is likelier to use. */
    static List<String> queries(String name) {
        List<String> out = new ArrayList<>();
        out.add(name);
        if ("Capital FM UK".equalsIgnoreCase(name)) { out.add("Capital UK"); out.add("Capital FM London"); }
        else if ("Totally Radio 00s".equalsIgnoreCase(name)) { out.add("Totally Radio 00's"); out.add("Totally Radio 2000s"); }
        else if ("Lite FM".equalsIgnoreCase(name)) out.add("LITE FM Malaysia");
        return out;
    }

    /** The suggested names that are not in the list yet (a name counts as there whatever its letter case). */
    static List<String> missing(List<RadioStations.Station> list) {
        List<String> out = new ArrayList<>();
        for (String n : NAMES) if (RadioStations.indexOf(list, n) < 0) out.add(n);
        return out;
    }
}

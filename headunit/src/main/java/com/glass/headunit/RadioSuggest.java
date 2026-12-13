package com.glass.headunit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The Malaysian stations offered in one go, looked up by name (they are the favourites in Mau's Music Assistant). Pure. */
final class RadioSuggest {

    private RadioSuggest() { }

    static final List<String> NAMES = Arrays.asList("BFM 89.9", "ERA FM", "FLY FM", "Hitz FM", "Hot FM", "Kool 101", "Mix FM",
            "Nasional FM", "Sinar FM", "Smooth R&B", "The Beat", "Today's R&B", "Traxx FM", "Zayan FM");

    /** The suggested names that are not in the list yet (a name counts as there whatever its letter case). */
    static List<String> missing(List<RadioStations.Station> list) {
        List<String> out = new ArrayList<>();
        for (String n : NAMES) if (RadioStations.indexOf(list, n) < 0) out.add(n);
        return out;
    }
}

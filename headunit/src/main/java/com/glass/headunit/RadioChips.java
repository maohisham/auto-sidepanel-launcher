package com.glass.headunit;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Which stations show as chips under the radio picture: the pinned ones first, then the ones played recently. Pure. */
final class RadioChips {

    private RadioChips() { }

    /**
     * Pinned stations of that radio app in the order they were pinned, then recently played stations of that app (newest
     * first, as the history gives them), each station once, at most max. Never null.
     */
    static List<Pin> pick(List<Pin> pins, List<History.Entry> recent, String radioPkg, int max) {
        List<Pin> out = new ArrayList<>();
        if (radioPkg == null) return out;
        Set<String> seen = new HashSet<>();
        if (pins != null) {
            for (Pin p : pins) {
                if (out.size() >= max) return out;
                if (Pin.STATION.equals(p.kind) && radioPkg.equals(p.pkg) && p.name != null && !p.name.isEmpty() && seen.add(p.name.trim().toLowerCase(Locale.ROOT))) out.add(p);
            }
        }
        if (recent != null) {
            for (History.Entry e : recent) {
                if (out.size() >= max) break;
                if (!radioPkg.equals(e.pkg) || e.title == null || e.title.trim().isEmpty() || !seen.add(e.title.trim().toLowerCase(Locale.ROOT))) continue;
                Pin p = new Pin();
                p.pkg = radioPkg;
                p.kind = Pin.STATION;
                p.name = e.title.trim();
                out.add(p);
            }
        }
        return out;
    }

    /**
     * The chips for the built-in radio: the first max stations of the user's own list in their order. A playing station
     * further down takes the last chip, so the one that plays always shows. Never null.
     */
    static List<Pin> fromList(List<RadioStations.Station> list, String playing, String pkg, int max) {
        List<Pin> out = new ArrayList<>();
        if (list == null || pkg == null || max <= 0) return out;
        int playingAt = playing == null ? -1 : RadioStations.indexOf(list, playing);
        for (int i = 0; i < list.size() && out.size() < max; i++) out.add(pin(list.get(i).name, pkg));
        if (playingAt >= max) out.set(max - 1, pin(list.get(playingAt).name, pkg));
        return out;
    }

    private static Pin pin(String name, String pkg) {
        Pin p = new Pin();
        p.pkg = pkg;
        p.kind = Pin.STATION;
        p.name = name;
        return p;
    }
}

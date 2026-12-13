package com.glass.headunit;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** How big the radio's station tiles are and how many fit in a row; the user's choice or the automatic fit. Pure. */
final class RadioGridLook {

    static final String AUTO = "auto", SMALL = "small", MEDIUM = "medium", LARGE = "large";
    static final String[] SIZES = {SMALL, MEDIUM, LARGE};

    final int pictureDp, nameSp, minHeightDp, marginDp, columns;
    final boolean names;

    private RadioGridLook(int pictureDp, int nameSp, int minHeightDp, int marginDp, int columns, boolean names) {
        this.pictureDp = pictureDp; this.nameSp = nameSp; this.minHeightDp = minHeightDp; this.marginDp = marginDp;
        this.columns = columns; this.names = names;
    }

    static String clean(String size) {
        if (size != null) for (String z : SIZES) if (z.equals(size)) return z;
        return AUTO;
    }

    /** The look for a panel width: "auto" is what the grid always was; the others are fixed sizes. */
    static RadioGridLook resolve(String size, int widthDp, boolean hero, boolean showNames) {
        size = clean(size);
        int pic, sp, min, pitch, margin;
        if (AUTO.equals(size)) {
            boolean dense = RadioGridFit.dense(widthDp);
            pic = dense ? 40 : 56; sp = dense ? 12 : 15; min = dense ? 74 : 116; margin = dense ? 3 : 4;
            pitch = 0;
        } else if (SMALL.equals(size)) { pic = 36; sp = 12; min = 66; pitch = 92; margin = 3; }
        else if (MEDIUM.equals(size)) { pic = 48; sp = 13; min = 90; pitch = 118; margin = 4; }
        else { pic = 64; sp = 16; min = 124; pitch = 160; margin = 5; }
        if (!showNames) {
            min = pic + 18;
            if (pitch > 0) pitch = pitch * 4 / 5;
        }
        int cols;
        if (AUTO.equals(size)) cols = RadioGridFit.columns(widthDp, hero);
        else cols = Math.max(2, Math.min(8, (widthDp - (hero ? RadioGridFit.HERO_SPACE_DP : 0) - 24) / pitch));
        return new RadioGridLook(pic, sp, min, margin, cols, showNames);
    }

    /** One step up (+1) or down (-1) the sizes; from auto, down goes to small and up to large. */
    static String step(String size, int delta) {
        size = clean(size);
        if (AUTO.equals(size)) return delta < 0 ? SMALL : LARGE;
        int i = 0;
        for (int k = 0; k < SIZES.length; k++) if (SIZES[k].equals(size)) i = k;
        return SIZES[Math.max(0, Math.min(SIZES.length - 1, i + delta))];
    }

    static String label(String size) {
        size = clean(size);
        return Character.toUpperCase(size.charAt(0)) + size.substring(1);
    }

    /** The stations kept off the Music tab, saved as lower-case names one per line. */
    static Set<String> parseHidden(String text) {
        Set<String> out = new HashSet<>();
        if (text != null) for (String l : text.split("\n")) { String t = l.trim().toLowerCase(java.util.Locale.ROOT); if (!t.isEmpty()) out.add(t); }
        return out;
    }

    static String joinHidden(Set<String> names) {
        java.util.List<String> sorted = new java.util.ArrayList<>(names);
        java.util.Collections.sort(sorted);
        return String.join("\n", sorted);
    }

    static boolean isHidden(Set<String> hidden, String stationName) {
        return stationName != null && hidden.contains(stationName.trim().toLowerCase(java.util.Locale.ROOT));
    }

    /** The hidden set with one station switched on (shown) or off. */
    static Set<String> withShown(Set<String> hidden, String stationName, boolean shown) {
        Set<String> out = new HashSet<>(hidden);
        String k = stationName.trim().toLowerCase(java.util.Locale.ROOT);
        if (shown) out.remove(k); else out.add(k);
        return out;
    }
}

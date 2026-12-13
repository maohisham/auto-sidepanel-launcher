package com.glass.headunit;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** What a station without a picture looks like: its initials and a colour that stays the same for that name. Pure. */
final class StationLook {

    private StationLook() { }

    /** Two letters for the name: the first letters of its first two words ("Mix FM" gives MF), or the first two letters of a single word. Numbers are left out when there is a word as well. */
    static String initials(String name) {
        List<String> words = new ArrayList<>();
        if (name != null) for (String w : name.trim().split("\\s+")) if (!w.isEmpty()) words.add(w);
        List<String> named = new ArrayList<>();
        for (String w : words) if (!Character.isDigit(w.charAt(0))) named.add(w);
        if (!named.isEmpty()) words = named;
        if (words.isEmpty()) return "?";
        String out;
        if (words.size() >= 2) out = first(words.get(0), 1) + first(words.get(1), 1);
        else out = first(words.get(0), 2);
        return out.isEmpty() ? "?" : out.toUpperCase(Locale.ROOT);
    }

    /** The first n letters or digits of a word. */
    private static String first(String w, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < w.length() && sb.length() < n; i++) if (Character.isLetterOrDigit(w.charAt(i))) sb.append(w.charAt(i));
        return sb.toString();
    }

    /** A hue from 0 to 359, the same every time for the same name (letter case does not matter). */
    static int hue(String name) {
        String n = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        int h = 7;
        for (int i = 0; i < n.length(); i++) h = h * 31 + n.charAt(i);
        return Math.abs(h % 360);
    }
}

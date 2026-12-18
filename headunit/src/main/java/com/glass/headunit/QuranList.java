package com.glass.headunit;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/** Pure helpers for the Quran player: favourites and queues kept as "18,36,67", surah order, and the audio address. */
final class QuranList {

    /** mp3quran.net's Mishary Alafasy folder; one full-surah file per surah, named by its number to three digits. */
    static final String DEFAULT_BASE = "https://server8.mp3quran.net/afs/";

    private QuranList() { }

    /** The valid surah numbers in a saved text, sorted, without repeats; bad pieces are ignored. */
    static List<Integer> parse(String csv) {
        TreeSet<Integer> set = new TreeSet<>();
        if (csv != null) {
            for (String p : csv.split(",")) {
                try { int n = Integer.parseInt(p.trim()); if (Surahs.valid(n)) set.add(n); } catch (NumberFormatException ignored) { }
            }
        }
        return new ArrayList<>(set);
    }

    static String format(Collection<Integer> nums) {
        StringBuilder sb = new StringBuilder();
        for (int n : new TreeSet<>(nums)) { if (!Surahs.valid(n)) continue; if (sb.length() > 0) sb.append(','); sb.append(n); }
        return sb.toString();
    }

    /** The saved text with surah n added when it was missing, removed when it was there. */
    static String toggle(String csv, int n) {
        TreeSet<Integer> set = new TreeSet<>(parse(csv));
        if (!Surahs.valid(n)) return format(set);
        if (!set.remove(n)) set.add(n);
        return format(set);
    }

    static boolean contains(String csv, int n) { return parse(csv).contains(n); }

    /** The play order for a selection: surah order. */
    static int[] order(Collection<Integer> picked) {
        TreeSet<Integer> set = new TreeSet<>();
        for (int n : picked) if (Surahs.valid(n)) set.add(n);
        int[] out = new int[set.size()];
        int i = 0;
        for (int n : set) out[i++] = n;
        return out;
    }

    /** The audio address of surah n under base (a folder address ending in a slash is added when missing). */
    static String url(String base, int n) {
        String b = base == null || base.trim().isEmpty() ? DEFAULT_BASE : base.trim();
        if (!b.endsWith("/")) b += "/";
        return b + String.format(Locale.US, "%03d.mp3", n);
    }

    /** "12:40" or "1:02:05" for a position in milliseconds. */
    static String clock(long ms) {
        long s = Math.max(0, ms) / 1000;
        return s >= 3600 ? String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }
}

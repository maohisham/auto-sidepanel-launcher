package com.glass.headunit;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tajwid colours for an ayah. The text comes from alquran.cloud's "quran-tajweed" edition, where each rule is marked as
 * "[h:11[ٱ]" (a code letter, an id, then the letters it covers). This is the same source, the same colours and the same
 * Bismillah rule as the owner's Home Assistant Quran pages (shc-tajwid.js). Pure.
 */
final class TajwidMarkup {

    /** The plain text and the coloured stretches in it: marks holds start, end (exclusive) and code letter, three numbers per stretch. */
    static final class Parsed {
        final String text;
        final int[] marks;
        Parsed(String text, int[] marks) { this.text = text; this.marks = marks; }
    }

    private static final Pattern TAG = Pattern.compile("\\[([a-z])(?::\\d+)?\\[([^\\]]*)\\]");

    private TajwidMarkup() { }

    static Parsed parse(String raw) {
        String s = raw == null ? "" : raw;
        StringBuilder out = new StringBuilder();
        int[] marks = new int[0];
        int n = 0, last = 0;
        Matcher m = TAG.matcher(s);
        while (m.find()) {
            out.append(s, last, m.start());
            if (n * 3 + 3 > marks.length) marks = java.util.Arrays.copyOf(marks, Math.max(12, marks.length * 2));
            int from = out.length();
            out.append(m.group(2));
            marks[n * 3] = from;
            marks[n * 3 + 1] = out.length();
            marks[n * 3 + 2] = m.group(1).charAt(0);
            n++;
            last = m.end();
        }
        out.append(s, last, s.length());
        return new Parsed(out.toString(), java.util.Arrays.copyOf(marks, n * 3));
    }

    /** Words by spaces; a stretch that is only a pause mark or ornament (the Home Assistant text spaces them out) is not a word. */
    static int words(String s) {
        int n = 0;
        boolean in = false, real = false;
        for (int i = 0; i <= s.length(); i++) {
            boolean sp = i == s.length() || Character.isWhitespace(s.charAt(i));
            if (sp) {
                if (in && real) n++;
                in = false;
                real = false;
            } else {
                in = true;
                if (!isMark(s.charAt(i))) real = true;
            }
        }
        return n;
    }

    private static boolean isMark(char c) { return (c >= '\u06D6' && c <= '\u06DC') || c == '\u06DE' || c == '\u06E9' || c == '\u200C' || c == '\u200D'; }

    /** Drops the first four words (the Bismillah the service puts on ayah 1) without cutting a tag in two. */
    static String stripBismillah(String raw) {
        String s = raw == null ? "" : raw;
        boolean[] inTag = new boolean[s.length()];
        Matcher m = TAG.matcher(s);
        while (m.find()) for (int i = m.start(); i < m.end(); i++) inTag[i] = true;
        int spaces = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == ' ' && !inTag[i] && ++spaces == 4) return s.substring(i + 1);
        return s;
    }

    /**
     * The tajwid version of one ayah, or null when it does not match the plain Arabic word for word (then the plain Arabic
     * is shown). Ayah 1 of every surah but Al-Fatihah and At-Tawbah may carry the Bismillah: that is dropped, as in Home Assistant.
     */
    static Parsed fit(String raw, int surah, int ayah, String plainArabic) {
        if (raw == null || plainArabic == null) return null;
        int want = words(plainArabic);
        Parsed p = parse(raw);
        if (words(p.text) == want) return p;
        if (ayah == 1 && surah != 1 && surah != 9) {
            Parsed q = parse(stripBismillah(raw));
            if (words(q.text) == want) return q;
        }
        return null;
    }

    /** ayah number to marked text from alquran.cloud's answer for one surah. */
    static Map<Integer, String> parseSurah(String json) {
        Map<Integer, String> out = new HashMap<>();
        try {
            JSONArray a = new JSONObject(json).getJSONObject("data").getJSONArray("ayahs");
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                String t = o.optString("text", "");
                if (!t.isEmpty()) out.put(o.optInt("numberInSurah", 0), t);
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** The colour of a rule letter, as on the Home Assistant pages. */
    static int color(int code) {
        switch (code) {
            case 'h': case 's': case 'l': return 0xFF6B7A80;   // not read: hamzat wasl, silent letters, lam shamsiyyah
            case 'n': return 0xFF9ECBFF;   // madd, 2 counts
            case 'p': return 0xFF6FA0FF;   // madd, 2/4/6
            case 'm': return 0xFFA5B4FC;   // madd lazim, 6
            case 'o': return 0xFF4D7CFF;   // madd wajib, 4 to 5
            case 'q': return 0xFFFF6B6B;   // qalqalah
            case 'c': return 0xFFE879F9;   // ikhfa shafawi
            case 'f': return 0xFFC77DFF;   // ikhfa
            case 'w': return 0xFFA3E635;   // idgham shafawi
            case 'i': return 0xFF22D3EE;   // iqlab
            case 'a': return 0xFF4ADE80;   // idgham with ghunnah
            case 'u': return 0xFF86EFAC;   // idgham without ghunnah
            case 'd': case 'b': return 0xFF94A3B8;   // idgham mutajanisain, mutaqaribain
            case 'g': return 0xFFFF9A4D;   // ghunnah
            default: return 0;
        }
    }
}

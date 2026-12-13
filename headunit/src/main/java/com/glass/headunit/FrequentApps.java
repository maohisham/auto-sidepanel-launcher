package com.glass.headunit;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The apps grid's top row: the apps opened most, and most recently, from the grid. Each app keeps one number, a
 * launch score that halves every week, and when it was last bumped. The ranking is pure; the prefs part is thin.
 */
final class FrequentApps {

    static final long HALF_LIFE_MS = 7L * 24 * 3600 * 1000;
    /** Below this a stale app drops out of the row, so one launch months ago does not hang around. */
    static final double MIN_SCORE = 0.25;

    private FrequentApps() { }

    /** The score at {@code now} for a stored "score,millis" value; 0 if it is missing or broken. */
    static double score(String stored, long now) {
        if (stored == null) return 0;
        String[] p = stored.split(",");
        if (p.length != 2) return 0;
        try {
            double s = Double.parseDouble(p[0]);
            long at = Long.parseLong(p[1]);
            long age = Math.max(0, now - at);
            return s * Math.pow(0.5, (double) age / HALF_LIFE_MS);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** The stored value after one more launch at {@code now}. */
    static String bump(String stored, long now) {
        return (score(stored, now) + 1) + "," + now;
    }

    /** Up to {@code n} packages, best first, from {@code stored} (package to "score,millis"), only those installed. */
    static List<String> top(Map<String, String> stored, Collection<String> installed, long now, int n) {
        final Map<String, Double> sc = new HashMap<>();
        List<String> out = new ArrayList<>();
        for (String pkg : installed) {
            double s = score(stored.get(pkg), now);
            if (s >= MIN_SCORE) { sc.put(pkg, s); out.add(pkg); }
        }
        out.sort((a, b) -> {
            int c = Double.compare(sc.get(b), sc.get(a));
            return c != 0 ? c : a.compareTo(b);
        });
        return n >= out.size() ? out : new ArrayList<>(out.subList(0, Math.max(0, n)));
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("frequent_apps", Context.MODE_PRIVATE);
    }

    static void record(Context c, String pkg) {
        SharedPreferences sp = prefs(c);
        sp.edit().putString(pkg, bump(sp.getString(pkg, null), System.currentTimeMillis())).apply();
    }

    static List<String> top(Context c, Collection<String> installed, int n) {
        Map<String, String> m = new HashMap<>();
        for (Map.Entry<String, ?> e : prefs(c).getAll().entrySet()) {
            if (e.getValue() instanceof String) m.put(e.getKey(), (String) e.getValue());
        }
        return top(m, installed, System.currentTimeMillis(), n);
    }

    static void clear(Context c) { prefs(c).edit().clear().apply(); }
}

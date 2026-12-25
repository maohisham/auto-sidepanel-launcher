package com.glass.headunit;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Apps the driver pinned to the top of the apps grid (long-press an app). The ordering is pure; prefs are thin. */
final class PinnedApps {

    private PinnedApps() { }

    /** {package, label} pairs with the pinned ones first; each group keeps the order it came in. */
    static List<String[]> pinnedFirst(List<String[]> apps, Set<String> pinned) {
        List<String[]> out = new ArrayList<>();
        for (String[] a : apps) if (pinned.contains(a[0])) out.add(a);
        for (String[] a : apps) if (!pinned.contains(a[0])) out.add(a);
        return out;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("pinned_apps", Context.MODE_PRIVATE);
    }

    static Set<String> all(Context c) {
        return new HashSet<>(prefs(c).getStringSet("pkgs", new HashSet<String>()));
    }

    /** Pins the app, or unpins it if it was pinned. Returns true if it is pinned now. */
    static boolean toggle(Context c, String pkg) {
        Set<String> s = all(c);
        boolean now = s.add(pkg);
        if (!now) s.remove(pkg);
        prefs(c).edit().putStringSet("pkgs", s).apply();
        return now;
    }
}

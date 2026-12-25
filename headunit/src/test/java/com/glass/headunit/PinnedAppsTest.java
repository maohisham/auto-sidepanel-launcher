package com.glass.headunit;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import org.junit.Test;

public class PinnedAppsTest {
    private static List<String[]> apps() {
        return new ArrayList<>(Arrays.asList(
            new String[]{"a", "Alpha"}, new String[]{"b", "Bravo"},
            new String[]{"c", "Charlie"}, new String[]{"d", "Delta"}));
    }

    private static String pkgs(List<String[]> l) {
        StringBuilder sb = new StringBuilder();
        for (String[] a : l) sb.append(a[0]);
        return sb.toString();
    }

    @Test public void pinnedComeFirstAndKeepOrder() {
        assertEquals("cdab", pkgs(PinnedApps.pinnedFirst(apps(), new HashSet<>(Arrays.asList("d", "c")))));
    }

    @Test public void nothingPinnedKeepsOrder() {
        assertEquals("abcd", pkgs(PinnedApps.pinnedFirst(apps(), new HashSet<String>())));
    }

    @Test public void uninstalledPinsAreIgnored() {
        assertEquals("abcd", pkgs(PinnedApps.pinnedFirst(apps(), new HashSet<>(Arrays.asList("zzz")))));
    }
}

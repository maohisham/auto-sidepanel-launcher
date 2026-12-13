package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class RadioLogoSearchTest {

    private static RadioPick.Cand c(String name, String country, String logo) {
        return new RadioPick.Cand(name, "http://s/" + name + country + logo, logo, "MP3", country, 128, false, true);
    }

    private static List<RadioPick.Cand> full(String country, String prefix) {
        List<RadioPick.Cand> l = new ArrayList<>();
        for (int i = 0; i < RadioBrowser.PAGE; i++) l.add(c("Kool 101", country, i == 0 && !prefix.isEmpty() ? prefix + "/l.png" : ""));
        return l;
    }

    @Test public void malaysianLogosComeFirstAndWorldwideOnlyAfter() throws Exception {
        final List<String> asked = new ArrayList<>();
        RadioLogoSearch s = new RadioLogoSearch("Kool 101");
        RadioLogoSearch.Source src = (my, off) -> {
            asked.add((my ? "MY" : "ALL") + off);
            if (my) return java.util.Arrays.asList(c("Kool 101", "MY", "http://my/l.png"));   // short page: Malaysia is through
            return java.util.Arrays.asList(c("Kool 101", "MY", "http://my/l.png"), c("Kool 101", "US", "http://us/l.png"));
        };
        List<RadioPick.Cand> first = s.next(src, 12);
        assertEquals(1, first.size());
        assertEquals("http://my/l.png", first.get(0).logo);
        assertFalse(s.inMalaysia());
        List<RadioPick.Cand> more = s.next(src, 12);
        assertEquals(1, more.size());
        assertEquals("http://us/l.png", more.get(0).logo);   // the Malaysian one is not listed twice
        assertTrue(s.exhausted());
        assertEquals("[MY0, ALL0]", asked.toString());
    }

    @Test public void keepsReadingPagesUntilSomethingShows() throws Exception {
        RadioLogoSearch s = new RadioLogoSearch("Kool 101");
        final int[] calls = {0};
        RadioLogoSearch.Source src = (my, off) -> {
            calls[0]++;
            return calls[0] == 1 ? full("MY", "") : full("MY", "http://my/" + calls[0]);
        };
        List<RadioPick.Cand> r = s.next(src, 12);
        assertEquals(1, r.size());
        assertEquals(2, calls[0]);
        assertTrue(s.inMalaysia());
    }

    @Test public void nothingAnywhereEndsTheSearch() throws Exception {
        RadioLogoSearch s = new RadioLogoSearch("Zzz");
        RadioLogoSearch.Source src = (my, off) -> new ArrayList<>();
        assertTrue(s.next(src, 12).isEmpty());
        assertTrue(s.exhausted());
    }
}

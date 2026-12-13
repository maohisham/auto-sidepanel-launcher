package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class FrequentAppsTest {
    private static final long DAY = 24L * 3600 * 1000;
    private static final long NOW = 100 * DAY;

    @Test public void bumpStartsAtOneAndAdds() {
        String s = FrequentApps.bump(null, NOW);
        assertEquals(1.0, FrequentApps.score(s, NOW), 1e-9);
        assertEquals(2.0, FrequentApps.score(FrequentApps.bump(s, NOW), NOW), 1e-9);
    }

    @Test public void scoreHalvesEveryWeek() {
        String s = FrequentApps.bump(null, NOW);
        assertEquals(0.5, FrequentApps.score(s, NOW + 7 * DAY), 1e-9);
    }

    @Test public void brokenValuesScoreZero() {
        assertEquals(0, FrequentApps.score(null, NOW), 0);
        assertEquals(0, FrequentApps.score("x", NOW), 0);
        assertEquals(0, FrequentApps.score("a,b", NOW), 0);
    }

    @Test public void frequentBeatsRecentOnceButRecentBeatsOld() {
        Map<String, String> m = new HashMap<>();
        String often = null;
        for (int i = 0; i < 5; i++) often = FrequentApps.bump(often, NOW - i * DAY);
        m.put("often", often);
        m.put("once", FrequentApps.bump(null, NOW));
        m.put("old", FrequentApps.bump(null, NOW - 40 * DAY));
        List<String> top = FrequentApps.top(m, Arrays.asList("often", "once", "old"), NOW, 5);
        assertEquals(Arrays.asList("often", "once"), top);
    }

    @Test public void skipsUninstalledAndCapsToN() {
        Map<String, String> m = new HashMap<>();
        for (String p : new String[]{"a", "b", "c", "gone"}) m.put(p, FrequentApps.bump(null, NOW));
        m.put("a", FrequentApps.bump(m.get("a"), NOW));
        List<String> top = FrequentApps.top(m, Arrays.asList("a", "b", "c"), NOW, 2);
        assertEquals(2, top.size());
        assertEquals("a", top.get(0));
        assertTrue(!top.contains("gone"));
    }

    @Test public void noHistoryIsEmpty() {
        assertTrue(FrequentApps.top(new HashMap<>(), Arrays.asList("a"), NOW, 4).isEmpty());
    }
}

package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class RadioPickTest {

    private static RadioPick.Cand c(String name, String url, String country, int kbps, boolean ok) {
        return new RadioPick.Cand(name, url, "", "AAC", country, kbps, false, ok);
    }

    @Test
    public void sameWordsScoreHighestAndFillerWordsBarelyMatter() {
        assertEquals(100, RadioPick.score("Kool 101", "KOOL 101"));
        assertEquals(90, RadioPick.score("Hitz FM", "Hitz FM (Malaysia)"));
        assertEquals(90, RadioPick.score("Hitz", "Hitz FM"));
        assertEquals(0, RadioPick.score("Hot FM", "Hitz FM"));
        assertTrue(RadioPick.score("Hitz FM", "HITZ | Malaysia's #1 Hit Music Station - All the hitz") < 60);
        assertEquals(0, RadioPick.score("", "x"));
    }

    @Test
    public void numbersAndSymbolsAreWords() {
        assertEquals(100, RadioPick.score("BFM 89.9", "BFM 89.9"));
        assertEquals(0, RadioPick.score("BFM 89.9", "BFM 100.1"));
        assertEquals(100, RadioPick.score("Smooth R&B", "Smooth R&B"));
        assertEquals(100, RadioPick.score("Today's R&B", "Today's R&B"));
    }

    @Test
    public void aMalaysianWorkingHigherBitrateStreamComesFirst() {
        List<RadioPick.Cand> l = new ArrayList<>(Arrays.asList(
                c("Kool 101", "http://a/1", "SG", 192, true),
                c("Kool 101", "http://a/2", "MY", 64, true),
                c("Kool 101", "http://a/3", "MY", 128, true),
                c("Kool 101", "http://a/4", "MY", 320, false)));
        List<RadioPick.Cand> r = RadioPick.rank("Kool 101", l, 60);
        assertEquals("http://a/3", r.get(0).url);
        assertEquals("http://a/2", r.get(1).url);
        assertEquals("http://a/4", r.get(2).url);   // not checked OK: after the working ones
        assertEquals("http://a/1", r.get(3).url);   // abroad: last
    }

    @Test
    public void closerNamesBeatFartherOnes() {
        List<RadioPick.Cand> l = Arrays.asList(c("Hitz FM Malaysia Live Extra", "http://a/1", "MY", 128, true), c("Hitz FM", "http://a/2", "MY", 64, true));
        assertEquals("http://a/2", RadioPick.best("Hitz FM", l).url);
    }

    @Test
    public void nothingFitsMeansNull() {
        assertNull(RadioPick.best("The Beat", Arrays.asList(c("Kool 101", "http://a/1", "MY", 128, true))));
        assertNull(RadioPick.best("X", null));
    }

    @Test
    public void eachStreamAppearsOnceAndEmptyAddressesAreDropped() {
        List<RadioPick.Cand> l = Arrays.asList(c("Kool 101", "http://a/1", "MY", 128, true), c("Kool 101", "HTTP://A/1", "MY", 64, true), c("Kool 101", "", "MY", 64, true));
        assertEquals(1, RadioPick.rank("Kool 101", l, 60).size());
    }

    @Test
    public void logoChoicesNeedAPictureAndAreNotRepeated() {
        List<RadioPick.Cand> l = Arrays.asList(
                new RadioPick.Cand("Kool 101", "http://a/1", "https://l/1.png", "AAC", "MY", 128, false, true),
                new RadioPick.Cand("Kool 101", "http://a/2", "https://L/1.png", "AAC", "MY", 64, false, true),
                new RadioPick.Cand("Kool 101", "http://a/3", "", "AAC", "MY", 64, false, true),
                new RadioPick.Cand("Kool 101 Gold", "http://a/4", "https://l/2.png", "AAC", "MY", 64, false, true),
                new RadioPick.Cand("Hot FM", "http://a/5", "https://l/3.png", "AAC", "MY", 64, false, true));
        List<RadioPick.Cand> r = RadioPick.logos("Kool 101", l, 12);
        assertEquals(2, r.size());
        assertEquals("https://l/1.png", r.get(0).logo);
        assertEquals(1, RadioPick.logos("Kool 101", l, 1).size());
    }

    @Test
    public void describesACandidate() {
        assertEquals("MY · 128 kbps · AAC", c("A", "u", "MY", 128, true).describe());
        assertEquals("MY · HLS", new RadioPick.Cand("A", "u", "", "", "MY", 0, true, true).describe());
    }

    @Test
    public void suggestionsSkipWhatIsAlreadyInTheList() {
        List<RadioStations.Station> have = RadioStations.parse(RadioStations.DEFAULT_TEXT);   // Kool 101, Fly FM and Zayan FM
        List<String> m = RadioSuggest.missing(have);
        assertEquals(RadioSuggest.NAMES.size() - 3, m.size());
        assertTrue(!m.contains("Kool 101") && !m.contains("FLY FM") && m.contains("BFM 89.9"));
    }

    @Test
    public void readsTheDirectorysAnswer() throws Exception {
        String json = "[{\"name\":\"Kool 101\",\"url\":\"http://x/old\",\"url_resolved\":\"https://x/live.aac\",\"favicon\":\"https://x/l.png\",\"bitrate\":128,\"codec\":\"AAC\",\"countrycode\":\"MY\",\"hls\":0,\"lastcheckok\":1},"
                + "{\"name\":\"No address\",\"url_resolved\":\"\",\"url\":\"\"},{\"name\":\"HLS one\",\"url_resolved\":\"https://x/a.m3u8\",\"hls\":1,\"lastcheckok\":0,\"favicon\":\"junk\"}]";
        List<RadioPick.Cand> l = RadioBrowser.parse(json);
        assertEquals(2, l.size());
        assertEquals("https://x/live.aac", l.get(0).url);
        assertEquals("https://x/l.png", l.get(0).logo);
        assertEquals(128, l.get(0).bitrate);
        assertTrue(l.get(1).hls);
        assertTrue(!l.get(1).ok);
        assertEquals("", l.get(1).logo);
    }

    @Test public void siteIconIsUsedWhenTheDirectoryHasNoPicture() {
        List<RadioPick.Cand> in = java.util.Arrays.asList(
                new RadioPick.Cand("Kool 101", "http://k", "", "MP3", "MY", 128, false, true, "https://www.kool101.com/live"));
        List<RadioPick.Cand> out = RadioPick.logos("Kool 101", in, 5);
        assertEquals(1, out.size());
        assertEquals("https://www.google.com/s2/favicons?sz=128&domain=www.kool101.com", out.get(0).logo);
        assertEquals("", RadioPick.siteIcon("not a url"));
        assertEquals("", RadioPick.siteIcon(""));
    }

    @Test
    public void suggestionsIncludeTheNewFiveWithFallbackSpellings() {
        for (String n : new String[]{"IKIM FM", "Lite FM", "Totally Radio 00s", "Capital FM UK", "Heart UK"}) assertTrue(n, RadioSuggest.NAMES.contains(n));
        assertEquals("Capital FM UK", RadioSuggest.queries("Capital FM UK").get(0));
        assertTrue(RadioSuggest.queries("Capital FM UK").contains("Capital UK"));
        assertEquals(1, RadioSuggest.queries("Heart UK").size());
        for (String n : RadioSuggest.NAMES) assertEquals(n, RadioSuggest.queries(n).get(0));
    }

    @Test
    public void exactDirectoryIdsAreKnownForSomeStations() {
        assertEquals("7297d926-c866-4fb3-87eb-11703ae8d108", RadioSuggest.directoryId(" IKIM FM "));
        assertNull(RadioSuggest.directoryId("Lite FM"));
        assertNull(RadioSuggest.directoryId(null));
    }
}

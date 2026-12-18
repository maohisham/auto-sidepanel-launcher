package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class RadioStationsTest {

    private static final String KOOL = "https://stream.rcs.revma.com/3930238mtd3vv/hls.m3u8";

    @Test
    public void theDefaultListHasKoolAndFly() {
        List<RadioStations.Station> l = RadioStations.parse(RadioStations.DEFAULT_TEXT);
        assertEquals(4, l.size());
        assertEquals("Zayan FM", l.get(2).name);
        assertEquals("Y2K Rewind", l.get(3).name);
        assertEquals("Kool 101", l.get(0).name);
        assertEquals(KOOL, l.get(0).url);
        assertEquals("Fly FM", l.get(1).name);
    }

    /** Kool 101 and Fly FM only. */
    private static List<RadioStations.Station> two() { return new java.util.ArrayList<>(RadioStations.parse(RadioStations.DEFAULT_TEXT).subList(0, 2)); }

    @Test
    public void musicAssistantWrapperIsTakenOff() {
        assertEquals(KOOL, RadioStations.cleanUrl("builtin--sVgXfzEJ://radio/" + KOOL));
        assertEquals(KOOL, RadioStations.cleanUrl("  " + KOOL + " \n"));
    }

    @Test
    public void onlyHttpAndHttpsAddressesCount() {
        assertEquals("", RadioStations.cleanUrl("ftp://x.com/a"));
        assertEquals("", RadioStations.cleanUrl("https://"));
        assertEquals("", RadioStations.cleanUrl("https:///a"));
        assertEquals("", RadioStations.cleanUrl("not a url"));
        assertEquals("", RadioStations.cleanUrl(null));
        assertEquals("http://a.example:8000/live", RadioStations.cleanUrl("http://a.example:8000/live"));
    }

    @Test
    public void badLinesAndRepeatedNamesAreSkipped() {
        List<RadioStations.Station> l = RadioStations.parse("No bar here\n | " + KOOL + "\nA | nope\nA | " + KOOL + "\na | " + KOOL + "\n");
        assertEquals(1, l.size());
        assertEquals("A", l.get(0).name);
    }

    @Test
    public void serializeAndParseRoundTrip() {
        List<RadioStations.Station> l = two();
        assertEquals(l, RadioStations.parse(RadioStations.serialize(l)));
    }

    @Test
    public void nameKeepsToOneLineWithoutTheSeparator() {
        assertEquals("Hot FM 2", RadioStations.cleanName("  Hot | FM\n 2 "));
        assertEquals(40, RadioStations.cleanName("12345678901234567890123456789012345678901234567890").length());
    }

    @Test
    public void saveAddsReplacesAndRefusesDuplicates() {
        List<RadioStations.Station> l = two();
        List<RadioStations.Station> added = RadioStations.save(l, -1, "Hot FM", KOOL, "");
        assertEquals(3, added.size());
        assertEquals("Hot FM", added.get(2).name);
        assertNull(RadioStations.save(l, -1, "kool 101", KOOL, ""));          // already there
        assertNull(RadioStations.save(l, 1, "Kool 101", KOOL, ""));           // another station has it
        List<RadioStations.Station> same = RadioStations.save(l, 0, "Kool 101", "http://x.example/a", "");   // keeps its own name
        assertEquals("http://x.example/a", same.get(0).url);
        assertNull(RadioStations.save(l, -1, "", KOOL, ""));
        assertNull(RadioStations.save(l, -1, "X", "bad", ""));
        assertEquals(2, l.size());                                          // the old list is never changed
    }

    @Test
    public void moveStopsAtTheEnds() {
        List<RadioStations.Station> l = two();
        assertEquals("Fly FM", RadioStations.move(l, 1, -1).get(0).name);
        assertEquals(l, RadioStations.move(l, 0, -1));
        assertEquals(l, RadioStations.move(l, 1, 1));
    }

    @Test
    public void removeAndAddAll() {
        List<RadioStations.Station> l = two();
        assertEquals(1, RadioStations.remove(l, 0).size());
        assertEquals(2, RadioStations.remove(l, 9).size());
        List<RadioStations.Station> more = RadioStations.addAll(l, "Kool 101 | " + KOOL + "\nHot FM | http://h.example/s\njunk");
        assertEquals(3, more.size());
        assertTrue(RadioStations.indexOf(more, "hot fm") == 2);
    }

    @Test
    public void listIsCapped() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 60; i++) sb.append("S").append(i).append(" | http://h.example/").append(i).append("\n");
        List<RadioStations.Station> l = RadioStations.parse(sb.toString());
        assertEquals(RadioStations.MAX, l.size());
        assertNull(RadioStations.save(l, -1, "One more", KOOL, ""));
    }

    @Test
    public void aLogoAddressIsOptionalAndSurvivesTheRoundTrip() {
        List<RadioStations.Station> l = RadioStations.parse("A | http://a.example/1 | https://logo.example/a.png\nB | http://a.example/2\nC | http://a.example/3 | not a logo");
        assertEquals("https://logo.example/a.png", l.get(0).logo);
        assertEquals("", l.get(1).logo);
        assertEquals("", l.get(2).logo);
        assertEquals(l, RadioStations.parse(RadioStations.serialize(l)));
        List<RadioStations.Station> saved = RadioStations.save(l, 1, "B", "http://a.example/2", "https://logo.example/b.png");
        assertEquals("https://logo.example/b.png", saved.get(1).logo);
        assertEquals("", RadioStations.save(l, 1, "B", "http://a.example/2", "junk").get(1).logo);
    }

    @Test public void withLogoFillsOnlyAnEmptyLogo() {
        java.util.List<RadioStations.Station> l = java.util.Arrays.asList(new RadioStations.Station("A", "http://a", ""), new RadioStations.Station("B", "http://b", "http://b/l.png"));
        java.util.List<RadioStations.Station> a = RadioStations.withLogo(l, "A", "http://a/l.png");
        org.junit.Assert.assertEquals("http://a/l.png", a.get(0).logo);
        org.junit.Assert.assertSame(l, RadioStations.withLogo(l, "B", "http://x/y.png"));
        org.junit.Assert.assertSame(l, RadioStations.withLogo(l, "Z", "http://x/y.png"));
    }

    @Test public void withZayanAppendsOnceAndKeepsEdits() {
        java.util.List<RadioStations.Station> l = java.util.Arrays.asList(new RadioStations.Station("Kool 101", "http://k", "http://k/l.png"));
        java.util.List<RadioStations.Station> a = RadioStations.withZayan(l);
        org.junit.Assert.assertEquals(2, a.size());
        org.junit.Assert.assertEquals("http://k/l.png", a.get(0).logo);
        org.junit.Assert.assertEquals("Zayan FM", a.get(1).name);
        org.junit.Assert.assertSame(a, RadioStations.withZayan(a));
        org.junit.Assert.assertTrue(RadioStations.parse(RadioStations.DEFAULT_TEXT).size() == 4);
    }

    @Test public void withY2kAppendsOnceAndKeepsEdits() {
        java.util.List<RadioStations.Station> l = java.util.Arrays.asList(new RadioStations.Station("Kool 101", "http://k", "http://k/l.png"));
        java.util.List<RadioStations.Station> a = RadioStations.withY2k(l);
        org.junit.Assert.assertEquals(2, a.size());
        org.junit.Assert.assertEquals("http://k/l.png", a.get(0).logo);
        org.junit.Assert.assertEquals("Y2K Rewind", a.get(1).name);
        org.junit.Assert.assertEquals(RadioStations.Y2K_URL, a.get(1).url);
        org.junit.Assert.assertSame(a, RadioStations.withY2k(a));
        java.util.List<RadioStations.Station> renamed = java.util.Arrays.asList(new RadioStations.Station("My 2000s", RadioStations.Y2K_URL));
        org.junit.Assert.assertSame(renamed, RadioStations.withY2k(renamed));
    }

    @Test public void moveToPutsAStationWhereTheOtherWas() {
        List<RadioStations.Station> l = new java.util.ArrayList<>();
        for (String n : new String[]{"A", "B", "C", "D"}) l.add(new RadioStations.Station(n, "http://" + n));
        assertEquals("[B, C, D, A]", names(RadioStations.moveTo(l, 0, 3)));
        assertEquals("[D, A, B, C]", names(RadioStations.moveTo(l, 3, 0)));
        assertEquals("[A, B, C, D]", names(RadioStations.moveTo(l, 1, 1)));
        assertEquals("[A, B, C, D]", names(RadioStations.moveTo(l, 1, 9)));
    }

    private static String names(List<RadioStations.Station> l) {
        List<String> n = new java.util.ArrayList<>();
        for (RadioStations.Station s : l) n.add(s.name);
        return n.toString();
    }

    @Test public void withHitzAppendsOnceAndKeepsEdits() {
        java.util.List<RadioStations.Station> l = java.util.Arrays.asList(new RadioStations.Station("Kool 101", "https://a.example/x"));
        java.util.List<RadioStations.Station> a = RadioStations.withHitz(l);
        org.junit.Assert.assertEquals(2, a.size());
        org.junit.Assert.assertEquals("Hitz FM", a.get(1).name);
        org.junit.Assert.assertEquals(RadioStations.HITZ_URL, a.get(1).url);
        org.junit.Assert.assertSame(a, RadioStations.withHitz(a));
        java.util.List<RadioStations.Station> renamed = java.util.Arrays.asList(new RadioStations.Station("My Hitz", RadioStations.HITZ_URL));
        org.junit.Assert.assertSame(renamed, RadioStations.withHitz(renamed));
    }
}

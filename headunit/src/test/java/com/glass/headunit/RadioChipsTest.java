package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class RadioChipsTest {

    private static final String RADIO = "com.ilv.vradio";

    private static Pin pin(String pkg, String kind, String name) {
        Pin p = new Pin();
        p.pkg = pkg;
        p.kind = kind;
        p.name = name;
        return p;
    }

    private static History.Entry played(String pkg, String title) {
        History.Entry e = new History.Entry();
        e.pkg = pkg;
        e.title = title;
        e.artist = "";
        return e;
    }

    private static List<Pin> pins(Pin... p) { return new ArrayList<>(java.util.Arrays.asList(p)); }

    private static List<History.Entry> recent(History.Entry... e) { return new ArrayList<>(java.util.Arrays.asList(e)); }

    private static List<String> names(List<Pin> l) {
        List<String> n = new ArrayList<>();
        for (Pin p : l) n.add(p.name);
        return n;
    }

    @Test
    public void nothingPinnedOrPlayedGivesNoChips() {
        assertTrue(RadioChips.pick(pins(), recent(), RADIO, 4).isEmpty());
    }

    @Test
    public void recentStationsFillTheRowWhenNothingIsPinned() {
        List<Pin> got = RadioChips.pick(pins(), recent(played(RADIO, "Hot FM"), played(RADIO, "Fly FM")), RADIO, 4);
        assertEquals(java.util.Arrays.asList("Hot FM", "Fly FM"), names(got));
        assertEquals(Pin.STATION, got.get(0).kind);
        assertEquals(RADIO, got.get(0).pkg);
    }

    @Test
    public void pinnedStationsComeFirstThenRecentOnes() {
        List<Pin> got = RadioChips.pick(pins(pin(RADIO, Pin.STATION, "Era")), recent(played(RADIO, "Hot FM"), played(RADIO, "Fly FM")), RADIO, 4);
        assertEquals(java.util.Arrays.asList("Era", "Hot FM", "Fly FM"), names(got));
    }

    @Test
    public void aStationBothPinnedAndPlayedShowsOnce() {
        List<Pin> got = RadioChips.pick(pins(pin(RADIO, Pin.STATION, "Hot FM")), recent(played(RADIO, "hot fm"), played(RADIO, "Fly FM")), RADIO, 4);
        assertEquals(java.util.Arrays.asList("Hot FM", "Fly FM"), names(got));
    }

    @Test
    public void ignoresOtherAppsSongsAndEmptyTitles() {
        List<Pin> got = RadioChips.pick(
                pins(pin(RADIO, Pin.SONG, "A song"), pin("com.other.radio", Pin.STATION, "Elsewhere FM")),
                recent(played("com.other.radio", "Elsewhere FM"), played(RADIO, ""), played(RADIO, "Hot FM")), RADIO, 4);
        assertEquals(java.util.Arrays.asList("Hot FM"), names(got));
    }

    @Test
    public void capsAtMax() {
        List<Pin> ps = new ArrayList<>();
        for (int i = 0; i < 6; i++) ps.add(pin(RADIO, Pin.STATION, "S" + i));
        List<Pin> got = RadioChips.pick(ps, recent(played(RADIO, "Recent")), RADIO, 4);
        assertEquals(java.util.Arrays.asList("S0", "S1", "S2", "S3"), names(got));
    }

    @Test
    public void nullListsGiveNoChips() { assertTrue(RadioChips.pick(null, null, RADIO, 4).isEmpty()); }

    @Test
    public void ownRadioChipsAreTheFirstStationsOfTheList() {
        java.util.List<RadioStations.Station> l = RadioStations.parse("A | http://a.example/1\nB | http://a.example/2\nC | http://a.example/3\nD | http://a.example/4\nE | http://a.example/5");
        java.util.List<Pin> chips = RadioChips.fromList(l, "B", "me", 4);
        assertEquals(4, chips.size());
        assertEquals("A", chips.get(0).name);
        assertEquals("me", chips.get(0).pkg);
        assertEquals(Pin.STATION, chips.get(0).kind);
        assertEquals("D", chips.get(3).name);
    }

    @Test
    public void aPlayingStationFurtherDownTakesTheLastChip() {
        java.util.List<RadioStations.Station> l = RadioStations.parse("A | http://a.example/1\nB | http://a.example/2\nC | http://a.example/3\nD | http://a.example/4\nE | http://a.example/5");
        java.util.List<Pin> chips = RadioChips.fromList(l, "e", "me", 4);
        assertEquals("E", chips.get(3).name);
        assertEquals(4, chips.size());
        assertEquals(0, RadioChips.fromList(null, "x", "me", 4).size());
    }
}

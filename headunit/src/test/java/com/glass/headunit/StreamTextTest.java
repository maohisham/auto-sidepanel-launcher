package com.glass.headunit;

import static org.junit.Assert.*;
import org.junit.Test;

public class StreamTextTest {
    @Test public void icySplitsAtTheFirstSpacedDash() {
        assertArrayEquals(new String[]{"Daft Punk", "One More Time"}, StreamText.split("Daft Punk - One More Time"));
        assertArrayEquals(new String[]{"A", "B - C"}, StreamText.split("A - B - C"));
        assertArrayEquals(new String[]{"A", "B"}, StreamText.split("A – B"));
    }
    @Test public void aLineWithoutSpacedDashIsTheTitle() {
        assertArrayEquals(new String[]{"", "Jay-Z"}, StreamText.split("Jay-Z"));
        assertArrayEquals(new String[]{"", ""}, StreamText.split(null));
        assertArrayEquals(new String[]{"", "A -"}, StreamText.split("A -"));
    }
    @Test public void lineJoinsArtistAndTitle() {
        assertEquals("Artist - Song", StreamText.line("Artist", "Song"));
        assertEquals("Song", StreamText.line("", "Song"));
        assertEquals("Artist", StreamText.line("Artist", ""));
        assertEquals("Same", StreamText.line("same", "Same"));
        assertEquals("Artist - Song", StreamText.line(null, "Artist - Song"));
        assertEquals("Artist - Song", StreamText.line("Artist", "Artist - Song"));
    }
    @Test public void fieldsFromId3AreKeptApart() {
        assertArrayEquals(new String[]{"Artist", "Song"}, StreamText.fromFields("Hot FM", "Artist", "Song", "", ""));
    }
    @Test public void icyInTheTitleFieldIsSplit() {
        assertArrayEquals(new String[]{"Artist", "Song"}, StreamText.fromFields("Hot FM", "", "Artist - Song", "", ""));
    }
    @Test public void stationNameIsNotSongText() {
        assertArrayEquals(new String[]{"", ""}, StreamText.fromFields("Hot FM", "hot fm", "HOT FM", "", ""));
        assertArrayEquals(new String[]{"", "Only title"}, StreamText.fromFields("Hot FM", "Hot FM", "Only title", "", ""));
    }
    @Test public void otherFieldsOnlyWhenTheMainOnesAreEmpty() {
        assertArrayEquals(new String[]{"", "From subtitle"}, StreamText.fromFields("X", "", "", "From subtitle", "desc"));
        assertArrayEquals(new String[]{"", "desc"}, StreamText.fromFields("X", "", "", "", "desc"));
        assertArrayEquals(new String[]{"A", "T"}, StreamText.fromFields("X", "A", "T", "sub", "desc"));
    }
    @Test public void artistAloneStaysTheArtist() {
        assertArrayEquals(new String[]{"A", ""}, StreamText.fromFields("X", "A", "", "", ""));
    }
    @Test public void oneLineForTheBottomBar() {
        assertEquals("Artist - Song", RadioText.oneLine("Hot FM", "Song", "Artist"));
        assertEquals("Artist", RadioText.oneLine("Hot FM", "Hot FM", "Artist"));
        assertEquals("", RadioText.oneLine("Hot FM", "Hot FM", ""));
        assertEquals("Song", RadioText.oneLine(null, "Song", null));
    }
    @Test public void barLinesPutTheSongOnTop() {
        assertArrayEquals(new String[]{"Artist - Song", "Hot FM"}, RadioText.barLines("Hot FM", "Song", "Artist", "Radio"));
        assertArrayEquals(new String[]{"Hot FM", ""}, RadioText.barLines("Hot FM", "Hot FM", "", "Radio"));
        assertArrayEquals(new String[]{"Hot FM", ""}, RadioText.barLines("Hot FM", "", "", "Radio"));
        assertArrayEquals(new String[]{"Radio", ""}, RadioText.barLines("", "", "", "Radio"));
        assertArrayEquals(new String[]{"Song", ""}, RadioText.barLines(null, "Song", null, "Radio"));
    }
}

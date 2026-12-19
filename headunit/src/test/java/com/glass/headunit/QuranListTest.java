package com.glass.headunit;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

public class QuranListTest {

    @Test
    public void surahDataIsComplete() {
        assertEquals(114, Surahs.nameCount());
        assertEquals(114, Surahs.arabicCount());
        assertEquals(114, Surahs.ayahCount());
        assertEquals(6236, Surahs.ayahTotal());   // the Quran has 6,236 ayahs: a wrong count anywhere shows here
        assertEquals("Al-Fatihah", Surahs.name(1));
        assertEquals("An-Nas", Surahs.name(114));
        assertEquals("Al-Kahf", Surahs.name(18));
        assertEquals(286, Surahs.ayahs(2));
        assertEquals("", Surahs.name(0));
        assertEquals("", Surahs.name(115));
    }

    @Test
    public void urlPadsTheSurahNumberToThreeDigits() {
        assertEquals("https://server8.mp3quran.net/afs/001.mp3", QuranList.url("", 1));
        assertEquals("https://server8.mp3quran.net/afs/036.mp3", QuranList.url(null, 36));
        assertEquals("https://example.org/a/114.mp3", QuranList.url("https://example.org/a", 114));
    }

    @Test
    public void favouritesToggleAndStaySorted() {
        String f = QuranList.toggle("", 36);
        f = QuranList.toggle(f, 18);
        f = QuranList.toggle(f, 67);
        assertEquals("18,36,67", f);
        assertTrue(QuranList.contains(f, 36));
        f = QuranList.toggle(f, 36);
        assertEquals("18,67", f);
        assertFalse(QuranList.contains(f, 36));
    }

    @Test
    public void badPiecesAreIgnored() {
        assertEquals(Arrays.asList(1, 5), QuranList.parse("5, x,,1,200,0,5"));
        assertEquals("", QuranList.toggle("", 0));
        assertEquals("", QuranList.toggle("", 115));
        assertEquals(0, QuranList.parse(null).size());
    }

    @Test
    public void playOrderIsSurahOrderNotTapOrder() {
        assertArrayEquals(new int[]{2, 18, 36}, QuranList.order(Arrays.asList(36, 2, 18, 2, 999)));
    }

    @Test
    public void clockShowsMinutesAndHours() {
        assertEquals("0:00", QuranList.clock(-5));
        assertEquals("12:40", QuranList.clock(760_000));
        assertEquals("1:02:05", QuranList.clock(3_725_000));
    }

    @Test public void juz30IsSurah78To114InOrder() {
        int[] a = Surahs.juz30();
        assertEquals(37, a.length);
        assertEquals(78, a[0]);
        assertEquals(114, a[36]);
    }
}

package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class QuranTextTest {

    @Test public void haBaseIsTheHostOfTheWebhook() {
        assertEquals("https://ha.example.com", QuranText.haBase("https://ha.example.com/api/webhook/abc"));
        assertEquals("https://ha.example.com:8123", QuranText.haBase(" https://ha.example.com:8123/api/webhook/abc "));
        assertEquals("", QuranText.haBase("http://ha.example.com/api/webhook/abc"));
        assertEquals("", QuranText.haBase(""));
        assertEquals("", QuranText.haBase(null));
    }

    @Test public void meaningsComeByNumber() {
        String[] m = QuranText.parseMeanings("{\"surahs\":[{\"n\":1,\"mean_ms\":\"Pembukaan\"},{\"n\":2,\"mean_ms\":\"Lembu Betina\"},{\"n\":999,\"mean_ms\":\"x\"}]}");
        assertEquals("Pembukaan", m[1]);
        assertEquals("Lembu Betina", m[2]);
        assertEquals("", m[3]);
        assertEquals("", QuranText.parseMeanings("not json")[1]);
    }

    @Test public void ayahsDropTheByteOrderMark() {
        List<String[]> a = QuranText.parseAyahs("{\"ayahs\":[{\"n\":1,\"ar\":\"\uFEFFabc\",\"ms\":\"satu\"},{\"n\":2,\"ar\":\"def\",\"ms\":\"dua\"}]}");
        assertEquals(2, a.size());
        assertEquals("abc", a.get(0)[0]);
        assertEquals("dua", a.get(1)[1]);
        assertTrue(QuranText.parseAyahs("oops").isEmpty());
    }

    @Test public void startsFollowTheAyahNumberNotTheOrderOfTheAnswer() {
        long[] s = QuranText.parseStarts("[{\"ayah\":2,\"start_time\":2000,\"end_time\":3000},{\"ayah\":1,\"start_time\":0,\"end_time\":1900}]");
        assertEquals(Arrays.toString(new long[]{0, 2000}), Arrays.toString(s));
    }

    @Test public void brokenTimingsGiveNothing() {
        assertEquals(0, QuranText.parseStarts("[{\"ayah\":1,\"start_time\":500},{\"ayah\":2,\"start_time\":100}]").length);   // going back
        assertEquals(0, QuranText.parseStarts("[{\"ayah\":1,\"start_time\":0},{\"ayah\":3,\"start_time\":100}]").length);   // a gap
        assertEquals(0, QuranText.parseStarts("nope").length);
    }

    @Test public void lyricsNeedTheSameCountOfAyahsAndTimes() {
        List<String[]> a = QuranText.parseAyahs("{\"ayahs\":[{\"ar\":\"a\",\"ms\":\"A\"},{\"ar\":\"b\",\"ms\":\"B\"}]}");
        Lyrics l = QuranText.lyrics(a, new long[]{0, 5000});
        assertEquals(2, l.lines.size());
        assertEquals("B", l.sub.get(1));
        assertEquals(1, l.indexAt(6000));
        assertEquals(-1, QuranText.lyrics(a, new long[]{0, 5000}).indexAt(-1));
        assertNull(QuranText.lyrics(a, new long[]{0}));
        assertNull(QuranText.lyrics(a, new long[0]));
    }

    @Test public void textSizeStepsRunFromSmallToLarge() {
        assertEquals(1.0f, QuranText.scale(2), 0.001f);
        assertTrue(QuranText.scale(0) < 0.75f);
        assertTrue(QuranText.scale(6) > 1.55f);
        assertEquals(QuranText.scale(6), QuranText.scale(99), 0.001f);
    }

    @Test public void theBismillahIsDroppedFromAyahOneExceptInFatihahAndTawbah() {
        String ar = "بِسْمِ ٱللَّهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ الٓمٓ";
        assertEquals("الٓمٓ", QuranText.withoutBismillah(ar, 2, 1));
        assertEquals(ar, QuranText.withoutBismillah(ar, 1, 1));     // Al-Fatihah: it is ayah 1
        assertEquals(ar, QuranText.withoutBismillah(ar, 9, 1));     // At-Tawbah has none to drop
        assertEquals(ar, QuranText.withoutBismillah(ar, 2, 2));     // only ayah 1
        assertEquals("a b c d", QuranText.withoutBismillah("a b c d", 2, 1));   // four words or fewer: nothing to cut
    }
}

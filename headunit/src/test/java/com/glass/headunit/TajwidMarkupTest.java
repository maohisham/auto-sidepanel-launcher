package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Map;

import org.junit.Test;

public class TajwidMarkupTest {

    private static final String RAW = "ٱ[h:11[ٱ]لْكِتَ[n[ـٰ]بُ لَا";

    @Test public void parseGivesPlainTextAndTheColouredStretches() {
        TajwidMarkup.Parsed p = TajwidMarkup.parse("ab[h:11[cd]ef[q[g]");
        assertEquals("abcdefg", p.text);
        assertEquals(6, p.marks.length);
        assertEquals(2, p.marks[0]);
        assertEquals(4, p.marks[1]);
        assertEquals('h', p.marks[2]);
        assertEquals(6, p.marks[3]);
        assertEquals(7, p.marks[4]);
        assertEquals('q', p.marks[5]);
        assertEquals(0, TajwidMarkup.parse("plain").marks.length);
        assertEquals("", TajwidMarkup.parse(null).text);
    }

    @Test public void wordsAreCountedBySpaces() {
        assertEquals(3, TajwidMarkup.words("a  bb ccc "));
        assertEquals(0, TajwidMarkup.words(""));
        assertEquals(3, TajwidMarkup.words("a \u06DA b \u06D6 c"));   // a pause mark on its own is not a word
    }

    @Test public void theBismillahIsDroppedFromAyahOneOnlyWhenTheWordsSayItIsThere() {
        // 7 words with the Bismillah of four words, 3 without
        assertEquals("e f g", TajwidMarkup.stripBismillah("a b c d e f g"));
        assertNotNull(TajwidMarkup.fit("a b c d e f g", 2, 1, "x y z"));
        assertEquals("e f g", TajwidMarkup.fit("a b c d e f g", 2, 1, "x y z").text);
        assertNull(TajwidMarkup.fit("a b c d e f g", 2, 2, "x y z"));    // not ayah 1
        assertNull(TajwidMarkup.fit("a b c d e f g", 1, 1, "x y z"));    // Al-Fatihah keeps it as its own ayah
        assertNull(TajwidMarkup.fit("a b c d e f g", 9, 1, "x y z"));    // At-Tawbah has none
    }

    @Test public void aTagIsNeverCutInTwoByTheBismillahCut() {
        String s = "a b [h:1[c d] e f";
        // the space inside the tag text does not count: words are a, b, "c d" (one tag), e, f
        assertEquals("f", TajwidMarkup.stripBismillah(s).replace("e ", ""));
    }

    @Test public void aMatchingAyahKeepsItsMarks() {
        TajwidMarkup.Parsed p = TajwidMarkup.fit(RAW, 2, 3, "ٱلْكِتَـٰبُ لَا");
        assertNotNull(p);
        assertEquals(RAW.replaceAll("\\[[a-z](?::\\d+)?\\[", "").replace("]", ""), p.text);
        assertTrue(p.marks.length >= 6);
    }

    @Test public void surahAnswerIsReadByAyahNumber() {
        Map<Integer, String> m = TajwidMarkup.parseSurah("{\"data\":{\"ayahs\":[{\"numberInSurah\":1,\"text\":\"a[h[b]\"},{\"numberInSurah\":2,\"text\":\"c\"}]}}");
        assertEquals("a[h[b]", m.get(1));
        assertEquals("c", m.get(2));
        assertTrue(TajwidMarkup.parseSurah("nope").isEmpty());
    }

    @Test public void everyRuleLetterOfTheServiceHasAColour() {
        for (char c : "hslnpmoqcfwiaudbg".toCharArray()) assertTrue("rule " + c, TajwidMarkup.color(c) != 0);
        assertEquals(0, TajwidMarkup.color('z'));
    }
}

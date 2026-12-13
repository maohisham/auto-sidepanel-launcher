package com.glass.headunit;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class StreamMetaTest {
    @Test public void id3ArtistAndTitle() {
        String[] r = StreamMeta.parse(Arrays.asList("TPE1: description=null: values=[SUDIRMAN]", "TIT2: description=null: values=[NILAI CINTAMU]"), "Kool 101");
        assertArrayEquals(new String[]{"SUDIRMAN", "NILAI CINTAMU"}, r);
    }
    @Test public void icyLineIsSplit() {
        assertArrayEquals(new String[]{"A", "B"}, StreamMeta.parse(Arrays.asList("ICY: title=\"A - B\", url=\"null\", rawMetadata.length=\"20\""), "X"));
    }
    @Test public void titleFromTxxxWhenNoTit2() {
        String[] r = StreamMeta.parse(Arrays.asList("TPE1: description=null: values=[SUDIRMAN]", "PRIV: owner=x", "TXXX: description=title: values=[NILAI CINTAMU]"), "X");
        assertArrayEquals(new String[]{"SUDIRMAN", "NILAI CINTAMU"}, r);
    }
    @Test public void aTitleThatHoldsBoth() {
        assertArrayEquals(new String[]{"A", "B"}, StreamMeta.parse(Arrays.asList("TIT2: description=null: values=[A - B]"), "X"));
    }
    @Test public void artistAloneAndUnknownFrames() {
        assertArrayEquals(new String[]{"SUDIRMAN", ""}, StreamMeta.parse(Arrays.asList("TPE1: description=null: values=[SUDIRMAN]", "TXXX: description=foo: values=[bar]"), "X"));
        assertArrayEquals(new String[]{"", ""}, StreamMeta.parse(Arrays.asList("PRIV: owner=com.apple", "garbage", null), "X"));
        assertArrayEquals(new String[]{"", ""}, StreamMeta.parse(Arrays.asList("TIT2: description=null: values=[Kool 101]"), "Kool 101"));
    }
}

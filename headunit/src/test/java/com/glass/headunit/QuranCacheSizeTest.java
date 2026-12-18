package com.glass.headunit;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class QuranCacheSizeTest {

    @Test
    public void unknownSizeGivesTheDefault() {
        assertEquals(1000, QuranCacheSize.clean(123));
        assertEquals(1000, QuranCacheSize.clean(0));
        assertEquals(2000, QuranCacheSize.clean(2000));
    }

    @Test
    public void bytesAreBinaryMegabytes() {
        assertEquals(500L * 1024 * 1024, QuranCacheSize.bytes(500));
        assertEquals(1000L * 1024 * 1024, QuranCacheSize.bytes(7));
    }

    @Test
    public void labelsAndSizesRead() {
        assertEquals("500 MB", QuranCacheSize.label(500));
        assertEquals("2 GB", QuranCacheSize.label(2000));
        assertEquals("0 MB", QuranCacheSize.format(-5));
        assertEquals("120 MB", QuranCacheSize.format(120L * 1024 * 1024));
        assertEquals("1.5 GB", QuranCacheSize.format(1536L * 1024 * 1024));
    }
}

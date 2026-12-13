package com.glass.headunit;

import static org.junit.Assert.*;
import org.junit.Test;

public class RadioLogoSeedTest {
    @Test public void knownNamesMatchIgnoringCase() {
        assertTrue(RadioLogoSeed.forName(" y2k rewind ").startsWith("https://"));
        assertNotNull(RadioLogoSeed.forName("Zayan FM"));
    }
    @Test public void unknownAndBrokenOnesHaveNone() {
        assertNull(RadioLogoSeed.forName("Kool 101"));
        assertNull(RadioLogoSeed.forName(null));
        assertNull(RadioLogoSeed.forName("Nobody FM"));
    }
}

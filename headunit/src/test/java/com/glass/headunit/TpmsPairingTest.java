package com.glass.headunit;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class TpmsPairingTest {
    @Test public void parseAndJoinRoundTrip() {
        String[] m = TpmsPairing.parse("aa:bb:cc:dd:ee:01,,AA:BB:CC:DD:EE:03,");
        assertArrayEquals(new String[]{"AA:BB:CC:DD:EE:01", "", "AA:BB:CC:DD:EE:03", ""}, m);
        assertEquals(2, TpmsPairing.count(m));
        assertArrayEquals(m, TpmsPairing.parse(TpmsPairing.join(m)));
        assertArrayEquals(new String[]{"", "", "", ""}, TpmsPairing.parse(null));
    }

    @Test public void assigningMovesASensorOffItsOldTyre() {
        String[] m = TpmsPairing.assign(new String[]{"A", "", "", ""}, "A", 2);
        assertArrayEquals(new String[]{"", "", "A", ""}, m);
        assertEquals(2, TpmsPairing.posOf(m, "a"));
        assertEquals(-1, TpmsPairing.posOf(m, "B"));
        assertArrayEquals(new String[]{"", "", "", ""}, TpmsPairing.assign(m, "A", -1));
    }

    @Test public void shortMacIsTheLastTwoBytes() { assertEquals("12:34", TpmsPairing.shortMac("82:EA:CA:20:12:34")); }
}

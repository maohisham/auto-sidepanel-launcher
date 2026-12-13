package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RadioReconnectTest {

    @Test
    public void waitsLongerEachTimeThenGivesUp() {
        assertEquals(2_000L, RadioReconnect.delayMs(0));
        assertEquals(4_000L, RadioReconnect.delayMs(1));
        assertEquals(30_000L, RadioReconnect.delayMs(4));
        assertEquals(-1L, RadioReconnect.delayMs(5));
        assertEquals(2_000L, RadioReconnect.delayMs(-3));
    }

    @Test
    public void totalWaitIsAboutAMinute() {
        long total = 0;
        for (int i = 0; RadioReconnect.delayMs(i) >= 0; i++) total += RadioReconnect.delayMs(i);
        assertTrue(total >= 50_000 && total <= 70_000);
    }

    @Test
    public void aStallNeedsBufferingForLongEnough() {
        assertFalse(RadioReconnect.stalled(0, 1_000_000));
        assertFalse(RadioReconnect.stalled(1_000, 1_000 + RadioReconnect.STALL_MS - 1));
        assertTrue(RadioReconnect.stalled(1_000, 1_000 + RadioReconnect.STALL_MS));
    }
}

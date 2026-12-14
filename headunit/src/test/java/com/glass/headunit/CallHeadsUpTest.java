package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CallHeadsUpTest {
    @Test public void aRingShowsTheCardAndTheStopHidesIt() {
        CallHeadsUp c = new CallHeadsUp();
        assertFalse(c.visible(0));
        assertTrue(c.ring(null, 1000));
        assertTrue(c.visible(2000));
        assertEquals("", c.name());
        assertTrue(c.stop());
        assertFalse(c.visible(3000));
        assertFalse(c.stop());   // nothing was showing
    }

    @Test public void theSameRingFromAnotherSourceChangesNothing() {
        CallHeadsUp c = new CallHeadsUp();
        assertTrue(c.ring(null, 1000));
        assertFalse(c.ring(null, 1500));
    }

    @Test public void aNameArrivingLaterIsAdded() {
        CallHeadsUp c = new CallHeadsUp();
        c.ring(null, 1000);
        assertTrue(c.nameOnly("Sayang", 1800));
        assertEquals("Sayang", c.name());
        assertFalse(c.nameOnly("Sayang", 2000));
    }

    @Test public void aNameWithNoRingIsIgnored() {
        CallHeadsUp c = new CallHeadsUp();
        assertFalse(c.nameOnly("Ali", 1000));   // an ongoing call's notification, not a ring
        assertFalse(c.visible(1000));
    }

    @Test public void theCardNeverStaysLongerThanAMinute() {
        CallHeadsUp c = new CallHeadsUp();
        c.ring("Ali", 0);
        assertTrue(c.visible(CallHeadsUp.MAX_MS - 1));
        assertFalse(c.visible(CallHeadsUp.MAX_MS));
    }

    @Test public void namesAreCleanedAndShortened() {
        assertEquals("Ali Baba", CallHeadsUp.clean("  Ali\nBaba "));
        assertEquals(40, CallHeadsUp.clean("x".repeat(80)).length());
        assertEquals("", CallHeadsUp.clean(null));
    }
}

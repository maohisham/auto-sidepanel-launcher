package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AutoPlayPolicyTest {

    @Test
    public void startsWhenEverythingLinesUp() {
        assertTrue(AutoPlayPolicy.shouldStart(true, "com.spotify.music", true, false, false));
    }

    @Test
    public void doesNothingWhenTheSettingIsOff() {
        assertFalse(AutoPlayPolicy.shouldStart(false, "com.spotify.music", true, false, false));
    }

    @Test
    public void doesNothingWithoutALastPlayerOrIfItIsGone() {
        assertFalse(AutoPlayPolicy.shouldStart(true, "", true, false, false));
        assertFalse(AutoPlayPolicy.shouldStart(true, null, true, false, false));
        assertFalse(AutoPlayPolicy.shouldStart(true, "com.spotify.music", false, false, false));
    }

    @Test
    public void neverInterruptsSomethingAlreadyPlaying() {
        assertFalse(AutoPlayPolicy.shouldStart(true, "com.spotify.music", true, true, false));
    }

    @Test
    public void triesOnlyOncePerStart() {
        assertFalse(AutoPlayPolicy.shouldStart(true, "com.spotify.music", true, false, true));
    }

    @Test
    public void onlyASleepCountsAsAWake() {
        assertTrue(AutoPlayPolicy.isWake(1_000L, 1_000L + 3 * 60_000L));     // off three minutes: back in the car
        assertFalse(AutoPlayPolicy.isWake(1_000L, 1_000L + 20_000L));        // a quick blank of the screen
        assertFalse(AutoPlayPolicy.isWake(0L, 10 * 60_000L));                // never saw it go off
    }

    @Test
    public void aSleepWithoutAScreenOffBroadcastStillCountsFromTheLastTimeWeWereAwake() {
        // units that suspend without telling apps: no screen-off seen, but the app's own clock tick stopped 3 minutes ago
        long off = AutoPlayPolicy.sleepStart(0L, 1_000L);
        assertTrue(AutoPlayPolicy.isWake(off, 1_000L + 3 * 60_000L));
        // a screen-off broadcast, when there is one, is the better answer
        assertEquals(5_000L, AutoPlayPolicy.sleepStart(5_000L, 1_000L));
        // nothing known at all: not a wake
        assertFalse(AutoPlayPolicy.isWake(AutoPlayPolicy.sleepStart(0L, 0L), 10 * 60_000L));
        // the tick keeps running while awake, so a normal gap is not a wake
        assertFalse(AutoPlayPolicy.isWake(AutoPlayPolicy.sleepStart(0L, 100_000L), 100_000L + 40_000L));
    }

    @Test
    public void delayIsSnappedToOneSetupOffers() {
        assertEquals(10, AutoPlayPolicy.cleanDelaySec(0));
        assertEquals(30, AutoPlayPolicy.cleanDelaySec(30));
        assertEquals(120, AutoPlayPolicy.cleanDelaySec(120));
        assertEquals(10, AutoPlayPolicy.cleanDelaySec(45));
    }

    @Test
    public void aCallOrOtherSoundMeansBusy() {
        assertFalse(AutoPlayPolicy.busy(0, false));
        assertTrue(AutoPlayPolicy.busy(2, false));   // MODE_IN_CALL
        assertTrue(AutoPlayPolicy.busy(3, false));   // MODE_IN_COMMUNICATION
        assertTrue(AutoPlayPolicy.busy(0, true));
    }

    @Test public void theQuranIsNeverTheOneThatComesBackAtStartUp() {
        assertTrue(AutoPlayPolicy.radioInsteadOfQuran(Proxy.OWN, true));
        assertFalse(AutoPlayPolicy.radioInsteadOfQuran(Proxy.OWN, false));          // the radio was last: it stays the radio
        assertFalse(AutoPlayPolicy.radioInsteadOfQuran("com.spotify.music", true));  // another player is not touched
    }
}

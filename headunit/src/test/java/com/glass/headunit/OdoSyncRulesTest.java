package com.glass.headunit;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class OdoSyncRulesTest {
    private static String state(String v, String at) { return "{\"state\":\"" + v + "\",\"last_changed\":\"" + at + "\"}"; }

    @Test public void readsTheNumberAndWhenItChanged() {
        OdoSyncRules.Reading r = OdoSyncRules.parse(state("14917.0", "2025-11-15T00:00:00+00:00"));
        assertEquals(14917, r.km);
        assertEquals(1763164800000L, r.changedAt);
    }
    @Test public void unusableStatesAreNothing() {
        assertNull(OdoSyncRules.parse(state("unknown", "2025-11-15T00:00:00+00:00")));
        assertNull(OdoSyncRules.parse(state("unavailable", "2025-11-15T00:00:00+00:00")));
        assertNull(OdoSyncRules.parse(state("0.0", "2025-11-15T00:00:00+00:00")));   // a new helper starts at its minimum
        assertNull(OdoSyncRules.parse("not json"));
    }
    @Test public void aMissingTimeIsZero() { assertEquals(0, OdoSyncRules.parse(state("15000", "later")).changedAt); }
    @Test public void onlyANumberThisUnitDidNotWriteIsNew() {
        Mileage.State s = new Mileage.State(); s.syncKm = 15000;
        assertFalse(OdoSyncRules.setThere(new OdoSyncRules.Reading(15000, 0), s));   // the unit's own write, read back
        assertTrue(OdoSyncRules.setThere(new OdoSyncRules.Reading(15100, 0), s));
        assertFalse(OdoSyncRules.setThere(null, s));
        assertTrue(OdoSyncRules.setThere(new OdoSyncRules.Reading(15000, 0), new Mileage.State()));   // nothing synced yet
    }
    @Test public void kmSinceCountsDrivesAfterTheReading() {
        List<DriveStats.Drive> ds = new ArrayList<>();
        for (long t : new long[]{100, 200, 300}) { DriveStats.Drive d = new DriveStats.Drive(); d.start = t; d.km = 10; ds.add(d); }
        assertEquals(20, OdoSyncRules.kmSince(ds, 200), 1e-9);
        assertEquals(0, OdoSyncRules.kmSince(ds, 0), 1e-9);
    }
    @Test public void entityNames() {
        assertTrue(OdoSyncRules.validEntity("input_number.tiggo_8_pro_black_odometer"));
        assertFalse(OdoSyncRules.validEntity("sensor.tiggo_odometer"));
        assertFalse(OdoSyncRules.validEntity("input_number.a/../b"));
        assertEquals("input_number.myvi_odometer", OdoSyncRules.defaultEntity("myvi"));
    }
    @Test public void baseAddress() {
        assertEquals("https://ha.example.com", HaRules.baseOf("https://ha.example.com/api/webhook/abc"));
        assertEquals("https://ha.example.com:8123", HaRules.baseOf("https://ha.example.com:8123/api/webhook/abc?x=1"));
        assertNull(HaRules.baseOf("http://ha.example.com/api/webhook/abc"));
    }
    @Test public void aReadingSetEarlierKeepsTheKmDrivenSince() {
        Mileage.State s = new Mileage.State();
        Mileage.enterOdometer(s, 14000, 1);
        Mileage.addDrive(s, 300);   // 300 GPS km since the last reading
        Mileage.enterReadingAt(s, 14290, 5, 20);   // set in Home Assistant 20 GPS km ago, the car said +290 for the first 280
        assertEquals(14290, s.enteredKm);
        assertEquals(20.0, s.gpsKmSince, 1e-9);
        assertEquals(290.0 / 280.0, s.factor, 1e-9);
        assertEquals(Math.round(14290 + 20 * s.factor), Mileage.odometer(s));
    }
    @Test public void kmSinceCannotExceedWhatWasDriven() {
        Mileage.State s = new Mileage.State();
        Mileage.enterOdometer(s, 14000, 1);
        Mileage.addDrive(s, 10);
        Mileage.enterReadingAt(s, 14100, 5, 50);
        assertEquals(10.0, s.gpsKmSince, 1e-9);
        assertEquals(1.0, s.factor, 1e-9);   // nothing to learn from
    }
    @Test public void anotherCarsNumberIsFarOff() {
        assertTrue(OdoSyncRules.farFromEstimate(14_917, 124_630));    // the Tiggo unit meeting the Myvi's number
        assertTrue(OdoSyncRules.farFromEstimate(124_630, 14_917));    // and the other way round
        assertFalse(OdoSyncRules.farFromEstimate(14_917, 15_300));    // a normal correction
        assertFalse(OdoSyncRules.farFromEstimate(124_630, 129_000));  // 5% of a big odometer is allowed
        assertTrue(OdoSyncRules.farFromEstimate(14_917, 16_100));
    }
    @Test public void defaultHelperIdsForTheTwoCars() {
        assertEquals("input_number.tiggo_8_pro_black_odometer", OdoSyncRules.defaultEntity(HaRules.carName("tiggo_8_pro_black")));
        assertEquals("input_number.myvi_g3_silver_odometer", OdoSyncRules.defaultEntity(HaRules.carName("Myvi G3 Silver")));
        assertTrue(OdoSyncRules.validEntity(OdoSyncRules.defaultEntity("myvi_g3_silver")));
    }
}

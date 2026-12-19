package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.Map;

public class AzanScheduleTest {

    private static Map<String, String> times() {
        Map<String, String> t = new LinkedHashMap<>();
        t.put("Subuh", "05:48");
        t.put("Zohor", "13:10");
        t.put("Asar", "16:25");
        t.put("Maghrib", "19:15");
        t.put("Isyak", "20:27");
        return t;
    }

    private static long at(int day, int hour, int minute) {
        Calendar c = Calendar.getInstance();
        c.set(2026, Calendar.NOVEMBER, day, hour, minute, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    @Test
    public void nextIsTheNextPrayerToday() {
        AzanSchedule.Next n = AzanSchedule.next(times(), p -> true, at(7, 14, 0));
        assertEquals("Asar", n.name);
        assertEquals(at(7, 16, 25), n.ms);
    }

    @Test
    public void afterIsyakItIsTomorrowsSubuh() {
        AzanSchedule.Next n = AzanSchedule.next(times(), p -> true, at(7, 22, 0));
        assertEquals("Subuh", n.name);
        assertEquals(at(8, 5, 48), n.ms);
    }

    @Test
    public void switchedOffPrayersAreSkipped() {
        AzanSchedule.Next n = AzanSchedule.next(times(), p -> !p.equals("Asar") && !p.equals("Maghrib"), at(7, 14, 0));
        assertEquals("Isyak", n.name);
    }

    @Test
    public void onlyOnePrayerOnGivesTomorrowWhenItHasPassed() {
        AzanSchedule.Next n = AzanSchedule.next(times(), p -> p.equals("Zohor"), at(7, 14, 0));
        assertEquals("Zohor", n.name);
        assertEquals(at(8, 13, 10), n.ms);
    }

    @Test
    public void nothingOnOrNoTimesGivesNull() {
        assertNull(AzanSchedule.next(times(), p -> false, at(7, 14, 0)));
        assertNull(AzanSchedule.next(new LinkedHashMap<>(), p -> true, at(7, 14, 0)));
        assertNull(AzanSchedule.next(null, p -> true, at(7, 14, 0)));
    }

    @Test
    public void thePrayerTimeItselfIsNotNextAgain() {
        AzanSchedule.Next n = AzanSchedule.next(times(), p -> true, at(7, 13, 10));
        assertEquals("Asar", n.name);
    }

    @Test
    public void lateAzanIsSkippedAfter45Seconds() {
        long due = at(7, 13, 10);
        assertTrue(AzanSchedule.fresh(due, due));
        assertTrue(AzanSchedule.fresh(due, due + 44_000L));
        assertFalse(AzanSchedule.fresh(due, due + 60_000L));
    }

    @Test
    public void playsOnlyWhenTheTimeIsReachedWhileTheUnitIsOn() {
        long due = at(7, 13, 10);
        long bootedEarlier = due - 3_600_000L;
        assertTrue(AzanSchedule.shouldPlay(due, due + 2_000L, bootedEarlier));
        // the unit started after the prayer time: no azan, even a few seconds after
        assertFalse(AzanSchedule.shouldPlay(due, due + 10_000L, due + 5_000L));
        // late catch-up and a missing time never play
        assertFalse(AzanSchedule.shouldPlay(due, due + 120_000L, bootedEarlier));
        assertFalse(AzanSchedule.shouldPlay(0, due, bootedEarlier));
    }
}

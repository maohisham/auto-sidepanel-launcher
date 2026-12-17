package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

public class HaLogTest {

    @Test public void headerComesFirstThenKaraokeThenLog() {
        String t = HaLog.build("Eonon (Eonon UX7)", "myvi_g3_silver", "0.10.52-headunit (1052)", "Android 12 (API 31)", "2026-12-17T18:00:00+08:00", "peak 3000", "12:00:00 ha: ok\n");
        assertTrue(t.startsWith("Auto Panel Launcher log\ndevice: Eonon (Eonon UX7)\ncar: myvi_g3_silver\napp version: 0.10.52-headunit (1052)\nandroid: Android 12 (API 31)\nsent: 2026-12-17T18:00:00+08:00\n"));
        assertTrue(t.indexOf("=== Karaoke test report ===") < t.indexOf("=== Log ==="));
        assertTrue(t.endsWith("12:00:00 ha: ok\n"));
    }

    @Test public void noKaraokeSectionWithoutAReport() {
        assertFalse(HaLog.build("d", "c", "v", "a", "t", "", "log").contains("Karaoke"));
        assertFalse(HaLog.build("d", "c", "v", "a", "t", null, "log").contains("Karaoke"));
    }

    @Test public void deviceNameUsesTheGivenNameAndTheModel() {
        assertEquals("Mau Car (Eonon UX7)", HaLog.deviceName("Mau Car", "Eonon", "UX7"));
        assertEquals("Eonon UX7", HaLog.deviceName(null, "Eonon", "UX7"));
        assertEquals("Eonon UX7", HaLog.deviceName("  ", "Eonon", "UX7"));
        assertEquals("eonon ux7", HaLog.deviceName("eonon ux7", "Eonon", "UX7"));
        assertEquals("unknown", HaLog.deviceName(null, null, null));
    }

    @Test public void encodedTextHasNoShellCharactersAndRoundTrips() {
        String text = "it's \"quoted\" $(rm -rf /) `x` ; & | > < \n ü 🚗";
        String b = HaLog.encode(text);
        assertTrue(b.matches("[A-Za-z0-9+/=]+"));
        assertEquals(text, new String(Base64.getDecoder().decode(b), StandardCharsets.UTF_8));
    }

    @Test public void aLongLogKeepsItsNewestEnd() {
        StringBuilder big = new StringBuilder("OLDEST\n");
        for (int i = 0; i < HaLog.MAX_LOG_CHARS; i++) big.append('x');
        big.append("NEWEST\n");
        String t = HaLog.build("d", "c", "v", "a", "t", "", big.toString());
        assertTrue(t.contains("(earlier lines cut)"));
        assertFalse(t.contains("OLDEST"));
        assertTrue(t.endsWith("NEWEST\n"));
        assertTrue(t.length() < HaLog.MAX_LOG_CHARS + 400);
    }
}

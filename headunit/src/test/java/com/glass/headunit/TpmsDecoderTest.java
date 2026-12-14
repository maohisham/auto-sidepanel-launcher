package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TpmsDecoderTest {
    private static final String MAC = "82:EA:CA:20:12:34";

    /** The 16 bytes Android gives after the company id: MAC, pressure (Pa, LE), temperature (1/100 C, LE), battery, alarm. */
    private static byte[] value(int macFirst, long pa, long cent, int batt, int alarm) {
        byte[] v = new byte[16];
        int[] mac = {macFirst, 0xEA, 0xCA, 0x20, 0x12, 0x34};
        for (int i = 0; i < 6; i++) v[i] = (byte) mac[i];
        for (int i = 0; i < 4; i++) { v[6 + i] = (byte) (pa >> (8 * i)); v[10 + i] = (byte) (cent >> (8 * i)); }
        v[14] = (byte) batt;
        v[15] = (byte) alarm;
        return v;
    }

    @Test public void decodesTheDocumentedLayout() {
        TpmsDecoder.Reading r = TpmsDecoder.decode(0x0100, value(0x82, 230000, 3150, 87, 0), MAC, null);
        assertNotNull(r);
        assertEquals(3, r.number);                 // low nibble of the first MAC byte plus one
        assertEquals(2.30f, r.bar, 0.001f);
        assertEquals(31.5f, r.tempC, 0.001f);
        assertEquals(87, r.battery);
        assertFalse(r.alarm);
        assertEquals(MAC, r.mac);
    }

    @Test public void alarmIsBitZeroOfTheLastByte() {
        assertTrue(TpmsDecoder.decode(0x0100, value(0x80, 250000, 3000, 90, 1), "80:EA:CA:20:12:34", null).alarm);
    }

    @Test public void aMacThatDoesNotMatchIsRejectedUnlessTheNameSaysTpms() {
        byte[] v = value(0x81, 220000, 2500, 80, 0);
        assertNull(TpmsDecoder.decode(0x0100, v, "11:22:33:44:55:66", "Other"));
        assertNotNull(TpmsDecoder.decode(0x0100, v, "11:22:33:44:55:66", "TPMS_1"));
    }

    @Test public void notThatFormatIsIgnored() {
        assertNull(TpmsDecoder.decode(0x004C, value(0x82, 230000, 3150, 87, 0), MAC, null));   // company id does not start with 000
        assertNull(TpmsDecoder.decode(0x0100, new byte[10], MAC, null));                       // wrong length
        assertNull(TpmsDecoder.decode(0x0100, null, MAC, null));
        assertNull(TpmsDecoder.decode(0x0100, value(0x82, 99_999_999L, 3150, 87, 0), MAC, null));   // 999 bar
    }
}

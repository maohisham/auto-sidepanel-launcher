package com.glass.headunit;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class BleFormatTest {
    @Test public void hexIsUpperCaseAndPadded() {
        assertEquals("000AFF", BleFormat.hex(new byte[]{0, 10, (byte) 0xFF}));
        assertEquals("", BleFormat.hex(null));
    }

    @Test public void companyShowsIdThenPayload() {
        assertEquals("0x0100: A1B2", BleFormat.company(0x100, new byte[]{(byte) 0xA1, (byte) 0xB2}));
        assertEquals("0x004C: (empty)", BleFormat.company(0x4C, new byte[0]));
    }

    @Test public void failureNamesKnownCodes() {
        assertEquals("BLE scanning not supported (4)", BleFormat.failure(4));
        assertEquals("error 99", BleFormat.failure(99));
    }
}

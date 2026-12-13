package com.glass.headunit;

import java.util.Locale;

/** Text helpers for the Bluetooth scan page (plain Java so they can be unit tested). */
final class BleFormat {
    private BleFormat() {}

    static String hex(byte[] b) {
        if (b == null || b.length == 0) return "";
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) sb.append(String.format(Locale.US, "%02X", x & 0xFF));
        return sb.toString();
    }

    /** Manufacturer data as "0x0100: A1B2..." (company id, then payload). */
    static String company(int id, byte[] payload) {
        return String.format(Locale.US, "0x%04X: %s", id & 0xFFFF, payload == null || payload.length == 0 ? "(empty)" : hex(payload));
    }

    /** Names the error codes of ScanCallback.onScanFailed. */
    static String failure(int code) {
        switch (code) {
            case 1: return "already started (1)";
            case 2: return "app registration failed (2)";
            case 3: return "internal error (3)";
            case 4: return "BLE scanning not supported (4)";
            case 5: return "out of hardware resources (5)";
            case 6: return "scanning too frequently (6)";
            default: return "error " + code;
        }
    }
}

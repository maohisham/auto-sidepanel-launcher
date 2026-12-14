package com.glass.headunit;

/**
 * Decodes one kind of Bluetooth LE tyre sensor advert: the "GENERIC TPMS" format documented by the Theengs decoder
 * (src/devices/TPMS_json.h). Nothing else is decoded; a sensor that adverts in another format is simply not recognised.
 *
 * The Theengs layout works on the manufacturer data as hex, company id bytes first (18 bytes in all):
 * bytes 0-1 company id (first three hex digits 000), bytes 2-7 the sensor's own MAC (its low nibble of the first byte plus one is the
 * sensor number, 1 to 4), bytes 8-11 pressure in Pa (little endian), bytes 12-15 temperature in 1/100 °C (little endian),
 * byte 16 battery %, byte 17 bit 0 the alarm flag.
 * It is recognised when the MAC inside the data is the device's own MAC, or (when Android hides the MAC) the name starts with TPMS.
 * UNPROVEN against real sensors: written from that documentation only.
 */
final class TpmsDecoder {
    private TpmsDecoder() { }

    static final class Reading {
        final String mac;       // the sensor's MAC as found in the advert, upper case with colons
        final int number;       // 1 to 4, as the sensor reports it
        final float bar;
        final float tempC;
        final int battery;
        final boolean alarm;

        Reading(String mac, int number, float bar, float tempC, int battery, boolean alarm) {
            this.mac = mac; this.number = number; this.bar = bar; this.tempC = tempC; this.battery = battery; this.alarm = alarm;
        }
    }

    /**
     * @param companyId the key Android gives the manufacturer data under
     * @param value the data after the two company id bytes
     * @param deviceMac the advertising device's address (may be null)
     * @param name the advertised name (may be null)
     * @return the reading, or null when this is not that kind of sensor advert
     */
    static Reading decode(int companyId, byte[] value, String deviceMac, String name) {
        if (value == null || value.length != 16) return null;
        byte[] d = new byte[18];
        d[0] = (byte) (companyId & 0xFF);
        d[1] = (byte) ((companyId >> 8) & 0xFF);
        System.arraycopy(value, 0, d, 2, 16);
        if (d[0] != 0 || (d[1] & 0xF0) != 0) return null;   // hex digits 0-2 must be 000
        String mac = mac(d, 2);
        boolean macMatches = deviceMac != null && mac.equalsIgnoreCase(deviceMac);
        boolean named = name != null && name.startsWith("TPMS");
        if (!macMatches && !named) return null;
        int number = (d[2] & 0x0F) + 1;
        if (number < 1 || number > 4) return null;
        float bar = le32(d, 8) / 100000f;
        float temp = le32(d, 12) / 100f;
        if (bar < 0f || bar > 12f || temp < -40f || temp > 150f) return null;
        return new Reading(mac, number, bar, temp, d[16] & 0xFF, (d[17] & 1) != 0);
    }

    private static long le32(byte[] d, int at) {
        return (d[at] & 0xFFL) | (d[at + 1] & 0xFFL) << 8 | (d[at + 2] & 0xFFL) << 16 | (d[at + 3] & 0xFFL) << 24;
    }

    private static String mac(byte[] d, int at) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            if (i > 0) sb.append(':');
            sb.append(String.format(java.util.Locale.US, "%02X", d[at + i] & 0xFF));
        }
        return sb.toString();
    }
}

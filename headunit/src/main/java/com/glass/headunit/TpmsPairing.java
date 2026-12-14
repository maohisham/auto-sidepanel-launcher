package com.glass.headunit;

/** Which sensor (by MAC) sits on which tyre: four slots, FL FR RL RR, kept as one comma-separated setting. */
final class TpmsPairing {
    private TpmsPairing() { }

    static String[] parse(String saved) {
        String[] out = {"", "", "", ""};
        if (saved == null) return out;
        String[] parts = saved.split(",", -1);
        for (int i = 0; i < 4 && i < parts.length; i++) out[i] = parts[i].trim().toUpperCase(java.util.Locale.US);
        return out;
    }

    static String join(String[] macs) { return String.join(",", macs); }

    /** The tyre this MAC is on, or -1. */
    static int posOf(String[] macs, String mac) {
        if (mac == null || mac.isEmpty()) return -1;
        for (int i = 0; i < 4; i++) if (macs[i].equalsIgnoreCase(mac)) return i;
        return -1;
    }

    /** A copy with this sensor on that tyre (and off any other tyre it was on). */
    static String[] assign(String[] macs, String mac, int pos) {
        String[] out = macs.clone();
        for (int i = 0; i < 4; i++) if (out[i].equalsIgnoreCase(mac)) out[i] = "";
        if (pos >= 0 && pos < 4) out[pos] = mac.toUpperCase(java.util.Locale.US);
        return out;
    }

    static int count(String[] macs) { int n = 0; for (String m : macs) if (!m.isEmpty()) n++; return n; }

    /** The last four hex digits, enough for a person to tell their own four sensors apart. */
    static String shortMac(String mac) { return mac == null || mac.length() < 5 ? String.valueOf(mac) : mac.substring(mac.length() - 5); }
}

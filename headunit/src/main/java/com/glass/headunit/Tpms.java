package com.glass.headunit;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.pm.PackageManager;
import android.util.SparseArray;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tyre sensors on the panel: scans for Bluetooth LE tyre sensors while the panel is in front, decodes them (TpmsDecoder),
 * and keeps the four tyres' readings (TpmsTyres). Also holds the test mode that feeds made-up readings, so the screens can
 * be checked on a unit with no sensors. Off by default. Never validated against real sensors.
 */
final class Tpms {
    private Tpms() { }

    static final TpmsTyres TYRES = new TpmsTyres();
    static final long SIM_MS = 10 * 60_000L;   // the test mode switches itself off, so nobody is left with made-up warnings
    static final int SIM_OK = 1, SIM_LOW = 2, SIM_LEAK = 3;

    /** Sensors heard but maybe not placed on a tyre yet, by MAC (for the pairing list). */
    private static final Map<String, TpmsDecoder.Reading> seen = new LinkedHashMap<>();
    private static final Map<String, Long> seenAt = new LinkedHashMap<>();
    private static BluetoothLeScanner scanner;
    private static boolean scanning;
    private static String status = "Off";

    static synchronized String status() { return status; }
    static synchronized boolean scanning() { return scanning; }

    static synchronized java.util.List<TpmsDecoder.Reading> heard() { return new java.util.ArrayList<>(seen.values()); }
    static synchronized long heardAgo(String mac, long now) { Long t = seenAt.get(mac); return t == null ? -1 : now - t; }

    static boolean permitted(Context c) {
        return c.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
                && c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private static final ScanCallback callback = new ScanCallback() {
        @Override public void onScanResult(int type, ScanResult r) { take(r); }
        @Override public void onBatchScanResults(List<ScanResult> rs) { for (ScanResult r : rs) take(r); }
        @Override public void onScanFailed(int code) {
            synchronized (Tpms.class) { scanning = false; status = "Scan failed: " + BleFormat.failure(code); }
            Spike.log("tyres: scan failed " + BleFormat.failure(code));
        }
    };

    private static Settings settings;

    private static void take(ScanResult r) {
        ScanRecord rec = r.getScanRecord();
        if (rec == null || settings == null) return;
        SparseArray<byte[]> md = rec.getManufacturerSpecificData();
        for (int i = 0; md != null && i < md.size(); i++) {
            TpmsDecoder.Reading d = TpmsDecoder.decode(md.keyAt(i), md.valueAt(i), r.getDevice().getAddress(), rec.getDeviceName());
            if (d != null) { heard(d, System.currentTimeMillis()); return; }
        }
    }

    /** A decoded advert: remember it for the pairing list, and feed the tyre it is paired with. */
    static void heard(TpmsDecoder.Reading d, long now) {
        synchronized (Tpms.class) {
            if (!seen.containsKey(d.mac)) Spike.log("tyres: heard a sensor " + TpmsPairing.shortMac(d.mac) + " (number " + d.number + ")");
            seen.put(d.mac, d);
            seenAt.put(d.mac, now);
        }
        Settings s = settings;
        int pos = s == null ? -1 : TpmsPairing.posOf(TpmsPairing.parse(s.tyreSensors()), d.mac);
        if (pos >= 0) TYRES.update(pos, d.bar, d.tempC, d.battery, d.alarm, now);
    }

    /** Starts scanning if the tyre warnings are on and the permissions are there; safe to call again. */
    static synchronized void start(Context c) {
        settings = Settings.of(c);
        if (scanning) return;
        if (!settings.tyresOn()) { status = "Off"; return; }
        if (!c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) { status = "This unit has no Bluetooth LE"; return; }
        if (!permitted(c)) { status = "Needs Nearby devices and Location permission"; return; }
        BluetoothManager bm = (BluetoothManager) c.getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter ad = bm == null ? null : bm.getAdapter();
        if (ad == null || !ad.isEnabled()) { status = "Bluetooth is off"; return; }
        scanner = ad.getBluetoothLeScanner();
        if (scanner == null) { status = "No Bluetooth scanner yet"; return; }
        try {
            scanner.startScan(null, new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_BALANCED).build(), callback);
            scanning = true;
            status = "Listening for sensors";
            Spike.log("tyres: scan started");
        } catch (RuntimeException e) {
            status = "Could not start the scan: " + e.getClass().getSimpleName();
            Spike.log("tyres: scan start failed " + e);
        }
    }

    static synchronized void stop() {
        if (scanning && scanner != null) {
            try { scanner.stopScan(callback); } catch (RuntimeException e) { Spike.log("tyres: stop failed " + e); }
            Spike.log("tyres: scan stopped");
        }
        scanning = false;
        if (status.startsWith("Listening")) status = "Paused while the panel is away";
    }

    // ---- test mode ----

    static boolean simActive(Settings s, long now) { return s.tyreSim() > 0 && now < s.tyreSimUntil(); }

    /** Called about once a second: feeds the made-up readings, or ends the test mode when its ten minutes are up. */
    static void simTick(Settings s, long now) {
        int mode = s.tyreSim();
        if (mode == 0) return;
        if (now >= s.tyreSimUntil()) { s.setTyreSim(0, 0); TYRES.clear(); return; }
        float[] bar = {2.3f, 2.3f, 2.4f, 2.4f};
        if (mode == SIM_LOW) bar[0] = 1.7f;
        if (mode == SIM_LEAK) { TYRES.addEarlier(3, 2.4f, now - 120_000L); bar[3] = 2.15f; }
        for (int i = 0; i < 4; i++) TYRES.update(i, bar[i], 31f + i, 90, false, now);
    }

    static void startSim(Settings s, int mode, long now) {
        TYRES.clear();
        s.setTyreSim(mode, mode == 0 ? 0 : now + SIM_MS);
    }

    /** The tag for the top row, or the empty tag when the feature is off. */
    static TpmsTyres.Tag tag(Settings s, long now) {
        if (!s.tyresOn() && !simActive(s, now)) return TpmsTyres.Tag.NONE_TAG;
        return TYRES.tag(now, s.tyreLowBar());
    }
}

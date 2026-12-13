package com.glass.headunit;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.util.SparseArray;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Setup-only diagnostic: lists nearby Bluetooth LE advertisers live, to find out whether this unit lets an app scan at
 * all (groundwork for tyre-pressure sensors). Nothing is decoded here and nothing reaches the panel.
 */
public class BleScanActivity extends Activity {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, String> devices = new LinkedHashMap<>();   // MAC -> text block
    private TextView status, list;
    private BluetoothLeScanner scanner;
    private boolean scanning;
    private int seen;

    private final ScanCallback callback = new ScanCallback() {
        @Override public void onScanResult(int type, ScanResult r) { add(r); }
        @Override public void onBatchScanResults(List<ScanResult> rs) { for (ScanResult r : rs) add(r); }
        @Override public void onScanFailed(int code) {
            scanning = false;
            say("Scan failed: " + BleFormat.failure(code));
            Spike.log("ble: scan failed " + BleFormat.failure(code));
        }
    };

    private final Runnable redraw = new Runnable() {
        @Override public void run() {
            StringBuilder sb = new StringBuilder();
            for (String s : devices.values()) sb.append(s).append("\n\n");
            list.setText(sb.length() == 0 ? (scanning ? "Listening…" : "") : sb.toString());
            if (scanning) handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("Bluetooth scan");
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 24);

        status = new TextView(this);
        status.setTextSize(16f);
        root.addView(status);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(button("Scan again", () -> { devices.clear(); seen = 0; stop(); start(); }), weight());
        row.addView(button("Copy and add to log", this::copyAndLog), weight());
        root.addView(row);

        list = new TextView(this);
        list.setTypeface(Typeface.MONOSPACE);
        list.setTextSize(12f);
        list.setTextIsSelectable(true);
        ScrollView sv = new ScrollView(this);
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    @Override protected void onResume() { super.onResume(); start(); }
    @Override protected void onPause() { super.onPause(); stop(); }

    private String[] needed() {
        return new String[]{Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.ACCESS_FINE_LOCATION};
    }

    private List<String> missing() {
        List<String> m = new ArrayList<>();
        for (String p : needed()) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) m.add(p);
        return m;
    }

    private void start() {
        if (scanning) return;
        if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) {
            say("This unit reports no Bluetooth LE support (FEATURE_BLUETOOTH_LE is missing).");
            Spike.log("ble: no FEATURE_BLUETOOTH_LE");
            return;
        }
        BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter ad = bm == null ? null : bm.getAdapter();
        if (ad == null) { say("This unit has no Bluetooth adapter."); Spike.log("ble: no adapter"); return; }
        List<String> miss = missing();
        if (!miss.isEmpty()) {
            say("Permission needed: allow Nearby devices and Location, then this page scans.");
            Spike.log("ble: asking for " + miss);
            requestPermissions(miss.toArray(new String[0]), 7);
            return;
        }
        if (!ad.isEnabled()) { say("Bluetooth is off. Turn it on, then come back to this page."); Spike.log("ble: bluetooth off"); return; }
        scanner = ad.getBluetoothLeScanner();
        if (scanner == null) { say("The unit gave no BLE scanner (Bluetooth may still be starting)."); Spike.log("ble: scanner null"); return; }
        try {
            scanner.startScan(null, new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback);
            scanning = true;
            say("Scanning… keep the page open. Devices seen: " + seen);
            Spike.log("ble: scan started");
            handler.post(redraw);
        } catch (SecurityException e) {
            say("Android refused the scan: " + e.getMessage());
            Spike.log("ble: refused " + e);
        } catch (RuntimeException e) {
            say("Could not start the scan: " + e);
            Spike.log("ble: start failed " + e);
        }
    }

    private void stop() {
        handler.removeCallbacks(redraw);
        if (scanning && scanner != null) {
            try { scanner.stopScan(callback); } catch (RuntimeException e) { Spike.log("ble: stop failed " + e); }
            Spike.log("ble: scan stopped, " + devices.size() + " devices");
        }
        scanning = false;
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        if (!missing().isEmpty()) {
            say("Permission denied (" + missing() + "). Allow it in Android's app settings, then reopen this page.");
            Spike.log("ble: permission denied " + missing());
            return;
        }
        start();
    }

    private void add(ScanResult r) {
        seen++;
        StringBuilder sb = new StringBuilder();
        String mac = r.getDevice().getAddress();
        ScanRecord rec = r.getScanRecord();
        String name = rec != null && rec.getDeviceName() != null ? rec.getDeviceName() : "(no name)";
        sb.append(name).append("  ").append(mac).append("  ").append(r.getRssi()).append(" dBm");
        if (rec != null) {
            SparseArray<byte[]> md = rec.getManufacturerSpecificData();
            for (int i = 0; md != null && i < md.size(); i++) sb.append("\n  mfr ").append(BleFormat.company(md.keyAt(i), md.valueAt(i)));
            List<ParcelUuid> u = rec.getServiceUuids();
            if (u != null && !u.isEmpty()) sb.append("\n  uuids ").append(u);
        }
        devices.put(mac, sb.toString());
        if (scanning) status.setText("Scanning… keep the page open. Devices: " + devices.size() + ", adverts: " + seen);
    }

    private void copyAndLog() {
        StringBuilder sb = new StringBuilder("BLE scan: " + devices.size() + " devices, " + seen + " adverts\n");
        for (String s : devices.values()) sb.append(s).append("\n");
        String text = sb.toString();
        Spike.log(text);
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("Bluetooth scan", text));
        Toast.makeText(this, "Copied, and added to the log", Toast.LENGTH_SHORT).show();
    }

    private void say(String s) { status.setText(s); }

    private LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); }

    private Button button(String label, Runnable r) {
        Button bt = new Button(this);
        bt.setAllCaps(false);
        bt.setText(label);
        bt.setOnClickListener(v -> r.run());
        return bt;
    }
}

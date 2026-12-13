package com.glass.headunit;

import android.Manifest;
import android.app.Activity;
import android.app.role.RoleManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.telecom.TelecomManager;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Setup-only diagnostic: reports what this unit lets the app see about a connected phone's calls and messages
 * (Bluetooth profiles, notification access, call state, dialer role). Read-only: it never asks for the dialer role,
 * never answers or changes a call, and never reads message or call text.
 */
public class CallMsgCheckActivity extends Activity {

    private static final int[] PROFILES = {CallMsgFormat.HEADSET_CLIENT, CallMsgFormat.MAP_CLIENT, CallMsgFormat.PBAP_CLIENT,
            CallMsgFormat.A2DP, CallMsgFormat.HEADSET, CallMsgFormat.HID_HOST};
    private static final String[] ACTIONS = {
            "android.bluetooth.headsetclient.profile.action.CONNECTION_STATE_CHANGED",
            "android.bluetooth.headsetclient.profile.action.AG_CALL_CHANGED",
            "android.bluetooth.headsetclient.profile.action.AG_EVENT",
            "android.bluetooth.mapmce.profile.action.CONNECTION_STATE_CHANGED",
            "android.bluetooth.mapmce.profile.action.MESSAGE_RECEIVED",
            "android.bluetooth.headset.profile.action.CONNECTION_STATE_CHANGED",
            "android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED",
            "android.bluetooth.device.action.ACL_CONNECTED",
            "android.bluetooth.device.action.ACL_DISCONNECTED",
            "android.intent.action.PHONE_STATE"};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<Integer, String> profileText = new HashMap<>();
    private final Map<Integer, Boolean> profileProxy = new HashMap<>();
    private final Map<Integer, Boolean> profileOn = new HashMap<>();
    private TextView status, report;
    private String lastReport = "";
    private int btEvents;
    private String callState = "unknown";
    private TelephonyManager tm;
    private TelephonyCallback callback;
    private boolean asked;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            btEvents++;
            StringBuilder sb = new StringBuilder();
            String a = i.getAction() == null ? "?" : i.getAction();
            sb.append("event ").append(a.substring(a.lastIndexOf('.', a.lastIndexOf('.') - 1) + 1));
            if (i.getExtras() != null) sb.append("  extras: ").append(i.getExtras().keySet());   // names only, never values
            CallMsgProbe.event(sb.toString());
        }
    };

    private final Runnable tick = new Runnable() {
        @Override public void run() { refresh(); handler.postDelayed(this, 2000); }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("Calls and messages check");
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 24);

        status = new TextView(this);
        status.setTextSize(15f);
        status.setText("Read-only check. Keep this page open, connect the phone, then make a test call and send yourself a text. "
                + "Nothing is answered or changed, and call or message text is never read.");
        root.addView(status);

        LinearLayout row = new LinearLayout(this);
        row.addView(button("Refresh", this::refresh), weight());
        row.addView(button("Copy and add to log", this::copyAndLog), weight());
        root.addView(row);
        LinearLayout row2 = new LinearLayout(this);
        row2.addView(button("Notification access", () -> Intents.safeStart(this, new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS), "notification access")), weight());
        row2.addView(button("Test message events (asks SMS permission)", () -> requestPermissions(new String[]{Manifest.permission.RECEIVE_SMS}, 8)), weight());
        root.addView(row2);

        report = new TextView(this);
        report.setTypeface(Typeface.MONOSPACE);
        report.setTextSize(12f);
        report.setTextIsSelectable(true);
        ScrollView sv = new ScrollView(this);
        sv.addView(report);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        tm = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        CallMsgProbe.reset();
        CallMsgProbe.active = true;
        btEvents = 0;
        List<String> miss = new ArrayList<>();
        for (String p : new String[]{Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.READ_PHONE_STATE})
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) miss.add(p);
        if (!miss.isEmpty() && !asked) { asked = true; requestPermissions(miss.toArray(new String[0]), 7); }
        else begin();
    }

    @Override
    protected void onPause() {
        super.onPause();
        CallMsgProbe.active = false;
        handler.removeCallbacks(tick);
        try { unregisterReceiver(receiver); } catch (RuntimeException ignored) { }
        if (tm != null && callback != null) { try { tm.unregisterTelephonyCallback(callback); } catch (RuntimeException ignored) { } }
        callback = null;
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        Spike.log("callcheck: permission result " + java.util.Arrays.toString(perms) + " " + java.util.Arrays.toString(results));
        begin();
    }

    private boolean has(String p) { return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    private void begin() {
        handler.removeCallbacks(tick);
        try { unregisterReceiver(receiver); } catch (RuntimeException ignored) { }
        IntentFilter f = new IntentFilter();
        for (String a : ACTIONS) f.addAction(a);
        try {
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, f, Context.RECEIVER_EXPORTED);
            else registerReceiver(receiver, f);
        } catch (RuntimeException e) { CallMsgProbe.event("could not listen for Bluetooth events: " + e.getClass().getSimpleName()); }
        if (tm != null && callback == null && has(Manifest.permission.READ_PHONE_STATE)) {
            try {
                callback = new CallCb();
                tm.registerTelephonyCallback(getMainExecutor(), callback);
            } catch (RuntimeException e) { callback = null; CallMsgProbe.event("call state not observable: " + e.getClass().getSimpleName()); }
        }
        refresh();
        handler.postDelayed(tick, 2000);
    }

    private final class CallCb extends TelephonyCallback implements TelephonyCallback.CallStateListener {
        @Override public void onCallStateChanged(int state) {
            callState = CallMsgFormat.callState(state);
            CallMsgProbe.event("call state: " + callState);
            Spike.log("callcheck: call state " + callState);
        }
    }

    private void refresh() {
        BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter ad = bm == null ? null : bm.getAdapter();
        if (ad != null && has(Manifest.permission.BLUETOOTH_CONNECT) && ad.isEnabled()) {
            for (final int p : PROFILES) probeProfile(ad, p);
        }
        draw(ad);
    }

    private void probeProfile(final BluetoothAdapter ad, final int p) {
        try {
            profileOn.put(p, ad.getProfileConnectionState(p) == BluetoothProfile.STATE_CONNECTED);
            boolean ok = ad.getProfileProxy(this, new BluetoothProfile.ServiceListener() {
                @Override public void onServiceConnected(int profile, BluetoothProfile proxy) {
                    StringBuilder sb = new StringBuilder();
                    try {
                        for (BluetoothDevice d : proxy.getConnectedDevices())
                            sb.append(name(d)).append(' ');
                    } catch (RuntimeException e) { sb.append("(could not read: ").append(e.getClass().getSimpleName()).append(')'); }
                    profileText.put(p, sb.toString().trim());
                    profileProxy.put(p, true);
                    try { ad.closeProfileProxy(p, proxy); } catch (RuntimeException ignored) { }
                }
                @Override public void onServiceDisconnected(int profile) { }
            }, p);
            if (!ok) profileProxy.put(p, false);
        } catch (RuntimeException e) {
            profileText.put(p, "refused: " + e.getClass().getSimpleName());
            profileProxy.put(p, false);
        }
    }

    private String name(BluetoothDevice d) {
        String n;
        try { n = d.getName(); } catch (RuntimeException e) { n = null; }
        return (n == null ? "(no name)" : n) + " [" + CallMsgFormat.shortMac(d.getAddress()) + "]";
    }

    private void draw(BluetoothAdapter ad) {
        StringBuilder sb = new StringBuilder();
        CallMsgFormat.Facts f = new CallMsgFormat.Facts();
        sb.append("DEVICE  ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append("  Android ")
                .append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n\n");

        sb.append("BLUETOOTH PROFILES (who the unit is connected to)\n");
        if (ad == null) sb.append("  This unit has no Bluetooth adapter.\n");
        else if (!has(Manifest.permission.BLUETOOTH_CONNECT)) sb.append("  Permission 'Nearby devices' not granted, so profiles cannot be read. Allow it in Android's app settings and reopen.\n");
        else if (!ad.isEnabled()) sb.append("  Bluetooth is off.\n");
        else {
            for (int p : PROFILES) {
                Boolean proxy = profileProxy.get(p);
                String who = profileText.get(p);
                String line = proxy == null ? "checking…" : !proxy ? "NOT exposed to apps on this unit" : (Boolean.TRUE.equals(profileOn.get(p)) ? "CONNECTED " + (who == null ? "" : who) : "available, nothing connected");
                sb.append("  ").append(CallMsgFormat.profileName(p)).append(": ").append(line).append('\n');
            }
            f.hfpClient = Boolean.TRUE.equals(profileOn.get(CallMsgFormat.HEADSET_CLIENT));
            f.mapClient = Boolean.TRUE.equals(profileOn.get(CallMsgFormat.MAP_CLIENT));
            f.pbapClient = Boolean.TRUE.equals(profileOn.get(CallMsgFormat.PBAP_CLIENT));
            f.hfpClientProxy = Boolean.TRUE.equals(profileProxy.get(CallMsgFormat.HEADSET_CLIENT));
            f.mapClientProxy = Boolean.TRUE.equals(profileProxy.get(CallMsgFormat.MAP_CLIENT));
            sb.append("\nPAIRED PHONES (what each says it offers)\n");
            try {
                for (BluetoothDevice d : ad.getBondedDevices()) {
                    String u = "";
                    try { u = String.valueOf(java.util.Arrays.toString(d.getUuids())); } catch (RuntimeException ignored) { }
                    sb.append("  ").append(name(d)).append(": ").append(CallMsgFormat.phoneUuids(u)).append('\n');
                }
            } catch (RuntimeException e) { sb.append("  could not list: ").append(e.getClass().getSimpleName()).append('\n'); }
        }

        sb.append("\nNOTIFICATIONS ON THIS UNIT\n");
        String enabled = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        f.listenerOn = enabled != null && enabled.contains(getPackageName());
        f.listenerConnected = CallMsgProbe.listenerConnected;
        f.notifications = CallMsgProbe.total();
        f.messageNotifications = CallMsgProbe.messages();
        f.callNotifications = CallMsgProbe.calls();
        sb.append("  access granted to this app: ").append(f.listenerOn ? "yes" : "NO (use the Notification access button)")
                .append("\n  listener connected: ").append(f.listenerConnected ? "yes" : "no")
                .append("\n  seen while this page is open: ").append(f.notifications).append(" (chat ").append(f.messageNotifications)
                .append(", call ").append(f.callNotifications).append(")\n");

        sb.append("\nTELEPHONY AND DIALER\n");
        PackageManager pm = getPackageManager();
        sb.append("  telephony hardware: ").append(pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) ? "yes" : "no").append('\n');
        f.phoneStateGranted = has(Manifest.permission.READ_PHONE_STATE);
        sb.append("  phone-state permission: ").append(f.phoneStateGranted ? "granted" : "NOT granted").append("\n  call state now: ").append(callState).append('\n');
        try {
            RoleManager rm = (RoleManager) getSystemService(Context.ROLE_SERVICE);
            f.dialerAvailable = rm != null && rm.isRoleAvailable(RoleManager.ROLE_DIALER);
            boolean heldByUs = rm != null && f.dialerAvailable && rm.isRoleHeld(RoleManager.ROLE_DIALER);
            TelecomManager tel = (TelecomManager) getSystemService(Context.TELECOM_SERVICE);
            String dialer = tel == null ? null : tel.getDefaultDialerPackage();
            f.dialerHeldByOther = dialer != null && !heldByUs;
            sb.append("  dialer role available: ").append(f.dialerAvailable).append("\n  default dialer: ").append(dialer == null ? "none" : dialer)
                    .append("\n  SMS role available: ").append(rm != null && rm.isRoleAvailable(RoleManager.ROLE_SMS)).append('\n');
        } catch (RuntimeException e) { sb.append("  dialer role: could not read (").append(e.getClass().getSimpleName()).append(")\n"); }
        try {
            List<ResolveInfo> ics = pm.queryIntentServices(new Intent("android.telecom.InCallService"), 0);
            f.inCallServices = ics.size();
            for (ResolveInfo r : ics) sb.append("  call screen service: ").append(r.serviceInfo.packageName).append('\n');
        } catch (RuntimeException ignored) { }

        sb.append("\nBLUETOOTH CALL/MESSAGE EVENTS RECEIVED: ").append(btEvents).append("\n");
        sb.append(has(Manifest.permission.RECEIVE_SMS) ? "  message-event permission: granted\n" : "  message-event permission: not asked (button above)\n");
        String recent = CallMsgProbe.recent();
        sb.append("\nLIVE FEED (newest first; app names and categories only)\n").append(recent.isEmpty() ? "  nothing yet\n" : recent);
        f.btEvents = btEvents;

        sb.append('\n').append(CallMsgFormat.verdict(f)).append("\n\nUNTESTED on the units: results from different head units and phones will differ.");
        lastReport = sb.toString();
        report.setText(lastReport);
    }

    private void copyAndLog() {
        refresh();
        Spike.log("Calls and messages check:\n" + lastReport);
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("Calls and messages check", lastReport));
        Toast.makeText(this, "Copied, and added to the log", Toast.LENGTH_SHORT).show();
    }

    private LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); }

    private Button button(String label, Runnable r) {
        Button bt = new Button(this);
        bt.setAllCaps(false);
        bt.setText(label);
        bt.setOnClickListener(v -> r.run());
        return bt;
    }
}

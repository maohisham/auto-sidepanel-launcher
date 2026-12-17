package com.glass.headunit;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Setup-only test page for a possible karaoke mode: can this unit capture another app's audio, and can we play it back
 * with the vocals taken out. Nothing is added to the panel; the findings are on this page and in the log.
 */
public class VocalProbeActivity extends Activity {

    private static final int REQ_PROJECTION = 31, REQ_MIC = 32;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView out;
    private CheckBox mute, delayed;
    private Spinner usage, focusMode;
    private boolean pendingKaraoke = true;

    private final Runnable redraw = new Runnable() {
        @Override public void run() {
            out.setText(VocalProbe.report(VocalProbeActivity.this) + "\nsteps:\n" + VocalProbe.steps());
            handler.postDelayed(this, 500);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("Karaoke test");
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 24);

        TextView how = new TextView(this);
        how.setTextSize(15f);
        how.setText("1. Start a song in Spotify or YouTube Music first.\n2. Tap a Start button and accept Android's \"start recording\" question.\n"
                + "3. Watch \"captured peak now\": silent while the song plays means that app blocks capture.\n"
                + "The Beep button plays a plain tone with no capture, to see if our sound is audible next to the song.");
        root.addView(how);

        usage = spinner("Our sound as", VocalFocus.USAGES, root);
        focusMode = spinner("Audio focus", VocalFocus.MODES, root);
        delayed = new CheckBox(this);
        delayed.setText("Accept delayed focus");
        root.addView(delayed);
        mute = new CheckBox(this);
        mute.setText("Mute the media volume while running (only useful if ours is not on the media volume)");
        root.addView(mute);

        LinearLayout row = new LinearLayout(this);
        row.addView(button("Start karaoke", () -> begin(true)), weight());
        row.addView(button("Start pass-through", () -> begin(false)), weight());
        row.addView(button("Stop", this::stopNow), weight());
        root.addView(row);
        root.addView(button("Beep with these settings", () -> VocalTone.play(this, usage.getSelectedItemPosition(),
                focusMode.getSelectedItemPosition(), delayed.isChecked())));
        root.addView(button("Copy report and add to log", this::copyAndLog));

        out = new TextView(this);
        out.setTypeface(Typeface.MONOSPACE);
        out.setTextSize(12f);
        out.setTextIsSelectable(true);
        root.addView(out);
        ScrollView sv = new ScrollView(this);   // the controls and the report scroll together: the unit's screen is short
        sv.addView(root);
        setContentView(sv);
    }

    @Override protected void onResume() { super.onResume(); handler.post(redraw); }
    @Override protected void onPause() { super.onPause(); handler.removeCallbacks(redraw); }

    private void begin(boolean karaoke) {
        pendingKaraoke = karaoke;
        VocalProbe.step("Android " + android.os.Build.VERSION.SDK_INT + ", asking for microphone permission (needed for capture)");
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        askProjection();
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        if (code != REQ_MIC) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            VocalProbe.step("microphone permission granted");
            askProjection();
        } else {
            VocalProbe.step("microphone permission DENIED: capture cannot work");
        }
    }

    private void askProjection() {
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        try {
            startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJECTION);
            VocalProbe.step("screen/audio capture question shown");
        } catch (ActivityNotFoundException | SecurityException e) {
            VocalProbe.step("BLOCKED: this unit has no capture permission dialog (" + e.getClass().getSimpleName() + ")");
        }
    }

    @Override protected void onActivityResult(int req, int result, Intent data) {
        if (req != REQ_PROJECTION) return;
        if (result != RESULT_OK || data == null) {
            VocalProbe.step("capture question declined or dismissed (result " + result + ")");
            return;
        }
        VocalProbe.step("capture question accepted");
        Intent i = new Intent(this, VocalProbeService.class)
                .putExtra(VocalProbeService.EXTRA_CODE, result)
                .putExtra(VocalProbeService.EXTRA_DATA, data)
                .putExtra(VocalProbeService.EXTRA_KARAOKE, pendingKaraoke)
                .putExtra(VocalProbeService.EXTRA_USAGE, usage.getSelectedItemPosition())
                .putExtra(VocalProbeService.EXTRA_FOCUS, focusMode.getSelectedItemPosition())
                .putExtra(VocalProbeService.EXTRA_DELAYED, delayed.isChecked())
                .putExtra(VocalProbeService.EXTRA_MUTE, mute.isChecked());
        try { startForegroundService(i); }
        catch (RuntimeException e) { VocalProbe.step("FAILED to start the test service: " + e); }
    }

    private void stopNow() {
        startService(new Intent(this, VocalProbeService.class).setAction("stop"));
    }

    private void copyAndLog() {
        String text = "Karaoke test\n" + VocalProbe.report(this) + "\nsteps:\n" + VocalProbe.steps();
        Spike.log(text);
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("Karaoke test", text));
        Toast.makeText(this, "Copied, and added to the log", Toast.LENGTH_SHORT).show();
    }

    private Spinner spinner(String label, String[] items, LinearLayout root) {
        TextView t = new TextView(this);
        t.setText(label);
        root.addView(t);
        Spinner sp = new Spinner(this);
        sp.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items));
        root.addView(sp);
        return sp;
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

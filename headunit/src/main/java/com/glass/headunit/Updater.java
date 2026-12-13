package com.glass.headunit;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;

/**
 * Updates the app from the GitHub Releases page: looks for a newer release (by itself twice a day, or when asked in
 * Settings), downloads its APK into the app's cache, checks its SHA-256 and its signature against the installed app,
 * and hands it to Android's installer. Nothing here is drawn on the panel: an update puts a dot on Settings → Setup and,
 * once per version and never mid-drive, an Android notification (see UpdateNotice).
 */
final class Updater {

    private static final String PREFS = "updates", AUTHORITY_SUFFIX = ".updates";
    private static Updater instance;

    private final Context app;
    private final SharedPreferences sp;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean checking, downloading;
    private volatile String status = "";

    private Updater(Context c) {
        app = c.getApplicationContext();
        sp = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static synchronized Updater get(Context c) {
        if (instance == null) instance = new Updater(c);
        return instance;
    }

    /** The installed version, e.g. "0.10.3-headunit". */
    String installedVersion() {
        try { return app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionName; }
        catch (Exception e) { return ""; }
    }

    /** The newest release seen, if it is newer than the installed app; else null. */
    UpdateCheck.Release available() {
        String v = sp.getString("version", "");
        if (v.isEmpty() || !UpdateCheck.newer(installedVersion(), v)) return null;
        return new UpdateCheck.Release(v, sp.getString("url", ""), sp.getString("name", ""), sp.getLong("size", -1), sp.getString("sha", ""));
    }

    /** What the Settings page shows under the buttons: the last check's result, or the download's progress. */
    String status() { return status; }

    boolean busy() { return checking || downloading; }

    /** True when this release's APK is downloaded and checked, so Install needs no download. */
    boolean ready(UpdateCheck.Release r) {
        return r != null && apk().isFile() && r.version.equals(sp.getString("readyVersion", ""));
    }

    /** Looks by itself when the setting is on and the last look is EVERY_MS old. Safe to call often. */
    void checkIfDue() {
        if (!Settings.of(app).autoUpdateCheck() || checking) return;
        notifyIfNew();   // a notice held back during a drive goes up at the next chance
        if (!UpdateCheck.due(sp.getLong("lastCheck", 0), System.currentTimeMillis())) return;
        check(this::notifyIfNew);
    }

    /** Posts the update notice when a release is waiting that has had no notice yet, unless a drive is under way. */
    void notifyIfNew() {
        UpdateCheck.Release r = available();
        if (r == null) return;
        // a drive under way, or the first minutes after the unit starts (the car is usually just pulling away)
        boolean driving = DriveRecorder.drivingSince() > 0 || android.os.SystemClock.elapsedRealtime() < 5 * 60_000L;
        if (!UpdateCheck.shouldNotify(installedVersion(), r.version, sp.getString("notified", ""), driving)) return;
        if (UpdateNotice.post(app, r)) {
            sp.edit().putString("notified", r.version).apply();
            Spike.log("update: notice posted for " + r.version);
        }
    }

    /** The App updates page is showing this release: no notice is needed for it any more. */
    void seen(UpdateCheck.Release r) {
        if (r == null) return;
        UpdateNotice.cancel(app);
        if (!r.version.equals(sp.getString("notified", ""))) sp.edit().putString("notified", r.version).apply();
    }

    /** Asks GitHub for the latest release, in the background; done (if any) runs on the main thread afterwards. */
    void check(Runnable done) {
        if (checking) return;
        checking = true;
        status = "Checking…";
        new Thread(() -> {
            String body = get(UpdateCheck.LATEST_URL);
            UpdateCheck.Release r = UpdateCheck.parse(body);
            String msg;
            if (body == null) {
                msg = "Couldn't reach GitHub. Try again when there's a signal.";
            } else {
                sp.edit().putLong("lastCheck", System.currentTimeMillis()).apply();
                if (r == null) {
                    msg = "The latest release has no APK to install.";
                } else {
                    sp.edit().putString("version", r.version).putString("url", r.apkUrl).putString("name", r.apkName)
                            .putLong("size", r.size).putString("sha", r.sha256).apply();
                    msg = UpdateCheck.newer(installedVersion(), r.version) ? "Version " + r.version + " is ready to download." : "You have the latest version.";
                }
            }
            Spike.log("update: checked, " + msg);
            status = msg;
            checking = false;
            if (done != null) main.post(done);
        }, "update-check").start();
    }

    /** Downloads and checks the release's APK, in the background; done runs on the main thread with true when it is ready to install. */
    void download(UpdateCheck.Release r, java.util.function.Consumer<Boolean> done) {
        if (downloading || r == null) return;
        downloading = true;
        status = "Downloading…";
        new Thread(() -> {
            String err = fetch(r);
            boolean ok = err == null;
            if (ok) sp.edit().putString("readyVersion", r.version).apply();
            else { apk().delete(); sp.edit().remove("readyVersion").apply(); }
            status = ok ? "Downloaded " + r.version + ", not installed yet. Tap Install on Android's next screen. If it closes, tap Install here again." : err;
            Spike.log("update: download of " + r.version + (ok ? " ready" : " failed: " + err));
            downloading = false;
            main.post(() -> done.accept(ok));
        }, "update-download").start();
    }

    /**
     * Opens Android's installer on the downloaded APK. The first time, Android asks to allow "install unknown apps"
     * for this app: that page opens instead, and Install is tapped again after.
     */
    void install(Activity a) {
        if (!a.getPackageManager().canRequestPackageInstalls()) {
            status = "Allow \"Install unknown apps\" for Auto Panel Launcher, then come back and tap Install.";
            Spike.log("update: asking for 'install unknown apps'");
            Intents.safeStart(a, new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + a.getPackageName())), "install unknown apps");
            return;
        }
        File f = apk();
        if (!f.isFile()) { status = "The download is gone. Tap Download again."; return; }
        Uri uri = androidx.core.content.FileProvider.getUriForFile(a, a.getPackageName() + AUTHORITY_SUFFIX, f);
        Intent i = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        // CLEAR_TASK: start the installer fresh. Without it, an installer task left open from an earlier update can come
        // back showing its old "App installed" screen instead of the new install prompt.
        status = "Downloaded " + sp.getString("version", "") + ", not installed yet. Tap Install on Android's screen. If it closes, tap Install here again.";
        sp.edit().putBoolean("installing", true).apply();   // the panel opens again by itself after this install
        Spike.log("update: opening the installer");
        if (!Intents.safeStart(a, i, "the package installer")) sp.edit().putBoolean("installing", false).apply();
    }

    /** True once, after an install this app started: the panel then opens again by itself. */
    boolean takeInstalling() {
        boolean was = sp.getBoolean("installing", false);
        if (was) sp.edit().putBoolean("installing", false).remove("readyVersion").apply();
        apk().delete();
        return was;
    }

    private File apk() { return new File(new File(app.getCacheDir(), "updates"), "update.apk"); }

    /** Downloads into update.apk and checks it; returns null when it is good, else what went wrong in the user's words. */
    private String fetch(UpdateCheck.Release r) {
        File dir = new File(app.getCacheDir(), "updates");
        dir.mkdirs();
        File part = new File(dir, "update.apk.part");
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(r.apkUrl).openConnection();
            c.setConnectTimeout(10_000);
            c.setReadTimeout(30_000);
            c.setRequestProperty("User-Agent", "AutoPanelLauncher");
            if (c.getResponseCode() != 200) return "The download failed (" + c.getResponseCode() + "). Try again later.";
            long total = r.size > 0 ? r.size : c.getContentLengthLong();
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            long got = 0;
            int lastPct = -1;
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(part)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    sha.update(buf, 0, n);
                    got += n;
                    if (total > 0) {
                        int pct = (int) (got * 100 / total);
                        if (pct != lastPct) { lastPct = pct; status = "Downloading… " + Math.min(pct, 100) + "%"; }
                    }
                }
            }
            if (r.size > 0 && got != r.size) return "The download was cut short. Try again.";
            if (!r.sha256.isEmpty() && !r.sha256.equals(hex(sha.digest()))) return "The download doesn't match the release (SHA-256). Try again.";
            String sig = checkSignature(part);
            if (sig != null) return sig;
            File f = apk();
            f.delete();
            if (!part.renameTo(f)) return "Couldn't save the download.";
            return null;
        } catch (Exception e) {
            return "The download failed (" + e.getClass().getSimpleName() + "). Try again when there's a signal.";
        } finally {
            if (c != null) c.disconnect();
            part.delete();
        }
    }

    /** Null when the APK is this app, newer, and signed with the same key; else why Android would refuse it. */
    private String checkSignature(File f) {
        PackageManager pm = app.getPackageManager();
        PackageInfo got = pm.getPackageArchiveInfo(f.getPath(), PackageManager.GET_SIGNING_CERTIFICATES);
        if (got == null) return "The download isn't a readable APK.";
        if (!app.getPackageName().equals(got.packageName)) return "The download is a different app (" + got.packageName + ").";
        try {
            PackageInfo mine = pm.getPackageInfo(app.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
            if (got.getLongVersionCode() <= mine.getLongVersionCode()) return "The release isn't newer than the installed app.";
            if (got.signingInfo == null || mine.signingInfo == null) return null;   // can't tell: the installer has the last word
            Signature[] a = mine.signingInfo.getApkContentsSigners(), b = got.signingInfo.getApkContentsSigners();
            if (!Arrays.equals(a, b)) {
                return "The release is signed with a different key from the installed app, so Android won't install it over this one.";
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private static String get(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(10000);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setRequestProperty("User-Agent", "AutoPanelLauncher");
            if (c.getResponseCode() != 200) return null;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String l;
                while ((l = br.readLine()) != null) sb.append(l).append('\n');
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) sb.append(String.format(java.util.Locale.ROOT, "%02x", x));
        return sb.toString();
    }
}

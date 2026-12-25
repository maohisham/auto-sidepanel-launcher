package com.glass.headunit;

import android.content.Context;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Keeps the odometer the same on the unit and in a Home Assistant number helper, both ways. It first reads the helper:
 * a number the unit did not write itself was set in Home Assistant and becomes a reading (with the km driven since it was
 * set kept). Then it writes the unit's own estimate when that differs. Never while a drive is open.
 */
final class OdoSync {

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "odo-sync"); t.setDaemon(true); return t; });

    private OdoSync() { }

    /** Syncs in the background when it is turned on. */
    static void kick(Context c) { kick(c, 0); }

    /** After a delay: the drive that just ended is still open for a moment. */
    static void kick(Context c, long delayMs) {
        final Context app = c.getApplicationContext();
        if (!Settings.of(app).odoSyncOn()) return;
        WORKER.execute(() -> {
            if (delayMs > 0) { try { Thread.sleep(delayMs); } catch (InterruptedException e) { return; } }
            run(app, false);
        });
    }

    /** The "Sync now" button: syncs and says what happened. */
    static void now(Context c, boolean acceptFarOff, java.util.function.Consumer<String> result) {
        final Context app = c.getApplicationContext();
        WORKER.execute(() -> {
            String msg = run(app, acceptFarOff);
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> result.accept(msg));
        });
    }

    private static synchronized String run(Context c, boolean acceptFarOff) {
        Settings s = Settings.of(c);
        String base = HaRules.baseOf(s.haUrl()), entity = s.odoEntity(), token = s.haToken();
        String note;
        if (base == null) note = "Save the webhook address first.";
        else if (token.isEmpty()) note = "Paste the access token first.";
        else if (!OdoSyncRules.validEntity(entity)) note = "The helper name must look like input_number.car_odometer.";
        else if (DriveTrip.trip().isTripActive()) note = "Waiting for the drive to end.";
        else note = sync(c, s, base, entity, token, acceptFarOff);
        s.setOdoSyncNote(note);
        return note;
    }

    private static String sync(Context c, Settings s, String base, String entity, String token, boolean acceptFarOff) {
        String[] got = request("GET", base + "/api/states/" + entity, token, null);
        if (got[0].equals("-1")) return "Couldn't reach Home Assistant.";
        if (got[0].equals("401") || got[0].equals("403")) return "Home Assistant refused the token.";
        if (got[0].equals("404")) return "Home Assistant has no helper called " + entity + ".";
        if (!got[0].startsWith("2")) return "Home Assistant said " + got[0] + ".";
        OdoSyncRules.Reading r = OdoSyncRules.parse(got[1]);
        Mileage.State m = s.mileageState();
        long now = System.currentTimeMillis();
        String took = "";
        if (OdoSyncRules.setThere(r, m)) {
            int mine = Mileage.odometer(m);
            if (m.enteredAt > 0 && !acceptFarOff && OdoSyncRules.farFromEstimate(mine, r.km)) {
                // not applied, and nothing written back: it may be another car's helper, and writing would overwrite it
                Spike.log("odo sync: held back " + r.km + " km from Home Assistant, far from this unit's " + mine);
                return "Held back: Home Assistant says " + String.format(java.util.Locale.US, "%,d", r.km) + " km but this unit thinks "
                        + String.format(java.util.Locale.US, "%,d", mine) + " km. Check the helper is this car's own. If it is right, press \"Take Home Assistant's number\".";
            }
            if (m.enteredAt > 0) Mileage.enterReadingAt(m, r.km, now, OdoSyncRules.kmSince(DriveLog.all(c), r.changedAt));
            else Mileage.enterOdometer(m, r.km, now);
            m.syncKm = r.km;
            s.setMileageState(m);
            took = "Took " + String.format(java.util.Locale.US, "%,d", r.km) + " km from Home Assistant. ";
            Spike.log("odo sync: took " + r.km + " km set in Home Assistant");
            CarStatus.send(c);
        }
        if (m.enteredAt == 0) return took.isEmpty() ? "No reading yet: set the helper in Home Assistant, or enter one here." : took.trim();
        int est = Mileage.odometer(m);
        String km = String.format(java.util.Locale.US, "%,d", est);
        if (r != null && r.km == est) {
            m.syncKm = est;
            s.setMileageState(m);
            return took + "In step at " + km + " km.";
        }
        String[] put = request("POST", base + "/api/services/input_number/set_value", token, OdoSyncRules.body(entity, est));
        if (!put[0].startsWith("2")) return took + "Couldn't write to Home Assistant (" + put[0] + ").";
        m = s.mileageState();
        m.syncKm = est;
        s.setMileageState(m);
        Spike.log("odo sync: wrote " + est + " km to Home Assistant");
        return took + "Sent " + km + " km to Home Assistant.";
    }

    /** {HTTP status or -1, body}. The token is only sent as a header and never logged. */
    private static String[] request(String method, String url, String token, String json) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout(10_000);
            c.setReadTimeout(10_000);
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("User-Agent", "GlassPanel");
            if (json != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                try (OutputStream o = c.getOutputStream()) { o.write(json.getBytes(StandardCharsets.UTF_8)); }
            }
            int code = c.getResponseCode();
            String body = "";
            try (InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream()) {
                if (in != null) body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            return new String[]{String.valueOf(code), body};
        } catch (Exception e) {
            return new String[]{"-1", ""};
        } finally {
            if (c != null) c.disconnect();
        }
    }
}

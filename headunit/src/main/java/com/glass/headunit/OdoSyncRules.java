package com.glass.headunit;

import org.json.JSONObject;

import java.util.List;

/** What the two-way odometer sync reads from Home Assistant and how it uses it. Pure. */
final class OdoSyncRules {

    /** A number helper's value and when Home Assistant last changed it (ms, 0 when unknown). */
    static final class Reading {
        final int km;
        final long changedAt;
        Reading(int km, long changedAt) { this.km = km; this.changedAt = changedAt; }
    }

    private OdoSyncRules() { }

    static boolean validEntity(String id) { return id != null && id.matches("input_number\\.[a-z0-9_]+"); }

    /** The default helper name for a car: input_number.<car>_odometer. */
    static String defaultEntity(String carName) { return "input_number." + carName + "_odometer"; }

    /** The answer of /api/states/<entity>; null when it isn't a usable number (unknown, unavailable, zero or less). */
    static Reading parse(String json) {
        try {
            JSONObject o = new JSONObject(json);
            double v = Double.parseDouble(o.getString("state").trim());
            if (Double.isNaN(v) || v <= 0) return null;
            long at = 0;
            try { at = java.time.OffsetDateTime.parse(o.getString("last_changed")).toInstant().toEpochMilli(); } catch (Exception ignored) { }
            return new Reading((int) Math.round(v), at);
        } catch (Exception e) { return null; }
    }

    /** Set in Home Assistant by someone: the number is not the one this unit last wrote or took. */
    static boolean setThere(Reading r, Mileage.State s) { return r != null && r.km != s.syncKm; }

    /** GPS km of the drives that began after the reading was set. */
    /**
     * A number set in Home Assistant that is far from this car's own estimate: most likely the other car's helper, or a
     * typo. Held back until the user accepts it. A first reading (no estimate yet) is never held back.
     */
    static boolean farFromEstimate(int estimateKm, int haKm) {
        return Math.abs(haKm - estimateKm) > Math.max(1000, estimateKm / 20);
    }

    static double kmSince(List<DriveStats.Drive> drives, long changedAt) {
        if (changedAt <= 0) return 0;
        double km = 0;
        for (DriveStats.Drive d : drives) if (d.start >= changedAt) km += d.km;
        return km;
    }

    static String body(String entity, int km) {
        try { return new JSONObject().put("entity_id", entity).put("value", km).toString(); } catch (Exception e) { return "{}"; }
    }
}

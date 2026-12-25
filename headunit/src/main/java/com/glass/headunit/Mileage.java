package com.glass.headunit;

import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.TimeZone;

/**
 * The car's odometer, next service and road tax renewal, entered by hand on the unit. The odometer is estimated
 * between entries from the GPS distance, corrected by what each new entry shows; the service due date is estimated
 * from the average driving. Pure.
 */
final class Mileage {

    /** A reading teaches the factor after this much GPS distance; a pair whose ratio is outside the limits is a typo and is ignored. */
    static final double MIN_KM_FOR_FACTOR = 30, FACTOR_MIN = 0.9, FACTOR_MAX = 1.1;
    /** The weight (GPS km) given to a factor learned before readings were pooled. */
    static final double LEGACY_FACTOR_KM = 300;
    static final int SOON_KM = 500, SOON_DAYS = 14, ROAD_TAX_SOON_DAYS = 30;
    static final int SERVICE_EVERY_KM = 10_000, SERVICE_EVERY_MONTHS = 6;
    private static final long DAY_MS = 86_400_000L;

    /** What is kept on the unit. Dates are "yyyy-MM-dd"; -1 or null when not entered. */
    static final class State {
        int enteredKm;
        long enteredAt;
        double gpsKmSince;
        double factor = 1.0;
        int syncKm = -1;       // the number last written to or taken from Home Assistant, -1 for none
        double skipKm;         // GPS km of the drive under way that a reading already covered (typed during the drive)
        long skipTripStart;    // which drive that was (its start), 0 for none
        double calOdoKm, calGpsKm;   // every accepted pair of readings added up: factor = calOdoKm / calGpsKm
        String lastServiceDate;
        int lastServiceKm = -1;
        String nextServiceDate;
        int nextServiceKm = -1;
        String roadTaxDate;
        String sentLevels = "";   // the reminders already sent for this service, "|soon|overdue"

        String toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("enteredKm", enteredKm).put("enteredAt", enteredAt).put("gpsKmSince", gpsKmSince).put("factor", factor)
                        .put("syncKm", syncKm).put("skipKm", skipKm).put("skipTripStart", skipTripStart).put("calOdoKm", calOdoKm).put("calGpsKm", calGpsKm)
                        .put("lastServiceKm", lastServiceKm).put("nextServiceKm", nextServiceKm).put("sentLevels", sentLevels);
                if (lastServiceDate != null) o.put("lastServiceDate", lastServiceDate);
                if (nextServiceDate != null) o.put("nextServiceDate", nextServiceDate);
                if (roadTaxDate != null) o.put("roadTaxDate", roadTaxDate);
            } catch (Exception ignored) { }
            return o.toString();
        }

        static State fromJson(String s) {
            State st = new State();
            if (s == null || s.isEmpty()) return st;
            try {
                JSONObject o = new JSONObject(s);
                st.enteredKm = o.optInt("enteredKm"); st.enteredAt = o.optLong("enteredAt"); st.gpsKmSince = o.optDouble("gpsKmSince", 0);
                st.factor = o.optDouble("factor", 1.0); st.lastServiceKm = o.optInt("lastServiceKm", -1); st.nextServiceKm = o.optInt("nextServiceKm", -1);
                st.sentLevels = o.optString("sentLevels", "");
                st.syncKm = o.optInt("syncKm", -1);
                st.skipKm = o.optDouble("skipKm", 0); st.skipTripStart = o.optLong("skipTripStart");
                st.calOdoKm = o.optDouble("calOdoKm", 0); st.calGpsKm = o.optDouble("calGpsKm", 0);
                if (st.calGpsKm <= 0 && st.factor != 1.0) { st.calGpsKm = LEGACY_FACTOR_KM; st.calOdoKm = LEGACY_FACTOR_KM * st.factor; }
                st.lastServiceDate = o.has("lastServiceDate") ? o.getString("lastServiceDate") : null;
                st.nextServiceDate = o.has("nextServiceDate") ? o.getString("nextServiceDate") : null;
                st.roadTaxDate = o.has("roadTaxDate") ? o.getString("roadTaxDate") : null;
            } catch (Exception ignored) { }
            return st;
        }
    }

    /** Worked out from the state, the drives and today. Null fields are unknown or not entered. */
    static final class Status {
        int odometerKm;
        Integer kmLeft, daysLeft, roadTaxDaysLeft;
        String dueEstimate, lastServiceDate, nextServiceDate, roadTaxDate;
        int lastServiceKm = -1, nextServiceKm = -1;
    }

    private Mileage() { }

    static int odometer(State s) { return odometer(s, 0); }

    /** With the drive still under way: its GPS km so far are not in the state until the drive ends. */
    static int odometer(State s, double liveGpsKm) { return (int) Math.round(s.enteredKm + (s.gpsKmSince + Math.max(0, liveGpsKm)) * s.factor); }

    /** The km of the drive under way (start ms, km so far) that no reading has covered yet. */
    static double liveNet(State s, long tripStart, double liveKm) {
        double covered = tripStart != 0 && tripStart == s.skipTripStart ? s.skipKm : 0;
        return Math.max(0, liveKm - covered);
    }

    static void enterOdometer(State s, int km, long now) { enterOdometer(s, km, now, 0, 0); }

    /**
     * A reading from the car. Each reading with enough GPS distance since the one before adds a pair (odometer km,
     * GPS km) to a running total, and the factor is the total ratio, so long stretches count for more than short ones
     * and no one reading can swing it. A pair that is far off (a typo) is left out.
     * A reading typed while a drive is open already includes that drive so far: those km count in the pair, and are
     * remembered (tripStart, liveKm) so that only the km after the reading are added when the drive ends.
     */
    static void enterOdometer(State s, int km, long now, long tripStart, double liveKm) {
        learn(s, km, s.gpsKmSince + liveNet(s, tripStart, liveKm));
        s.enteredKm = km;
        s.enteredAt = now;
        s.gpsKmSince = 0;
        s.skipKm = tripStart != 0 ? Math.max(0, liveKm) : 0;
        s.skipTripStart = tripStart;
    }

    private static void learn(State s, int km, double since) {
        if (s.enteredAt > 0 && since >= MIN_KM_FOR_FACTOR) {
            double odo = km - s.enteredKm, f = odo / since;
            if (f >= FACTOR_MIN && f <= FACTOR_MAX) {
                s.calOdoKm += odo; s.calGpsKm += since;
                s.factor = s.calOdoKm / s.calGpsKm;
            }
        }
    }

    /**
     * A reading that was set somewhere else (Home Assistant) and reaches the unit later. gpsAfter is the GPS km driven
     * since it was set: they are already in gpsKmSince, so they stay as the km after the reading, and the learning
     * only sees the km before it. Call with no drive open.
     */
    static void enterReadingAt(State s, int km, long now, double gpsAfter) {
        double after = Math.max(0, Math.min(gpsAfter, s.gpsKmSince));
        learn(s, km, s.gpsKmSince - after);
        s.enteredKm = km;
        s.enteredAt = now;
        s.gpsKmSince = after;
        s.skipKm = 0;
        s.skipTripStart = 0;
    }

    /** A drive ended with gpsKm in all; the part a reading already covered is not added again. */
    static void addDrive(State s, long tripStart, double gpsKm) {
        double covered = tripStart != 0 && tripStart == s.skipTripStart ? s.skipKm : 0;
        s.skipKm = 0; s.skipTripStart = 0;
        addDrive(s, gpsKm - covered);
    }

    static void addDrive(State s, double gpsKm) { if (gpsKm > 0) s.gpsKmSince += gpsKm; }

    /** A new next service clears the reminders already sent. */
    static void setNextService(State s, int km, String date) {
        s.nextServiceKm = km;
        s.nextServiceDate = date;
        s.sentLevels = "";
    }

    /** Average km a day over the last 30 days; 0 until there is a week of drives to go on. */
    static double kmPerDay(List<DriveStats.Drive> drives, long now) {
        long earliest = Long.MAX_VALUE;
        double km = 0;
        for (DriveStats.Drive d : drives) {
            earliest = Math.min(earliest, d.start);
            if (d.start >= now - 30 * DAY_MS) km += d.km;
        }
        if (earliest == Long.MAX_VALUE || now - earliest < 7 * DAY_MS) return 0;
        return km / 30.0;
    }

    private static LocalDate today(long now, TimeZone tz) { return Instant.ofEpochMilli(now).atZone(ZoneId.of(tz.getID())).toLocalDate(); }

    private static LocalDate date(String s) { try { return s == null ? null : LocalDate.parse(s); } catch (Exception e) { return null; } }

    static Status status(State s, List<DriveStats.Drive> drives, long now, TimeZone tz) { return status(s, drives, now, tz, 0); }

    static Status status(State s, List<DriveStats.Drive> drives, long now, TimeZone tz, double liveGpsKm) {
        Status st = new Status();
        LocalDate today = today(now, tz);
        st.odometerKm = odometer(s, s.enteredAt > 0 ? liveGpsKm : 0);
        st.lastServiceDate = s.lastServiceDate; st.lastServiceKm = s.lastServiceKm;
        st.nextServiceDate = s.nextServiceDate; st.nextServiceKm = s.nextServiceKm; st.roadTaxDate = s.roadTaxDate;
        if (s.nextServiceKm >= 0) st.kmLeft = s.nextServiceKm - st.odometerKm;
        LocalDate next = date(s.nextServiceDate);
        if (next != null) st.daysLeft = (int) ChronoUnit.DAYS.between(today, next);
        LocalDate road = date(s.roadTaxDate);
        if (road != null) st.roadTaxDaysLeft = (int) ChronoUnit.DAYS.between(today, road);
        LocalDate byKm = null;
        double perDay = kmPerDay(drives, now);
        if (st.kmLeft != null && perDay > 0) byKm = today.plusDays(Math.max(0, (long) Math.ceil(st.kmLeft / perDay)));
        LocalDate due = byKm == null ? (perDay > 0 ? next : null) : next == null || byKm.isBefore(next) ? byKm : next;
        if (due != null) st.dueEstimate = due.toString();
        return st;
    }

    /** "soon" or "overdue" when that kilometre reminder is due and not sent yet for this service, else null. */
    static String kmReminder(State s, Status st) {
        if (st.kmLeft == null) return null;
        if (st.kmLeft < 0) return s.sentLevels.contains("|overdue") ? null : "overdue";
        if (st.kmLeft <= SOON_KM && !s.sentLevels.contains("|soon") && !s.sentLevels.contains("|overdue")) return "soon";
        return null;
    }

    static void markSent(State s, String level) { s.sentLevels = s.sentLevels + "|" + level; }

    /** Service done today: the last service is now, and the next is suggested 10,000 km and 6 months on. */
    static void serviceDone(State s, long now, TimeZone tz) {
        LocalDate today = today(now, tz);
        s.lastServiceDate = today.toString();
        s.lastServiceKm = odometer(s);
        setNextService(s, s.lastServiceKm + SERVICE_EVERY_KM, today.plusMonths(SERVICE_EVERY_MONTHS).toString());
    }

    /** One line for the start-of-drive card while something is near or overdue (the most urgent), else null. */
    static String cardLine(Status st) {
        if (st.kmLeft != null && st.kmLeft < 0) return "Service overdue by ≈ " + String.format(java.util.Locale.US, "%,d", -st.kmLeft) + " km";
        if (st.daysLeft != null && st.daysLeft < 0) return "Service overdue by " + days(-st.daysLeft);
        if (st.roadTaxDaysLeft != null && st.roadTaxDaysLeft < 0) return "Road tax and insurance overdue by " + days(-st.roadTaxDaysLeft);
        if (st.kmLeft != null && st.kmLeft <= SOON_KM) return "Service due in ≈ " + String.format(java.util.Locale.US, "%,d", st.kmLeft) + " km";
        if (st.daysLeft != null && st.daysLeft <= SOON_DAYS) return st.daysLeft == 0 ? "Service due today" : "Service due in " + days(st.daysLeft);
        if (st.roadTaxDaysLeft != null && st.roadTaxDaysLeft <= ROAD_TAX_SOON_DAYS)
            return st.roadTaxDaysLeft == 0 ? "Road tax and insurance due today" : "Road tax and insurance due in " + days(st.roadTaxDaysLeft);
        return null;
    }

    private static String days(int n) { return n + (n == 1 ? " day" : " days"); }
}

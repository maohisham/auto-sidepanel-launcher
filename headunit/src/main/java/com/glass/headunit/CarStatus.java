package com.glass.headunit;

import android.content.Context;

import java.util.TimeZone;

/** The car's mileage, service and road tax: updated after each drive, and sent to Home Assistant when they change. */
final class CarStatus {

    private CarStatus() { }

    static Mileage.Status status(Context c) {
        long now = System.currentTimeMillis();
        Mileage.State m = Settings.of(c).mileageState();
        double[] live = liveTrip(now);   // the drive under way counts too, not only after it ends
        return Mileage.status(m, DriveLog.all(c), now, TimeZone.getDefault(), Mileage.liveNet(m, (long) live[0], live[1]));
    }

    /** The drive under way as {start ms, km so far}, or zeros when there is none. */
    static double[] liveTrip(long now) {
        EcoScore trip = DriveTrip.trip();
        return trip.isTripActive() ? new double[]{trip.tripStartMs(), trip.calculate(now).distanceKm} : new double[]{0, 0};
    }

    /** A drive ended: its distance goes into the odometer estimate (once an odometer reading was entered). */
    static void afterDrive(Context c, DriveStats.Drive d) {
        Settings s = Settings.of(c);
        Mileage.State m = s.mileageState();
        if (m.enteredAt > 0 && d != null) { Mileage.addDrive(m, d.start, d.km); s.setMileageState(m); }
    }

    /** Sends the status, and a km reminder when one is due (each only once per service). */
    static void send(Context c) {
        Settings s = Settings.of(c);
        if (!s.haOn()) return;
        Mileage.State m = s.mileageState();
        if (m.enteredAt == 0 && m.nextServiceKm < 0 && m.nextServiceDate == null && m.roadTaxDate == null) return;   // nothing entered yet
        Mileage.Status st = status(c);
        long now = System.currentTimeMillis();
        String car = s.haCarName();
        HaSender h = HaSender.get(c);
        h.enqueue(HaMessage.status(car, now, st));
        String level = Mileage.kmReminder(m, st);
        if (level != null && st.kmLeft != null) {
            String name = car.substring(0, 1).toUpperCase(java.util.Locale.US) + car.substring(1).replace('_', ' ');
            String text = level.equals("overdue") ? name + ": service overdue by ≈ " + (-st.kmLeft) + " km" : name + ": service due in ≈ " + st.kmLeft + " km";
            h.enqueue(HaMessage.reminder(car, now, level, st.kmLeft, text));
            Mileage.markSent(m, level);
            s.setMileageState(m);
            Spike.log("mileage: sent the " + level + " service reminder");
        }
    }
}

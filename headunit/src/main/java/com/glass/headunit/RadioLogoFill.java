package com.glass.headunit;

import android.content.Context;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Finds a logo by name for every station that has none, once per station per run, in the background. Needs a signal. */
final class RadioLogoFill {

    private static final Set<String> tried = new HashSet<>();
    private static boolean running;

    private RadioLogoFill() { }

    /** Starts the lookup when some station has no logo and was not tried yet; onDone runs on a worker thread when the list changed. */
    static synchronized void run(final Context ctx, final Runnable onDone) {
        if (running) return;
        final Settings s = Settings.of(ctx);
        final java.util.List<String> todo = new java.util.ArrayList<>();
        for (RadioStations.Station st : s.radioStations()) if (st.logo.isEmpty() && !tried.contains(st.name)) todo.add(st.name);
        if (todo.isEmpty()) return;
        running = true;
        new Thread(() -> {
            boolean changed = false;
            for (String name : todo) {
                synchronized (RadioLogoFill.class) { tried.add(name); }
                try {
                    String logo = RadioLogoSeed.forName(name);   // the address from his Home Assistant page, if it still gives a picture
                    if (logo != null && !RadioLogos.works(ctx, logo)) logo = null;
                    if (logo == null) logo = pick(name, RadioBrowser.search(name, true));   // Malaysian stations first,
                    if (logo == null) logo = pick(name, RadioBrowser.search(name, false));   // then the world
                    if (logo == null) continue;
                    List<RadioStations.Station> now = s.radioStations();
                    List<RadioStations.Station> next = RadioStations.withLogo(now, name, logo);
                    if (next != now) { s.setRadioStations(next); changed = true; }
                } catch (Exception e) {
                    synchronized (RadioLogoFill.class) { tried.remove(name); }   // no signal: try again next time
                    break;
                }
            }
            synchronized (RadioLogoFill.class) { running = false; }
            if (changed && onDone != null) onDone.run();
        }).start();
    }

    /** The logo of the best answer that has one (score 60 or more), or null. */
    static String pick(String name, List<RadioPick.Cand> cands) {
        for (RadioPick.Cand c : RadioPick.rank(name, cands, 60)) if (!c.logo.isEmpty()) return c.logo;
        return null;
    }
}

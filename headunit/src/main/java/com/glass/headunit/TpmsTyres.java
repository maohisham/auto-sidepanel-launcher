package com.glass.headunit;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * The four tyres' latest readings and what they mean. Plain Java so the rules can be tested.
 * Position 0 FL, 1 FR, 2 RL, 3 RR. Nothing here is saved: a tyre that has not been heard from for 15 minutes counts as unknown.
 * The tag is hidden when everything is fine; a low or leaking tyre shows it, and it clears itself when the pressure recovers.
 */
final class TpmsTyres {

    static final String[] NAMES = {"FL", "FR", "RL", "RR"};
    static final String[] LONG_NAMES = {"Front left", "Front right", "Rear left", "Rear right"};
    static final long STALE_MS = 15 * 60_000L;
    static final long LEAK_WINDOW_MS = 10 * 60_000L;
    static final float LEAK_DROP_BAR = 0.20f;   // this much lost inside the window is a fast leak
    static final float LOW_CLEAR_BAR = 0.05f;   // low clears only this far above the limit, so a reading on the line does not flicker

    static final int NONE = 0, LOW = 1, LEAK = 2;

    private static final class Sample { final long at; final float bar; Sample(long at, float bar) { this.at = at; this.bar = bar; } }

    private static final class Tyre {
        final Deque<Sample> history = new ArrayDeque<>();
        float bar, tempC;
        int battery = -1;
        boolean alarm, lowLatched;
        long lastAt;
    }

    /** What the top row shows: empty text means nothing at all. */
    static final class Tag {
        final String text;
        final int level;
        final String description;
        Tag(String text, int level, String description) { this.text = text; this.level = level; this.description = description; }
        static final Tag NONE_TAG = new Tag("", NONE, "");
    }

    private final Tyre[] tyres = {new Tyre(), new Tyre(), new Tyre(), new Tyre()};

    synchronized void update(int pos, float bar, float tempC, int battery, boolean alarm, long now) {
        if (pos < 0 || pos > 3) return;
        Tyre t = tyres[pos];
        t.bar = bar; t.tempC = tempC; t.battery = battery; t.alarm = alarm; t.lastAt = now;
        Sample last = t.history.peekLast();
        if (last != null && now - last.at < 5_000) t.history.removeLast();   // at most one sample every 5 s
        t.history.addLast(new Sample(now, bar));
        while (!t.history.isEmpty() && now - t.history.peekFirst().at > LEAK_WINDOW_MS) t.history.removeFirst();
    }

    /** Adds an older sample (used by the demo to show a leak without waiting ten minutes). */
    synchronized void addEarlier(int pos, float bar, long at) {
        if (pos < 0 || pos > 3) return;
        Tyre t = tyres[pos];
        if (t.history.isEmpty()) t.history.addFirst(new Sample(at, bar));
    }

    synchronized void clear() { for (int i = 0; i < 4; i++) tyres[i] = new Tyre(); }

    synchronized boolean hasData(int pos, long now) { return pos >= 0 && pos < 4 && tyres[pos].lastAt != 0 && now - tyres[pos].lastAt <= STALE_MS; }
    synchronized float bar(int pos) { return tyres[pos].bar; }
    synchronized float tempC(int pos) { return tyres[pos].tempC; }
    synchronized int battery(int pos) { return tyres[pos].battery; }
    synchronized boolean alarm(int pos) { return tyres[pos].alarm; }
    synchronized long ageMs(int pos, long now) { return tyres[pos].lastAt == 0 ? -1 : now - tyres[pos].lastAt; }

    /** NONE, LOW or LEAK for one tyre (unknown counts as NONE). Updates the low latch, so call it about once a second. */
    synchronized int level(int pos, long now, float lowBar) {
        if (!hasData(pos, now)) { if (pos >= 0 && pos < 4) tyres[pos].lowLatched = false; return NONE; }
        Tyre t = tyres[pos];
        float max = t.bar;
        for (Sample s : t.history) if (now - s.at <= LEAK_WINDOW_MS && s.bar > max) max = s.bar;
        if (max - t.bar >= LEAK_DROP_BAR) return LEAK;
        if (t.lowLatched) { if (t.bar >= lowBar + LOW_CLEAR_BAR) t.lowLatched = false; }
        else if (t.bar < lowBar) t.lowLatched = true;
        return t.lowLatched ? LOW : NONE;
    }

    /** The tag for the top row: the worst tyre (a leak before a low one, then the lowest pressure), and how many more there are. */
    synchronized Tag tag(long now, float lowBar) {
        int worst = -1, worstLevel = NONE, problems = 0;
        for (int i = 0; i < 4; i++) {
            int l = level(i, now, lowBar);
            if (l == NONE) continue;
            problems++;
            if (worst < 0 || l > worstLevel || (l == worstLevel && tyres[i].bar < tyres[worst].bar)) { worst = i; worstLevel = l; }
        }
        if (worst < 0) return Tag.NONE_TAG;
        String more = problems > 1 ? " +" + (problems - 1) : "";
        String text = "⚠ " + NAMES[worst] + " " + (worstLevel == LEAK ? "↓" : String.format(java.util.Locale.US, "%.1f", tyres[worst].bar)) + more;
        String say = LONG_NAMES[worst] + " tyre " + (worstLevel == LEAK ? "is losing air fast" : "is low, " + String.format(java.util.Locale.US, "%.1f", tyres[worst].bar) + " bar")
                + (problems > 1 ? ", and " + (problems - 1) + " more" : "");
        return new Tag(text, worstLevel, say);
    }

    /** How long ago, for the Tyres page: "20 s ago", "3 min ago". */
    static String ago(long ms) {
        if (ms < 0) return "never";
        if (ms < 60_000) return Math.max(0, ms / 1000) + " s ago";
        return ms / 60_000 + " min ago";
    }
}

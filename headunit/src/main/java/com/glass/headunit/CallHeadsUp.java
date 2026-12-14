package com.glass.headunit;

/**
 * Whether the incoming-call card should be showing, and what it says. Plain Java so it can be tested.
 * Several sources can report the same ring (call state, the hands-free link, the call notification): they all land here.
 * The card shows from the first ring report until the ringing stops, the call is answered, or 60 seconds pass.
 */
final class CallHeadsUp {

    static final long MAX_MS = 60_000L;

    private boolean ringing;
    private String name = "";
    private long since;

    /** A source says the phone is ringing; name may be null when that source cannot tell. Returns true if the card should (re)draw. */
    synchronized boolean ring(String callerName, long now) {
        boolean changed = false;
        if (!ringing || now - since >= MAX_MS) { ringing = true; name = ""; since = now; changed = true; }
        String clean = clean(callerName);
        if (!clean.isEmpty() && !clean.equals(name)) { name = clean; changed = true; }
        return changed;
    }

    /** A name arrives (from the call notification) without saying it is ringing: only kept while it is. */
    synchronized boolean nameOnly(String callerName, long now) {
        return ringing && visible(now) && ring(callerName, now);
    }

    /** The ringing stopped: answered, rejected, missed or hung up. Returns true if the card was showing. */
    synchronized boolean stop() {
        boolean was = ringing;
        ringing = false;
        name = "";
        return was;
    }

    synchronized boolean visible(long now) { return ringing && now - since < MAX_MS; }

    synchronized String name() { return name; }

    static String clean(String s) {
        if (s == null) return "";
        String t = s.replaceAll("[\\p{Cntrl}]", " ").trim();
        return t.length() > 40 ? t.substring(0, 40).trim() : t;
    }
}

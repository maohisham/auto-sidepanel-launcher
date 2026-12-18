package com.glass.headunit;

/** How old saved weather, forecast and air quality may be before the panel says so, and before it stops showing them. Pure. */
final class DataAge {

    static final long OLD_MS = 60 * 60_000L;          // older than an hour: say how old it is
    static final long AIR_MAX_MS = 6 * 60 * 60_000L;  // air quality older than this is not shown at all

    private DataAge() { }

    /** A few words such as "3 h ago" when saved data is old enough to need marking, else "". An unknown time (0) gives "". */
    static String note(long savedAt, long now) {
        if (savedAt <= 0 || now - savedAt < OLD_MS) return "";
        return AgoText.of(savedAt, now);
    }

    /** Whether a saved air quality reading is still worth showing. An unknown time (0) is not. */
    static boolean airUsable(long airAt, long now) { return airAt > 0 && now - airAt <= AIR_MAX_MS; }
}

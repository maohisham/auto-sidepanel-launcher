package com.glass.headunit;

/** Whether the Quran player is the one playing now. Kept apart from the service so pure code can read it. */
final class QuranState {

    private static volatile boolean active;

    private QuranState() { }

    static boolean active() { return active; }
    static void setActive(boolean v) { active = v; }
}

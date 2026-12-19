package com.glass.headunit;

/** Whether the Quran player is the one playing now. Kept apart from the service so pure code can read it. */
final class QuranState {

    private static volatile boolean active;

    private QuranState() { }

    private static volatile float speed = 1f;

    static boolean active() { return active; }
    /** How fast the Quran plays now (1 = normal); the panel needs it to move its bar between updates. */
    static float speed() { return active ? speed : 1f; }
    static void setSpeed(float v) { speed = v; }
    static void setActive(boolean v) { active = v; }
}

package com.glass.headunit;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * The text of "Send log": a header that says which unit and app it came from, the Karaoke test report when one was run,
 * then the app's event log. It travels to Home Assistant as base64, which has no quote or shell character in it, so the
 * Home Assistant side can write it to a file without any escaping. Pure.
 */
final class HaLog {

    private HaLog() { }

    /** Most of the event log sent (the newest part): Home Assistant hands the text to one shell argument, which Linux caps near 128 KB. */
    static final int MAX_LOG_CHARS = 48_000;

    static String build(String device, String car, String appVersion, String android, String time, String karaoke, String log) {
        StringBuilder sb = new StringBuilder();
        sb.append("Auto Panel Launcher log\n");
        sb.append("device: ").append(device).append('\n');
        sb.append("car: ").append(car).append('\n');
        sb.append("app version: ").append(appVersion).append('\n');
        sb.append("android: ").append(android).append('\n');
        sb.append("sent: ").append(time).append('\n');
        if (karaoke != null && !karaoke.trim().isEmpty()) sb.append("\n=== Karaoke test report ===\n").append(karaoke.trim()).append('\n');
        String l = log == null ? "" : log;
        sb.append("\n=== Log ===\n");
        if (l.length() > MAX_LOG_CHARS) sb.append("(earlier lines cut)\n").append(l.substring(l.length() - MAX_LOG_CHARS));
        else sb.append(l);
        return sb.toString();
    }

    /** "Pixel 7 (Eonon UX7)": the name the owner gave the device, else its model, with the model in brackets when both exist. */
    static String deviceName(String given, String manufacturer, String model) {
        String m = ((manufacturer == null ? "" : manufacturer.trim()) + " " + (model == null ? "" : model.trim())).trim();
        String g = given == null ? "" : given.trim();
        if (g.isEmpty()) return m.isEmpty() ? "unknown" : m;
        return m.isEmpty() || g.equalsIgnoreCase(m) ? g : g + " (" + m + ")";
    }

    static String encode(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }
}

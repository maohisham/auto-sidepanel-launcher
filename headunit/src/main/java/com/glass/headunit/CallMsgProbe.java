package com.glass.headunit;

import android.app.Notification;
import android.service.notification.StatusBarNotification;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Deque;
import java.util.Locale;

/**
 * Live feed for the Calls and messages check page. Only counts notifications while that page is open, and keeps just the
 * app, the category and whether it looks like a chat: never the title or text.
 */
final class CallMsgProbe {
    private CallMsgProbe() {}

    static volatile boolean active;
    static volatile boolean listenerConnected;
    private static int total, messages, calls;
    private static final Deque<String> lines = new ArrayDeque<>();

    static synchronized void reset() { total = messages = calls = 0; lines.clear(); }

    static synchronized void posted(StatusBarNotification sbn) {
        if (!active || sbn == null) return;
        try {
            Notification n = sbn.getNotification();
            String tpl = n.extras == null ? null : n.extras.getString(Notification.EXTRA_TEMPLATE);
            boolean chat = tpl != null && tpl.endsWith("MessagingStyle") || Notification.CATEGORY_MESSAGE.equals(n.category);
            boolean call = Notification.CATEGORY_CALL.equals(n.category);
            total++;
            if (chat) messages++;
            if (call) calls++;
            add(sbn.getPackageName() + " category=" + n.category + (chat ? " chat" : "") + (call ? " call" : ""));
        } catch (RuntimeException e) {
            add("unreadable notification (" + e.getClass().getSimpleName() + ")");
        }
    }

    static synchronized void event(String text) { if (active) add(text); }

    private static void add(String s) {
        lines.addFirst(new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()) + " " + s);
        while (lines.size() > 25) lines.removeLast();
    }

    static synchronized int total() { return total; }
    static synchronized int messages() { return messages; }
    static synchronized int calls() { return calls; }
    static synchronized String recent() {
        StringBuilder sb = new StringBuilder();
        for (String s : lines) sb.append(s).append('\n');
        return sb.toString();
    }
}

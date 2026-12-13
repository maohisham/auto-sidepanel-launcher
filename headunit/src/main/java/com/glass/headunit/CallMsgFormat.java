package com.glass.headunit;

import java.util.Locale;

/** Wording for the Calls and messages check (plain Java so it can be unit tested). */
final class CallMsgFormat {
    private CallMsgFormat() {}

    // Bluetooth profile ids. The *_CLIENT ones are hidden in the Android SDK, so they are spelled out here.
    static final int HEADSET = 1, A2DP = 2, HID_HOST = 4, HEADSET_CLIENT = 16, PBAP_CLIENT = 17, MAP_CLIENT = 18;

    static String profileName(int p) {
        switch (p) {
            case HEADSET: return "HFP (phone side)";
            case A2DP: return "A2DP (music)";
            case HID_HOST: return "HID (keyboard/remote)";
            case HEADSET_CLIENT: return "HFP client (calls on this unit)";
            case PBAP_CLIENT: return "PBAP client (phonebook)";
            case MAP_CLIENT: return "MAP client (messages)";
            default: return "profile " + p;
        }
    }

    static String state(int s) {
        switch (s) {
            case 0: return "disconnected";
            case 1: return "connecting";
            case 2: return "CONNECTED";
            case 3: return "disconnecting";
            default: return "state " + s;
        }
    }

    static String callState(int s) {
        switch (s) {
            case 0: return "idle";
            case 1: return "ringing";
            case 2: return "in a call";
            default: return "state " + s;
        }
    }

    /** Last five characters of an address, enough to tell devices apart in a pasted report. */
    static String shortMac(String mac) {
        if (mac == null || mac.length() < 5) return "?";
        return "..:" + mac.substring(mac.length() - 5);
    }

    /** What the bonded phone says it offers, from its service UUIDs. */
    static String phoneUuids(String uuids) {
        String u = uuids == null ? "" : uuids.toLowerCase(Locale.US);
        StringBuilder sb = new StringBuilder();
        if (u.contains("0000111f-")) sb.append("calls(HFP) ");
        if (u.contains("00001132-")) sb.append("messages(MAP) ");
        if (u.contains("0000112f-")) sb.append("phonebook(PBAP) ");
        if (u.contains("0000110a-")) sb.append("music(A2DP) ");
        return sb.length() == 0 ? "none of calls/messages/phonebook/music" : sb.toString().trim();
    }

    /** Facts gathered by the page, turned into plain sentences. */
    static final class Facts {
        boolean hfpClient, mapClient, pbapClient;
        boolean hfpClientProxy, mapClientProxy;   // the unit exposes that profile to apps at all
        boolean listenerOn, listenerConnected;
        int notifications, messageNotifications, callNotifications;
        boolean dialerAvailable, dialerHeldByOther;
        int inCallServices;
        boolean phoneStateGranted;
        int btEvents;
    }

    static String verdict(Facts f) {
        StringBuilder sb = new StringBuilder();
        sb.append("WHAT THIS MEANS (read with the results above)\n");
        // Calls
        if (f.hfpClient) sb.append("• Calls: the unit holds the phone as a hands-free device. That is the link a heads-up and an answer button would use, if the unit lets an app use it.\n");
        else if (f.hfpClientProxy) sb.append("• Calls: the unit has the hands-free client but no phone is connected to it right now. Connect the phone and press Refresh.\n");
        else sb.append("• Calls: the unit shows no hands-free client to apps. Either calls are handled by the unit's own Bluetooth app, or (typical for a Carlinkit-type box) the phone is linked through the box's own CarPlay/Android Auto channel instead of plain Bluetooth. Answering from our app would then not be possible.\n");
        // Messages
        if (f.mapClient) sb.append("• Messages: a phone message link (MAP) is connected. Whether our app may read it still depends on the unit; send yourself a text with the page open and watch the event list.\n");
        else sb.append("• Messages: no message link (MAP) is connected. Many phones also need 'Message access' turned on for this unit in the phone's Bluetooth settings, and Vivo/Funtouch can hide that option.\n");
        // Notifications
        if (!f.listenerOn) sb.append("• Notifications: our app has no notification access yet, so it cannot see anything. Use the button to grant it.\n");
        else if (!f.listenerConnected) sb.append("• Notifications: access is on but the listener is not connected; it can take a minute after boot or after toggling.\n");
        else if (f.notifications == 0) sb.append("• Notifications: access works, but nothing has arrived while this page was open. A phone's notifications normally do NOT appear on a head unit over plain Bluetooth, only through a mirroring link. Also try something that notifies on the unit itself.\n");
        else sb.append("• Notifications: " + f.notifications + " seen on the unit (" + f.messageNotifications + " look like chat messages, " + f.callNotifications + " like calls). Notifications from the phone itself would show here as chat or call entries from the phone's apps.\n");
        // Dialer
        if (!f.dialerAvailable) sb.append("• Dialer role: this unit has no dialer role, so no app could take over calls here. Observing call state is still possible.\n");
        else if (f.dialerHeldByOther) sb.append("• Dialer role: available, but another dialer holds it. We will not take it: that could break the unit's own Bluetooth calls.\n");
        else sb.append("• Dialer role: available and free. We have NOT requested it.\n");
        if (f.inCallServices > 0) sb.append("• " + f.inCallServices + " call screen service(s) installed on the unit.\n");
        sb.append(f.phoneStateGranted ? "• Call state can be observed (permission granted).\n" : "• Call state cannot be observed yet: the phone-state permission was not granted.\n");
        if (f.btEvents > 0) sb.append("• " + f.btEvents + " Bluetooth call/message event(s) reached our app while the page was open. That is promising.\n");
        else sb.append("• No Bluetooth call/message events reached our app while the page was open. That alone does not prove it cannot work: make a test call or send a text while the page is open, then check again.\n");
        sb.append("Nothing here changes how calls or messages are handled, and message and call text is never read or stored.");
        return sb.toString();
    }
}

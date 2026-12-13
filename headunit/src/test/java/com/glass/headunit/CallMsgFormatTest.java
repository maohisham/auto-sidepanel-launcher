package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CallMsgFormatTest {
    @Test public void namesStatesAndProfiles() {
        assertEquals("CONNECTED", CallMsgFormat.state(2));
        assertEquals("ringing", CallMsgFormat.callState(1));
        assertEquals("MAP client (messages)", CallMsgFormat.profileName(18));
        assertEquals("..:EE:FF", CallMsgFormat.shortMac("AA:BB:CC:DD:EE:FF"));
        assertEquals("?", CallMsgFormat.shortMac(null));
    }

    @Test public void phoneUuidsFindServices() {
        String u = "[0000111f-0000-1000-8000-00805f9b34fb, 00001132-0000-1000-8000-00805f9b34fb]";
        assertEquals("calls(HFP) messages(MAP)", CallMsgFormat.phoneUuids(u));
        assertTrue(CallMsgFormat.phoneUuids("").startsWith("none"));
    }

    @Test public void verdictIsHonestWhenNothingWorks() {
        String v = CallMsgFormat.verdict(new CallMsgFormat.Facts());
        assertTrue(v.contains("shows no hands-free client"));
        assertTrue(v.contains("no notification access") || v.contains("no notification access yet"));
        assertTrue(v.contains("never read or stored"));
    }

    @Test public void verdictReportsConnectedPhone() {
        CallMsgFormat.Facts f = new CallMsgFormat.Facts();
        f.hfpClient = true; f.listenerOn = true; f.listenerConnected = true; f.notifications = 3;
        String v = CallMsgFormat.verdict(f);
        assertTrue(v.contains("holds the phone as a hands-free device"));
        assertTrue(v.contains("3 seen on the unit"));
    }
}

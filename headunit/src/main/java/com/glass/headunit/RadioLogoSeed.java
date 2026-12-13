package com.glass.headunit;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Logo addresses taken from the user's Home Assistant radio page, tried first for a station of the same name. Pure. */
final class RadioLogoSeed {

    private static final Map<String, String> BY_NAME = new HashMap<>();

    private static void add(String name, String url) { BY_NAME.put(key(name), url); }

    static {
        add("Zayan FM", "https://blogger.googleusercontent.com/img/b/R29vZ2xl/AVvXsEiKnk7WMJtbjD0kPlSrYTRFjP3I2ZuiX6IeTT_7PO28-LLjaDb3hQynnuvQ54FmTswCfLu-r1T7mH-8mY9sUdtstxKA3IKbhnRTATygWxp0yjSn7rVeyqjk72NFjXNYXpLT6clAZTpd83xk/s1600/zayan.jpg");
        add("IKIM FM", "https://play-lh.googleusercontent.com/ZXzg4DCqNT9FYQ_HcxzRVk7v2FzGjLgo6BQWE4AP9ZJ-O00UNZEuRP5fTyuvTszGeaM1");
        add("BFM 89.9", "https://play-lh.googleusercontent.com/0CF9Es0rZ3R65MsHFMw3xJrUmu8AQ-8K4dcufAf8k-7uJcSwjSY-2_k-X8Cb-UcW5BrN");
        add("Mix FM", "https://static.mytuner.mobi/media/tvos_radios/247/mix-fm.529881f3.jpg");
        add("Hitz FM", "https://static.mytuner.mobi/media/tvos_radios/519/hitz-fm.25551638.jpg");
        add("Fly FM", "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcTlulY5NZ2CGtkkp-Siv7yjHr1hnODhKKiWGw&s");
        add("Traxx FM", "https://static.mytuner.mobi/media/tvos_radios/fjmjJt7bmQ.jpg");
        add("Lite FM", "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcTYuWagG6O2wItvPdZk2mL9SrNjMJqM_ivKqg&s");
        add("Hot FM", "https://assets.hotfm.audio/2021/09/profile_photo_1000x1000-01.jpg");
        add("Nasional FM", "https://static-media.streema.com/media/cache/4a/64/4a64f99d435ff62d57e615b3be0e154d.jpg");
        add("Sinar FM", "https://static-media.streema.com/media/cache/ca/b9/cab90d7e88fdfa541c24df9313132e5f.jpg");
        add("Totally Radio 00s", "https://cdn-profiles.tunein.com/s264701/images/logoq.png?t=1");
        add("Capital FM UK", "https://i.imgur.com/xCTMNrl.jpg");
        add("Heart UK", "https://cdn-profiles.tunein.com/s241397/images/logog.jpg");
        add("Y2K Rewind", "https://www.radio.net/300/y2krewind.png?version=39b0c5e38d542a83f1cc8528a12c090d2c54c9a4");
        // Kool 101 is left out: its address on that page shows a broken picture
    }

    private RadioLogoSeed() { }

    private static String key(String name) { return name == null ? "" : name.trim().toLowerCase(Locale.ROOT); }

    /** The known logo address for a station name, or null. */
    static String forName(String name) { return BY_NAME.get(key(name)); }
}

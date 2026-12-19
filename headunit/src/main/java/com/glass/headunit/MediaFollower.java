package com.glass.headunit;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.support.v4.media.session.MediaControllerCompat;
import android.support.v4.media.session.MediaSessionCompat;

import android.support.v4.media.session.PlaybackStateCompat;

import androidx.core.app.NotificationManagerCompat;

/**
 * Follows whichever app is playing and reports it as NowPlaying. Every 2 s it re-picks the player; every 500 ms it
 * moves to the lyric line that matches the playing position; it calls the listener only when something visible changed.
 */
final class MediaFollower {

    interface Listener { void onChanged(NowPlaying n); }

    private final Context ctx;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaController target;
    private MediaControllerCompat compat;   // the support-library view of the same player: the platform one has no shuffle calls
    private String trackKey = "";
    private String savedStation = "", savedLogo = "";   // what was last written to Settings
    private Bitmap logoFor;
    private String logoSig = "";
    private final StationTracker station = new StationTracker();   // the radio station playing, apart from the song text that replaces the title
    private Lyrics lyrics;
    private boolean lyricsLoading;
    private int generation;     // bumped on every track change so a slow lyrics answer for an old track is dropped
    private int shownLine = -1;
    private String lastKey = "";
    private long lastPos, lastPosAt;      // the position we last published and when, to notice a seek
    private boolean lastPlaying;
    private boolean started;
    private long lostAt;   // when the followed player first went missing (0 = it is here); see FollowGrace
    private Bitmap cover;
    private String coverId = "", coverLoading = "";
    private String lastRecorded = "";
    private String shuffleCheckedPkg = "";
    private String lastQueueSeen = "";   // the player whose remembered shuffle was last checked
    private NowPlaying lastDelivered;
    private long switchLockUntil;   // while set, do not jump back to the player we are switching away from

    private final MediaController.Callback mirror = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata m) {
            trackMaybeChanged();
            if (cover == null && target != null) refreshCover(target.getMetadata()); // art often arrives a moment after the title
            publish();
        }
        @Override public void onPlaybackStateChanged(PlaybackState s) {
            if (target != null && ControlsPolicy.isRadio(target.getPackageName())) station.onState(s == null ? 0 : s.getState(), SystemClock.elapsedRealtime());
            publish();
        }
        @Override public void onSessionDestroyed() {
            // players drop and re-create their session at a track change: wait before treating it as gone
            if (lostAt == 0) { lostAt = SystemClock.elapsedRealtime(); Spike.log("session ended: waiting up to " + FollowGrace.GRACE_MS / 1000 + " s for the player to come back"); }
        }
    };

    private final Runnable pickTick = new Runnable() {
        @Override public void run() {
            if (SystemClock.elapsedRealtime() < switchLockUntil) { publish(); handler.postDelayed(this, 2000); return; }
            MediaController best = Proxy.findActive(ctx, target);
            long now = SystemClock.elapsedRealtime();
            if (target == null) {
                if (best != null) attach(best);
            } else {
                MediaController same = Proxy.find(ctx, target.getPackageName());
                boolean present = same != null && same.getSessionToken().equals(target.getSessionToken());
                if (!present && same != null) { rebind(same); present = true; }   // same app, new session: follow it with no gap
                boolean wasLost = lostAt != 0;
                lostAt = FollowGrace.mark(lostAt, present, now);
                if (!wasLost && lostAt != 0) Spike.log("lost the player's session: waiting up to " + FollowGrace.GRACE_MS / 1000 + " s for it to come back");
                if (!present) {
                    if (best != null && isPlaying(best)) attach(best);          // another app took over
                    else if (FollowGrace.shouldDetach(lostAt, now)) { Spike.log("the player did not come back: showing the idle screen"); detach(); }
                } else if (best != null && !best.getSessionToken().equals(target.getSessionToken()) && isPlaying(best) && !isPlaying(target)) {
                    attach(best);                                               // another app is playing while ours is not
                }
            }
            publish();
            handler.postDelayed(this, 2000);
        }
    };

    private final Runnable lineTick = new Runnable() {
        @Override public void run() {
            publish();
            handler.postDelayed(this, 500);
        }
    };

    MediaFollower(Context ctx, Listener listener) {
        this.ctx = ctx.getApplicationContext();
        this.listener = listener;
    }

    /** Whether the user has granted this app notification access, which reading other apps' media sessions needs. */
    static boolean hasMediaAccess(Context ctx) {
        return NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.getPackageName());
    }

    void start() {
        if (started) return;
        started = true;
        handler.post(pickTick);
        handler.post(lineTick);
    }

    void stop() {
        started = false;
        handler.removeCallbacks(pickTick);
        handler.removeCallbacks(lineTick);
        detach();
    }

    /** The package of the player being followed, or "nothing" (for the log). */
    String currentPackage() { return target == null ? "nothing" : target.getPackageName(); }

    void play() { if (target != null) target.getTransportControls().play(); }
    void pause() { if (target != null) target.getTransportControls().pause(); }
    void next() { if (target != null) target.getTransportControls().skipToNext(); }
    void previous() { if (target != null) target.getTransportControls().skipToPrevious(); }
    /** Turns shuffle on if it is off and off if it is on. Does nothing for a player without shuffle. */
    void toggleShuffle() {
        if (compat == null) return;
        int mode = compat.getShuffleMode();
        compat.getTransportControls().setShuffleMode(mode > 0 ? PlaybackStateCompat.SHUFFLE_MODE_NONE : PlaybackStateCompat.SHUFFLE_MODE_ALL);
    }

    /** Steps repeat through off, all and one. Does nothing for a player without repeat. */
    void toggleRepeat() {
        if (compat == null) return;
        compat.getTransportControls().setRepeatMode(RepeatMode.next(compat.getRepeatMode()));
    }

    void seekTo(long ms) { if (target != null) target.getTransportControls().seekTo(ms); }

    /** Stops the 2-second re-pick for a while, so the player we just left (still reporting playing) is not re-attached. */
    void lockSwitch(long ms) { switchLockUntil = SystemClock.elapsedRealtime() + ms; }

    /** The player we follow, or null. */
    MediaController controller() { return target; }

    /** The panel tuned this station itself (a chip or a pin): its name is known, whatever text the player shows next. */
    void expectStation(String name) { station.expect(name); rememberStation(); }

    /** The id of the cover now showing, from its pixels (the player's own cover id changes with every song update). "" without a cover. */
    private String logoNow() {
        if (cover != logoFor) {
            logoFor = cover;
            logoSig = "";
            if (cover != null && !cover.isRecycled()) {
                try {
                    Bitmap small = Bitmap.createScaledBitmap(cover, 8, 8, true);
                    int[] px = new int[64];
                    small.getPixels(px, 0, 8, 0, 0, 8, 8);
                    logoSig = LogoId.of(px);
                } catch (Exception ignored) { }
            }
        }
        return logoSig;
    }

    /** Writes the station and its logo to Settings when they changed, so they survive a restart. */
    private void rememberStation() {
        String n = station.name(), l = station.logo();
        if (n.isEmpty() || (n.equals(savedStation) && l.equals(savedLogo))) return;
        savedStation = n;
        savedLogo = l;
        Settings.of(ctx).setRadioStation(n, l);
    }

    /** The radio's station: the built-in radio says it outright (the album field), another radio app only shows it as its first title. */
    private void stationSeen(MediaMetadata m, String title) {
        if (Proxy.OWN.equals(target.getPackageName())) {
            String n = m == null ? "" : str(m.getString(MediaMetadata.METADATA_KEY_ALBUM));
            if (!n.isEmpty()) station.expect(n);
            return;
        }
        station.onMetadata(title, logoNow(), SystemClock.elapsedRealtime());
        rememberStation();
    }

    /** Follows this player now (used right after the user switches player). */
    void follow(MediaController c) {
        if (!started) { Spike.log("not following " + (c == null ? "nothing" : c.getPackageName()) + ": the panel is closed"); return; }   // a closed panel would never let go of it
        if (c != null) { attach(c); publish(); }
    }

    private void attach(MediaController c) {
        detach();
        target = c;
        station.newSession(SystemClock.elapsedRealtime());   // a new player: its first title is its station
        if (ControlsPolicy.isRadio(c.getPackageName()) && !Proxy.OWN.equals(c.getPackageName())) {
            Settings st = Settings.of(ctx);
            savedStation = st.radioStation();
            savedLogo = st.radioStationLogo();
            station.restore(savedStation, savedLogo);   // the station from before a restart, until a different logo or a station change says otherwise
        }
        c.registerCallback(mirror, handler);
        bindCompat(c, true);
        Spike.log("following " + c.getPackageName());
        if (!c.getPackageName().equals(shuffleCheckedPkg)) { shuffleCheckedPkg = c.getPackageName(); final String pkg = c.getPackageName(); handler.postDelayed(() -> restoreShuffle(pkg, 0), 1500); }   // the shuffle state arrives a moment after connecting
        trackMaybeChanged();
    }

    /** The same app gave us a new session (it re-creates it at a track change): follow that one, keeping the lyrics and cover on screen. */
    private void rebind(MediaController c) {
        try { if (target != null) target.unregisterCallback(mirror); } catch (Exception ignored) { }
        target = c;
        c.registerCallback(mirror, handler);
        bindCompat(c, false);
        lostAt = 0;
        Spike.log("followed " + c.getPackageName() + "'s new session");
        trackMaybeChanged();
    }

    /** The support-library view of the player, which has the shuffle calls; it also tells us when shuffle changes, from here or in the app. */
    private void bindCompat(MediaController c, boolean log) {
        unbindCompat();
        try {
            compat = new MediaControllerCompat(ctx, MediaSessionCompat.Token.fromToken(c.getSessionToken()));
            compat.registerCallback(shuffleWatch, handler);
        } catch (Exception e) {
            compat = null;
            if (log) Spike.log("shuffle: cannot reach " + c.getPackageName() + " (" + e.getClass().getSimpleName() + ")");
        }
    }

    private void unbindCompat() {
        if (compat != null) try { compat.unregisterCallback(shuffleWatch); } catch (Exception ignored) { }
        compat = null;
    }

    private boolean shuffleAvailable() {
        PlaybackState ps = target == null ? null : target.getPlaybackState();
        return target != null && ControlsPolicy.showShuffle(target.getPackageName(), ps == null ? 0 : ps.getActions());
    }

    private final MediaControllerCompat.Callback shuffleWatch = new MediaControllerCompat.Callback() {
        @Override public void onShuffleModeChanged(int mode) {
            if (target == null || !shuffleAvailable() || mode < 0) return;
            Settings.of(ctx).setShuffleFor(target.getPackageName(), mode);
            Spike.log("shuffle: " + target.getPackageName() + " now " + (mode > 0 ? "on" : "off") + ", remembered");
        }
    };

    /** Sets shuffle back the way it was last left in this player, once each time we start following it. */
    private void restoreShuffle(final String pkg, final int attempt) {
        MediaController c = target;
        if (c == null || !pkg.equals(c.getPackageName()) || compat == null) return;
        int current = compat.getShuffleMode();
        if (ShuffleMemory.retry(current, shuffleAvailable(), attempt)) {
            Spike.log("shuffle: " + pkg + " hasn't said its shuffle state yet, trying again");
            handler.postDelayed(() -> restoreShuffle(pkg, attempt + 1), 1500);
            return;
        }
        Integer mode = ShuffleMemory.toApply(Settings.of(ctx).shuffleFor(c.getPackageName()), current, shuffleAvailable());
        if (mode == null) return;
        compat.getTransportControls().setShuffleMode(mode);
        Spike.log("shuffle: set " + c.getPackageName() + " back to " + (mode > 0 ? "on" : "off"));
    }

    private void detach() {
        if (target != null) {
            try { target.unregisterCallback(mirror); } catch (Exception ignored) { }
            Spike.log("no longer following " + target.getPackageName());
        }
        target = null;
        lostAt = 0;
        unbindCompat();
        cover = null;
        coverId = "";
        coverLoading = "";
        trackKey = "";
        lyrics = null;
        lyricsLoading = false;
        shownLine = -1;
        generation++;
    }

    private static boolean isPlaying(MediaController c) {
        PlaybackState s = c == null ? null : c.getPlaybackState();
        return s != null && s.getState() == PlaybackState.STATE_PLAYING;
    }

    private long position() {
        PlaybackState s = target == null ? null : target.getPlaybackState();
        if (s == null) return 0;
        if (s.getState() != PlaybackState.STATE_PLAYING) return s.getPosition();
        return s.getPosition() + (long) ((SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed());
    }

    private static String str(String s) { return s == null ? "" : s; }

    /** A different title or artist means a new track: drop the old lyrics at once and fetch the new ones. */
    /** The song, to Home Assistant, when the user chose to send it. */
    private void sendNowPlaying(String pkg, String title, String artist) {
        Settings s = Settings.of(ctx);
        if (!s.haOn() || !s.haNowPlaying() || title.isEmpty()) return;
        String player = pkg;
        try { player = String.valueOf(ctx.getPackageManager().getApplicationLabel(ctx.getPackageManager().getApplicationInfo(pkg, 0))); }
        catch (Exception ignored) { }
        HaSender.get(ctx).enqueue(HaMessage.nowPlaying(s.haCarName(), System.currentTimeMillis(), title, artist, player));
    }

    private void trackMaybeChanged() {
        if (target == null) return;
        MediaMetadata m = target.getMetadata();
        String title = m == null ? "" : str(m.getString(MediaMetadata.METADATA_KEY_TITLE));
        String artist = m == null ? "" : str(m.getString(MediaMetadata.METADATA_KEY_ARTIST));
        if (ControlsPolicy.isRadio(target.getPackageName())) stationSeen(m, title);
        String key = target.getPackageName() + "|" + title + "|" + artist;
        if (key.equals(trackKey)) return;
        trackKey = key;
        sendNowPlaying(target.getPackageName(), title, artist);
        lyrics = null;
        shownLine = -1;
        cover = null;
        coverId = "";
        coverLoading = "";
        final int gen = ++generation;
        refreshCover(m);
        if (title.isEmpty()) { lyricsLoading = false; return; }
        if (ControlsPolicy.isRadio(target.getPackageName())) {
            if (Proxy.VRADIO.equals(target.getPackageName()) && !station.name().isEmpty()) History.record(ctx, target.getPackageName(), station.name(), "");   // the station (not the song text), so it can come back as a chip; radio has no lyrics
            lyricsLoading = false;
            return;
        }
        if (Proxy.OWN.equals(target.getPackageName()) && QuranState.active()) {
            // the Quran: its ayahs (Arabic and Malay) take the place of lyrics, timed to the recitation
            lyricsLoading = true;
            int surah = 0;
            try { surah = Integer.parseInt(str(m.getString(MediaMetadata.METADATA_KEY_MEDIA_ID))); } catch (NumberFormatException ignored) { }
            final int n = surah;
            new Thread(() -> {
                Lyrics found = null;
                try { found = QuranText.lyrics(ctx, n); } catch (Exception e) { Spike.log("quran: ayah text failed " + e.getMessage()); }
                final Lyrics result = found;
                handler.post(() -> {
                    if (gen != generation) return;
                    lyrics = result;
                    lyricsLoading = false;
                    publish();
                });
            }, "quran-ayahs").start();
            return;
        }
        History.record(ctx, target.getPackageName(), title, artist);
        lyricsLoading = true;
        final long dur = m.getLong(MediaMetadata.METADATA_KEY_DURATION);
        final String t = title, a = artist;
        new Thread(() -> {
            Lyrics found = null;
            try { found = Lyrics.fetch(t, a, dur); } catch (Exception e) { Spike.log("lyrics: failed " + e.getMessage()); }
            final Lyrics result = found;
            handler.post(() -> {
                if (gen != generation) return; // the track changed while we waited
                lyrics = result;
                lyricsLoading = false;
                publish();
            });
        }, "lyrics").start();
    }

    /** True when what we last told the panel says something is playing. */
    boolean anyPlaying() { return lastDelivered != null && lastDelivered.playing; }

    /** The small cover for the current track: a bitmap the player gave us, else one fetched from its picture address off the main thread. */
    private void refreshCover(MediaMetadata m) {
        if (m == null) return;
        Bitmap b = null;
        for (String k : new String[]{MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON}) {
            b = m.getBitmap(k);
            if (b != null) break;
        }
        if (b != null) {
            cover = scaled(b);
            coverId = "bmp:" + System.identityHashCode(b);
            return;
        }
        final String uri = CoverPick.firstUri(m.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI),
                m.getString(MediaMetadata.METADATA_KEY_ART_URI), m.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI));
        if (uri == null || uri.equals(coverId) || uri.equals(coverLoading)) return;
        coverLoading = uri;
        final int gen = generation;
        new Thread(() -> {
            Bitmap bm = null;
            try {
                java.io.InputStream in;
                if (uri.startsWith("http")) {
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(uri).openConnection();
                    c.setConnectTimeout(6000);
                    c.setReadTimeout(6000);
                    in = c.getInputStream();
                } else {
                    in = ctx.getContentResolver().openInputStream(Uri.parse(uri));
                }
                if (in != null) {
                    // read the file once, learn its size, then decode it already shrunk: a big cover never sits in memory at full size
                    byte[] data;
                    try { data = readCapped(in, 12 * 1024 * 1024); } finally { in.close(); }
                    if (data != null) {
                        BitmapFactory.Options o = new BitmapFactory.Options();
                        o.inJustDecodeBounds = true;
                        BitmapFactory.decodeByteArray(data, 0, data.length, o);
                        BitmapFactory.Options d = new BitmapFactory.Options();
                        d.inSampleSize = CoverPick.sampleFor(o.outWidth, o.outHeight, 256);
                        bm = BitmapFactory.decodeByteArray(data, 0, data.length, d);
                    } else Spike.log("cover: too large to load, skipped");
                }
            } catch (Exception | OutOfMemoryError e) { Spike.log("cover: could not load (" + e.getClass().getSimpleName() + ")"); }
            final Bitmap result = bm == null ? null : scaled(bm);
            handler.post(() -> {
                if (gen != generation) return;       // the track changed while we waited
                coverLoading = "";
                if (result != null) { cover = result; coverId = uri; publish(); }
            });
        }, "cover").start();
    }

    /** The whole stream as bytes, or null when it is larger than cap (no cover is that big; don't fill the memory). */
    private static byte[] readCapped(java.io.InputStream in, int cap) throws java.io.IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(64 * 1024);
        byte[] buf = new byte[16 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > cap) return null;
        }
        return out.toByteArray();
    }

    private static Bitmap scaled(Bitmap b) {
        Bitmap src = b.getConfig() == Bitmap.Config.HARDWARE ? b.copy(Bitmap.Config.ARGB_8888, false) : b;
        if (src == null) return null;
        int[] sz = CoverPick.targetSize(src.getWidth(), src.getHeight(), 256);
        return sz[0] == src.getWidth() && sz[1] == src.getHeight() ? src : Bitmap.createScaledBitmap(src, sz[0], sz[1], true);
    }

    private void publish() {
        if (lostAt != 0 && target != null) return;   // the player is briefly missing: keep what the panel shows
        NowPlaying n = snapshot();
        String key = n.key();
        long at = SystemClock.elapsedRealtime();
        // nothing visible changed and the position is where the last update predicts: no need to redraw
        if (key.equals(lastKey) && !MediaProgress.drifted(lastPos, lastPosAt, lastPlaying, n.positionMs, at, QuranState.speed())) return;
        lastKey = key;
        lastPos = n.positionMs;
        lastPosAt = at;
        lastPlaying = n.playing;
        lastDelivered = n;
        // remember which player was actually playing, for auto-play next time
        if (n.pkg != null && n.playing && !n.pkg.equals(lastRecorded)) {
            lastRecorded = n.pkg;
            Settings.of(ctx).setLastPlayer(n.pkg);
        }
        listener.onChanged(n);
    }

    /** The name of the list playing, as the player reports it; logged when it changes, to learn which players report one. */
    private String queueTitle() {
        CharSequence q = target == null ? null : target.getQueueTitle();
        String name = q == null ? "" : q.toString().trim();
        String seen = target.getPackageName() + "|" + name;
        if (!seen.equals(lastQueueSeen)) { lastQueueSeen = seen; Spike.log("queue: " + target.getPackageName() + " reports '" + name + "'"); }
        return name;
    }

    private NowPlaying snapshot() {
        if (target == null) return NowPlaying.idle();
        MediaMetadata m = target.getMetadata();
        String title = m == null ? "" : str(m.getString(MediaMetadata.METADATA_KEY_TITLE));
        String artist = m == null ? "" : str(m.getString(MediaMetadata.METADATA_KEY_ARTIST));
        long dur = m == null ? 0 : m.getLong(MediaMetadata.METADATA_KEY_DURATION);
        long pos = position();
        int line = lyrics == null ? -1 : lyrics.indexAt(pos);
        shownLine = line;
        PlaybackState ps = target.getPlaybackState();
        boolean shuffleAvailable = ControlsPolicy.showShuffle(target.getPackageName(), ps == null ? 0 : ps.getActions());
        boolean shuffleOn = shuffleAvailable && compat != null && compat.getShuffleMode() > 0;
        boolean repeatAvailable = ControlsPolicy.showRepeat(target.getPackageName(), ps == null ? 0 : ps.getActions());
        int repeatMode = repeatAvailable && compat != null ? compat.getRepeatMode() : 0;
        if (ControlsPolicy.isRadio(target.getPackageName())) stationSeen(m, title);
        return new NowPlaying(target.getPackageName(), Proxy.label(ctx, target.getPackageName()), title, artist,
                isPlaying(target), pos, dur, lyrics, lyricsLoading, line, shuffleAvailable, shuffleOn, repeatAvailable, repeatMode, cover, coverId,
                SeekRule.canSeek(target.getPackageName(), ps == null ? 0 : ps.getActions(), dur), queueTitle(),
                ControlsPolicy.isRadio(target.getPackageName()) ? station.name() : "");
    }
}

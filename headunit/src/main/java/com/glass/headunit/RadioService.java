package com.glass.headunit;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

import java.util.List;

/**
 * The built-in radio: plays the user's own stations (Settings > Music) with ExoPlayer, which also handles audio focus
 * (it ducks for a navigation prompt, pauses for a call and carries on afterwards). It runs as a foreground service so it
 * keeps playing when the panel closes, and publishes an ordinary media session, so the panel follows it like any other
 * player. The station's name goes in the session's album field, the song text (from the stream) in its title.
 */
public class RadioService extends Service {

    static final String ACTION_PLAY = "com.glass.headunit.RADIO_PLAY", ACTION_STOP = "com.glass.headunit.RADIO_STOP";
    static final String EXTRA_STATION = "station";
    private static final String CHANNEL = "radio";
    private static final int NOTIFICATION_ID = 4201;
    private static final long IDLE_STOP_MS = 10 * 60_000L;   // a paused radio shuts itself down after this long
    private static final long WATCH_MS = 4_000L;

    private static volatile String status = "";

    /** One line for Settings: what the radio is doing ("Playing Kool 101", "Reconnecting…", "Can't connect"), or "". */
    static String status() { return status; }

    /** Plays that station (or, with null, carries on with the last one), starting the service if needed. */
    static void play(Context ctx, String station) {
        QuranService.stop(ctx);   // one built-in player at a time
        Settings.of(ctx).setQuranLast(false);
        Intent i = new Intent(ctx, RadioService.class).setAction(ACTION_PLAY);
        if (station != null) i.putExtra(EXTRA_STATION, station);
        try { ctx.getApplicationContext().startForegroundService(i); }
        catch (RuntimeException e) { Spike.log("radio: could not start (" + e.getClass().getSimpleName() + ")"); }
    }

    static void stop(Context ctx) { ctx.getApplicationContext().stopService(new Intent(ctx, RadioService.class)); }

    private final Handler h = new Handler(Looper.getMainLooper());
    private ExoPlayer player;
    private MediaSessionCompat session;
    private ConnectivityManager.NetworkCallback networkCallback;
    private List<RadioStations.Station> list;
    private int index = -1;
    private boolean wantPlaying;    // the user (or the panel) wants sound; a focus loss does not change this
    private boolean failing;        // a stream dropped and retries are running or have been given up on
    private int attempt;
    private long bufferingSince;
    private static String str(CharSequence c) { return c == null ? "" : c.toString().trim(); }
    private String lastRaw = "";
    private boolean entryText;   // the song text comes from the stream's entries, not the merged metadata
    private String songTitle = "", songArtist = "";   // the stream's own text (ICY or ID3), when it has some
    private android.graphics.Bitmap art;               // the station's logo, or the radio symbol

    private final Runnable retry = this::retryNow;
    private final Runnable idleStop = this::stopSelf;
    private final Runnable watch = new Runnable() {
        @Override public void run() {
            if (wantPlaying && player != null && !failing) {
                boolean buffering = player.getPlaybackState() == Player.STATE_BUFFERING && player.getPlayWhenReady();
                if (!buffering) bufferingSince = 0;
                else if (bufferingSince == 0) bufferingSince = SystemClock.elapsedRealtime();
                else if (RadioReconnect.stalled(bufferingSince, SystemClock.elapsedRealtime())) { Spike.log("radio: stalled while buffering"); bufferingSince = 0; scheduleRetry(); }
            }
            h.postDelayed(this, WATCH_MS);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Radio", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);

        player = new ExoPlayer.Builder(this)
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build();
        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY) { failing = false; attempt = 0; bufferingSince = 0; if (wantPlaying) setStatus("Playing " + stationName()); }
                else if (state == Player.STATE_ENDED && wantPlaying) scheduleRetry();   // a live stream does not end by itself
                publishState();
            }
            @Override public void onIsPlayingChanged(boolean playing) { publishState(); }
            @Override public void onPlayerError(PlaybackException e) {
                Spike.log("radio: stream error " + e.getErrorCodeName());
                scheduleRetry();
            }
            @Override public void onMetadata(androidx.media3.common.Metadata md) {
                // the stream's own entries (ID3 frames of HLS, ICY of a plain stream), read first: the merged MediaMetadata
                // keeps only one field of them and falls back to the station's name for the rest
                java.util.List<String> entries = new java.util.ArrayList<>();
                for (int i = 0; i < md.length(); i++) entries.add(String.valueOf(md.get(i)));
                java.util.List<String> shown = new java.util.ArrayList<>();
                for (String e : entries) if (!e.startsWith("PRIV:")) shown.add(e);   // the 10-second timestamps would fill the log
                String raw = shown.toString();
                if (!shown.isEmpty() && !raw.equals(lastRaw)) { lastRaw = raw; Spike.log("radio: stream metadata " + (raw.length() > 300 ? raw.substring(0, 300) : raw)); }
                String[] at = StreamMeta.parse(entries, stationName());
                String a = at[0], t = at[1];
                if (a.isEmpty() && t.isEmpty()) return;
                entryText = true;
                if (t.isEmpty()) { t = a; a = ""; }
                if (!t.equals(songTitle) || !a.equals(songArtist)) {
                    songTitle = t; songArtist = a;
                    Spike.log("radio: song text (stream entries) artist=\"" + a + "\" title=\"" + t + "\"");
                    if (!failing) publishMeta("");
                }
            }
            @Override public void onMediaMetadataChanged(androidx.media3.common.MediaMetadata m) {
                if (entryText) return;   // the stream's entries were read directly
                // ICY sends "Artist - Title" in one field, ID3 and HLS send them apart; subtitle and description are the last resort
                String[] at = StreamText.fromFields(stationName(), str(m.artist), str(m.title), str(m.subtitle), str(m.description));
                String a = at[0], t = at[1];
                if (t.isEmpty()) { t = a; a = ""; }   // an artist alone is shown as the text
                if (!t.equals(songTitle) || !a.equals(songArtist)) {
                    songTitle = t; songArtist = a;
                    Spike.log("radio: song text artist=\"" + a + "\" title=\"" + t + "\" (fields: " + str(m.artist) + " | " + str(m.title) + " | " + str(m.subtitle) + " | " + str(m.description) + ")");
                    if (!failing) publishMeta("");
                }
            }
        });

        session = new MediaSessionCompat(this, "AutoPanelRadio");
        session.setCallback(new MediaSessionCompat.Callback() {
            @Override public void onPlay() { resume(); }
            @Override public void onPause() { pauseByUser(); }
            @Override public void onStop() { stopSelf(); }
            @Override public void onSkipToNext() { step(1); }
            @Override public void onSkipToPrevious() { step(-1); }
            @Override public void onPlayFromSearch(String query, Bundle extras) { playStation(query); }
            @Override public void onPlayFromMediaId(String id, Bundle extras) { playStation(id); }
        });
        session.setActive(true);
        publishState();

        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        networkCallback = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network n) {
                h.post(() -> { if (wantPlaying && failing) { Spike.log("radio: network is back, trying now"); attempt = 0; h.removeCallbacks(retry); retryNow(); } });
            }
        };
        try { cm.registerDefaultNetworkCallback(networkCallback); } catch (RuntimeException e) { networkCallback = null; }
        h.postDelayed(watch, WATCH_MS);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        startForegroundNow();   // always, at once: a service started with startForegroundService must do this within seconds
        if (intent != null && ACTION_STOP.equals(intent.getAction())) { stopSelf(); return START_NOT_STICKY; }
        playStation(intent == null ? null : intent.getStringExtra(EXTRA_STATION));
        return START_NOT_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        status = "";
        if (networkCallback != null) { try { getSystemService(ConnectivityManager.class).unregisterNetworkCallback(networkCallback); } catch (RuntimeException ignored) { } }
        if (session != null) { session.setActive(false); session.release(); }
        if (player != null) player.release();
        super.onDestroy();
    }

    // ---- what to play ----

    /** Plays the named station; with null or an unknown name, carries on with the one already tuned, else the last one played, else the first. */
    private void playStation(String name) {
        list = Settings.of(this).radioStations();
        if (list.isEmpty()) { setStatus("No stations: add some in Setup > Music"); wantPlaying = false; publishState(); h.postDelayed(idleStop, 3_000); return; }
        int at = name == null || name.trim().isEmpty() ? -1 : RadioStations.indexOf(list, name);
        if (at < 0 && name != null && !name.trim().isEmpty()) Spike.log("radio: no station called '" + name + "', keeping the current one");
        if (at < 0) {
            if (index >= 0 && index < list.size() && player.getMediaItemCount() > 0 && sameStation(list.get(index))) { resume(); return; }
            at = RadioStations.indexOf(list, Settings.of(this).radioLast());
            if (at < 0) at = 0;
        }
        tune(at);
    }

    private boolean sameStation(RadioStations.Station s) {
        return player.getCurrentMediaItem() != null && player.getCurrentMediaItem().localConfiguration != null
                && s.url.equals(player.getCurrentMediaItem().localConfiguration.uri.toString());
    }

    private void tune(int at) {
        h.removeCallbacks(idleStop);
        h.removeCallbacks(retry);
        index = at;
        RadioStations.Station st = list.get(at);
        Settings.of(this).setRadioLast(st.name);
        wantPlaying = true;
        failing = false;
        attempt = 0;
        bufferingSince = 0;
        songTitle = "";
        songArtist = "";
        entryText = false;
        lastRaw = "";
        showLogo(st);
        setStatus("Connecting to " + st.name + "…");
        Spike.log("radio: tuning " + st.name);
        publishBuffering();   // before the new title, so the panel sees a station change begin
        load(st);
        updateNotification();
    }

    private void load(RadioStations.Station st) {
        player.setMediaItem(new MediaItem.Builder().setUri(st.url)
                .setMediaMetadata(new androidx.media3.common.MediaMetadata.Builder().setTitle(st.name).build()).build());
        player.prepare();
        player.play();
    }

    private void step(int delta) {
        list = Settings.of(this).radioStations();
        if (list.isEmpty()) return;
        int cur = index >= 0 && index < list.size() ? index : RadioStations.indexOf(list, Settings.of(this).radioLast());
        tune(((cur < 0 ? 0 : cur) + delta + list.size()) % list.size());
    }

    private void resume() {
        h.removeCallbacks(idleStop);
        if (player.getMediaItemCount() == 0) { playStation(null); return; }
        wantPlaying = true;
        if (failing) { attempt = 0; h.removeCallbacks(retry); retryNow(); return; }
        player.play();
        publishState();
    }

    private void pauseByUser() {
        wantPlaying = false;
        h.removeCallbacks(retry);
        player.pause();
        setStatus("Paused");
        publishState();
        h.removeCallbacks(idleStop);
        h.postDelayed(idleStop, IDLE_STOP_MS);
    }

    // ---- when the stream drops ----

    private void scheduleRetry() {
        if (!wantPlaying || list == null || index < 0) return;
        long wait = RadioReconnect.delayMs(attempt);
        failing = true;
        h.removeCallbacks(retry);
        if (wait < 0) {
            setStatus("Can't connect to " + stationName());
            Spike.log("radio: gave up after " + attempt + " tries");
            publishMeta("Can't connect");
            publishError();
            return;
        }
        attempt++;
        setStatus("Reconnecting…");
        Spike.log("radio: reconnecting in " + wait / 1000 + " s (try " + attempt + ")");
        publishMeta("Reconnecting…");
        publishBuffering();
        h.postDelayed(retry, wait);
    }

    private void retryNow() {
        if (!wantPlaying || list == null || index < 0 || index >= list.size()) return;
        Spike.log("radio: trying " + list.get(index).name + " again");
        bufferingSince = 0;
        publishBuffering();
        load(list.get(index));   // if this fails too, onPlayerError schedules the next, longer wait
    }

    // ---- what the panel and the notification show ----

    private String stationName() { return list != null && index >= 0 && index < list.size() ? list.get(index).name : ""; }

    private void setStatus(String s) { status = s; updateNotification(); }

    /**
     * What the panel shows: the stream's song text when it has some (title, then artist), else the station's name; or a
     * short message ("Reconnecting…") in place of the song text. The station's name always goes in the album field and
     * its logo (or the radio symbol) in the album art.
     */
    private void publishMeta(String message) {
        boolean msg = !message.isEmpty();
        MediaMetadataCompat.Builder b = new MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, msg ? message : songTitle.isEmpty() ? stationName() : songTitle)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, msg ? "" : songArtist)
                .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, stationName());
        if (art != null) b.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art);
        session.setMetadata(b.build());
    }

    /** The logo for this station: the symbol at once when it has none, nothing (the panel's plain tile) until a logo is loaded, then the logo. */
    private void showLogo(final RadioStations.Station st) {
        art = null;
        if (st.logo.isEmpty()) { art = RadioLogos.glyph(); return; }
        art = RadioLogos.onWhite(RadioLogos.cached(this, st.logo));
        if (art != null) return;
        RadioLogos.load(this, st.logo, b -> {
            if (player == null || index < 0 || list == null || index >= list.size() || !list.get(index).name.equals(st.name)) return;   // another station by now
            art = b != null ? RadioLogos.onWhite(b) : RadioLogos.glyph();
            if (!failing) publishMeta("");
        });
    }

    private static final long ACTIONS = PlaybackStateCompat.ACTION_PLAY | PlaybackStateCompat.ACTION_PAUSE | PlaybackStateCompat.ACTION_PLAY_PAUSE
            | PlaybackStateCompat.ACTION_STOP | PlaybackStateCompat.ACTION_SKIP_TO_NEXT | PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
            | PlaybackStateCompat.ACTION_PLAY_FROM_SEARCH | PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID;

    private void setState(int state) {
        session.setPlaybackState(new PlaybackStateCompat.Builder().setActions(ACTIONS)
                .setState(state, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 1f).build());
    }

    private void publishBuffering() {
        publishMeta(failing ? "Reconnecting…" : "");
        setState(PlaybackStateCompat.STATE_BUFFERING);
    }

    private void publishError() {
        session.setPlaybackState(new PlaybackStateCompat.Builder().setActions(ACTIONS)
                .setState(PlaybackStateCompat.STATE_ERROR, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 0f)
                .setErrorMessage(PlaybackStateCompat.ERROR_CODE_APP_ERROR, "Can't connect").build());
    }

    private void publishState() {
        if (session == null || player == null || failing) return;
        if (player.getMediaItemCount() == 0) { setState(PlaybackStateCompat.STATE_PAUSED); return; }
        if (player.getPlaybackState() == Player.STATE_BUFFERING && wantPlaying) { setState(PlaybackStateCompat.STATE_BUFFERING); return; }
        setState(player.getPlayWhenReady() && wantPlaying ? PlaybackStateCompat.STATE_PLAYING : PlaybackStateCompat.STATE_PAUSED);
    }

    private Notification notification() {
        PendingIntent stop = PendingIntent.getService(this, 0, new Intent(this, RadioService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(stationName().isEmpty() ? "Radio" : stationName())
                .setContentText(status.isEmpty() ? "Radio" : status)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Stop", stop).build())
                .build();
    }

    private void startForegroundNow() {
        try { startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK); }
        catch (RuntimeException e) { Spike.log("radio: could not go foreground (" + e.getClass().getSimpleName() + ")"); }
    }

    private void updateNotification() {
        try { getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification()); } catch (RuntimeException ignored) { }
    }
}

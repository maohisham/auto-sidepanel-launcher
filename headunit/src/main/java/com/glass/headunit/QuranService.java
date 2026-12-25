package com.glass.headunit;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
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
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * Streams Mishary Alafasy's recitation, one full-surah file per surah, in the order given. Built like the radio: an
 * ExoPlayer that handles audio focus (ducks for a navigation prompt, pauses for a call or the azan and carries on),
 * a foreground service so it keeps playing when the panel closes, and an ordinary media session the panel follows.
 * The surah's name is the title. It remembers the queue and the place in it, so "Continue" picks up where it stopped.
 */
public class QuranService extends Service {

    static final String ACTION_PLAY = "com.glass.headunit.QURAN_PLAY", ACTION_RESUME = "com.glass.headunit.QURAN_RESUME", ACTION_STOP = "com.glass.headunit.QURAN_STOP", ACTION_SPEED = "com.glass.headunit.QURAN_SPEED", ACTION_REPEAT = "com.glass.headunit.QURAN_REPEAT";
    static final String EXTRA_SURAHS = "surahs";
    private static final String CHANNEL = "quran";
    private static final int NOTIFICATION_ID = 4205;
    private static final long IDLE_STOP_MS = 10 * 60_000L, SAVE_MS = 5_000L;

    private static volatile String status = "";

    /** One line for Settings and the log: what the player is doing, or "". */
    static String status() { return status; }

    /** Plays these surahs (numbers 1 to 114) in this order, starting the service if needed. */
    static void play(Context ctx, int[] surahs) {
        if (surahs == null || surahs.length == 0) return;
        Intent i = new Intent(ctx, QuranService.class).setAction(ACTION_PLAY).putExtra(EXTRA_SURAHS, surahs);
        start(ctx, i);
    }

    /** Carries on with the last queue from where it stopped. */
    static void resume(Context ctx) { start(ctx, new Intent(ctx, QuranService.class).setAction(ACTION_RESUME)); }

    /** Plays at this speed (0.5 to 2, voice pitch unchanged) and remembers it; takes effect at once while the Quran plays. */
    static void setSpeed(Context ctx, float speed) {
        Settings.of(ctx).setQuranSpeed(speed);
        QuranState.setSpeed(Settings.of(ctx).quranSpeed());
        if (QuranState.active()) start(ctx, new Intent(ctx, QuranService.class).setAction(ACTION_SPEED));
    }

    /** Sets the repeat mode (see QuranRepeat) and remembers it. */
    static void setRepeat(Context ctx, int mode) {
        Settings.of(ctx).setQuranRepeat(mode);
        if (QuranState.active()) start(ctx, new Intent(ctx, QuranService.class).setAction(ACTION_REPEAT));
    }

    static void stop(Context ctx) { ctx.getApplicationContext().stopService(new Intent(ctx, QuranService.class)); }

    private static void start(Context ctx, Intent i) {
        try { ctx.getApplicationContext().startForegroundService(i); }
        catch (RuntimeException e) { Spike.log("quran: could not start (" + e.getClass().getSimpleName() + ")"); }
    }

    private final Handler h = new Handler(Looper.getMainLooper());
    private ExoPlayer player;
    private MediaSessionCompat session;
    private int[] queue = new int[0];
    private boolean wantPlaying;
    private boolean failing;
    private int attempt;
    private final Runnable retry = this::retryNow;
    private final Runnable idleStop = this::stopSelf;
    private final Runnable saver = new Runnable() {
        @Override public void run() {
            saveResume();
            if (player != null && player.isPlaying()) publishState();   // keeps the panel's progress bar honest
            h.postDelayed(this, SAVE_MS);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        QuranState.setActive(true);
        final Context appCtx = getApplicationContext();
        new Thread(() -> QuranText.ensureIndex(appCtx, () -> h.post(this::publishMeta)), "quran-names").start();   // the Malay names, once
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Quran", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);

        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(this).setDataSourceFactory(QuranCache.dataSourceFactory(this)))
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build();
        applySpeed();
        applyRepeat();
        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY) {
                    failing = false; attempt = 0;
                    if (wantPlaying) setStatus("Playing " + title());
                    publishMeta();
                } else if (state == Player.STATE_ENDED) {
                    Spike.log("quran: the queue finished");
                    wantPlaying = false;
                    Settings.of(QuranService.this).setQuranResume("", 0, 0);
                    setStatus("Finished");
                    h.postDelayed(idleStop, 4_000);
                }
                publishState();
            }
            @Override public void onIsPlayingChanged(boolean playing) { publishState(); }
            @Override public void onMediaItemTransition(MediaItem item, int reason) { saveResume(); publishMeta(); publishState(); if (Settings.of(QuranService.this).quranRepeat() == QuranRepeat.AYAH) loadAyahStarts(); }
            @Override public void onPositionDiscontinuity(Player.PositionInfo o, Player.PositionInfo n, int reason) { publishState(); }
            @Override public void onPlayerError(PlaybackException e) {
                Spike.log("quran: error " + e.getErrorCodeName() + " on " + title() + " (" + e.getCause() + ")");
                scheduleRetry();
            }
        });

        session = new MediaSessionCompat(this, "AutoPanelQuran");
        session.setCallback(new MediaSessionCompat.Callback() {
            @Override public void onPlay() { resumePlaying(); }
            @Override public void onPause() { pauseByUser(); }
            @Override public void onStop() { stopSelf(); }
            @Override public void onSkipToNext() { if (player.hasNextMediaItem()) player.seekToNextMediaItem(); }
            @Override public void onSkipToPrevious() { player.seekToPrevious(); }
            @Override public void onSeekTo(long pos) { player.seekTo(pos); publishState(); }
        });
        session.setActive(true);
        publishState();
        h.postDelayed(saver, SAVE_MS);
    }

    /** Sets the player to the saved speed. The pitch stays at 1, so the recitation sounds the same, only slower or faster. */
    private void applySpeed() {
        float v = Settings.of(this).quranSpeed();
        QuranState.setSpeed(v);
        if (player != null) player.setPlaybackParameters(new androidx.media3.common.PlaybackParameters(v, 1f));
        publishState();   // the panel moves its bar and lights the ayahs at the new rate
    }

    // ---- repeat: surah and the whole list are the player's own; an ayah is looped by jumping back to its start ----

    private static final long LOOP_LEAD_MS = 250, LOOP_TICK_MS = 150, LOOP_COOLDOWN_MS = 700;
    private long[] ayahStarts = new long[0];
    private int ayahStartsFor;
    private long lastLoopAt;
    private final Runnable ayahTick = new Runnable() {
        @Override public void run() {
            if (player == null || Settings.of(QuranService.this).quranRepeat() != QuranRepeat.AYAH) return;
            if (player.isPlaying() && ayahStartsFor == currentSurah()) {
                long target = QuranRepeat.loopTo(ayahStarts, player.getDuration() == C.TIME_UNSET ? 0 : player.getDuration(), player.getCurrentPosition(), LOOP_LEAD_MS);
                long now = SystemClock.elapsedRealtime();
                if (target >= 0 && now - lastLoopAt > LOOP_COOLDOWN_MS) {
                    lastLoopAt = now;
                    player.seekTo(target);
                    publishState();
                }
            }
            h.postDelayed(this, LOOP_TICK_MS);
        }
    };

    private void applyRepeat() {
        int mode = Settings.of(this).quranRepeat();
        player.setRepeatMode(mode == QuranRepeat.SURAH ? Player.REPEAT_MODE_ONE : mode == QuranRepeat.LIST ? Player.REPEAT_MODE_ALL : Player.REPEAT_MODE_OFF);
        h.removeCallbacks(ayahTick);
        if (mode == QuranRepeat.AYAH) loadAyahStarts();
        Spike.log("quran: " + QuranRepeat.label(mode));
    }

    /** Gets the ayah times of the surah now playing (off the main thread), then starts watching for the end of each ayah. */
    private void loadAyahStarts() {
        final int n = currentSurah();
        final Context appCtx = getApplicationContext();
        new Thread(() -> {
            final long[] s = QuranText.starts(appCtx, n);
            h.post(() -> {
                ayahStarts = s;
                ayahStartsFor = n;
                h.removeCallbacks(ayahTick);
                if (s.length == 0) Spike.log("quran: no ayah times for surah " + n + ", repeat ayah has nothing to loop");
                else if (Settings.of(this).quranRepeat() == QuranRepeat.AYAH) h.post(ayahTick);
            });
        }, "quran-repeat").start();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        startForegroundNow();   // always, at once
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) { stopSelf(); return START_NOT_STICKY; }
        if (ACTION_SPEED.equals(action)) { applySpeed(); return START_NOT_STICKY; }
        if (ACTION_REPEAT.equals(action)) { applyRepeat(); return START_NOT_STICKY; }
        RadioService.stop(this);   // one built-in player at a time
        Settings s = Settings.of(this);
        s.setQuranLast(true);
        if (ACTION_PLAY.equals(action)) {
            int[] n = intent.getIntArrayExtra(EXTRA_SURAHS);
            if (n == null || n.length == 0) { stopSelf(); return START_NOT_STICKY; }
            load(n, 0, 0);
        } else {
            List<Integer> saved = QuranList.parse(s.quranQueue());
            if (saved.isEmpty()) { setStatus("Nothing to continue: pick a surah"); wantPlaying = false; publishState(); h.postDelayed(idleStop, 3_000); return START_NOT_STICKY; }
            int[] n = new int[saved.size()];
            for (int i = 0; i < n.length; i++) n[i] = saved.get(i);
            load(n, Math.min(s.quranIndex(), n.length - 1), s.quranPosMs());
        }
        return START_NOT_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onDestroy() {
        saveResume();
        QuranState.setActive(false);
        h.removeCallbacksAndMessages(null);
        status = "";
        if (session != null) { session.setActive(false); session.release(); }
        if (player != null) player.release();
        super.onDestroy();
    }

    // ---- what to play ----

    private void load(int[] surahs, int index, long posMs) {
        h.removeCallbacks(idleStop);
        h.removeCallbacks(retry);
        queue = surahs;
        wantPlaying = true;
        failing = false;
        attempt = 0;
        String base = Settings.of(this).quranBase();
        List<MediaItem> items = new ArrayList<>();
        for (int n : surahs) items.add(new MediaItem.Builder().setUri(QuranList.url(base, n)).setMediaId(String.valueOf(n)).build());
        Spike.log("quran: playing " + surahs.length + " surah(s) from " + Surahs.name(surahs[index]) + " at " + QuranList.clock(posMs));
        Settings.of(this).setQuranResume(QuranList.format(toList(surahs)), index, posMs);
        player.setMediaItems(items, index, posMs);
        player.prepare();
        player.play();
        setStatus("Connecting…");
        publishMeta();
        publishState();
    }

    private static List<Integer> toList(int[] a) { List<Integer> l = new ArrayList<>(); for (int n : a) l.add(n); return l; }

    private int currentSurah() {
        int i = player == null ? 0 : player.getCurrentMediaItemIndex();
        return queue.length == 0 ? 0 : queue[Math.max(0, Math.min(queue.length - 1, i))];
    }

    private String title() { return Surahs.name(currentSurah()); }

    private void saveResume() {
        if (player == null || queue.length == 0 || player.getPlaybackState() == Player.STATE_ENDED) return;
        Settings.of(this).setQuranResume(QuranList.format(toList(queue)), player.getCurrentMediaItemIndex(), player.getCurrentPosition());
    }

    private void resumePlaying() {
        h.removeCallbacks(idleStop);
        if (player.getMediaItemCount() == 0) { resume(this); return; }
        wantPlaying = true;
        if (failing) { attempt = 0; h.removeCallbacks(retry); retryNow(); return; }
        player.play();
        publishState();
    }

    private void pauseByUser() {
        wantPlaying = false;
        h.removeCallbacks(retry);
        player.pause();
        saveResume();
        setStatus("Paused");
        publishState();
        h.removeCallbacks(idleStop);
        h.postDelayed(idleStop, IDLE_STOP_MS);
    }

    // ---- when the stream drops ----

    private void scheduleRetry() {
        if (!wantPlaying || queue.length == 0) return;
        long wait = RadioReconnect.delayMs(attempt);
        failing = true;
        h.removeCallbacks(retry);
        if (wait < 0) {
            setStatus("Can't load " + title());
            Spike.log("quran: gave up after " + attempt + " tries");
            session.setPlaybackState(new PlaybackStateCompat.Builder().setActions(ACTIONS)
                    .setState(PlaybackStateCompat.STATE_ERROR, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 0f)
                    .setErrorMessage(PlaybackStateCompat.ERROR_CODE_APP_ERROR, "Can't load").build());
            return;
        }
        attempt++;
        setStatus("Reconnecting…");
        Spike.log("quran: reconnecting in " + wait / 1000 + " s (try " + attempt + ")");
        setState(PlaybackStateCompat.STATE_BUFFERING);
        h.postDelayed(retry, wait);
    }

    /** Tries again at the same surah and the same place, not from the start. */
    private void retryNow() {
        if (!wantPlaying || queue.length == 0) return;
        int index = Math.max(0, Math.min(queue.length - 1, player.getCurrentMediaItemIndex()));
        long pos = Math.max(0, player.getCurrentPosition());
        Spike.log("quran: trying " + Surahs.name(queue[index]) + " again at " + QuranList.clock(pos));
        String base = Settings.of(this).quranBase();
        List<MediaItem> items = new ArrayList<>();
        for (int n : queue) items.add(new MediaItem.Builder().setUri(QuranList.url(base, n)).setMediaId(String.valueOf(n)).build());
        player.setMediaItems(items, index, pos);
        player.prepare();
        player.play();
        setState(PlaybackStateCompat.STATE_BUFFERING);
    }

    // ---- what the panel and the notification show ----

    private void setStatus(String s) { status = s; updateNotification(); }

    private void publishMeta() {
        if (session == null || queue.length == 0) return;
        long dur = player.getDuration();
        MediaMetadataCompat.Builder b = new MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title())
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, QuranText.meaning(this, currentSurah()))   // the Malay meaning, not the reciter
                .putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, String.valueOf(currentSurah()))
                .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, "Quran");
        if (dur != C.TIME_UNSET && dur > 0) b.putLong(MediaMetadataCompat.METADATA_KEY_DURATION, dur);
        session.setMetadata(b.build());
    }

    private static final long ACTIONS = PlaybackStateCompat.ACTION_PLAY | PlaybackStateCompat.ACTION_PAUSE | PlaybackStateCompat.ACTION_PLAY_PAUSE
            | PlaybackStateCompat.ACTION_STOP | PlaybackStateCompat.ACTION_SKIP_TO_NEXT | PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
            | PlaybackStateCompat.ACTION_SEEK_TO;

    private void setState(int state) {
        long pos = player == null ? 0 : Math.max(0, player.getCurrentPosition());
        session.setPlaybackState(new PlaybackStateCompat.Builder().setActions(ACTIONS)
                .setState(state, pos, state == PlaybackStateCompat.STATE_PLAYING ? QuranState.speed() : 0f).build());
    }

    private void publishState() {
        if (session == null || player == null || failing) return;
        if (player.getMediaItemCount() == 0) { setState(PlaybackStateCompat.STATE_PAUSED); return; }
        if (player.getPlaybackState() == Player.STATE_BUFFERING && wantPlaying) { setState(PlaybackStateCompat.STATE_BUFFERING); return; }
        setState(player.getPlayWhenReady() && wantPlaying ? PlaybackStateCompat.STATE_PLAYING : PlaybackStateCompat.STATE_PAUSED);
    }

    private Notification notification() {
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, QuranService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(queue.length == 0 ? "Quran" : title())
                .setContentText(status.isEmpty() ? "Quran" : status)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Stop", stop).build())
                .build();
    }

    private void startForegroundNow() {
        try { startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK); }
        catch (RuntimeException e) { Spike.log("quran: could not go foreground (" + e.getClass().getSimpleName() + ")"); }
    }

    private void updateNotification() {
        try { getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification()); } catch (RuntimeException ignored) { }
    }
}

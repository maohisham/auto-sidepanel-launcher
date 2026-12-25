package com.glass.ytmtest

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** Plays the queue behind other apps, and writes down when it plays, stalls or fails. */
@OptIn(UnstableApi::class)
class PlayerService : MediaSessionService() {
    private var session: MediaSession? = null
    private val h = Handler(Looper.getMainLooper())
    private var playedMs = 0L
    private var playingSince = 0L
    private var stalls = 0
    private var started = false   // the current song has made sound, so buffering now is a stall
    private var askedAt = 0L

    private val everyMinute = object : Runnable {
        override fun run() {
            val p = session?.player ?: return
            if (p.isPlaying) {
                val memory = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss / 1024
                Report.add("playing: ${played() / 60_000} min in total, $stalls stalls, ${memory} MB of memory, screen ${if (MainActivity.visible) "in view" else "covered"}")
            }
            h.postDelayed(this, 60_000)
        }
    }

    private fun played() = playedMs + if (playingSince > 0) SystemClock.elapsedRealtime() - playingSince else 0

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(ProgressiveMediaSource.Factory(SongSource.Factory()))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                if (item == null) return
                started = player.isPlaying   // running on into the next song, with no gap
                askedAt = SystemClock.elapsedRealtime()
                Report.add("song: number ${player.currentMediaItemIndex + 1} of ${player.mediaItemCount}")
            }
            override fun onIsPlayingChanged(playing: Boolean) {
                val now = SystemClock.elapsedRealtime()
                if (playing) {
                    playingSince = now
                    if (!started) { started = true; Report.add("sound: started after ${now - askedAt} ms") }
                } else if (playingSince > 0) { playedMs += now - playingSince; playingSince = 0 }
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_BUFFERING && started && player.playWhenReady) { stalls++; Report.add("stall: waiting for data") }
                if (state == Player.STATE_ENDED) Report.add("queue: finished")
            }
            override fun onPlayWhenReadyChanged(ready: Boolean, reason: Int) {
                Report.add((if (ready) "play" else "pause") + when (reason) {
                    Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> ": another app took the sound"
                    Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> ": the speaker was disconnected"
                    else -> ""
                })
            }
            override fun onPlayerError(e: PlaybackException) {
                Report.add("FAILED: ${e.errorCodeName}, ${(e.cause ?: e).brief()}")
            }
        })
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        session = MediaSession.Builder(this, player).setSessionActivity(open).setCallback(object : MediaSession.Callback {
            // the controller sends songs by id only, so their address is put back here
            override fun onAddMediaItems(s: MediaSession, c: MediaSession.ControllerInfo, items: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> =
                Futures.immediateFuture(items.filter { it.mediaId.isNotEmpty() }.map { it.buildUpon().setUri(Uri.parse("ytmtest://song/${it.mediaId}")).build() }.toMutableList())
        }).build()
        h.postDelayed(everyMinute, 60_000)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        Report.add("player: closed after ${played() / 60_000} min of music")
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }
}

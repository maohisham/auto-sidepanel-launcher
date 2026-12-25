package com.glass.ytmtest

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.metrolist.innertubex.pages.SongItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : Activity() {
    companion object { @Volatile var visible = false }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var connecting: ListenableFuture<MediaController>? = null
    private var player: MediaController? = null
    private lateinit var status: TextView
    private lateinit var song: TextView
    private lateinit var log: TextView
    private lateinit var premiumBox: CheckBox

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        status = TextView(this).apply { textSize = 20f }
        song = TextView(this).apply { textSize = 20f; text = "Nothing playing" }
        log = TextView(this).apply { textSize = 14f; setTextIsSelectable(true) }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true; val p = dp(16); setPadding(p, p, p, p) }
        root.addView(status)
        root.addView(row(
            button("1. Sign in") { startActivityForResult(Intent(this, LoginActivity::class.java), 1) },
            button("2. My playlists") { playlists() },
            button("Search") { search() },
        ))
        root.addView(CheckBox(this).apply {
            text = "This account has YouTube Premium"; textSize = 18f; isChecked = Music.premium
            setOnCheckedChangeListener { _, on -> Music.premium = on }
            premiumBox = this
        })
        root.addView(song)
        root.addView(row(
            button("Previous") { player?.seekToPreviousMediaItem() },
            button("Play / pause") { player?.let { if (it.playWhenReady && it.playbackState != Player.STATE_IDLE) it.pause() else { it.prepare(); it.play() } } },
            button("Next") { player?.seekToNextMediaItem() },
        ))
        root.addView(ScrollView(this).apply { addView(log) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        root.addView(row(
            button("Copy report") {
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("YTM test report", Report.text()))
                say("Report copied")
            },
            button("Share report") { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Report.text()), "Share report")) },
            button("Sign out") { player?.run { stop(); clearMediaItems() }; Music.signOut { status.text = "Not signed in"; premiumBox.isChecked = false } },
        ))
        setContentView(root)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)

        val c = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlayerService::class.java))).buildAsync()
        connecting = c
        c.addListener({
            player = runCatching { c.get() }.onFailure { Report.add("FAILED: the player did not start, ${it.brief()}") }.getOrNull()
            player?.addListener(object : Player.Listener { override fun onEvents(p: Player, e: Player.Events) = showSong(p) })
            player?.let(::showSong)
            // for the emulator check in CI: adb shell am start -n com.glass.ytmtest/.MainActivity --es search "..."
            intent.getStringExtra("search")?.let { q ->
                work("search", "Searching…") { play(withContext(Dispatchers.IO) { Music.search(q) }.also { Report.add("search: ${it.size} songs") }, 0) }
            }
        }, mainExecutor)
        checkAccount()
    }

    override fun onStart() { super.onStart(); visible = true; Report.onChange = { runOnUiThread { log.text = Report.latestFirst() } }; log.text = Report.latestFirst() }
    override fun onStop() { visible = false; Report.onChange = null; super.onStop() }
    override fun onDestroy() { connecting?.let { MediaController.releaseFuture(it) }; scope.cancel(); super.onDestroy() }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request == 1 && result == RESULT_OK) checkAccount()
    }

    private fun checkAccount() = work("account", "Checking the login…") {
        if (!Music.restore()) { status.text = "Not signed in"; return@work }
        val name = withContext(Dispatchers.IO) { Music.accountName() }
        status.text = if (name == null) "YouTube Music does not accept the login" else "Signed in as $name"
        Report.add(if (name == null) "account: NOT accepted" else "account: accepted")
    }

    private fun playlists() = work("playlists", "Loading your playlists…") {
        val lists = withContext(Dispatchers.IO) { Music.playlists() }
        Report.add("playlists: ${lists.size} found")
        status.text = "${lists.size} playlists"
        if (lists.isEmpty()) say("No playlists here. Use Search instead.")
        else choose("Your playlists", lists.map { it.title }) { i ->
            work("songs", "Loading the songs…") {
                val songs = withContext(Dispatchers.IO) { Music.songs(lists[i]) }
                Report.add("songs: ${songs.size} in the playlist")
                status.text = "${songs.size} songs"
                play(songs, 0)
            }
        }
    }

    private fun search() {
        val box = EditText(this).apply { hint = "Song or artist"; setSingleLine() }
        AlertDialog.Builder(this).setTitle("Search").setView(box).setNegativeButton("Cancel", null).setPositiveButton("Search") { _, _ ->
            val q = box.text.toString().trim()
            if (q.isNotEmpty()) work("search", "Searching…") {
                val songs = withContext(Dispatchers.IO) { Music.search(q) }
                Report.add("search: ${songs.size} songs")
                status.text = "${songs.size} songs"
                if (songs.isEmpty()) say("Nothing found")
                else choose("Songs", songs.map { s -> s.title + " · " + s.artists.joinToString { it.name } }) { play(songs, it) }
            }
        }.show()
    }

    private fun play(songs: List<SongItem>, from: Int) {
        val p = player ?: return say("The player is not ready")
        if (songs.isEmpty()) return say("No songs to play")
        p.setMediaItems(songs.map { s ->
            MediaItem.Builder().setMediaId(s.id)   // PlayerService turns the id into an address
                .setMediaMetadata(MediaMetadata.Builder().setTitle(s.title).setArtist(s.artists.joinToString { it.name })
                    .setArtworkUri(s.thumbnail?.let(Uri::parse)).build()).build()
        }, from, 0)
        p.prepare()
        p.play()
    }

    private fun showSong(p: Player) {
        val m = p.mediaMetadata
        song.text = when {
            p.playerError != null -> "Could not play this song. Tap Next or Play."
            p.mediaItemCount == 0 -> "Nothing playing"
            else -> "${m.title ?: ""} · ${m.artist ?: ""}" + if (p.isPlaying) "" else if (p.playbackState == Player.STATE_BUFFERING) " (loading)" else " (paused)"
        }
    }

    /** Runs a step, showing what it does, and writes down a failure instead of closing the app. */
    private fun work(name: String, doing: String, block: suspend () -> Unit) {
        status.text = doing
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { status.text = "Failed: ${e.brief()}"; Report.add("$name: FAILED, ${e.brief()}") }
        }
    }

    private fun choose(title: String, names: List<String>, picked: (Int) -> Unit) {
        if (!isFinishing) AlertDialog.Builder(this).setTitle(title).setItems(names.toTypedArray()) { _, i -> picked(i) }.show()
    }
    private fun say(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun button(label: String, tap: () -> Unit) = Button(this).apply { text = label; isAllCaps = false; textSize = 18f; minHeight = dp(64); setOnClickListener { tap() } }
    private fun row(vararg views: Button) = LinearLayout(this).apply { views.forEach { addView(it, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) } }
}

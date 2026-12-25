package com.glass.ytmtest

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.webkit.CookieManager
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.InnerTubeLogLevel
import com.metrolist.innertubex.InnerTubeLogger
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import com.metrolist.innertubex.extraction.generateClientPlaybackNonce
import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.models.YouTubeLocale
import com.metrolist.innertubex.models.response.AccountMenuResponse
import com.metrolist.innertubex.models.response.PlayerResponse
import com.metrolist.innertubex.pages.PlaylistItem
import com.metrolist.innertubex.pages.SearchFilter
import com.metrolist.innertubex.pages.SongItem
import com.metrolist.innertubex.pages.browsePage
import com.metrolist.innertubex.pages.playlistPage
import com.metrolist.innertubex.pages.searchPage
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

/** YouTube Music through InnerTubeX: who is signed in, their playlists, and a stream for a song. */
object Music {
    const val ORIGIN = "https://music.youtube.com"
    private val SIGNING_COOKIES = setOf("SAPISID", "__Secure-3PAPISID", "__Secure-1PAPISID")
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

    private lateinit var prefs: SharedPreferences
    private val http = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) { requestTimeoutMillis = 30_000; connectTimeoutMillis = 15_000; socketTimeoutMillis = 20_000 }
        expectSuccess = false
    }
    // the report gets warnings with the harmless details; the full lines go to the device's own log, for the emulator check
    private val harmless = setOf("client", "profile", "exceptionType", "status", "category", "reason", "tokenUnavailable", "requestFailure", "failurePresent", "httpStatus")
    private val logger = InnerTubeLogger { e ->
        if ("http" !in e.message) {
            android.util.Log.d("YTMLib", "${e.level} ${e.tag}: ${e.message} ${e.details.filterValues { "http" !in it }}")
            if (e.level == InnerTubeLogLevel.WARN || e.level == InnerTubeLogLevel.ERROR)
                Report.add("library: ${e.message.take(160)} ${e.details.filterKeys { it in harmless }.values.joinToString(" ").take(120)}")
        }
    }
    private val tube = InnerTube(http, logger = logger)
    private val configs = RemotePlayerConfigStore(http, PlayerConfigRepository.disabled(), logger)
    private val cipher = YouTubeCipherService(http, configs, logger)
    private val extractor = InnerTubeExtractor(
        configParser = YtConfigParserImpl(http, tube, configs, logger, cipher),
        cipherService = cipher,
        innerTube = tube,
        logger = logger,
    )

    private val streams = ConcurrentHashMap<String, ExtractedStream>()
    private val refused = ConcurrentHashMap<String, Set<String>>()

    /** The person says this account pays for Premium: the library then asks YouTube as that account first. */
    var premium: Boolean
        get() = prefs.getBoolean("premium", false)
        set(on) { prefs.edit().putBoolean("premium", on).apply(); streams.clear(); refused.clear(); Report.add("premium: ${if (on) "on" else "off"}") }

    fun open(ctx: Context) {
        prefs = ctx.getSharedPreferences("identity", Context.MODE_PRIVATE)
        tube.locale = YouTubeLocale(gl = "MY", hl = "en")
        val back = restore()
        Report.add(if (back) "login: still here after the start" else "login: nobody is signed in")
    }

    /** The web view's own storage holds the login; this only reads it. False when nobody is signed in. */
    fun restore(): Boolean {
        val cookie = runCatching { CookieManager.getInstance().getCookie(ORIGIN) }.getOrNull()
        val usable = canSign(cookie)
        tube.replaceSession(
            cookie = cookie.takeIf { usable },
            visitorData = null,
            dataSyncId = prefs.getString("dataSyncId", null).takeIf { usable },
            authUser = prefs.getString("authUser", null) ?: "0",
            useLoginForBrowse = usable,
            delegatedSessionId = prefs.getString("pageId", null).takeIf { usable },
        )
        streams.clear()
        refused.clear()
        return usable
    }

    fun canSign(cookie: String?): Boolean = cookie.orEmpty().split(';').any {
        it.substringBefore('=').trim() in SIGNING_COOKIES && it.substringAfter('=', "").isNotBlank()
    }

    /** Which of the login's identities to act as, as the signed-in page itself says. */
    fun saveIdentity(dataSyncId: String?, pageId: String?, authUser: String?) {
        // the page writes "<active>||<owner>"; a brand channel is named by its page id
        val sync = pageId ?: dataSyncId?.substringBefore("||")?.ifBlank { null }
        prefs.edit().putString("dataSyncId", sync).putString("pageId", pageId).putString("authUser", authUser).apply()
    }

    fun signOut(done: () -> Unit) {
        prefs.edit().clear().apply()
        CookieManager.getInstance().removeAllCookies { CookieManager.getInstance().flush(); restore(); Report.add("login: signed out"); done() }
    }

    /** The account's name as YouTube Music gives it, for the screen only. Null when it does not accept the login. */
    suspend fun accountName(): String? {
        val answer = tube.accountMenu(YouTubeClient.WEB_REMIX)
        if (!answer.status.isSuccess()) throw IOException("YouTube Music answered ${answer.status.value}")
        return json.decodeFromString<AccountMenuResponse>(answer.bodyAsText()).actions
            .firstNotNullOfOrNull { it.openPopupAction?.popup?.multiPageMenuRenderer?.header?.activeAccountHeaderRenderer }
            ?.toAccountInfo()?.name
    }

    suspend fun playlists(): List<PlaylistItem> =
        tube.browsePage("FEmusic_liked_playlists", setLogin = true).sections.flatMap { it.items }.filterIsInstance<PlaylistItem>()

    suspend fun songs(playlist: PlaylistItem): List<SongItem> =
        tube.playlistPage(playlist.id, setLogin = true)?.items?.items.orEmpty().filterIsInstance<SongItem>()

    suspend fun search(query: String): List<SongItem> = tube.searchPage(query, SearchFilter.SONGS).items.filterIsInstance<SongItem>()

    /** A playable link for the song, remembered until shortly before it runs out. */
    suspend fun stream(videoId: String): ExtractedStream {
        streams[videoId]?.let { s -> if (s.expiresAt?.let { it > Clock.System.now() + 5.minutes } != false) return s }
        val start = SystemClock.elapsedRealtime()
        val found = try {
            extractor.extract(
                videoId = videoId,
                hints = ContentHints().withPremium(premium).withStreamCapabilities(allowHls = false, allowSabr = false, allowBoundedRange = true),
                excludedClients = refused[videoId].orEmpty(),
                audioQuality = AudioQuality.AUTO,
                clientPlaybackNonce = generateClientPlaybackNonce(),
            ) ?: throw IOException("YouTube gave no playable stream")
        } catch (e: IllegalStateException) {   // InnerTubeX's StreamResolveException, and coroutine cancellation
            if (e is kotlinx.coroutines.CancellationException) throw e
            Report.add("stream: YouTube says: ${whyNot(videoId)}")
            throw e
        }
        if (found.sabrBootstrap != null) throw IOException("YouTube offered only a stream type this test cannot play")
        val withLogin = YouTubeClientInfo.usesLogin(found.profileId)
        Report.add("stream: found in ${SystemClock.elapsedRealtime() - start} ms via ${found.profileId}" +
            " (${if (withLogin) "with" else "without"} the login), ${(found.bitrate ?: 0) / 1000} kbps ${found.codecs.orEmpty()}")
        streams[videoId] = found
        return found
    }

    /** YouTube's own words for turning a song down, such as "Sign in to confirm you're not a bot". */
    private suspend fun whyNot(videoId: String): String = try {
        val answer = json.decodeFromString<PlayerResponse>(tube.player(YouTubeClient.VISIONOS_0_1, videoId).bodyAsText())
        "${answer.playabilityStatus.status}, ${answer.playabilityStatus.reason ?: "no reason given"}"
    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { e.brief() }

    /** YouTube turned this link down: forget it and do not ask the same way again for this song. */
    fun refuse(stream: ExtractedStream) {
        streams.remove(stream.videoId)
        refused.merge(stream.videoId, setOf(stream.profileId)) { a, b -> a + b }
    }
}

private object YouTubeClientInfo {
    fun usesLogin(profileId: String): Boolean =
        com.metrolist.innertubex.extraction.strategy.PlaybackClientCatalog.manifests.firstOrNull { it.id == profileId }?.client?.loginSupported == true
}

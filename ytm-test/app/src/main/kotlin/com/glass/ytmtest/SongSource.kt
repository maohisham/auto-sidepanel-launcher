package com.glass.ytmtest

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.metrolist.innertubex.extraction.ExtractedStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit

/** Reads "ytmtest://song/<id>": asks for a link when the song is opened, then fetches it in bounded pieces, as YouTube expects. */
@UnstableApi
class SongSource : BaseDataSource(true) {
    class Factory : DataSource.Factory { override fun createDataSource(): DataSource = SongSource() }

    private var uri: Uri? = null
    private var stream: ExtractedStream? = null
    private var response: Response? = null
    private var body: InputStream? = null
    private var position = 0L
    private var end = 0L        // where the player's request ends
    private var pieceEnd = 0L   // where the piece being read ends
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        val id = dataSpec.uri.lastPathSegment ?: throw IOException("no song in the address")
        transferInitializing(dataSpec)
        position = dataSpec.position
        var total = 0L
        var tries = 0
        while (true) {
            val s = resolve(id)
            stream = s
            try { total = openPiece(s, Long.MAX_VALUE); break }
            catch (e: Refused) {
                Report.add("stream: YouTube refused the link (${e.code}) from ${s.profileId}")
                Music.refuse(s)
                if (++tries >= 3) throw e
            }
        }
        end = if (dataSpec.length != C.LENGTH_UNSET.toLong()) minOf(total, position + dataSpec.length) else total
        opened = true
        transferStarted(dataSpec)
        return end - position
    }

    private fun resolve(id: String): ExtractedStream =
        try { runBlocking { Music.stream(id) } }
        catch (e: InterruptedException) { throw InterruptedIOException() }   // the player moved on
        catch (e: CancellationException) { throw InterruptedIOException() }
        catch (e: IOException) { throw e }
        catch (e: Exception) { throw IOException(e.brief(), e) }

    private class Refused(val code: Int) : IOException("YouTube refused the link ($code)")

    /** Opens the piece at [position]; returns the size of the whole song. */
    private fun openPiece(s: ExtractedStream, limit: Long): Long {
        closePiece()
        val size = s.rangeChunkSizeBytes.takeIf { it > 0 } ?: PIECE
        val last = minOf(position + size, limit, s.contentLengthBytes?.takeIf { it > 0 } ?: Long.MAX_VALUE) - 1
        val request = Request.Builder().url(s.audioUrl).apply {
            s.headers.forEach { (k, v) -> header(k, v) }
            header("Range", "bytes=$position-$last")
            header("Accept-Encoding", "identity")
        }.build()
        val r = client.newCall(request).execute()
        if (r.code != 206) {
            r.close()
            if (r.code == 403 || r.code == 410 || r.code == 404) throw Refused(r.code)
            throw IOException("the song's server answered ${r.code}")
        }
        response = r
        body = r.body?.byteStream() ?: throw IOException("the song's server sent nothing")
        val range = r.header("Content-Range").orEmpty()   // "bytes 0-1048575/3456789"
        val total = range.substringAfter('/', "").toLongOrNull() ?: s.contentLengthBytes ?: throw IOException("the song's length is unknown")
        pieceEnd = (range.substringAfter('-', "").substringBefore('/').toLongOrNull() ?: last) + 1
        return total
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (position >= end) return C.RESULT_END_OF_INPUT
        if (position >= pieceEnd) {
            val s = stream ?: throw IOException("closed")
            try { openPiece(s, end) } catch (e: Refused) { Music.refuse(s); throw e }   // the player's retry asks for a new link
        }
        val want = minOf(length.toLong(), end - position, pieceEnd - position).toInt()
        val n = body!!.read(buffer, offset, want)
        if (n < 0) throw IOException("the connection ended early")
        position += n
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    private fun closePiece() {
        runCatching { response?.close() }
        response = null
        body = null
    }

    override fun close() {
        closePiece()
        uri = null
        stream = null
        if (opened) { opened = false; transferEnded() }
    }

    private companion object {
        const val PIECE = 1_048_576L
        val client: OkHttpClient by lazy {
            OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
        }
    }
}

package com.glass.ytmtest

import android.app.Application
import android.content.Context
import android.os.Build
import android.util.Log
import android.webkit.WebView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TestApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Report.open(this)
        Music.open(this)
    }
}

/** The test's result, one line per event, kept across restarts. Never pass it a cookie, a link or an account's name. */
object Report {
    private const val MAX_LINES = 400
    private lateinit var file: File
    private val lines = ArrayDeque<String>()
    @Volatile var onChange: (() -> Unit)? = null

    fun open(ctx: Context) {
        file = File(ctx.filesDir, "report.txt")
        synchronized(lines) { if (file.exists()) lines.addAll(file.readLines().takeLast(MAX_LINES)) }
        val webView = runCatching { WebView.getCurrentWebViewPackage()?.versionName }.getOrNull() ?: "none"
        add("---- app started: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${Build.SOC_MODEL}, web view $webView")
    }

    fun add(text: String) {
        val stamped = SimpleDateFormat("dd MMM HH:mm:ss", Locale.ENGLISH).format(Date()) + "  " + text
        synchronized(lines) {
            lines.addLast(stamped)
            while (lines.size > MAX_LINES) lines.removeFirst()
            runCatching { file.writeText(lines.joinToString("\n")) }
        }
        Log.i("YTMTest", text)
        onChange?.invoke()
    }

    fun text(): String = synchronized(lines) { lines.joinToString("\n") }
    fun latestFirst(): String = synchronized(lines) { lines.reversed().joinToString("\n") }
}

/** What went wrong, without the message when it could carry a link. */
fun Throwable.brief(): String {
    val m = message.orEmpty()
    return javaClass.simpleName + if (m.isEmpty() || "http" in m) "" else ": " + m.take(160)
}

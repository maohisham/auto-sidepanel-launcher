package com.glass.ytmtest

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import org.json.JSONObject

/** Google's own sign-in page. The password goes to Google; this app only finds the login in the web view's storage afterwards. */
class LoginActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var use: Button

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        use = Button(this).apply { text = "Use this account"; isEnabled = false; setOnClickListener { take() } }
        val cancel = Button(this).apply { text = "Cancel"; setOnClickListener { finish() } }
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String?) {
                    val there = url.orEmpty().startsWith(Music.ORIGIN)
                    if (there && !use.isEnabled) Report.add("sign-in: reached YouTube Music")
                    // Google says no on this page of its own
                    if ("/signin/rejected" in url.orEmpty()) Report.add("sign-in: GOOGLE REFUSED this web view")
                    use.isEnabled = there
                }
            }
        }
        val bar = LinearLayout(this).apply { addView(use); addView(cancel) }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(web, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        })
        Report.add("sign-in: opened Google's page")
        web.loadUrl("https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com%2F")
    }

    private fun take() {
        val ask = "(function(){try{var g=function(k){var v=window.ytcfg.get(k);return v===undefined||v===null?'':String(v)};" +
            "return {in:g('LOGGED_IN'),sync:g('DATASYNC_ID'),page:g('DELEGATED_SESSION_ID'),user:g('SESSION_INDEX')}}catch(e){return null}})()"
        web.evaluateJavascript(ask) { answer ->
            val o = runCatching { JSONObject(answer) }.getOrNull()
            val signedIn = o?.optString("in") == "true" && Music.canSign(CookieManager.getInstance().getCookie(Music.ORIGIN))
            if (o == null || !signedIn) {
                Report.add("sign-in: the page is not signed in yet")
                Toast.makeText(this, "Not signed in yet. Finish signing in, then tap again.", Toast.LENGTH_LONG).show()
                return@evaluateJavascript
            }
            CookieManager.getInstance().flush()
            Music.saveIdentity(o.optString("sync").ifBlank { null }, o.optString("page").ifBlank { null }, o.optString("user").ifBlank { null })
            Music.restore()
            Report.add("sign-in: DONE")
            setResult(RESULT_OK)
            finish()
        }
    }

    override fun onDestroy() { web.destroy(); super.onDestroy() }
}

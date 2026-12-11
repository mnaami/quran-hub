package com.quranhub.app.recite

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject
import java.io.File

/**
 * Tilawa's tracker and checker (the published `@tilawa/core` engine, bundled as `assets/tilawa/engine.js` by
 * `tilawa-bridge/`) running unchanged in an off-screen WebView. The app's [Listener] produces the evidence; this
 * class passes it in and hands back the engine's events, one JSON object each. Use from the main thread.
 */
@SuppressLint("SetJavaScriptEnabled")
class TilawaEngine(context: Context, private val reference: File, private val manifest: ModelManifest, private val callbacks: Callbacks) {
    interface Callbacks {
        fun onReady()
        fun onError(message: String)
        fun onEvent(event: JSONObject)
        fun onEnded(mistakes: String)
    }

    private val main = Handler(Looper.getMainLooper())
    private val assets = context.applicationContext.assets
    private val web = WebView(context.applicationContext)
    private var closed = false

    init {
        web.settings.javaScriptEnabled = true
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        web.addJavascriptInterface(Bridge(), "AndroidBridge")
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val url = request.url
                if (url.host != HOST) return WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), "".byteInputStream())
                return when (url.path) {
                    "/", "" -> WebResourceResponse("text/html", "utf-8", PAGE.byteInputStream())
                    "/engine.js" -> WebResourceResponse("text/javascript", "utf-8", assets.open("tilawa/engine.js"))
                    "/ref-v2.json" -> WebResourceResponse("application/json", "utf-8", reference.inputStream().buffered())
                    else -> WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), "".byteInputStream())
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (closed) return
                view.evaluateJavascript("TilawaBridge.init(${manifest.json}, '/ref-v2.json')", null)
            }
        }
        // Served by shouldInterceptRequest above: nothing leaves the phone.
        web.loadUrl("https://$HOST/")
    }

    /**
     * Starts a session; memorization when [passage] is given (surah, from ayah, to ayah), else free recitation.
     * [confirmAfterNextWord]: a mistake is confirmed only once the next word is heard too (relaxed checking).
     */
    fun start(passage: Triple<Int, Int, Int>?, confirmAfterNextWord: Boolean = false) {
        val (s, a, b) = passage ?: Triple(0, 0, 0)
        js("TilawaBridge.start('${if (passage != null) "memorization" else "free"}', $s, $a, $b, $confirmAfterNextWord)")
    }

    fun push(evidence: PhonemeEvidence) = js("TilawaBridge.push(${JSONObject.quote(evidence.toJson())})")

    fun end() = js("TilawaBridge.end()")

    fun close() {
        closed = true
        main.post { web.destroy() }
    }

    private fun js(code: String) = main.post { if (!closed) web.evaluateJavascript(code, null) }

    private inner class Bridge {
        // Called on the WebView's JavaBridge thread; callbacks run on the main thread.
        @JavascriptInterface fun onReady(capabilities: String) { post { callbacks.onReady() } }
        @JavascriptInterface fun onError(message: String) { post { callbacks.onError(message) } }
        @JavascriptInterface fun onEvent(event: String) { post { callbacks.onEvent(JSONObject(event)) } }
        @JavascriptInterface fun onEnded(mistakes: String) { post { callbacks.onEnded(mistakes) } }
        private fun post(f: () -> Unit) { main.post { if (!closed) f() } }
    }

    private companion object {
        const val HOST = "tilawa.engine.local"
        const val PAGE = "<!doctype html><meta charset=utf-8><script src=\"/engine.js\"></script>"
    }
}

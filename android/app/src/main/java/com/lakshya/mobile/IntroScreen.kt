package com.lakshya.mobile

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay

/** How the intro plays when the app opens. Not secret, so kept apart from the encrypted connection store. */
class AppPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("lakshya_prefs", Context.MODE_PRIVATE)

    /** auto: the full film the first time, the 2-second version after that. */
    var introMode: String
        get() = prefs.getString("introMode", "auto") ?: "auto"
        set(value) { prefs.edit().putString("introMode", value).apply() }

    var introSeen: Boolean
        get() = prefs.getBoolean("introSeen", false)
        set(value) { prefs.edit().putBoolean("introSeen", value).apply() }

    /** "full", "short" or null (no intro) for this app start. */
    fun introForStart(): String? = when (introMode) {
        "off" -> null
        "full" -> "full"
        "short" -> "short"
        else -> if (introSeen) "short" else "full"
    }
}

/**
 * The website's intro film, bundled in the app (assets/intro, copied from site/ at build time), so it plays
 * instantly and offline. It runs in "app" mode: a Skip button, and at the end it moves on by itself.
 * It ends by navigating away from intro.html; that navigation is caught here and closes the intro.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun IntroScreen(short: Boolean, onDone: () -> Unit) {
    var finished by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    val finish = { if (!finished) { finished = true; onDone() } }
    BackHandler { finish() }
    // Safety nets, so nobody is ever stuck on the film: a little longer than the film once it has loaded
    // (a slow phone can take a while to start its web engine), and a hard cap if it never loads.
    LaunchedEffect(loaded) { if (loaded) { delay(if (short) 7_000 else 27_000); finish() } }
    LaunchedEffect(Unit) { delay(60_000); finish() }
    AndroidView(
        modifier = Modifier.fillMaxSize().background(Color(0xFF04061A)).systemBarsPadding(),
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(0xFF04061A.toInt())
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) { loaded = true }
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        if (request.url.path?.endsWith("/intro/intro.html") == true) return false
                        view.post { finish() }
                        return true
                    }
                }
                loadUrl("file:///android_asset/intro/intro.html?app" + if (short) "&short" else "")
            }
        },
        onRelease = { it.destroy() }
    )
}

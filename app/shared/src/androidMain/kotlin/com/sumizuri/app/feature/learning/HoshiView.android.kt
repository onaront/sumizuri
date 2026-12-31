package com.sumizuri.app.feature.learning

import android.annotation.SuppressLint
import android.webkit.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

internal actual val hoshiAvailable = true
internal actual val hasAnkiMobile = false
internal actual fun openAnkiNote(url: String, failed: () -> Unit) = failed()

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal actual fun HoshiView(
    html: String,
    script: String?,
    modifier: Modifier,
    foreground: Boolean,
    receive: (String) -> Unit,
) {
    val latest by rememberUpdatedState(receive)
    var web by remember { mutableStateOf<WebView?>(null) }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                val view = this
                web = view
                setBackgroundColor(0)
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.blockNetworkLoads = true
                settings.javaScriptEnabled = true
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                }
                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun postMessage(message: String) {
                            view.post { if (web === view) latest(message) }
                        }
                    },
                    "Sumizuri",
                )
                loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
            }
        },
        onRelease = {
            web = null
            it.removeJavascriptInterface("Sumizuri")
            it.destroy()
        },
    )
    LaunchedEffect(web, script) {
        if (script != null) web?.evaluateJavascript(script, null)
    }
}

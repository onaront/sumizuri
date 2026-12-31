@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.sumizuri.app.feature.learning

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIColor
import platform.WebKit.*
import platform.darwin.NSObject

internal actual val hoshiAvailable = true
internal actual val hasAnkiMobile = true

internal actual fun openAnkiNote(url: String, failed: () -> Unit) {
    val note = NSURL.URLWithString(url) ?: return failed()
    UIApplication.sharedApplication.openURL(note, options = emptyMap<Any?, Any?>()) { if (!it) failed() }
}

private class Messages(val receive: (String) -> Unit) :
    NSObject(),
    WKScriptMessageHandlerProtocol {
    override fun userContentController(
        userContentController: WKUserContentController,
        didReceiveScriptMessage: WKScriptMessage,
    ) {
        if (didReceiveScriptMessage.frameInfo.mainFrame) {
            (didReceiveScriptMessage.body as? String)?.let(receive)
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal actual fun HoshiView(
    html: String,
    script: String?,
    modifier: Modifier,
    foreground: Boolean,
    receive: (String) -> Unit,
) {
    val latest by rememberUpdatedState(receive)
    val web = remember {
        val config = WKWebViewConfiguration()
        config.websiteDataStore = WKWebsiteDataStore.nonPersistentDataStore()
        config.userContentController.addScriptMessageHandler(Messages { latest(it) }, name = "sumizuri")
        WKWebView(frame = CGRectMake(0.0, 0.0, 320.0, 320.0), configuration = config).apply {
            opaque = false
            backgroundColor = UIColor.clearColor
            scrollView.backgroundColor = UIColor.clearColor
            allowsLinkPreview = false
        }
    }
    DisposableEffect(web) {
        web.loadHTMLString(html, baseURL = null)
        onDispose {
            web.configuration.userContentController.removeScriptMessageHandlerForName("sumizuri")
            web.stopLoading()
        }
    }
    LaunchedEffect(web, script) {
        if (script != null) {
            web.evaluateJavaScript(script) { _, error ->
                if (error != null) latest(HoshiError)
            }
        }
    }
    // An underlay clears the Compose surface behind the web view. Only the front
    // entry can overlay the canvas, or it would paint over a nested lookup.
    val surface = MaterialTheme.colorScheme.surface
    UIKitView(
        factory = { web },
        modifier = modifier,
        properties = UIKitInteropProperties(placedAsOverlay = foreground),
        update = {
            it.backgroundColor = if (foreground) {
                UIColor.clearColor
            } else {
                UIColor(
                    red = surface.red.toDouble(),
                    green = surface.green.toDouble(),
                    blue = surface.blue.toDouble(),
                    alpha = 1.0,
                )
            }
        },
    )
}

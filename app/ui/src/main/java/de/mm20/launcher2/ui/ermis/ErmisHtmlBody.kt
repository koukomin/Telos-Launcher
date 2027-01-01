package de.mm20.launcher2.ui.ermis

import android.text.method.ScrollingMovementMethod
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.comms.ermis.ErmisMailLinks
import androidx.compose.ui.viewinterop.AndroidView
import de.mm20.launcher2.i18n.R as I18nR
import java.io.ByteArrayInputStream
import java.util.Locale

/** Web content keeps its theme-derived RGB, rendered as an opaque native color. */
private fun opaqueRgb(rgb: Int): Int = android.graphics.Color.rgb(
    (rgb ushr 16) and 255, (rgb ushr 8) and 255, rgb and 255,
)

private fun plainFallback(context: android.content.Context, plain: String, foreground: Int, background: Int): TextView =
    TextView(context).apply {
        text = plain
        setTextColor(opaqueRgb(foreground))
        setBackgroundColor(opaqueRgb(background))
        textSize = 16f
        setPadding(24, 24, 24, 24)
        setTextIsSelectable(true)
        movementMethod = ScrollingMovementMethod()
    }

/**
 * A passive local document, never a signed-in webmail page. No resource request is permitted:
 * remote images/tracking pixels were already stripped by the sanitizer, and every subresource
 * request is additionally intercepted here. Links never open directly: the real destination is
 * shown for confirmation first (anchor text in mail can lie about where it leads).
 */
@Composable
internal fun ErmisHtmlBody(html: String, plain: String, modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val safeHtml = remember(html) { ErmisMailLinks.safeDocument(html) }
    val links = remember(safeHtml) { ErmisMailLinks.links(safeHtml) }
    val allowed = remember(links) { links.map { it.url }.toSet() }
    // Never carry a pending destination into another message.
    var pendingLink by remember(safeHtml) { mutableStateOf<String?>(null) }
    var linksOpen by remember(safeHtml) { mutableStateOf(false) }
    val requestLink by rememberUpdatedState<(String?, Boolean, Boolean) -> Unit> { raw, mainFrame, gesture ->
        ErmisMailLinks.reviewedGestureUrl(raw, mainFrame, gesture, allowed)?.let { pendingLink = it }
    }
    val foreground = MaterialTheme.colorScheme.onSurface.toArgb() and 0xFFFFFF
    val background = MaterialTheme.colorScheme.surface.toArgb() and 0xFFFFFF
    val fontScale = LocalDensity.current.fontScale
    // Latest values for the renderer-crash fallback, which fires outside composition.
    val latestPlain by rememberUpdatedState(plain)
    val latestForeground by rememberUpdatedState(foreground)
    val latestBackground by rememberUpdatedState(background)

    if (linksOpen && links.isNotEmpty()) {
        // Android WebView does not reliably set hasGesture for TalkBack virtual-node actions.
        // Native buttons provide an explicit, accessible user activation without trusting a
        // gesture-less WebView request or allowing the WebView to navigate.
        AlertDialog(
            onDismissRequest = { linksOpen = false },
            title = { Text(stringResource(I18nR.string.ermis_html_links, links.size)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(links, key = { it.url }) { link ->
                        TextButton(
                            onClick = {
                                linksOpen = false
                                pendingLink = link.url
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(link.label)
                                if (link.label != link.url) Text(
                                    link.url,
                                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { linksOpen = false }) {
                    Text(stringResource(I18nR.string.ermis_html_link_cancel))
                }
            },
        )
    }

    pendingLink?.let { url ->
        AlertDialog(
            onDismissRequest = { pendingLink = null },
            title = { Text(stringResource(I18nR.string.ermis_html_link_title)) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    SelectionContainer {
                        Text(url, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr))
                    }
                    if (url.startsWith("http://")) {
                        Text(
                            stringResource(I18nR.string.ermis_html_link_http_warning),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingLink = null
                    // Review the same canonical destination shown in the dialog.
                    if (ErmisMailLinks.validatedUrl(url) == url && url in allowed) {
                        runCatching { uriHandler.openUri(url) }.onFailure {
                            android.widget.Toast.makeText(context, I18nR.string.ermis_html_link_failed, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                }) { Text(stringResource(I18nR.string.ermis_html_link_open)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingLink = null }) {
                    Text(stringResource(I18nR.string.ermis_html_link_cancel))
                }
            },
        )
    }

    if (safeHtml.isBlank()) {
        SelectionContainer(modifier) { Text(plain, Modifier.verticalScroll(rememberScrollState())) }
        return
    }

    Column(modifier) {
        if (links.isNotEmpty()) {
            TextButton(onClick = { linksOpen = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(I18nR.string.ermis_html_links, links.size))
            }
        }
        AndroidView(modifier = Modifier.fillMaxWidth().weight(1f), factory = { context ->
        FrameLayout(context).apply {
          try {
            val browser = WebView(context).apply {
            setBackgroundColor(opaqueRgb(latestBackground))
            settings.apply {
                javaScriptEnabled = false
                domStorageEnabled = false
                databaseEnabled = false
                allowFileAccess = false
                allowContentAccess = false
                allowFileAccessFromFileURLs = false
                allowUniversalAccessFromFileURLs = false
                setGeolocationEnabled(false)
                // No network is permitted anyway; avoid any safe-browsing lookup for a local page.
                safeBrowsingEnabled = false
                saveFormData = false
                blockNetworkLoads = true
                blockNetworkImage = true
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                cacheMode = WebSettings.LOAD_NO_CACHE
                setSupportMultipleWindows(false)
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                mediaPlaybackRequiresUserGesture = true
            }
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse =
                    WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    requestLink(request?.url?.toString(), request?.isForMainFrame == true, request?.hasGesture() == true)
                    return true
                }
                @Suppress("DEPRECATION")
                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean = true

                override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                    // Without this, a WebView renderer crash kills the whole launcher process.
                    // Swap in the plain body instead of losing the app.
                    val crashed = view ?: return true
                    val container = crashed.parent as? FrameLayout ?: return true
                    container.removeView(crashed)
                    runCatching { crashed.destroy() }
                    container.addView(
                        plainFallback(container.context, latestPlain, latestForeground, latestBackground),
                        FrameLayout.LayoutParams(-1, -1),
                    )
                    return true
                }
            }
            }
            addView(browser, FrameLayout.LayoutParams(-1, -1))
          } catch (_: Throwable) {
            // Includes MissingWebViewPackageException on devices without a WebView provider.
            removeAllViews()
            addView(plainFallback(context, latestPlain, latestForeground, latestBackground), FrameLayout.LayoutParams(-1, -1))
          }
        }
    }, update = { container ->
        container.setBackgroundColor(opaqueRgb(background))
        val child = container.getChildAt(0)
        if (child is TextView) {
            if (child.text?.toString() != plain) child.text = plain
            child.setTextColor(opaqueRgb(foreground))
            child.setBackgroundColor(opaqueRgb(background))
        }
        val view = child as? WebView ?: return@AndroidView
        val key = listOf(safeHtml, foreground, background, fontScale)
        if (view.tag != key) {
            view.tag = key
            view.setBackgroundColor(opaqueRgb(background))
            view.settings.textZoom = (fontScale * 100).toInt().coerceIn(80, 300)
            val ink = String.format(Locale.ROOT, "#%06x", foreground)
            val paper = String.format(Locale.ROOT, "#%06x", background)
            val page = """<!doctype html><html><head><meta name="viewport" content="width=device-width, initial-scale=1"><meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; form-action 'none'; base-uri 'none'"><style>body{margin:8px;color:$ink;background:$paper;font-family:sans-serif;overflow-wrap:anywhere}table{max-width:100%;border-collapse:collapse}td,th{padding:4px;max-width:100%}col{max-width:100%}a{color:$ink;text-decoration:underline;overflow-wrap:anywhere}pre{white-space:pre-wrap}img{max-width:100%;height:auto}</style></head><body dir="auto">$safeHtml</body></html>"""
            view.loadDataWithBaseURL(null, page, "text/html", "UTF-8", null)
        }
    }, onReset = null, onRelease = { container ->
        (container.getChildAt(0) as? WebView)?.let { view ->
            // Detach before destroy: destroying an attached WebView can crash/leak the renderer.
            container.removeView(view)
            runCatching {
                view.stopLoading()
                view.onPause()
                view.clearHistory()
                view.removeAllViews()
                view.destroy()
            }
        }
        container.removeAllViews()
    })
    }
}

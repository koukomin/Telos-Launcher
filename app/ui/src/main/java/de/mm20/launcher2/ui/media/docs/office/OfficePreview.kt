package de.mm20.launcher2.ui.media.docs.office

import android.graphics.BitmapFactory
import android.os.Build
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import de.mm20.launcher2.i18n.R as I18nR
import dev.ronova.docforge.odf.OdtEngine
import dev.ronova.docforge.ooxml.DocxEngine
import dev.ronova.docforge.zip.ZipPackage
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

internal object OfficePreview {
    private val dispatcher = Dispatchers.IO.limitedParallelism(1)
    fun supports(extension: String) = extension == "docx" || extension == "odt"

    suspend fun render(file: File, extension: String): String? = runInterruptible(dispatcher) {
        try {
            ZipPackage(file) { mime, data ->
                val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(data, 0, data.size, size)
                size.outMimeType == mime && size.outWidth in 1..4096 && size.outHeight in 1..4096 &&
                    size.outWidth.toLong() * size.outHeight <= 4_000_000
            }.use {
                when (extension) {
                    "docx" -> DocxEngine.renderHtml(it)
                    "odt" -> OdtEngine.renderHtml(it)
                    else -> null
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
}

@Composable
internal fun OfficeLayoutPreview(file: File, extension: String) {
    val result by produceState<Result<String>?>(null, file, extension) {
        val html = OfficePreview.render(file, extension)
        value = if (html == null) Result.failure(IllegalArgumentException()) else Result.success(html)
    }
    var failed by remember(file, extension) { mutableStateOf(false) }
    val html = result?.getOrNull()
    if (failed || result?.isFailure == true) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(stringResource(I18nR.string.viewer_preview_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else if (html == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    } else {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                try {
                    WebView(context).apply {
                        settings.apply {
                            javaScriptEnabled = false
                            domStorageEnabled = false
                            allowFileAccess = false
                            allowContentAccess = false
                            blockNetworkLoads = true
                            builtInZoomControls = true
                            displayZoomControls = false
                            if (Build.VERSION.SDK_INT >= 33) isAlgorithmicDarkeningAllowed = false
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                                failed = true
                                return true
                            }
                        }
                        loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
                    }
                } catch (_: RuntimeException) {
                    failed = true
                    View(context)
                }
            },
            onRelease = { (it as? WebView)?.destroy() },
        )
    }
}

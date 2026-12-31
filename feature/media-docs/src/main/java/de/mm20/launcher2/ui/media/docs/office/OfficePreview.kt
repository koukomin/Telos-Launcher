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
import android.util.Base64
import de.mm20.launcher2.i18n.R as I18nR
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

object OfficePreview {
    private val dispatcher = Dispatchers.IO.limitedParallelism(1)
    fun supports(extension: String) = extension == "docx" || extension == "odt"

    // Rendered from the in-tree office model: no external docforge dependency
    // is declared anywhere in the build, so the previous imports could not resolve.
    suspend fun render(file: File, extension: String): String? = runInterruptible(dispatcher) {
        val doc = try {
            when (extension) {
                "docx" -> DocxDoc(file)
                "odt" -> OdtDoc(file)
                else -> return@runInterruptible null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return@runInterruptible null
        }
        try {
            val body = StringBuilder()
            for (block in doc.blocks()) appendBlock(body, doc, block)
            if (body.isEmpty()) null else
                "<html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
                    "<style>body{font-family:sans-serif;line-height:1.45;margin:16px;word-wrap:break-word}" +
                    "table{border-collapse:collapse}td{border:1px solid #888;padding:4px 8px;vertical-align:top}" +
                    "img{max-width:100%;height:auto}</style></head><body>$body</body></html>"
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } finally {
            doc.close()
        }
    }

    private fun appendBlock(out: StringBuilder, doc: OfficeDoc, block: OfficeBlock) {
        when (block) {
            is OfficeBlock.Para -> appendPara(out, doc, block)
            is OfficeBlock.Table -> {
                out.append("<table>")
                for (row in block.rows) {
                    out.append("<tr>")
                    for (cell in row) {
                        out.append("<td>")
                        for (para in cell) appendPara(out, doc, para)
                        out.append("</td>")
                    }
                    out.append("</tr>")
                }
                out.append("</table>")
            }
        }
    }

    private fun appendPara(out: StringBuilder, doc: OfficeDoc, para: OfficeBlock.Para) {
        val tag = when {
            para.level < 0 -> "h1"
            para.level in 1..6 -> "h${para.level}"
            else -> "p"
        }
        out.append('<').append(tag)
        if (para.indent > 0) out.append(" style=\"margin-left:").append(para.indent * 24).append("px\"")
        out.append('>')
        para.marker?.let { out.append(escape(it)).append(' ') }
        for (run in para.runs) {
            if (run.bold) out.append("<b>")
            if (run.italic) out.append("<i>")
            if (run.underline) out.append("<u>")
            out.append(escape(run.text))
            if (run.underline) out.append("</u>")
            if (run.italic) out.append("</i>")
            if (run.bold) out.append("</b>")
        }
        for (entry in para.images) appendImage(out, doc, entry)
        out.append("</").append(tag).append('>')
    }

    private fun appendImage(out: StringBuilder, doc: OfficeDoc, entry: String) {
        val data = doc.imageBytes(entry) ?: return
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, size)
        val mime = size.outMimeType ?: return
        if (size.outWidth !in 1..4096 || size.outHeight !in 1..4096 ||
            size.outWidth.toLong() * size.outHeight > 4_000_000
        ) return
        out.append("<img alt=\"\" src=\"data:").append(mime).append(";base64,")
            .append(Base64.encodeToString(data, Base64.NO_WRAP)).append("\">")
    }

    private fun escape(text: String): String = buildString(text.length) {
        for (c in text) when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            else -> append(c)
        }
    }
}

@Composable
fun OfficeLayoutPreview(file: File, extension: String) {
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

package de.mm20.launcher2.ui.media.docs.pdf

import android.content.Context
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal fun printViewerPdf(context: Context, file: File, name: String, count: Int) {
    val manager = context.getSystemService(PrintManager::class.java) ?: error("Print service unavailable")
    manager.print(name, object : PrintDocumentAdapter() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private var writing: Job? = null

        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes?,
            signal: CancellationSignal,
            callback: LayoutResultCallback,
            extras: android.os.Bundle?,
        ) {
            if (signal.isCanceled) callback.onLayoutCancelled()
            else callback.onLayoutFinished(
                PrintDocumentInfo.Builder(name).setPageCount(count)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(),
                oldAttributes != newAttributes,
            )
        }

        override fun onWrite(
            ranges: Array<out PageRange>,
            destination: ParcelFileDescriptor,
            signal: CancellationSignal,
            callback: WriteResultCallback,
        ) {
            writing?.cancel()
            // The job owns the destination even if the printer cancels before the first IO dispatch.
            writing = scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                try {
                    ParcelFileDescriptor.AutoCloseOutputStream(destination).use { out ->
                        withContext(Dispatchers.IO) {
                            PdfEngine.openDoc(context.applicationContext, file).use { source ->
                                check(source.currentAccessPermission.canPrint())
                                val selected = (0 until source.numberOfPages).filter { index ->
                                    ranges.any { index >= it.start && index <= it.end }
                                }
                                check(selected.isNotEmpty())
                                if (selected.size == source.numberOfPages && !source.isEncrypted) {
                                    file.inputStream().use { input ->
                                        val buffer = ByteArray(32 * 1024)
                                        while (true) {
                                            ensureActive()
                                            val read = input.read(buffer)
                                            if (read < 0) break
                                            out.write(buffer, 0, read)
                                        }
                                    }
                                } else {
                                    PDDocument(MemoryUsageSetting.setupTempFileOnly().setTempDir(context.cacheDir)).use { printable ->
                                        for (index in selected) {
                                            ensureActive()
                                            val page = source.getPage(index)
                                            printable.importPage(page).resources = page.resources
                                        }
                                        printable.save(out)
                                    }
                                }
                            }
                        }
                    }
                    if (signal.isCanceled) callback.onWriteCancelled() else callback.onWriteFinished(ranges)
                } catch (_: CancellationException) {
                    callback.onWriteCancelled()
                } catch (_: Exception) {
                    if (signal.isCanceled) callback.onWriteCancelled() else callback.onWriteFailed(null)
                } finally {
                    signal.setOnCancelListener(null)
                }
            }
            val job = writing
            signal.setOnCancelListener { job?.cancel() }
        }

        override fun onFinish() { scope.cancel() }
    }, null)
}

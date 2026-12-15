package de.mm20.launcher2.ui.downloads

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.mm20.launcher2.downloads.TransferUploader
import de.mm20.launcher2.downloads.UploadResult
import de.mm20.launcher2.downloads.UploadService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Retains a transfer and its resulting link while the upload sheet is recreated or closed. */
internal class UploadController<T>(
    private val scope: CoroutineScope,
    private val upload: suspend (T, UploadService) -> Result<UploadResult>,
) {
    private val mutable = MutableStateFlow(UploadSelectionState<T>())
    val state = mutable.asStateFlow()

    fun selectFile(file: T) { mutable.update { it.selectFile(file) } }
    fun selectService(service: UploadService) { mutable.update { it.selectService(service) } }

    fun start() {
        val selection: UploadSelectionState<T>
        while (true) {
            val current = mutable.value
            if (current.busy || current.file == null) return
            if (mutable.compareAndSet(current, current.start())) { selection = current; break }
        }
        // INVARIANT: The retained owner, not the sheet composition, owns the active upload.
        scope.launch {
            try {
                val result = upload(requireNotNull(selection.file), selection.service)
                mutable.update { current -> result.fold(current::succeeded) { current.failed(it.message ?: "Upload failed") } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutable.update { it.failed(e.message ?: "Upload failed") }
            }
        }
    }
}

class TransferUploadViewModel(app: Application) : AndroidViewModel(app) {
    internal val controller = UploadController<Uri>(viewModelScope) { uri, service ->
        TransferUploader.upload(app, uri, service)
    }
}

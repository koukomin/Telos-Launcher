package de.mm20.launcher2.ui.downloads

import de.mm20.launcher2.downloads.UploadResult
import de.mm20.launcher2.downloads.UploadService

/** Keep a displayed link associated with the selection that produced it. */
internal data class UploadSelectionState<T>(
    val file: T? = null,
    val service: UploadService = UploadService.FileIo,
    val busy: Boolean = false,
    val result: UploadResult? = null,
    val error: String? = null,
) {
    // INVARIANT: Changing a selection or starting a new upload invalidates the old sharing link.
    fun selectFile(value: T) = if (busy) this else copy(file = value, result = null, error = null)
    fun selectService(value: UploadService) = if (busy || value == service) this else copy(service = value, result = null, error = null)
    fun start() = if (busy || file == null) this else copy(busy = true, result = null, error = null)
    fun succeeded(value: UploadResult) = copy(busy = false, result = value, error = null)
    fun failed(message: String) = copy(busy = false, result = null, error = message)
}

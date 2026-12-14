package de.mm20.launcher2.ui.settings.applock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.mm20.launcher2.applock.IntruderPhoto
import de.mm20.launcher2.applock.IntruderPhotoManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class IntruderPhotosScreenVM : ViewModel(), KoinComponent {
    private val intruderPhotoManager: IntruderPhotoManager by inject()

    private val _photos = MutableStateFlow<List<IntruderPhoto>>(emptyList())
    val photos = _photos.asStateFlow()
    private val deleteErrors = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.BUFFERED)
    val deletionErrors = deleteErrors.receiveAsFlow()

    init {
        refresh()
    }

    private fun refresh() {
        viewModelScope.launch {
            _photos.value = intruderPhotoManager.listPhotos()
        }
    }

    fun delete(photo: IntruderPhoto) {
        viewModelScope.launch {
            intruderPhotoManager.delete(photo)
            refresh()
        }
    }

    fun deleteAll(expected: List<IntruderPhoto>) {
        viewModelScope.launch {
            val deleted = try {
                intruderPhotoManager.deleteAllIfUnchanged(expected)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            if (!deleted) deleteErrors.send(Unit)
            refresh()
        }
    }
}

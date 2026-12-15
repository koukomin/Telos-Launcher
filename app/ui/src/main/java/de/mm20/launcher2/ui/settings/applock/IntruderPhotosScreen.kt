package de.mm20.launcher2.ui.settings.applock
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import coil.compose.AsyncImage
import de.mm20.launcher2.applock.IntruderPhoto
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import kotlinx.serialization.Serializable
import kotlinx.coroutines.flow.collect
import java.text.DateFormat
import java.util.Date

@Serializable
data object IntruderPhotosRoute : NavKey

/** Local-only gallery of photos captured by the intruder photo feature (see
 * [de.mm20.launcher2.applock.IntruderPhotoManager]) - view, delete individually, or clear all. */
@Composable
fun IntruderPhotosScreen() {
    val context = LocalContext.current
    val viewModel: IntruderPhotosScreenVM = viewModel()
    val photos by viewModel.photos.collectAsStateWithLifecycle()

    var viewing by remember { mutableStateOf<IntruderPhoto?>(null) }
    var pendingDeleteAll by remember { mutableStateOf<List<IntruderPhoto>?>(null) }

    androidx.compose.runtime.LaunchedEffect(viewModel) {
        viewModel.deletionErrors.collect {
            android.widget.Toast.makeText(context, I18nR.string.hc_failed_try_again, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    pendingDeleteAll?.let { expected ->
        AlertDialog(
            onDismissRequest = { pendingDeleteAll = null },
            text = { Text(stringResource(I18nR.string.confirmation_delete_all_intruder_photos)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteAll(expected)
                    pendingDeleteAll = null
                }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteAll = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    viewing?.let { photo ->
        IntruderPhotoViewerDialog(
            photo = photo,
            onDelete = {
                viewModel.delete(photo)
                viewing = null
            },
            onDismiss = { viewing = null },
        )
    }

    PreferenceScreen(
        title = stringResource(I18nR.string.preference_intruder_photos_gallery),
        topBarActions = {
            if (photos.isNotEmpty()) {
                IconButton(onClick = { pendingDeleteAll = photos.toList() }) {
                    Icon(
                        painter = painterResource(BaseR.drawable.delete_24px),
                        contentDescription = stringResource(I18nR.string.intruder_photos_delete_all),
                    )
                }
            }
        },
    ) {
        if (photos.any { !it.managed }) {
            item {
                Text(stringResource(I18nR.string.intruder_photos_legacy_note),
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (photos.isEmpty()) {
            item {
                Text(
                    text = stringResource(I18nR.string.intruder_photos_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                )
            }
        } else {
            items(photos.chunked(3)) { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (photo in row) {
                        Column(Modifier.weight(1f)) {
                            AsyncImage(
                                model = photo.uri,
                                contentDescription = DateFormat.getDateTimeInstance().format(Date(photo.lastModified)),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().aspectRatio(1f)
                                    .clip(RoundedCornerShape(12.dp)).clickable { viewing = photo },
                            )
                            if (!photo.managed) {
                                Text(stringResource(I18nR.string.intruder_photo_legacy_label),
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    repeat(3 - row.size) {
                        Box(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun IntruderPhotoViewerDialog(
    photo: IntruderPhoto,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.92f)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        painter = painterResource(BaseR.drawable.close_24px),
                        contentDescription = stringResource(android.R.string.cancel),
                        tint = Color.White,
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        painter = painterResource(BaseR.drawable.delete_24px),
                        contentDescription = stringResource(I18nR.string.intruder_photo_delete),
                        tint = Color.White,
                    )
                }
            }
            AsyncImage(
                model = photo.uri,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
            Text(
                text = DateFormat.getDateTimeInstance().format(Date(photo.lastModified)),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = Color.White,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            )
        }
    }
}

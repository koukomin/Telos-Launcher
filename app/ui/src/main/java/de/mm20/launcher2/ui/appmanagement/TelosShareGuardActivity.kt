package de.mm20.launcher2.ui.appmanagement

import de.mm20.launcher2.ui.component.dialogs.TelosBottomSheet
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.appmanagement.TelosShareGuard
import de.mm20.launcher2.freeze.FreezeManager
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.theme.TelosAppSurface
import de.mm20.launcher2.ui.theme.TelosAppTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

class TelosShareGuardActivity : ComponentActivity(), KoinComponent {

    private val freezeManager: FreezeManager get() = get()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        CoroutineScope(Dispatchers.IO).launch {
            val processedIntent = TelosShareGuard.processIntent(this@TelosShareGuardActivity, intent)
            val isModified = processedIntent.getBooleanExtra("telos_share_guard_processed", false)
            val cleanText = processedIntent.getStringExtra(Intent.EXTRA_TEXT)

            withContext(Dispatchers.Main) {
                setContent {
                    TelosAppTheme(surface = TelosAppSurface.Transparent) {
                        ShareGuardSheet(
                            isModified = isModified,
                            cleanText = cleanText,
                            onCopyText = {
                                if (cleanText != null && cleanText.length > 0) {
                                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Clean Text", cleanText))
                                    Toast.makeText(this@TelosShareGuardActivity, I18nR.string.share_guard_copy, Toast.LENGTH_SHORT).show()
                                }
                            },
                            onForward = {
                                val chooser = Intent.createChooser(processedIntent, getString(I18nR.string.share_guard_forward))
                                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                startActivity(chooser)
                                finish()
                            },
                            onDismiss = { finish() }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShareGuardSheet(
    isModified: Boolean,
    cleanText: String?,
    onCopyText: () -> Unit,
    onForward: () -> Unit,
    onDismiss: () -> Unit
) {
    TelosBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = de.mm20.launcher2.ui.component.virtualAppPopup()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    painter = painterResource(id = de.mm20.launcher2.base.R.drawable.ic_glyph_share_guard),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
                Text(
                    text = stringResource(I18nR.string.share_guard_title),
                    style = MaterialTheme.typography.titleLarge
                )
            }

            if (isModified) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (cleanText != null && cleanText.length > 0)
                            stringResource(I18nR.string.share_guard_stripped_params)
                        else
                            stringResource(I18nR.string.share_guard_stripped_exif),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (cleanText != null && cleanText.length > 0) {
                    OutlinedButton(
                        onClick = onCopyText,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(I18nR.string.share_guard_copy))
                    }
                }

                Button(
                    onClick = onForward,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Text(stringResource(I18nR.string.share_guard_forward))
                }
            }
        }
    }
}

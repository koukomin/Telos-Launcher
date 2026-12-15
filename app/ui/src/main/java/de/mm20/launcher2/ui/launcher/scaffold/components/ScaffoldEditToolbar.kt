package de.mm20.launcher2.ui.launcher.scaffold.components

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.zIndex
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.icons.TelosIcons
import de.mm20.launcher2.ui.component.TelosCyberHeading

@Composable
internal fun ScaffoldEditToolbar(
    editMode: Boolean,
    @StringRes title: Int,
    onDone: () -> Unit,
) {
    if (editMode) {
        BackHandler {
            onDone()
        }
    }
    AnimatedVisibility(
        editMode,
        modifier = Modifier.zIndex(10f),
        enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
    ) {
        CenterAlignedTopAppBar(
            title = { TelosCyberHeading {  Text(stringResource(title))  } },
            navigationIcon = {
                IconButton(
                    onClick = {
                        onDone()
                    }
                ) {
                    Icon(
                        TelosIcons.ArrowBack,
                        stringResource(I18nR.string.action_done)
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer
            )
        )
    }
}

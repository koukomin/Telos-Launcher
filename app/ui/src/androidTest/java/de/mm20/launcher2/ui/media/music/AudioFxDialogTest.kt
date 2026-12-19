package de.mm20.launcher2.ui.media.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.media.AudioFxDialog
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AudioFxDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test fun speedAndPitchUpdateThePlayerIndependently() {
        var speed by mutableFloatStateOf(1f)
        var pitch by mutableFloatStateOf(1f)
        lateinit var speedLabel: String
        lateinit var pitchLabel: String
        compose.setContent {
            speedLabel = stringResource(I18nR.string.hc_speed)
            pitchLabel = stringResource(I18nR.string.audio_fx_pitch)
            AudioFxDialog(
                speed = speed,
                pitch = pitch,
                onSpeed = { speed = it },
                onPitch = { pitch = it },
                onDismiss = {},
            )
        }
        compose.onNodeWithContentDescription(speedLabel)
            .performSemanticsAction(SemanticsActions.SetProgress) { it(150f) }
        compose.runOnIdle {
            assertEquals(1.5f, speed, 0.001f)
            assertEquals(1f, pitch, 0.001f)
        }
        compose.onNodeWithContentDescription(pitchLabel)
            .performSemanticsAction(SemanticsActions.SetProgress) { it(75f) }
        compose.runOnIdle {
            assertEquals(1.5f, speed, 0.001f)
            assertEquals(0.75f, pitch, 0.001f)
        }
    }
}

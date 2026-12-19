package de.mm20.launcher2.ui.media

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.comms.media.MediaAudioFx
import de.mm20.launcher2.comms.media.volumeGainMilliBel
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCyberHeading
import java.text.NumberFormat
import kotlin.math.roundToInt

@Composable
internal fun AudioFxDialog(
    speed: Float,
    pitch: Float,
    onSpeed: (Float) -> Unit,
    onPitch: (Float) -> Unit,
    onDismiss: () -> Unit,
    speedRange: ClosedFloatingPointRange<Float> = 0.5f..2f,
) {
    var boostPercent by remember { mutableFloatStateOf((Math.pow(10.0, MediaAudioFx.loudnessGainMb / 2000.0) * 100).toFloat().coerceIn(100f, 200f)) }
    var bassPercent by remember { mutableFloatStateOf(MediaAudioFx.bassStrength / 10f) }
    var spatialPercent by remember { mutableFloatStateOf(MediaAudioFx.spatialStrength / 10f) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { TelosCyberHeading { Text(stringResource(I18nR.string.audio_fx_title)) } },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                EffectSlider(stringResource(I18nR.string.audio_fx_volume), boostPercent, 100f..200f) {
                    boostPercent = it
                    MediaAudioFx.setLoudnessGain(volumeGainMilliBel(it / 100f))
                }
                EffectSlider(stringResource(I18nR.string.audio_fx_bass), bassPercent) {
                    bassPercent = it
                    MediaAudioFx.setBassBoostStrength((it * 10f).toInt())
                }
                EffectSlider(stringResource(I18nR.string.hc_speed), speed * 100f, speedRange.start * 100f..speedRange.endInclusive * 100f) {
                    onSpeed(it.roundToInt() / 100f)
                }
                EffectSlider(stringResource(I18nR.string.audio_fx_pitch), pitch * 100f, 50f..200f) {
                    onPitch(it.roundToInt() / 100f)
                }
                EffectSlider(stringResource(I18nR.string.audio_fx_spatial), spatialPercent) {
                    spatialPercent = it
                    MediaAudioFx.setVirtualizerStrength((it * 10f).toInt())
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.hc_apply)) }
        }
    )
}

@Composable
private fun EffectSlider(
    label: String,
    percent: Float,
    range: ClosedFloatingPointRange<Float> = 0f..100f,
    onChange: (Float) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { NumberFormat.getPercentInstance(locale) }
    Column {
        Text("$label (${formatter.format(percent / 100.0)})", style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = percent,
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
}

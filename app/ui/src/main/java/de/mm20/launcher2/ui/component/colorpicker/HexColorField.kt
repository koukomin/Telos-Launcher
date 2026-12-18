package de.mm20.launcher2.ui.component.colorpicker

import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import de.mm20.launcher2.ui.ktx.toHexString

private val HexInput = Regex("[0-9a-fA-F]{0,6}")

@Composable
internal fun HexColorField(
    color: Color,
    onColorChange: (Color) -> Unit,
    modifier: Modifier = Modifier,
) {
    var hexValue by remember(color) { mutableStateOf(color.toHexString().substring(1)) }
    OutlinedTextField(
        modifier = modifier,
        value = hexValue,
        onValueChange = {
            if (HexInput.matches(it)) {
                hexValue = it
                if (it.length == 6) {
                    val hex = it.toIntOrNull(16) ?: return@OutlinedTextField
                    onColorChange(Color(hex).copy(alpha = 1f))
                }
            }
        },
        prefix = { Text(text = "#") },
    )
}

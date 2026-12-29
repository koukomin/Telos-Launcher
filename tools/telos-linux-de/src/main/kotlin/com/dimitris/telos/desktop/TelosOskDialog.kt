package com.dimitris.telos.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private val OskBg = Color(0xF0202020)
private val OskKeyBg = Color(0xFF2E2E2E)
private val OskKeySpecial = Color(0xFF262626)
private val OskBorder = Color(0xFF3E3E3E)
private val OskText = Color(0xFFF3F3F3)

private val LAYOUT_ROWS: Map<String, List<List<String>>> = mapOf(
    "us" to listOf(
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
        listOf("z", "x", "c", "v", "b", "n", "m", ".", ","),
    ),
    "gr" to listOf(
        listOf(";", "ς", "ε", "ρ", "τ", "υ", "θ", "ι", "ο", "π"),
        listOf("α", "σ", "δ", "φ", "γ", "η", "ξ", "κ", "λ"),
        listOf("ζ", "χ", "ψ", "ω", "β", "ν", "μ", ".", ","),
    ),
    "de" to listOf(
        listOf("q", "w", "e", "r", "t", "z", "u", "i", "o", "p", "ü"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ö", "ä"),
        listOf("y", "x", "c", "v", "b", "n", "m", ".", ","),
    ),
    "fr" to listOf(
        listOf("a", "z", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("q", "s", "d", "f", "g", "h", "j", "k", "l", "m"),
        listOf("w", "x", "c", "v", "b", "n", "é", "è", ","),
    ),
    "es" to listOf(
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ñ"),
        listOf("z", "x", "c", "v", "b", "n", "m", ".", ","),
    ),
    "ru" to listOf(
        listOf("й", "ц", "у", "к", "е", "н", "г", "ш", "щ", "з", "х"),
        listOf("ф", "ы", "в", "а", "п", "р", "о", "л", "д", "ж", "э"),
        listOf("я", "ч", "с", "м", "и", "т", "ь", "б", "ю"),
    ),
    "sym" to listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("€", "$", "£", "@", "#", "%", "&", "*", "(", ")"),
        listOf("-", "_", "=", "+", "/", ":", ";", "!", "?"),
    ),
)

private val LAYOUT_LABELS = mapOf(
    "us" to "EN",
    "gr" to "ΕΛ",
    "de" to "DE",
    "fr" to "FR",
    "es" to "ES",
    "it" to "IT",
    "pt" to "PT",
    "ru" to "RU",
    "tr" to "TR",
    "nl" to "NL",
)

@Composable
fun TelosOskPanel(
    enabledLayouts: List<String>,
    uiLang: String,
    accentSoft: Color,
    onInsertText: (String) -> Unit,
    onBackspace: () -> Unit,
    onEnter: () -> Unit,
    onClose: () -> Unit,
) {
    val activeList = remember(enabledLayouts) {
        val list = enabledLayouts.filter { it.isNotBlank() }
        if (list.isEmpty()) listOf("us", "gr") else list
    }
    var layoutIdx by remember { mutableStateOf(0) }
    var symbolsMode by remember { mutableStateOf(false) }
    var shifted by remember { mutableStateOf(false) }
    var capsLock by remember { mutableStateOf(false) }
    var sendExternal by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val hasWtype = remember { SystemControls.hasCommand("wtype") }
    val curCode = activeList[layoutIdx % activeList.size]
    val rows = if (symbolsMode) LAYOUT_ROWS["sym"]!! else (LAYOUT_ROWS[curCode] ?: LAYOUT_ROWS["us"]!!)

    fun emitText(txt: String) {
        if (sendExternal && hasWtype) {
            scope.launch(Dispatchers.IO) {
                try {
                    ProcessBuilder("wtype", "--", txt)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start()
                } catch (_: Exception) {
                    // Best-effort external typing
                }
            }
        } else {
            onInsertText(txt)
        }
        if (shifted && !capsLock) shifted = false
    }

    fun emitKey(name: String, fallback: () -> Unit) {
        if (sendExternal && hasWtype) {
            scope.launch(Dispatchers.IO) {
                try {
                    ProcessBuilder("wtype", "-k", name)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start()
                } catch (_: Exception) {
                    // Best-effort external key
                }
            }
        } else {
            fallback()
        }
    }

    Surface(
        color = OskBg,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, OskBorder, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Top control strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Keyboard, contentDescription = null, tint = accentSoft, modifier = Modifier.size(16.dp))
                    Text(I18n.t(uiLang, "osk_title"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = OskText)
                    OskChip(
                        label = "${LAYOUT_LABELS[curCode] ?: curCode.uppercase()} (Alt+Shift)",
                        active = true,
                        accentSoft = accentSoft,
                        onClick = {
                            symbolsMode = false
                            layoutIdx = (layoutIdx + 1) % activeList.size
                        }
                    )
                    OskChip(
                        label = if (sendExternal) "Wayland Apps (wtype)" else "Telos Desktop",
                        active = sendExternal,
                        accentSoft = accentSoft,
                        onClick = { sendExternal = !sendExternal }
                    )
                    OskChip("€", false, accentSoft) { emitText("€") }
                }
                IconButton(onClick = onClose, modifier = Modifier.size(26.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color(0xFFB4B4B4), modifier = Modifier.size(16.dp))
                }
            }

            // Key Rows
            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                ) {
                    row.forEach { key ->
                        val label = if (!symbolsMode && (shifted || capsLock)) key.uppercase() else key
                        OskKey(label, Modifier.weight(1f), OskKeyBg) { emitText(label) }
                    }
                }
            }

            // Bottom Modifier Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OskKey(
                    label = if (symbolsMode) "ABC" else "?123",
                    modifier = Modifier.width(68.dp),
                    bg = if (symbolsMode) accentSoft.copy(alpha = 0.25f) else OskKeySpecial,
                ) { symbolsMode = !symbolsMode }

                OskKey(
                    label = if (capsLock) "CAPS" else if (shifted) "SHIFT▲" else "Shift",
                    modifier = Modifier.width(78.dp),
                    bg = if (shifted || capsLock) accentSoft.copy(alpha = 0.28f) else OskKeySpecial,
                ) {
                    if (!shifted && !capsLock) shifted = true
                    else if (shifted && !capsLock) { shifted = false; capsLock = true }
                    else { shifted = false; capsLock = false }
                }

                OskKey(
                    label = LAYOUT_LABELS[curCode] ?: curCode.uppercase(),
                    modifier = Modifier.width(58.dp),
                    bg = OskKeySpecial,
                ) {
                    symbolsMode = false
                    layoutIdx = (layoutIdx + 1) % activeList.size
                }

                OskKey("Space", Modifier.weight(1f), OskKeyBg) { emitText(" ") }

                OskKey("⌫", Modifier.width(64.dp), OskKeySpecial) { emitKey("BackSpace", onBackspace) }
                OskKey("↵", Modifier.width(74.dp), accentSoft.copy(alpha = 0.28f)) { emitKey("Return", onEnter) }
            }
        }
    }
}

@Composable
private fun OskKey(label: String, modifier: Modifier, bg: Color, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, OskBorder, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = OskText)
    }
}

@Composable
private fun OskChip(label: String, active: Boolean, accentSoft: Color, onClick: () -> Unit) {
    Surface(
        color = if (active) accentSoft.copy(alpha = 0.2f) else OskKeySpecial,
        shape = RoundedCornerShape(7.dp),
        modifier = Modifier
            .border(1.dp, if (active) accentSoft.copy(alpha = 0.6f) else OskBorder, RoundedCornerShape(7.dp))
            .clickable(onClick = onClick),
    ) {
        Text(label, fontSize = 11.sp, color = OskText, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

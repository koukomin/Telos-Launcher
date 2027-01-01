package de.mm20.launcher2.ui.comms
import de.mm20.launcher2.i18n.R as I18nR

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import de.mm20.launcher2.comms.search.GreekText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import android.telephony.PhoneNumberUtils
import coil.compose.AsyncImage
import de.mm20.launcher2.comms.model.CallLogEntry
import de.mm20.launcher2.comms.model.CallType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun simAccentColor(key: String): Color = when (key) {
    "blue" -> Color(0xFF3A76F0)
    "orange" -> Color(0xFFFF9500)
    "red" -> Color(0xFFFF3B30)
    "purple" -> Color(0xFFAF52DE)
    "pink" -> Color(0xFFFF2D55)
    "teal" -> Color(0xFF30B0C7)
    else -> Color(0xFF1AB467)
}

@Composable
fun SimBadge(slot: Int, color: Color, modifier: Modifier = Modifier, label: String? = null) {
    val text = label?.trim()?.takeIf { it.isNotEmpty() }?.take(3) ?: (slot + 1).toString()
    Box(
        modifier = modifier
            .heightIn(min = 16.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(color)
            .padding(horizontal = 4.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = readableOnColor(color),
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
    }
}

val CommsCardShape = RoundedCornerShape(24.dp)
val CommsDetailShape = RoundedCornerShape(16.dp)
val CommsRowShape = RoundedCornerShape(20.dp)
val RdGreenCall = Color(0xFF1B8A4B)
val RdCallGreen = Color(0xFF12805C)
val RdRedCall = Color(0xFFFF3B30)
val RdSwipePurple = Color(0xFF5E5CE6)

private val AvatarPalette = listOf(
    Color(0xFF5B8DEF),
    Color(0xFF30D158),
    Color(0xFFFF9F0A),
    Color(0xFFFF453A),
    Color(0xFFBF5AF2),
    Color(0xFF64D2FF),
    Color(0xFFFF375F),
    Color(0xFF5856D6),
)

/** Black or white, whichever reads better on [background] (avatar/SIM badge fills are light). */
fun readableOnColor(background: Color): Color =
    if (background.luminance() > 0.20f) Color.Black else Color.White

/**
 * Display formatting for phone numbers everywhere in the dialer (T9 matches, recents,
 * contacts, in-call). Short codes, USSD/MMI strings and anything with letters or
 * pause/wait characters are shown verbatim; only plain dialable numbers are formatted.
 */
internal fun shouldFormatPhoneNumber(value: String): Boolean {
    if (value.count { it.isDigit() } < 7) return false
    if (value.count { it == '+' } > 1) return false
    if ('+' in value && !value.startsWith("+")) return false
    return value.all { it.isDigit() || it == '+' || it == ' ' || it == '-' || it == '(' || it == ')' || it == '.' }
}

fun formatPhoneNumberDisplay(raw: String?): String {
    val value = raw?.trim().orEmpty()
    if (!shouldFormatPhoneNumber(value)) return value
    return runCatching {
        PhoneNumberUtils.formatNumber(value, Locale.getDefault().country)
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: value
}

fun avatarColorFor(name: String): Color {
    if (name.isEmpty()) return AvatarPalette[0]
    return AvatarPalette[name.hashCode().and(0x7fffffff) % AvatarPalette.size]
}

@Composable
fun EmptyCommsTab(title: String, message: String) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun CommsAvatar(
    name: String,
    photoUri: String?,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(avatarColorFor(name)),
        contentAlignment = Alignment.Center,
    ) {
        if (!photoUri.isNullOrBlank()) {
            AsyncImage(
                model = photoUri,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            val initials = name.trim().split(Regex("\\s+")).take(2)
                .mapNotNull { it.firstOrNull()?.uppercaseChar()?.toString() }
                .joinToString("")
                .ifEmpty { "?" }
            Text(
                text = initials,
                style = if (size >= 88.dp) {
                    MaterialTheme.typography.headlineMedium
                } else if (size >= 56.dp) {
                    MaterialTheme.typography.titleLarge
                } else {
                    MaterialTheme.typography.titleSmall
                },
                fontWeight = FontWeight.SemiBold,
                color = readableOnColor(avatarColorFor(name)),
            )
        }
    }
}

@Composable
fun CommsRoundAction(
    icon: Int,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.semantics(mergeDescendants = true) {
            contentDescription = label
            role = Role.Button
        },
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(containerColor.copy(alpha = if (enabled) 1f else 0.4f))
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = contentColor.copy(alpha = if (enabled) 1f else 0.4f),
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
fun CommsActionCard(
    icon: Int,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = MaterialTheme.colorScheme.surfaceContainer
    val tint = MaterialTheme.colorScheme.primary.copy(alpha = if (enabled) 1f else 0.4f)
    Card(
        modifier = modifier
            .clip(CommsDetailShape)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                role = Role.Button
            }
            .clickable(enabled = enabled, onClick = onClick),
        shape = CommsDetailShape,
        colors = CardDefaults.cardColors(containerColor = container),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                maxLines = 2,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun CommsDetailCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = CommsDetailShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

@Composable
fun CommsHistoryRow(call: CallLogEntry) {
    val missed = call.type == CallType.Missed || call.type == CallType.Rejected
    val color = if (missed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    val typeLabel = stringResource(
        when (call.type) {
            CallType.Incoming -> I18nR.string.filter_incoming
            CallType.Outgoing -> I18nR.string.filter_outgoing
            CallType.Missed -> I18nR.string.filter_missed
            CallType.Rejected -> I18nR.string.filter_rejected
            CallType.Blocked -> I18nR.string.au_phonea_blocked
            CallType.Unknown -> I18nR.string.search_action_call
        }
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = formatCallTimestamp(call.timestamp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1.1f),
        )
        Text(
            text = typeLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = if (missed) color else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = if (call.durationSeconds > 0) formatCallDuration(call.durationSeconds) else "",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

fun formatCallTimestamp(timestamp: Long): String {
    return SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()).format(Date(timestamp))
}

fun formatCallDuration(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun highlightedName(text: String, query: String, highlightColor: Color): androidx.compose.ui.text.AnnotatedString {
    if (query.isBlank()) return androidx.compose.ui.text.AnnotatedString(text)
    val foldedText = GreekText.fold(text)
    val foldedQuery = GreekText.fold(query)
    val start = foldedText.indexOf(foldedQuery)
    if (start < 0 || start >= text.length) return androidx.compose.ui.text.AnnotatedString(text)
    val end = (start + query.length).coerceAtMost(text.length)
    return buildAnnotatedString {
        append(text.substring(0, start))
        withStyle(SpanStyle(color = highlightColor, fontWeight = FontWeight.Bold)) {
            append(text.substring(start, end))
        }
        append(text.substring(end))
    }
}

package de.mm20.launcher2.ui.fit

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.virtualAppPopup
import java.security.MessageDigest
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Diary CSV import, the counterpart of [FitDiary.exportCsv].
 *
 * The export format is `day,name,category,grams,kcal,protein,carbs,fat`.
 * Import accepts that header (plus a few common aliases), quoted fields and
 * either `.` or `,` decimal separators in unquoted numbers is NOT attempted:
 * a comma is the field separator, so decimals must use `.` as the exporter
 * writes them. Rows that fail validation are skipped and counted, never
 * silently coerced. Imported rows get a deterministic id derived from their
 * content, so importing the same file twice adds nothing the second time
 * (the repository restore path is insert-only and dedupes by id).
 */
internal object FitDiaryCsv {
    data class Parsed(val meals: List<LoggedMeal>, val skippedRows: Int)

    private const val MAX_ROWS = 100_000
    private val categories = setOf("breakfast", "lunch", "dinner", "snack")

    fun parse(text: String): Parsed {
        val rows = splitRows(text.removePrefix("\uFEFF"))
        if (rows.isEmpty()) return Parsed(emptyList(), 0)
        val header = rows.first().map { it.trim().lowercase() }
        fun column(vararg names: String): Int = header.indexOfFirst { it in names }
        val dayCol = column("day", "date")
        val nameCol = column("name", "food", "meal")
        val categoryCol = column("category", "meal_type", "type")
        val gramsCol = column("grams", "gram", "amount_g", "serving_grams")
        val kcalCol = column("kcal", "calories", "energy_kcal")
        val proteinCol = column("protein", "protein_g")
        val carbsCol = column("carbs", "carbohydrates", "carbs_g")
        val fatCol = column("fat", "fat_g")
        require(dayCol >= 0 && nameCol >= 0 && kcalCol >= 0) { "CSV header needs day, name and kcal columns" }

        val meals = mutableListOf<LoggedMeal>()
        var skipped = 0
        for (row in rows.drop(1)) {
            if (row.all { it.isBlank() }) continue
            if (meals.size + skipped >= MAX_ROWS) { skipped++; continue }
            val meal = runCatching {
                fun cell(col: Int): String = if (col < 0) "" else row.getOrElse(col) { "" }.trim()
                fun number(col: Int, required: Boolean): Float? {
                    val raw = cell(col)
                    if (raw.isEmpty()) return if (required) null else 0f
                    // The exporter prefixes formula-like text with a quote; numbers never carry it.
                    return raw.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f }
                }
                val day = cell(dayCol)
                require(runCatching { LocalDate.parse(day).toString() == day && day.length == 10 }.getOrDefault(false))
                // Undo the exporter's spreadsheet-formula neutralisation.
                val name = cell(nameCol).let { if (it.length > 1 && it[0] == '\'' && it[1] in "=+-@") it.drop(1) else it }
                require(name.length in 1..600)
                val category = cell(categoryCol).lowercase().takeIf { it in categories } ?: "snack"
                val grams = if (cell(gramsCol).isEmpty()) 100f
                    else number(gramsCol, required = true)?.takeIf { it > 0f } ?: error("bad grams")
                require(grams <= 50_000f)
                val kcal = number(kcalCol, required = true) ?: error("missing kcal")
                val protein = number(proteinCol, required = false) ?: error("bad protein")
                val carbs = number(carbsCol, required = false) ?: error("bad carbs")
                val fat = number(fatCol, required = false) ?: error("bad fat")
                require(kcal <= 100_000f && protein <= 10_000f && carbs <= 10_000f && fat <= 10_000f)
                val facts = mapOf("kcal" to kcal, "protein" to protein, "carbs" to carbs, "fat" to fat)
                FitNutritionFacts.fromPortion(
                    LoggedMeal(
                        id = stableId(day, name, category, grams, kcal),
                        name = name, calories = 0, protein = 0f, carbs = 0f, fat = 0f,
                        category = category, day = day, source = "csv",
                    ),
                    grams.toDouble(), facts,
                )
            }.getOrNull()
            if (meal == null) skipped++ else meals += meal
        }
        // Identical rows in one file collapse to one entry, matching the id dedupe on restore.
        return Parsed(meals.distinctBy { it.id }, skipped)
    }

    private fun stableId(day: String, name: String, category: String, grams: Float, kcal: Float): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$day|$name|$category|$grams|$kcal".toByteArray(Charsets.UTF_8))
        return "csv-" + digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    /** RFC-4180-style row splitting: quoted fields may contain commas, quotes and newlines. */
    private fun splitRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        fun endField() { row += field.toString(); field.clear() }
        fun endRow() { endField(); rows += row; row = mutableListOf() }
        while (i < text.length) {
            val ch = text[i]
            when {
                quoted && ch == '"' && text.getOrNull(i + 1) == '"' -> { field.append('"'); i++ }
                quoted && ch == '"' -> quoted = false
                !quoted && ch == '"' && field.isEmpty() -> quoted = true
                !quoted && ch == ',' -> endField()
                !quoted && (ch == '\n' || ch == '\r') -> {
                    if (ch == '\r' && text.getOrNull(i + 1) == '\n') i++
                    endRow()
                }
                else -> field.append(ch)
            }
            i++
        }
        require(!quoted) { "CSV contains an unterminated quoted field" }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }
}

/** Last successful diary file export, shown as the local sync/backup status. */
internal object FitExportStatus {
    private const val KEY = "last_export_at"

    fun record(context: Context, at: Long = System.currentTimeMillis()) {
        FitDiary.prefs(context).edit().putLong(KEY, at).apply()
    }

    fun lastExportAt(context: Context): Long? =
        FitDiary.prefs(context).getLong(KEY, 0L).takeIf { it > 0L }
}

/**
 * Export/import the diary as a CSV file through the system file picker.
 * JSON backup (with encryption) stays in [FitBackupDialog]; this dialog is
 * the spreadsheet-friendly path and reports the last export time. There is
 * no cloud sync for the diary: data stays on the device unless the user
 * exports a file or enables Health Connect sharing in Sources.
 */
@Composable
internal fun FitCsvDialog(repository: FitJournalRepository, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var exported by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<FitDiaryCsv.Parsed?>(null) }
    var preview by remember { mutableStateOf<FitRestoreCount?>(null) }
    var result by remember { mutableStateOf<FitRestoreCount?>(null) }
    var lastExport by remember { mutableStateOf(FitExportStatus.lastExportAt(context)) }

    fun run(block: suspend () -> Unit) {
        scope.launch {
            busy = true
            error = false
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = true }
            finally { busy = false }
        }
    }

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) run {
            withContext(Dispatchers.IO) {
                val csv = FitDiary.exportCsv(repository.mealsForExport())
                requireNotNull(context.contentResolver.openOutputStream(uri, "wt"))
                    .bufferedWriter(Charsets.UTF_8).use { it.write(csv) }
            }
            FitExportStatus.record(context)
            lastExport = FitExportStatus.lastExportAt(context)
            exported = true
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) run {
            val parsed = withContext(Dispatchers.IO) {
                val text = requireNotNull(context.contentResolver.openInputStream(uri)).use {
                    FitBackupCodec.readDocument(it, FitBackupEncryption.MAX_PLAINTEXT_BYTES)
                }
                withContext(Dispatchers.Default) { FitDiaryCsv.parse(text) }
            }
            preview = repository.restoreBackup(FitBackup(meals = parsed.meals), apply = false)
            pending = parsed
            result = null
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.fit_csv_title)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Text(stringResource(I18nR.string.fit_csv_note), style = MaterialTheme.typography.bodySmall)
                    Text(
                        lastExport?.let {
                            stringResource(
                                I18nR.string.fit_last_export,
                                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it)),
                            )
                        } ?: stringResource(I18nR.string.fit_no_export_yet),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(stringResource(I18nR.string.fit_no_cloud_sync), style = MaterialTheme.typography.bodySmall)
                }
                if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                if (error) item { Text(stringResource(I18nR.string.pdft_error_title), color = MaterialTheme.colorScheme.error) }
                if (exported) item { Text(stringResource(I18nR.string.fit_backup_exported)) }
                result?.let { count ->
                    item { Text(stringResource(I18nR.string.fit_backup_counts, count.added, count.skipped)) }
                }
                val incoming = pending
                if (incoming == null) {
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(enabled = !busy, onClick = {
                                exported = false
                                create.launch("telos-fit-diary-${FitDiary.today()}.csv")
                            }) { Text(stringResource(I18nR.string.fit_csv_export)) }
                            OutlinedButton(enabled = !busy, onClick = {
                                open.launch(arrayOf("text/csv", "text/plain", "application/octet-stream"))
                            }) { Text(stringResource(I18nR.string.fit_csv_import)) }
                        }
                    }
                } else {
                    item {
                        preview?.let {
                            Text(stringResource(I18nR.string.fit_backup_preview, it.added, it.skipped + incoming.skippedRows))
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(enabled = !busy, onClick = {
                                run {
                                    result = repository.restoreBackup(FitBackup(meals = incoming.meals), apply = true)
                                    pending = null
                                    preview = null
                                }
                            }) { Text(stringResource(I18nR.string.fit_csv_import)) }
                            TextButton(enabled = !busy, onClick = { pending = null; preview = null }) {
                                Text(stringResource(I18nR.string.hc_cancel))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(I18nR.string.close)) }
        },
    )
}

package de.mm20.launcher2.ui.fit

import android.content.Context
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Intermittent-fasting timer (Batch D). Pure schedule maths plus a small
 * SharedPreferences store in the existing `telos_fit_diary` file, so no Room
 * schema migration is needed. The legacy `fasting_start` key stays the source
 * of truth for "a fast is running", keeping older builds/widgets consistent.
 *
 * This is a timer only: it makes no health claims and never judges whether a
 * plan is suitable for the user (see the disclaimer strings in the UI).
 */
internal enum class FitFastingPlan(
    val fastingMinutes: Int,
    val eatingMinutes: Int,
    /** 5:2 is a weekly pattern, not a daily eating window. */
    val weeklyFastDays: Int = 0,
) {
    FourteenTen(14 * 60, 10 * 60),
    SixteenEight(16 * 60, 8 * 60),
    EighteenSix(18 * 60, 6 * 60),
    // One calendar day per fasting day; the other five days are unrestricted
    // by this timer, so there is no eating-window phase to count down.
    FiveTwo(24 * 60, 0, weeklyFastDays = 2),
    Custom(16 * 60, 8 * 60),
}

internal data class FitFastingConfig(
    val plan: FitFastingPlan = FitFastingPlan.SixteenEight,
    val customFastingMinutes: Int = 16 * 60,
    val customEatingMinutes: Int = 8 * 60,
    /** ISO day numbers (1 = Monday) chosen for 5:2; display/scheduling hint only. */
    val fiveTwoDays: Set<Int> = setOf(1, 4),
    val reminderEnabled: Boolean = false,
) {
    val fastingMinutes: Int
        get() = if (plan == FitFastingPlan.Custom) customFastingMinutes else plan.fastingMinutes
    val eatingMinutes: Int
        get() = if (plan == FitFastingPlan.Custom) customEatingMinutes else plan.eatingMinutes

    fun sanitized(): FitFastingConfig = copy(
        customFastingMinutes = customFastingMinutes.coerceIn(MIN_FAST_MINUTES, MAX_FAST_MINUTES),
        customEatingMinutes = customEatingMinutes.coerceIn(0, MAX_EATING_MINUTES),
        fiveTwoDays = fiveTwoDays.filter { it in 1..7 }.toSet().ifEmpty { setOf(1, 4) },
    )

    companion object {
        const val MIN_FAST_MINUTES = 60
        const val MAX_FAST_MINUTES = 72 * 60
        const val MAX_EATING_MINUTES = 24 * 60
    }
}

internal data class FitFastingSession(
    val startMillis: Long,
    val plan: FitFastingPlan,
    val fastingMinutes: Int,
    val eatingMinutes: Int,
) {
    val fastEndMillis: Long get() = startMillis + fastingMinutes * 60_000L
    val eatingEndMillis: Long get() = fastEndMillis + eatingMinutes * 60_000L
}

internal data class FitFastingRecord(
    val startMillis: Long,
    val endMillis: Long,
    val plan: FitFastingPlan,
    val fastingMinutes: Int,
) {
    val elapsedMinutes: Long get() = ((endMillis - startMillis).coerceAtLeast(0L)) / 60_000L
    val completed: Boolean get() = elapsedMinutes >= fastingMinutes
}

internal enum class FitFastingPhase { Idle, Fasting, EatingWindow, Complete }

internal object FitFastingMath {
    fun phase(session: FitFastingSession?, nowMillis: Long): FitFastingPhase = when {
        session == null || session.startMillis <= 0L -> FitFastingPhase.Idle
        nowMillis < session.fastEndMillis -> FitFastingPhase.Fasting
        session.eatingMinutes > 0 && nowMillis < session.eatingEndMillis -> FitFastingPhase.EatingWindow
        else -> FitFastingPhase.Complete
    }

    /** Elapsed fasting time; never negative if the clock moved backwards. */
    fun elapsedMillis(session: FitFastingSession, nowMillis: Long): Long =
        (nowMillis - session.startMillis).coerceAtLeast(0L)

    fun remainingMillis(session: FitFastingSession, nowMillis: Long): Long =
        (session.fastEndMillis - nowMillis).coerceAtLeast(0L)

    fun eatingRemainingMillis(session: FitFastingSession, nowMillis: Long): Long =
        (session.eatingEndMillis - nowMillis).coerceAtLeast(0L)

    /** 0f..1f of the fasting target reached. */
    fun progress(session: FitFastingSession, nowMillis: Long): Float {
        val target = session.fastingMinutes * 60_000L
        if (target <= 0L) return 0f
        return (elapsedMillis(session, nowMillis).toFloat() / target).coerceIn(0f, 1f)
    }

    /** Next moment worth a reminder: fast end, then eating-window end. */
    fun nextTransitionMillis(session: FitFastingSession?, nowMillis: Long): Long? = when {
        session == null -> null
        nowMillis < session.fastEndMillis -> session.fastEndMillis
        session.eatingMinutes > 0 && nowMillis < session.eatingEndMillis -> session.eatingEndMillis
        else -> null
    }

    /** "16:05" style duration; negative input renders as "0:00". */
    fun formatDuration(millis: Long): String {
        val totalMinutes = (millis.coerceAtLeast(0L) / 60_000L)
        return "%d:%02d".format(Locale.US, totalMinutes / 60, totalMinutes % 60)
    }

    /**
     * Consecutive local days, ending today or yesterday, with at least one
     * completed fast (counted on the day it ended). A running fast does not
     * extend the streak until it is ended at/after its target.
     */
    fun streak(records: List<FitFastingRecord>, today: LocalDate, zone: ZoneId): Int {
        val days = records.filter { it.completed }
            .map { Instant.ofEpochMilli(it.endMillis).atZone(zone).toLocalDate() }
            .toSet()
        var cursor = when {
            today in days -> today
            today.minusDays(1) in days -> today.minusDays(1)
            else -> return 0
        }
        var count = 0
        while (cursor in days) {
            count++
            cursor = cursor.minusDays(1)
        }
        return count
    }

    /** Completed 5:2 fasting days in the ISO week containing [today]. */
    fun fiveTwoCompletedThisWeek(records: List<FitFastingRecord>, today: LocalDate, zone: ZoneId): Int {
        val week = WeekFields.ISO
        return records.count { record ->
            if (!record.completed || record.plan != FitFastingPlan.FiveTwo) return@count false
            val day = Instant.ofEpochMilli(record.endMillis).atZone(zone).toLocalDate()
            day.get(week.weekOfWeekBasedYear()) == today.get(week.weekOfWeekBasedYear()) &&
                day.get(week.weekBasedYear()) == today.get(week.weekBasedYear())
        }
    }

    fun isFiveTwoDay(config: FitFastingConfig, day: LocalDate): Boolean =
        config.plan == FitFastingPlan.FiveTwo && day.dayOfWeek.value in config.fiveTwoDays

    fun nextFiveTwoDay(config: FitFastingConfig, from: LocalDate): LocalDate? {
        if (config.plan != FitFastingPlan.FiveTwo) return null
        return (1..7).map { from.plusDays(it.toLong()) }
            .firstOrNull { it.dayOfWeek.value in config.sanitized().fiveTwoDays }
    }

    // Delimited encoding keeps the store dependency-free and unit-testable;
    // unknown/corrupt fields are dropped instead of crashing the diary.
    fun encodeConfig(config: FitFastingConfig): String = with(config.sanitized()) {
        listOf(
            plan.name, customFastingMinutes, customEatingMinutes,
            fiveTwoDays.sorted().joinToString("."), if (reminderEnabled) 1 else 0,
        ).joinToString("|")
    }

    fun decodeConfig(raw: String?): FitFastingConfig {
        val parts = raw?.split('|') ?: return FitFastingConfig()
        if (parts.size < 5) return FitFastingConfig()
        return FitFastingConfig(
            plan = FitFastingPlan.entries.firstOrNull { it.name == parts[0] } ?: FitFastingPlan.SixteenEight,
            customFastingMinutes = parts[1].toIntOrNull() ?: 16 * 60,
            customEatingMinutes = parts[2].toIntOrNull() ?: 8 * 60,
            fiveTwoDays = parts[3].split('.').mapNotNull { it.toIntOrNull() }.toSet(),
            reminderEnabled = parts[4] == "1",
        ).sanitized()
    }

    fun encodeSession(session: FitFastingSession?): String = session?.let {
        listOf(it.plan.name, it.fastingMinutes, it.eatingMinutes).joinToString("|")
    } ?: ""

    fun decodeSession(startMillis: Long, raw: String?): FitFastingSession? {
        if (startMillis <= 0L) return null
        val parts = raw?.split('|').orEmpty()
        // Legacy fasts (started before Batch D) have no snapshot: assume 16:8.
        val plan = FitFastingPlan.entries.firstOrNull { it.name == parts.getOrNull(0) }
            ?: FitFastingPlan.SixteenEight
        return FitFastingSession(
            startMillis = startMillis,
            plan = plan,
            fastingMinutes = (parts.getOrNull(1)?.toIntOrNull() ?: plan.fastingMinutes)
                .coerceIn(FitFastingConfig.MIN_FAST_MINUTES, FitFastingConfig.MAX_FAST_MINUTES),
            eatingMinutes = (parts.getOrNull(2)?.toIntOrNull() ?: plan.eatingMinutes)
                .coerceIn(0, FitFastingConfig.MAX_EATING_MINUTES),
        )
    }

    fun encodeHistory(records: List<FitFastingRecord>): String = records
        .sortedByDescending { it.endMillis }
        .take(MAX_HISTORY)
        .joinToString(";") { "${it.startMillis},${it.endMillis},${it.plan.name},${it.fastingMinutes}" }

    fun decodeHistory(raw: String?): List<FitFastingRecord> = raw.orEmpty()
        .split(';')
        .mapNotNull { entry ->
            val p = entry.split(',')
            if (p.size < 4) return@mapNotNull null
            val start = p[0].toLongOrNull() ?: return@mapNotNull null
            val end = p[1].toLongOrNull() ?: return@mapNotNull null
            if (start <= 0L || end < start) return@mapNotNull null
            FitFastingRecord(
                startMillis = start,
                endMillis = end,
                plan = FitFastingPlan.entries.firstOrNull { it.name == p[2] } ?: FitFastingPlan.Custom,
                fastingMinutes = (p[3].toIntOrNull() ?: 0)
                    .coerceIn(FitFastingConfig.MIN_FAST_MINUTES, FitFastingConfig.MAX_FAST_MINUTES),
            )
        }
        .sortedByDescending { it.endMillis }
        .take(MAX_HISTORY)

    const val MAX_HISTORY = 200
}

/** Prefs-backed store; all keys live beside the existing diary prefs. */
internal object FitFastingStore {
    private const val KEY_CONFIG = "fasting_config_v1"
    private const val KEY_SESSION = "fasting_session_v1"
    private const val KEY_HISTORY = "fasting_history_v1"

    fun loadConfig(context: Context): FitFastingConfig =
        FitFastingMath.decodeConfig(FitDiary.prefs(context).getString(KEY_CONFIG, null))

    fun saveConfig(context: Context, config: FitFastingConfig) {
        FitDiary.prefs(context).edit()
            .putString(KEY_CONFIG, FitFastingMath.encodeConfig(config)).apply()
    }

    fun loadSession(context: Context): FitFastingSession? = FitFastingMath.decodeSession(
        FitDiary.fastingStart(context),
        FitDiary.prefs(context).getString(KEY_SESSION, null),
    )

    fun start(context: Context, config: FitFastingConfig, nowMillis: Long): FitFastingSession {
        val clean = config.sanitized()
        val session = FitFastingSession(nowMillis, clean.plan, clean.fastingMinutes, clean.eatingMinutes)
        FitDiary.prefs(context).edit()
            .putString(KEY_SESSION, FitFastingMath.encodeSession(session)).apply()
        FitDiary.setFastingStart(context, nowMillis)
        return session
    }

    /** Moves the start (e.g. "I actually stopped eating an hour ago"); never into the future. */
    fun adjustStart(context: Context, session: FitFastingSession, deltaMillis: Long, nowMillis: Long): FitFastingSession {
        val moved = session.copy(
            startMillis = (session.startMillis + deltaMillis).coerceIn(1L, nowMillis.coerceAtLeast(1L)),
        )
        FitDiary.setFastingStart(context, moved.startMillis)
        return moved
    }

    fun end(context: Context, session: FitFastingSession, nowMillis: Long): List<FitFastingRecord> {
        val record = FitFastingRecord(session.startMillis, nowMillis, session.plan, session.fastingMinutes)
        val history = FitFastingMath.decodeHistory(FitDiary.prefs(context).getString(KEY_HISTORY, null))
        val updated = (listOf(record) + history).take(FitFastingMath.MAX_HISTORY)
        FitDiary.prefs(context).edit()
            .putString(KEY_HISTORY, FitFastingMath.encodeHistory(updated))
            .remove(KEY_SESSION)
            .apply()
        FitDiary.setFastingStart(context, 0L)
        return updated
    }

    fun loadHistory(context: Context): List<FitFastingRecord> =
        FitFastingMath.decodeHistory(FitDiary.prefs(context).getString(KEY_HISTORY, null))
}

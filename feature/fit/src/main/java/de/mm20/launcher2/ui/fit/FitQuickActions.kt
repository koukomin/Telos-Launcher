package de.mm20.launcher2.ui.fit

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * Batch C (widgets / reminders / quick actions) pure logic.
 * No Android, diary or score dependencies: callers pass already-loaded values,
 * so this file never overlaps nutrition-diary or score code.
 */

enum class FitReminderKind { WATER, MEAL, WEIGH_IN }

data class FitReminderConfig(
    val kind: FitReminderKind,
    val enabled: Boolean = false,
    /** Minutes of day, 0..1439. Water may carry several slots. */
    val minutes: List<Int> = defaultMinutes(kind),
) {
    fun sanitized(): FitReminderConfig = copy(
        minutes = minutes.map { it.coerceIn(0, 1439) }.distinct().sorted()
            .ifEmpty { defaultMinutes(kind) },
    )

    companion object {
        fun defaultMinutes(kind: FitReminderKind): List<Int> = when (kind) {
            FitReminderKind.WATER -> listOf(10 * 60, 14 * 60, 18 * 60)
            FitReminderKind.MEAL -> listOf(12 * 60 + 30)
            FitReminderKind.WEIGH_IN -> listOf(8 * 60)
        }

        fun defaults(): List<FitReminderConfig> =
            FitReminderKind.entries.map { FitReminderConfig(it) }

        /** "WATER:1:600,840;MEAL:0:750;WEIGH_IN:1:480" — stable, prefs-friendly. */
        fun encode(configs: List<FitReminderConfig>): String =
            configs.joinToString(";") { config ->
                val clean = config.sanitized()
                "${clean.kind.name}:${if (clean.enabled) 1 else 0}:${clean.minutes.joinToString(",")}"
            }

        fun decode(raw: String?): List<FitReminderConfig> {
            val parsed = raw.orEmpty().split(";").mapNotNull { part ->
                val fields = part.split(":")
                if (fields.size != 3) return@mapNotNull null
                val kind = FitReminderKind.entries.firstOrNull { it.name == fields[0] }
                    ?: return@mapNotNull null
                FitReminderConfig(
                    kind = kind,
                    enabled = fields[1] == "1",
                    minutes = fields[2].split(",").mapNotNull { it.toIntOrNull() },
                ).sanitized()
            }.associateBy { it.kind }
            // Unknown/missing kinds fall back to disabled defaults, never crash.
            return FitReminderKind.entries.map { parsed[it] ?: FitReminderConfig(it) }
        }
    }
}

object FitReminderMath {
    internal fun nextOccurrence(now: Instant, zone: ZoneId, minuteOfDay: Int): Instant {
        val time = LocalTime.ofSecondOfDay(minuteOfDay.coerceIn(0, 1439) * 60L)
        val date = now.atZone(zone).toLocalDate()
        val today = date.atTime(time).atZone(zone).toInstant()
        return if (today > now) today else date.plusDays(1).atTime(time).atZone(zone).toInstant()
    }

    /**
     * Earliest enabled reminder strictly after [now], or null when none enabled.
     * Shares the medication reminder's next-occurrence rule so DST/midnight
     * behaviour stays identical across Fit reminders.
     */
    fun nextTrigger(
        configs: List<FitReminderConfig>,
        now: Instant,
        zone: ZoneId,
    ): Pair<FitReminderKind, Instant>? =
        configs.filter { it.enabled }
            .flatMap { config ->
                config.sanitized().minutes.map { minute ->
                    config.kind to nextOccurrence(now, zone, minute)
                }
            }
            .minByOrNull { it.second }

    /** Distinct local-time slots allow multiple water reminders per day. */
    data class Slot(val kind: FitReminderKind, val minute: Int, val day: String) {
        val key: String get() = "$day:${kind.name}:$minute"
    }

    fun dueSlots(
        configs: List<FitReminderConfig>,
        now: Instant,
        zone: ZoneId,
        windowMinutes: Long = 45,
    ): List<Slot> {
        val date = now.atZone(zone).toLocalDate()
        return configs.filter { it.enabled }.flatMap { config ->
            listOf(date.minusDays(1), date).flatMap { day ->
                config.sanitized().minutes.mapNotNull { minute ->
                    val target = day.atTime(LocalTime.ofSecondOfDay(minute * 60L)).atZone(zone).toInstant()
                    if (!target.isAfter(now) && target.isAfter(now.minusSeconds(windowMinutes * 60))) {
                        Slot(config.kind, minute, day.toString())
                    } else null
                }
            }
        }
    }

    /** Kinds due at [now] within [windowMinutes] before it (catch-up after reboot/doze). */
    fun dueKinds(
        configs: List<FitReminderConfig>,
        now: Instant,
        zone: ZoneId,
        windowMinutes: Long = 45,
    ): List<FitReminderKind> {
        return dueSlots(configs, now, zone, windowMinutes).map { it.kind }.distinct()
    }
}

enum class FitNotifyPermission {
    /** Pre-Android 13: no runtime permission exists. */
    NOT_REQUIRED,
    GRANTED,
    /** Runtime permission denied; may still be requestable. */
    DENIED,
    /** App-level notifications switched off in system settings. */
    NOTIFICATIONS_OFF,
    /** This reminder channel is set to importance none. */
    CHANNEL_OFF,
}

object FitNotifyPermissionResolver {
    fun resolve(
        sdkInt: Int,
        runtimeGranted: Boolean,
        notificationsEnabled: Boolean,
        channelImportanceNone: Boolean,
    ): FitNotifyPermission = when {
        sdkInt >= 33 && !runtimeGranted -> FitNotifyPermission.DENIED
        !notificationsEnabled -> FitNotifyPermission.NOTIFICATIONS_OFF
        channelImportanceNone -> FitNotifyPermission.CHANNEL_OFF
        sdkInt < 33 -> FitNotifyPermission.NOT_REQUIRED
        runtimeGranted -> FitNotifyPermission.GRANTED
        else -> FitNotifyPermission.DENIED
    }

    fun canDeliver(state: FitNotifyPermission): Boolean =
        state == FitNotifyPermission.GRANTED || state == FitNotifyPermission.NOT_REQUIRED
}

/** Snapshot shown by the home widget / share summary. All values already loaded. */
data class FitDaySnapshot(
    val steps: Int,
    val stepGoal: Int,
    val kcal: Int,
    val kcalGoal: Int,
    val waterMl: Int,
    val waterGoalMl: Int,
    val streakDays: Int,
) {
    private fun fraction(value: Int, goal: Int): Float =
        if (goal <= 0) 0f else (value.coerceAtLeast(0).toFloat() / goal).coerceIn(0f, 1f)

    val stepsFraction: Float get() = fraction(steps, stepGoal)
    val kcalFraction: Float get() = fraction(kcal, kcalGoal)
    val waterFraction: Float get() = fraction(waterMl, waterGoalMl)
    val waterRemainingMl: Int get() = (waterGoalMl - waterMl).coerceAtLeast(0)
}

enum class FitQuickAction(val extraValue: String) {
    ADD_WATER_250("add_water_250"),
    LOG_MEAL("log_meal"),
    WEIGH_IN("weigh_in"),
    OPEN_FIT("open_fit"),
    ;

    companion object {
        /** Intent extra consumed once by the Fit activity entry point. */
        const val EXTRA = "de.mm20.launcher2.extra.FIT_QUICK_ACTION"

        fun fromExtra(value: String?): FitQuickAction? =
            entries.firstOrNull { it.extraValue == value }

        fun fromEntry(value: String?, fresh: Boolean, fromHistory: Boolean): FitQuickAction? =
            if (fresh && !fromHistory) fromExtra(value) else null

        // Notification body opens a screen; the separately labelled action
        // is the only one-tap water write.
        fun forReminderContent(kind: FitReminderKind): FitQuickAction = when (kind) {
            FitReminderKind.WATER -> OPEN_FIT
            FitReminderKind.MEAL -> LOG_MEAL
            FitReminderKind.WEIGH_IN -> WEIGH_IN
        }
    }
}

/**
 * Local-only "together" summary: plain text the user explicitly shares via the
 * system chooser. No account, no backend, nothing leaves the device until the
 * user picks a target app. Only fields the user opted into are included.
 */
data class FitShareLabels(
    val title: String,
    val steps: String,
    val calories: String,
    val water: String,
    val streakDays: String,
)

object FitShareSummary {
    fun build(
        snapshot: FitDaySnapshot,
        labels: FitShareLabels,
        includeSteps: Boolean = true,
        includeCalories: Boolean = true,
        includeWater: Boolean = true,
        includeStreak: Boolean = true,
    ): String {
        val lines = mutableListOf(labels.title)
        if (includeSteps) {
            lines += "${labels.steps}: ${snapshot.steps.coerceAtLeast(0)} / ${snapshot.stepGoal}"
        }
        if (includeCalories) {
            lines += "${labels.calories}: ${snapshot.kcal.coerceAtLeast(0)} / ${snapshot.kcalGoal} kcal"
        }
        if (includeWater) {
            lines += "${labels.water}: ${snapshot.waterMl.coerceAtLeast(0)} / ${snapshot.waterGoalMl} ml"
        }
        if (includeStreak && snapshot.streakDays > 0) {
            lines += "${labels.streakDays}: ${snapshot.streakDays}"
        }
        return lines.joinToString("\n")
    }
}

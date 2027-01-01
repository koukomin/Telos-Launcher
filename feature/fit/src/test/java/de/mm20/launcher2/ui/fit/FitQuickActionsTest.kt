package de.mm20.launcher2.ui.fit

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FitQuickActionsTest {

    private val athens: ZoneId = ZoneId.of("Europe/Athens")

    @Test
    fun `config encode decode round trip and garbage falls back`() {
        val configs = listOf(
            FitReminderConfig(FitReminderKind.WATER, enabled = true, minutes = listOf(840, 600, 600)),
            FitReminderConfig(FitReminderKind.MEAL, enabled = false, minutes = listOf(750)),
            FitReminderConfig(FitReminderKind.WEIGH_IN, enabled = true, minutes = listOf(480)),
        )
        val decoded = FitReminderConfig.decode(FitReminderConfig.encode(configs))
        assertEquals(listOf(600, 840), decoded[0].minutes)
        assertTrue(decoded[0].enabled)
        assertFalse(decoded[1].enabled)
        assertEquals(480, decoded[2].minutes.single())

        val fallback = FitReminderConfig.decode("nonsense;;WATER:x")
        assertEquals(3, fallback.size)
        assertTrue(fallback.none { it.enabled })
        assertEquals(
            FitReminderConfig.defaultMinutes(FitReminderKind.WATER),
            fallback[0].minutes,
        )
    }

    @Test
    fun `next trigger picks earliest enabled slot and rolls to tomorrow`() {
        val configs = listOf(
            FitReminderConfig(FitReminderKind.WATER, enabled = true),
            FitReminderConfig(FitReminderKind.WEIGH_IN, enabled = true),
            FitReminderConfig(FitReminderKind.MEAL, enabled = false),
        )
        // 07:00 Athens -> weigh-in 08:00 same day.
        val morning = Instant.parse("2027-01-01T05:00:00Z")
        val next = FitReminderMath.nextTrigger(configs, morning, athens)
        assertEquals(FitReminderKind.WEIGH_IN, next?.first)
        assertEquals(Instant.parse("2027-01-01T06:00:00Z"), next?.second)

        // 19:00 Athens -> tomorrow 08:00 weigh-in (water slots done for today).
        val evening = Instant.parse("2027-01-01T17:00:00Z")
        val rolled = FitReminderMath.nextTrigger(configs, evening, athens)
        assertEquals(FitReminderKind.WEIGH_IN, rolled?.first)
        assertEquals(Instant.parse("2027-01-02T06:00:00Z"), rolled?.second)

        assertNull(
            FitReminderMath.nextTrigger(
                FitReminderConfig.defaults(), morning, athens,
            ),
        )
    }

    @Test
    fun `due kinds only inside catch-up window`() {
        val configs = listOf(
            FitReminderConfig(FitReminderKind.WATER, enabled = true, minutes = listOf(600)),
        )
        // 10:20 Athens: due. 12:00 Athens: outside the 45-minute window.
        assertEquals(
            listOf(FitReminderKind.WATER),
            FitReminderMath.dueKinds(configs, Instant.parse("2027-01-01T08:20:00Z"), athens),
        )
        assertTrue(
            FitReminderMath.dueKinds(configs, Instant.parse("2027-01-01T10:00:00Z"), athens)
                .isEmpty(),
        )
    }

    @Test
    fun `separate water slots get separate keys and midnight catch-up keeps previous date`() {
        val configs = listOf(FitReminderConfig(FitReminderKind.WATER, enabled = true, minutes = listOf(600, 840, 1430)))
        val morning = FitReminderMath.dueSlots(configs, Instant.parse("2027-01-01T08:20:00Z"), athens).single()
        val afternoon = FitReminderMath.dueSlots(configs, Instant.parse("2027-01-01T12:15:00Z"), athens).single()
        assertEquals("2027-01-01:WATER:600", morning.key)
        assertEquals("2027-01-01:WATER:840", afternoon.key)
        val midnight = FitReminderMath.dueSlots(configs, Instant.parse("2027-01-01T22:10:00Z"), athens).single()
        assertEquals("2027-01-01:WATER:1430", midnight.key)
    }

    @Test
    fun `notification body does not request automatic water logging`() {
        assertEquals(FitQuickAction.OPEN_FIT, FitQuickAction.forReminderContent(FitReminderKind.WATER))
        assertEquals(FitQuickAction.LOG_MEAL, FitQuickAction.forReminderContent(FitReminderKind.MEAL))
        assertEquals(FitQuickAction.WEIGH_IN, FitQuickAction.forReminderContent(FitReminderKind.WEIGH_IN))
    }

    @Test
    fun `permission resolver covers every state`() {
        assertEquals(
            FitNotifyPermission.NOT_REQUIRED,
            FitNotifyPermissionResolver.resolve(32, false, true, false),
        )
        assertEquals(
            FitNotifyPermission.GRANTED,
            FitNotifyPermissionResolver.resolve(34, true, true, false),
        )
        assertEquals(
            FitNotifyPermission.DENIED,
            FitNotifyPermissionResolver.resolve(34, false, true, false),
        )
        // Android reports app-level notifications disabled while runtime permission
        // is missing. The in-app allow button must still be offered.
        assertEquals(FitNotifyPermission.DENIED, FitNotifyPermissionResolver.resolve(34, false, false, false))
        assertEquals(
            FitNotifyPermission.NOTIFICATIONS_OFF,
            FitNotifyPermissionResolver.resolve(34, true, false, false),
        )
        assertEquals(
            FitNotifyPermission.CHANNEL_OFF,
            FitNotifyPermissionResolver.resolve(34, true, true, true),
        )
        assertTrue(FitNotifyPermissionResolver.canDeliver(FitNotifyPermission.GRANTED))
        assertFalse(FitNotifyPermissionResolver.canDeliver(FitNotifyPermission.DENIED))
    }

    @Test
    fun `snapshot fractions clamp and tolerate zero goals`() {
        val snapshot = FitDaySnapshot(
            steps = 15_000, stepGoal = 10_000,
            kcal = -5, kcalGoal = 2_200,
            waterMl = 1_250, waterGoalMl = 2_500,
            streakDays = 4,
        )
        assertEquals(1f, snapshot.stepsFraction, 0.001f)
        assertEquals(0f, snapshot.kcalFraction, 0.001f)
        assertEquals(0.5f, snapshot.waterFraction, 0.001f)
        assertEquals(1_250, snapshot.waterRemainingMl)
        assertEquals(
            0f,
            FitDaySnapshot(10, 0, 10, 0, 10, 0, 0).stepsFraction,
            0.001f,
        )
    }

    @Test
    fun `share summary includes only opted-in fields`() {
        val labels = FitShareLabels("Today", "Steps", "Calories", "Water", "Streak")
        val snapshot = FitDaySnapshot(8_000, 10_000, 1_800, 2_200, 1_500, 2_500, 3)
        val full = FitShareSummary.build(snapshot, labels)
        assertTrue(full.contains("Steps: 8000 / 10000"))
        assertTrue(full.contains("Streak: 3"))

        val stepsOnly = FitShareSummary.build(
            snapshot, labels,
            includeCalories = false, includeWater = false, includeStreak = false,
        )
        assertFalse(stepsOnly.contains("Calories"))
        assertFalse(stepsOnly.contains("Water"))
        assertFalse(stepsOnly.contains("Streak"))

        // No streak line when there is no streak to report.
        val noStreak = FitShareSummary.build(snapshot.copy(streakDays = 0), labels)
        assertFalse(noStreak.contains("Streak"))
    }

    @Test
    fun `restored and history intents cannot replay quick action`() {
        val raw = FitQuickAction.ADD_WATER_250.extraValue
        assertEquals(FitQuickAction.ADD_WATER_250, FitQuickAction.fromEntry(raw, true, false))
        assertNull(FitQuickAction.fromEntry(raw, false, false))
        assertNull(FitQuickAction.fromEntry(raw, true, true))
        assertNull(FitQuickAction.fromEntry(null, true, false))
    }

    @Test
    fun `quick action extra round trip`() {
        assertEquals(
            FitQuickAction.LOG_MEAL,
            FitQuickAction.fromExtra(FitQuickAction.LOG_MEAL.extraValue),
        )
        assertNull(FitQuickAction.fromExtra("delete_everything"))
        assertNull(FitQuickAction.fromExtra(null))
    }
}

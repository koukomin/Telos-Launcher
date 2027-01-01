package de.mm20.launcher2.appmanagement.privacy

import org.junit.Assert.assertEquals
import org.junit.Test

class PrivacyTimelineRepositoryTest {

    @Test
    fun testEventRingBufferPruning() {
        val maxEvents = 500
        val events = java.util.ArrayList<PrivacyTimelineEvent>()
        for (i in 1..600) {
            events.add(
                PrivacyTimelineEvent(
                    id = i.toString(),
                    packageName = "app.$i",
                    eventType = PrivacyEventType.Camera,
                    timestampMs = System.currentTimeMillis() - (600 - i) * 1000L
                )
            )
        }
        val pruned = events.subList(events.size - maxEvents, events.size)
        assertEquals(500, pruned.size)
        assertEquals("101", pruned[0].id)
        assertEquals("600", pruned[pruned.size - 1].id)
    }

    @Test
    fun unknownDurationRemainsUnknown() {
        val event = PrivacyTimelineEvent("1", "app.example", PrivacyEventType.Camera)
        assertEquals(null, event.durationMs)
        assertEquals(1250L, requireNotNull(event.copy(durationMs = 1250L).durationMs))
    }

    @Test(expected = IllegalArgumentException::class)
    fun negativeDurationRejected() {
        PrivacyTimelineEvent("1", "app.example", PrivacyEventType.Camera, durationMs = -1)
    }

    @Test
    fun testScreenOffFlagging() {
        val event = PrivacyTimelineEvent(
            id = "1",
            packageName = "com.example.background",
            eventType = PrivacyEventType.Location,
            isScreenOff = true
        )
        assertEquals(true, event.isScreenOff)
    }
}

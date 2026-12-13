package de.mm20.launcher2.ui.aether

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class AetherDashboardRouteTest {
    @OptIn(ExperimentalSerializationApi::class)
    @Test fun savedRouteKeepsItsIdentityAndFields() {
        assertEquals(
            "de.mm20.launcher2.ui.aether.AetherDashboardRoute",
            AetherDashboardRoute.serializer().descriptor.serialName,
        )
        val route = Json.decodeFromString(
            AetherDashboardRoute.serializer(),
            """{"sharedText":"old draft","sharedMediaUri":"content://example/item"}""",
        )
        assertEquals("old draft", route.sharedText)
        assertEquals("content://example/item", route.sharedMediaUri)
    }
}

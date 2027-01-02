package de.mm20.launcher2.ui.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantRankingTest {
    private fun entry(pkg: String, label: String = pkg, capable: Boolean = true) =
        AssistantEntry(pkg, label, capable)

    @Test fun dedupePrefersAssistantCapableAndDropsOwnAndHidden() {
        val ranked = AssistantRanking.rank(
            entries = listOf(
                entry("com.openai.chatgpt", "ChatGPT", capable = false),
                entry("com.openai.chatgpt", "ChatGPT", capable = true),
                entry("de.mm20.launcher2", "Telos"),
                entry("com.anthropic.claude", "Claude"),
                entry("com.google.android.apps.bard", "Gemini"),
            ),
            ownPackage = "de.mm20.launcher2",
            lastPackage = "",
            pinned = emptySet(),
            hidden = setOf("com.google.android.apps.bard"),
            order = emptyList(),
        )
        assertEquals(
            listOf("com.openai.chatgpt", "com.anthropic.claude"),
            ranked.map { it.packageName },
        )
        assertTrue(ranked.first { it.packageName == "com.openai.chatgpt" }.assistantCapable)
    }

    @Test fun pinnedBeatsLastUsedBeatsUserOrder() {
        val entries = listOf(
            entry("a", "A"), entry("b", "B"), entry("c", "C"), entry("d", "D"),
        )
        val ranked = AssistantRanking.rank(
            entries, ownPackage = "own", lastPackage = "c",
            pinned = setOf("d"), hidden = emptySet(), order = listOf("b", "a"),
        )
        assertEquals(listOf("d", "c", "b", "a"), ranked.map { it.packageName })
    }

    @Test fun movedOrderSwapsAndClamps() {
        val visible = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), AssistantRanking.movedOrder(visible, "b", -1))
        assertEquals(listOf("a", "c", "b"), AssistantRanking.movedOrder(visible, "b", 1))
        assertEquals(visible, AssistantRanking.movedOrder(visible, "a", -1))
        assertEquals(visible, AssistantRanking.movedOrder(visible, "missing", 1))
    }

    @Test fun launchModeFallbackChains() {
        assertEquals(
            listOf(
                AssistantLaunchMode.Voice, AssistantLaunchMode.Assist, AssistantLaunchMode.App,
            ),
            AssistantRanking.fallbackChain(AssistantLaunchMode.Voice),
        )
        assertEquals(
            listOf(AssistantLaunchMode.Assist, AssistantLaunchMode.App),
            AssistantRanking.fallbackChain(AssistantLaunchMode.Assist),
        )
        assertEquals(
            listOf(AssistantLaunchMode.App),
            AssistantRanking.fallbackChain(AssistantLaunchMode.App),
        )
        assertEquals(AssistantLaunchMode.Assist, AssistantLaunchMode.fromId("bogus"))
        assertEquals(AssistantLaunchMode.Voice, AssistantLaunchMode.fromId("voice"))
    }

    @Test fun directLaunchOnlyOptInInsideWindow() {
        assertTrue(AssistantRanking.shouldDirectLaunch(true, "a", 1_000L, 2_000L))
        assertFalse(AssistantRanking.shouldDirectLaunch(false, "a", 1_000L, 2_000L))
        assertFalse(AssistantRanking.shouldDirectLaunch(true, "", 1_000L, 2_000L))
        assertFalse(
            AssistantRanking.shouldDirectLaunch(
                true, "a", 0L, AssistantRanking.DIRECT_LAUNCH_WINDOW_MS + 1,
            ),
        )
    }
}

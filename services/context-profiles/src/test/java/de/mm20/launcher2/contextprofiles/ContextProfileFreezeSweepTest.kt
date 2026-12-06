package de.mm20.launcher2.contextprofiles

import de.mm20.launcher2.preferences.ContextProfile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class ContextProfileFreezeSweepTest {
    @Test
    fun appliesOnlyRequestedSweepsOnProfileBoundaries() = runBlocking {
        val workPackages = setOf("com.example.work")
        val work = ContextProfile("work", "Work", freezeOnExit = true, freezeSweepPackages = workPackages)
        val home = ContextProfile("home", "Home", freezeOnEnter = true)
        val calls = mutableListOf<Set<String>?>()
        val sweep = ContextProfileFreezeSweep { calls.add(it) }

        sweepOnProfileChange(work, work.copy(name = "Renamed"), entering = false, sweep)
        sweepOnProfileChange(work, home, entering = false, sweep)
        sweepOnProfileChange(work, home, entering = true, sweep)
        sweepOnProfileChange(home, null, entering = false, sweep)

        assertEquals(listOf(workPackages, null), calls)
    }
}

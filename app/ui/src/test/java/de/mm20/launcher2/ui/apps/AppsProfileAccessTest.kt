package de.mm20.launcher2.ui.apps

import de.mm20.launcher2.profiles.Profile
import de.mm20.launcher2.ui.system.InstalledSystemRow
import de.mm20.launcher2.ui.system.accessibleSystemApps
import de.mm20.launcher2.ui.system.selectableAppProfiles
import org.junit.Assert.assertEquals
import org.junit.Test

class AppsProfileAccessTest {
    private fun row(name: String, profile: Profile.Type, userId: Int) = InstalledSystemRow(
        pkg = name, label = name, size = "", frozen = true, system = false,
        running = false, bloat = false, userId = userId, profile = profile,
    )

    @Test
    fun allProfilesExcludeLockedRowsUntilTheirOwnAuthentication() {
        val rows = listOf(
            row("personal", Profile.Type.Personal, 0),
            row("work", Profile.Type.Work, 10),
            row("private", Profile.Type.Private, 11),
            row("clone", Profile.Type.Clone, 12),
        )
        val locks = setOf("apps:work", "apps:private", "apps:clone")
        val blocked = blockedAppsProfiles(locks, emptySet())
        assertEquals(listOf("personal"), accessibleSystemApps(rows, blocked).map { it.pkg })

        val afterWorkUnlock = blockedAppsProfiles(locks, setOf(Profile.Type.Work.name))
        assertEquals(listOf("personal", "work"), accessibleSystemApps(rows, afterWorkUnlock).map { it.pkg })
        assertEquals(setOf(Profile.Type.Private, Profile.Type.Clone), afterWorkUnlock)
    }

    @Test
    fun unrelatedLocksDoNotHideProfiles() {
        assertEquals(emptySet<Profile.Type>(), blockedAppsProfiles(setOf("media:video"), emptySet()))
    }

    @Test
    fun emptyWorkProfileCanStillBeSelectedForAuthentication() {
        val personalApp = row("personal", Profile.Type.Personal, 0)
        assertEquals(
            listOf(Profile.Type.Personal, Profile.Type.Work),
            selectableAppProfiles(listOf(personalApp), listOf(Profile.Type.Personal, Profile.Type.Work)),
        )
    }
}

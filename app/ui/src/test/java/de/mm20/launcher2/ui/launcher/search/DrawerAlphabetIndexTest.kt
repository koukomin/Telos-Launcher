package de.mm20.launcher2.ui.launcher.search

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class DrawerAlphabetIndexTest {
    @Test fun greekAccentsAndNonAlphabeticLabelsUseFirstActualPosition() {
        val locale = Locale.forLanguageTag("el")
        val initials = listOf("Ζέτα", "Άλφα", "Αθήνα", "2 Apps", "Βήτα", "Άλλο").map { drawerInitial(it, locale) }
        val letters = indexDrawerInitials(initials, locale)
        assertEquals(listOf(DrawerLetter("Α", 1), DrawerLetter("Β", 4), DrawerLetter("Ζ", 0), DrawerLetter("#", 3)), letters)
    }

    @Test fun jumpingAccountsForProfilesColumnsAndListMode() {
        assertEquals(7, drawerLetterRow(3, 8, 4, false, true))
        assertEquals(12, drawerLetterRow(3, 8, 4, true, false))
        assertEquals(4, drawerLetterRow(3, 0, 0, false, false))
    }

    @Test fun currentSectionFollowsActualRowsEvenWhenLettersRepeat() {
        val initials = listOf("A", "B", "C", "A", "#")
        val first = drawerLetterRow(3, 0, 2, false, true)
        assertEquals("C", currentDrawerInitial(initials, first, first + 1, 2, false))
        assertEquals("A", currentDrawerInitial(initials, first, first + 3, 2, true))
        assertEquals("#", currentDrawerInitial(initials, first, first + 2, 2, false))
        assertEquals(null, currentDrawerInitial(initials, first, first - 1, 2, false))
        assertEquals(null, currentDrawerInitial(initials, first, first + 3, 2, false))
    }

    @Test fun selectedLetterCanShareTheVisibleRowWithAnEarlierSection() {
        val initials = listOf("Α", "Β")
        val first = drawerLetterRow(0, 0, 2, false, false)
        assertEquals(first, drawerLetterRow(0, 1, 2, false, false))
        assertEquals("Α", currentDrawerInitial(initials, first, first, 2, false))
    }
}

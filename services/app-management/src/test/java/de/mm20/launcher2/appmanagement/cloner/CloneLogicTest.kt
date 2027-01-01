package de.mm20.launcher2.appmanagement.cloner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloneLogicTest {

    private val owner = "0: id=0, name=Owner, type=full.SYSTEM, flags=ADMIN|FULL|SYSTEM (running) (current)"

    private fun users(vararg rows: String) = "${rows.size + 1} users:\n\n" + (listOf(owner) + rows).joinToString("\n")

    @Test
    fun onlyTypedCloneOfCurrentParentIsManaged() {
        val output = users(
            "1: id=11, name=LauncherClone, type=profile.CLONE, flags=PROFILE|INITIALIZED (parentId=0) (running)",
            "2: id=12, name=LauncherCloneEvil, type=profile.CLONE, flags=PROFILE (parentId=0)",
            "3: id=13, name=LauncherClone, type=profile.CLONE, flags=PROFILE (parentId=10)",
            "4: id=10, name=Secondary, type=full.SECONDARY, flags=FULL"
        )
        assertEquals(listOf(11), CloneLogic.ownedCloneIds(output, 0))
        assertEquals(listOf(13), CloneLogic.ownedCloneIds(output, 10))
    }

    @Test
    fun managedOrQuietProfileNeverTriggersReplacementCreation() {
        for (row in listOf(
            "1: id=11, name=LauncherClone, type=profile.MANAGED, flags=PROFILE|MANAGED_PROFILE (parentId=0)",
            "1: id=11, name=LauncherClone, type=profile.CLONE, flags=PROFILE|QUIET_MODE (parentId=0)",
            "1: id=11, name=LauncherClone, type=profile.CLONE, flags=PROFILE (parentId=0) (partial)",
            "1: id=11, name=LauncherClone, type=profile.CLONE, flags=PROFILE (parentId=0) (profile-owner)"
        )) assertNull(CloneLogic.ownedCloneIds(users(row), 0))
    }

    @Test
    fun malformedOrUnsupportedListingIsNotAnEmptyProfileList() {
        assertEquals(emptyList<Int>(), CloneLogic.ownedCloneIds(users(), 0))
        assertNull(CloneLogic.ownedCloneIds("Users:\nUserInfo{11:LauncherClone:1010}", 0))
        assertNull(CloneLogic.ownedCloneIds("2 users:\n$owner", 0))
        assertNull(CloneLogic.ownedCloneIds("0 users:", 0))
        assertNull(CloneLogic.ownedCloneIds(users(), 10))
        assertNull(CloneLogic.ownedCloneIds(users("1: id=0, name=LauncherClone, type=profile.CLONE, flags=PROFILE (parentId=0)"), 0))
    }

    @Test
    fun serialAndOperationResultsRequireExactIdentity() {
        assertTrue(CloneLogic.sameProfileSerial(18L, 18L))
        assertFalse(CloneLogic.sameProfileSerial(18L, 19L))
        assertFalse(CloneLogic.sameProfileSerial(null, 18L))
        assertFalse(CloneLogic.sameProfileSerial(-1L, -1L))
        assertTrue(CloneLogic.installSucceeded("Package com.example installed for user: 11\n", "com.example", 11))
        assertFalse(CloneLogic.installSucceeded("Package com.example installed for user: 12", "com.example", 11))
        assertFalse(CloneLogic.installSucceeded("Package com.example not installed for user: 11", "com.example", 11))
        assertTrue(CloneLogic.uninstallSucceeded("Success\n"))
        assertFalse(CloneLogic.uninstallSucceeded("Failure [not Success]"))
    }

    @Test
    fun parseCreatedUserIdRejectsPrimaryAndGarbage() {
        assertEquals(11, CloneLogic.parseCreatedUserId("Success: created user id 11"))
        assertNull(CloneLogic.parseCreatedUserId("Success: created user id 0"))
        assertNull(CloneLogic.parseCreatedUserId("Error: could not create user"))
    }

    @Test
    fun packageNameValidationRejectsShellAndPathInjection() {
        assertTrue(CloneLogic.isValidPackageName("com.whatsapp"))
        assertFalse(CloneLogic.isValidPackageName("com.whatsapp; rm -rf /"))
        assertFalse(CloneLogic.isValidPackageName("../com.whatsapp"))
        assertFalse(CloneLogic.isValidPackageName("com..whatsapp"))
        assertFalse(CloneLogic.isValidPackageName("whatsapp"))
        assertFalse(CloneLogic.isValidPackageName(""))
    }

    @Test
    fun dedupeKeepsFirstEngineRowPerPackageAndUser() {
        val shizuku = CloneInstance("com.whatsapp", 11, "WhatsApp", "Shizuku Engine")
        val oemDuplicate = CloneInstance("com.whatsapp", 11, "WhatsApp", "OEM Dual App")
        val otherUser = CloneInstance("com.whatsapp", 999, "WhatsApp", "OEM Dual App")
        assertEquals(
            listOf(shizuku, otherUser),
            CloneLogic.dedupe(listOf(shizuku, oemDuplicate, otherUser)),
        )
    }
}

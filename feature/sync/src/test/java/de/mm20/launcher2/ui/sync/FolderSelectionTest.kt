package de.mm20.launcher2.ui.sync

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FolderSelectionTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun resolvesOnlyKnownStorageAndRejectsTraversal() {
        val primary = temp.newFolder("primary")
        val sd = temp.newFolder("sd")
        val volumes = mapOf("ABCD-1234" to sd)
        assertEquals(File(primary, "DCIM/Photos"), resolveDocumentTree("primary:DCIM/Photos", primary, volumes))
        assertEquals(File(sd, "Music"), resolveDocumentTree("abcd-1234:Music", primary, volumes))
        assertNull(resolveDocumentTree("unknown:Folder", primary, volumes))
        assertNull(resolveDocumentTree("primary:../outside", primary, volumes))
        assertNull(resolveDocumentTree("primary:/absolute", primary, volumes))
        assertNull(resolveDocumentTree("primary:bad\\name", primary, volumes))
    }
}

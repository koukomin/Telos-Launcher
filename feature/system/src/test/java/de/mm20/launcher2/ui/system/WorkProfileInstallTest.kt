package de.mm20.launcher2.ui.system

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class WorkProfileInstallTest {
    @Test fun installExistingUsesExplicitProfileAndPackageArguments() {
        assertArrayEquals(arrayOf("pm", "install-existing", "--user", "10", "org.example.app"),
            workProfileInstallExistingArgs("org.example.app", 10))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsShellSyntax() { workProfileInstallExistingArgs("org.example.app;id", 10) }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidProfile() { workProfileInstallExistingArgs("org.example.app", -1) }
}

package de.mm20.launcher2.ui.media.docs

import android.net.Uri
import android.content.pm.ApplicationInfo
import android.content.pm.ProviderInfo
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class GoogleShortcutUriTest {
    @Test fun exportedShortcutRejectsFilesOwnProviderAndUnresolvedAuthorities() {
        val context = RuntimeEnvironment.getApplication()
        for (uri in listOf(
            "file:///data/local/private.gdoc",
            "content://${context.packageName}.fileprovider/cache/private.gdoc",
            "content://0@${context.packageName}.fileprovider/cache/private.gdoc",
            "content://unresolved.invalid/shortcut.gdoc",
            "content://0%40${context.packageName}.fileprovider/cache/private.gdoc",
            "content://%63om.example.provider/shortcut.gdoc",
            "https://docs.google.com/document/d/1234567890/edit",
        )) {
            assertFalse(uri, GoogleShortcuts.isExternalShortcutUri(context, Uri.parse(uri)))
        }
    }

    @Test fun callerGrantRequiredForBothExportedAndPrivateProviders() {
        val ownPackage = "de.mm20.launcher2.test"
        val ownUid = 12345
        val provider = ProviderInfo().apply {
            packageName = "com.example.documents"
            applicationInfo = ApplicationInfo().apply { uid = 23456 }
        }
        for (exported in listOf(true, false)) {
            provider.exported = exported
            assertFalse(GoogleShortcuts.isExternalShortcutProvider(provider, ownPackage, ownUid, false))
            assertTrue(GoogleShortcuts.isExternalShortcutProvider(provider, ownPackage, ownUid, true))
        }
        provider.applicationInfo.uid = ownUid
        assertFalse(GoogleShortcuts.isExternalShortcutProvider(provider, ownPackage, ownUid, true))
        provider.applicationInfo.uid = 23456
        provider.packageName = ownPackage
        assertFalse(GoogleShortcuts.isExternalShortcutProvider(provider, ownPackage, ownUid, true))
    }
}

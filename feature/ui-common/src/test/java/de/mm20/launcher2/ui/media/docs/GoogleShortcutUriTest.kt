package de.mm20.launcher2.ui.media.docs

import android.net.Uri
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
            "https://docs.google.com/document/d/1234567890/edit",
        )) {
            assertFalse(uri, GoogleShortcuts.isExternalShortcutUri(context, Uri.parse(uri)))
        }
    }
}

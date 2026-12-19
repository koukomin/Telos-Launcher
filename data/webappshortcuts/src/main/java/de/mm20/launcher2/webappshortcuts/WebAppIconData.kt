package de.mm20.launcher2.webappshortcuts

import de.mm20.launcher2.search.WebReader
import java.net.URI

/** The protected shortcut's icon can use the imported local PNG, never a network image. */
fun webAppIconData(rendererPackage: String?, iconUri: String?, faviconUrl: String?): String? {
    if (!WebReader.reserved(rendererPackage)) return iconUri ?: faviconUrl
    return iconUri?.takeIf { path ->
        path.startsWith("/") || runCatching {
            val uri = URI(path)
            uri.scheme.equals("file", ignoreCase = true) && uri.rawAuthority == null &&
                uri.path?.startsWith("/") == true
        }.getOrDefault(false)
    }
}

package de.mm20.launcher2.ui.media.stremio

import de.mm20.launcher2.comms.stremio.StremioDeepLink
import de.mm20.launcher2.comms.stremio.StremioProtocol

/** Keep the incoming request pending until the user acknowledges the add-on notice. */
internal fun stremioPendingLink(
    accepted: Boolean,
    addon: String?,
    detailType: String?,
    detailId: String?,
): StremioDeepLink? {
    if (!accepted) return null
    val parsed = addon?.let(StremioProtocol::parseDeepLink)
    val type = detailType?.trim().orEmpty().ifBlank { (parsed as? StremioDeepLink.Detail)?.type.orEmpty() }
    val id = detailId?.trim().orEmpty().ifBlank { (parsed as? StremioDeepLink.Detail)?.id.orEmpty() }
    if (type.isNotBlank() && id.isNotBlank()) return StremioDeepLink.Detail(type, id)
    val url = (parsed as? StremioDeepLink.AddonInstall)?.url ?: addon?.trim().orEmpty()
    return url.takeIf { it.isNotBlank() }?.let { StremioDeepLink.AddonInstall(it) }
}

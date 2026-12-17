package de.mm20.launcher2.comms.tv

import java.util.Locale

/** Catalog-backed fallback logos for channels whose supplied image is missing or fails to load. */
object TvLogoFallbacks {
    // These are the PNG URLs in the iptv-org logo catalog. Keep aliases exact: a different
    // channel with a similar name must not inherit the wrong station's identity.
    private val byKey = mapOf(
        "skai" to "https://i.imgur.com/mrKRFnf.png",
        "skaitv" to "https://i.imgur.com/mrKRFnf.png",
        "ert1" to "https://i.imgur.com/UKbCtC1.png",
        "ert2" to "https://i.imgur.com/nMHKG3A.png",
        "ert3" to "https://i.imgur.com/f2l9bDR.png",
        "ertnews" to "https://i.imgur.com/HXbsPfB.png",
        "ant1" to "https://i.imgur.com/ItxKvVS.png",
        "alpha" to "https://i.imgur.com/6twzd38.png",
        "alphatv" to "https://i.imgur.com/6twzd38.png",
        "mega" to "https://i.imgur.com/UsyFADE.png",
        "megachannel" to "https://i.imgur.com/UsyFADE.png",
        "meganews" to "https://i.imgur.com/Z3k7iA0.png",
        "star" to "https://i.imgur.com/6NUpxhr.png",
        "starchannel" to "https://i.imgur.com/6NUpxhr.png",
        "open" to "https://opentv-static.siliconweb.com/images/Mac-512pt.png",
        "opentv" to "https://opentv-static.siliconweb.com/images/Mac-512pt.png",
        "epsilon" to "https://i.imgur.com/ZiiPNf6.png",
        "epsilontv" to "https://i.imgur.com/ZiiPNf6.png",
        "mad" to "https://i.imgur.com/W3sGgWd.png",
        "madtv" to "https://i.imgur.com/W3sGgWd.png",
    )

    fun urlFor(name: String, id: String = ""): String {
        val fromId = id.substringBefore('.').lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
        byKey[fromId]?.let { return it }
        return byKey[TvExtraMerge.nameKey(name)].orEmpty()
    }

    /** INVARIANT: Keep a supplied logo first and try only an exact known fallback on failure. */
    fun candidates(name: String, id: String = "", primary: String = ""): List<String> =
        listOf(primary.trim(), urlFor(name, id)).filter { it.isNotEmpty() }.distinct()

    /** The catalog's MEGA PNG is transparent with white lettering. */
    fun needsDarkPlate(url: String?): Boolean = url != null && url == byKey["mega"]
}

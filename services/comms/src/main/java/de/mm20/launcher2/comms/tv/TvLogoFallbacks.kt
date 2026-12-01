package de.mm20.launcher2.comms.tv

/**
 * PNG logos for Greek channels whose iptv-org / playlist URL is empty or an SVG Coil cannot paint.
 * Wikimedia FilePath serves a rasterized PNG.
 */
object TvLogoFallbacks {
    private fun wm(file: String) =
        "https://commons.wikimedia.org/wiki/Special:FilePath/${file.replace(" ", "_")}?width=256"

    private val byKey = mapOf(
        "skai" to wm("Skai_TV.svg"),
        "ert1" to wm("ERT1_logo_2018.svg"),
        "ert2" to wm("ERT2_logo_2018.svg"),
        "ert3" to wm("ERT3_logo_2018.svg"),
        "ertnews" to wm("ERT_News_logo.svg"),
        "ant1" to wm("ANT1_logo.svg"),
        "alpha" to wm("Alpha_TV_Logo_2020.svg"),
        "mega" to wm("Mega_Channel_logo.svg"),
        "star" to wm("Star_Channel_(Greece).svg"),
        "open" to wm("Open_TV_Logo.svg"),
        "epsilon" to wm("Epsilon_TV_logo.svg"),
        "mad" to wm("MAD_TV_logo.svg"),
    )

    fun urlFor(name: String, id: String = ""): String {
        val fromId = id.substringBefore('.').lowercase().filter { it.isLetterOrDigit() }
        byKey[fromId]?.let { return it }
        val key = TvExtraMerge.nameKey(name)
        byKey[key]?.let { return it }
        byKey.entries.firstOrNull { key.startsWith(it.key) || it.key.startsWith(key) }?.value?.let { return it }
        return ""
    }
}

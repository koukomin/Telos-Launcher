package de.mm20.launcher2.ui.fit

/**
 * Normalises barcode text coming from the camera scanner or typed/pasted by hand.
 *
 * The camera path (ZXing in feature:camera) already returns clean digits and
 * converts UPC-E to UPC-A, but a typed or pasted code often carries spaces or
 * hyphens, and a mis-scan can still produce a plausible-looking digit string.
 * A code is only treated as a barcode when its GTIN check digit matches, so a
 * bad scan is reported instead of being sent to the catalog as a product lookup.
 */
internal object FitBarcodeInput {

    /** Digits-only form when [raw] looks like a GTIN, regardless of the check digit. */
    fun digits(raw: String): String? {
        val compact = raw.trim().replace(" ", "").replace("-", "")
        return compact.takeIf { it.length in setOf(8, 12, 13, 14) && it.all { ch -> ch in '0'..'9' } }
    }

    /** The barcode to look up, or null when [raw] is not a checksum-valid GTIN. */
    fun normalize(raw: String): String? = digits(raw)?.takeIf(::validBarcodeChecksum)

    /** True when the input is GTIN-shaped but its check digit does not match. */
    fun hasBadChecksum(raw: String): Boolean = digits(raw)?.let { !validBarcodeChecksum(it) } == true
}

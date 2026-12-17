package de.mm20.launcher2.ui.media.docs.pdf

import android.content.Context
import android.graphics.Bitmap
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.font.PDCIDFontType2
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.rendering.PDFRenderer
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.sqrt

/**
 * Some producers omit a CID font program but refer to the original font's glyph IDs.
 * For those pages, PDFBox can use ToUnicode to pick glyphs from a substitute font
 * instead of using the original IDs in an unrelated font.
 * Owned and used under the same lock as the platform reader.
 */
internal class PdfFontFallback(private val context: Context, private val file: File) {
    private var opened = false
    private var document: PDDocument? = null
    private var painter: PDFRenderer? = null
    private val needsFallback = mutableMapOf<Int, Boolean>()

    fun renderIfNeeded(index: Int, targetWidth: Int): Bitmap? {
        return runCatching {
            if (!opened) {
                opened = true
                val doc = PdfEngine.openDoc(context, file)
                document = doc
                painter = PDFRenderer(doc).apply { setSubsamplingAllowed(true) }
            }
            val doc = document ?: return null
            val page = doc.getPage(index)
            if (!needsFallback.getOrPut(index) {
                val seen: MutableSet<Any> = Collections.newSetFromMap(IdentityHashMap())
                usesUnembeddedIdentityFont(page.resources, seen, 0)
            }) return null
            val box = page.cropBox
            val quarter = page.rotation % 180 != 0
            val width = if (quarter) box.height else box.width
            val height = if (quarter) box.width else box.height
            if (width <= 0f || height <= 0f) return null
            val scale = minOf(
                targetWidth / width,
                3200f / maxOf(width, height),
                sqrt(8_000_000f / (width * height)),
            )
            painter?.renderImage(index, scale)
        }.getOrNull()
    }

    fun close() {
        runCatching { document?.close() }
        document = null
        painter = null
    }

    private fun usesUnembeddedIdentityFont(resources: PDResources?, seen: MutableSet<Any>, depth: Int): Boolean {
        if (resources == null || depth > 8 || !seen.add(resources.cosObject)) return false
        if (resources.fontNames.any { name ->
            val font = runCatching { resources.getFont(name) }.getOrNull() as? PDType0Font
            font != null && !font.isEmbedded && font.descendantFont is PDCIDFontType2 &&
                font.cosObject.containsKey(COSName.TO_UNICODE) &&
                font.cosObject.getNameAsString(COSName.ENCODING) in identityEncodings
        }) return true
        return resources.xObjectNames.any { name ->
            val form = runCatching { resources.getXObject(name) }.getOrNull() as? PDFormXObject
            form != null && usesUnembeddedIdentityFont(form.resources, seen, depth + 1)
        }
    }

    private companion object {
        val identityEncodings = setOf("Identity-H", "Identity-V")
    }
}

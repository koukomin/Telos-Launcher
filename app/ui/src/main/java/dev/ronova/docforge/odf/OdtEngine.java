// SPDX-License-Identifier: GPL-3.0-only
// Adapted from DocForge (RonovaDev), revision 3be336c5d95edf71e4cb39b6309a182c4f684f07.
package dev.ronova.docforge.odf;

import dev.ronova.docforge.core.DocException;
import dev.ronova.docforge.html.Html;
import dev.ronova.docforge.xml.Xml;
import dev.ronova.docforge.zip.ZipPackage;
import java.util.List;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/** Просмотр и правка .odt (LibreOffice Writer): абзацы, списки, таблицы, картинки. */
public final class OdtEngine {
    private OdtEngine() {}

    public static String renderHtml(ZipPackage pkg) {
        Document content = pkg.xml("content.xml");
        if (content == null) {
            throw new DocException("В файле нет content.xml — это не документ OpenDocument");
        }
        OdfStyles styles = new OdfStyles(content, pkg.xml("styles.xml"));
        List<Element> bodies = Xml.descendants(content, Odf.OFFICE, "text");
        if (bodies.isEmpty()) {
            throw new DocException("Это не текстовый документ OpenDocument");
        }
        StringBuilder out = new StringBuilder("<div class=\"page\"");
        String base = styles.baseTextCss();
        if (!base.isEmpty()) out.append(" style=\"").append(Html.esc(base)).append('"');
        out.append('>');
        new OdfBlocks(pkg, styles).blocks(bodies.get(0), out);
        out.append("</div>");
        return Html.page(out.toString());
    }
}

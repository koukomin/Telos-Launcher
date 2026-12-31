// SPDX-License-Identifier: GPL-3.0-only
// Adapted from DocForge (RonovaDev), revision 3be336c5d95edf71e4cb39b6309a182c4f684f07.
package dev.ronova.docforge.odf;

import dev.ronova.docforge.xml.Xml;
import org.w3c.dom.Element;

/** Пространства имён ODF и общие операции с текстом абзацев. */
final class Odf {
    static final String OFFICE = "urn:oasis:names:tc:opendocument:xmlns:office:1.0";
    static final String TEXT = "urn:oasis:names:tc:opendocument:xmlns:text:1.0";
    static final String TABLE = "urn:oasis:names:tc:opendocument:xmlns:table:1.0";
    static final String DRAW = "urn:oasis:names:tc:opendocument:xmlns:drawing:1.0";
    static final String FO = "urn:oasis:names:tc:opendocument:xmlns:xsl-fo-compatible:1.0";
    static final String STYLE = "urn:oasis:names:tc:opendocument:xmlns:style:1.0";
    static final String SVG = "urn:oasis:names:tc:opendocument:xmlns:svg-compatible:1.0";
    static final String XLINK = Xml.namespace("www.w3.org", "/1999/xlink");
    static final String PRESENTATION = "urn:oasis:names:tc:opendocument:xmlns:presentation:1.0";

    private Odf() {
    }

    /** Значение атрибута с пространством имён или null. */
    static String a(Element e, String ns, String local) {
        return e != null && e.hasAttributeNS(ns, local) ? e.getAttributeNS(ns, local) : null;
    }

    /** Длина ("2.5cm", "10mm", "1in", "12pt") в пунктах; null, если не длина. */
    static Double toPt(String s) {
        if (s == null) return null;
        String v = s.trim();
        if (v.isEmpty() || v.endsWith("%")) return null;
        int i = 0;
        while (i < v.length() && (Character.isDigit(v.charAt(i)) || v.charAt(i) == '.' || v.charAt(i) == '-' || v.charAt(i) == '+')) i++;
        if (i == 0) return null;
        double n;
        try {
            n = Double.parseDouble(v.substring(0, i));
        } catch (NumberFormatException e) {
            return null;
        }
        String unit = v.substring(i).trim();
        switch (unit) {
            case "cm": return n * 28.3465;
            case "mm": return n * 2.83465;
            case "in": return n * 72;
            case "pt": return n;
            case "pc": return n * 12;
            case "px": return n * 0.75;
            case "": return n;
            default: return null;
        }
    }

    static int repeat(Element e, String ns, String local) {
        String v = a(e, ns, local);
        if (v == null || v.isEmpty()) return 1;
        try {
            return Math.max(1, Integer.parseInt(v));
        } catch (NumberFormatException ex) {
            return 1;
        }
    }
}

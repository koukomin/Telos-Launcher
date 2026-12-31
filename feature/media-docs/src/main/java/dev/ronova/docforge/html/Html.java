// SPDX-License-Identifier: GPL-3.0-only
// Adapted from DocForge (RonovaDev), revision 3be336c5d95edf71e4cb39b6309a182c4f684f07.
package dev.ronova.docforge.html;

import java.util.Locale;

/** Общий каркас HTML-страницы, экранирование и мелкие помощники для CSS. */
public final class Html {
    private Html() {
    }

    /** Экранирует текст для вставки в HTML (и в значения атрибутов). */
    public static String esc(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&': sb.append("&amp;"); break;
                case '<': sb.append("&lt;"); break;
                case '>': sb.append("&gt;"); break;
                case '"': sb.append("&quot;"); break;
                case '\'': sb.append("&#39;"); break;
                default:
                    if (c >= 0x20 || c == '\t' || c == '\n' || c == '\r') {
                        sb.append(c);
                    }
            }
        }
        return sb.toString();
    }

    /** Число для CSS: без лишних нулей и всегда с точкой. */
    public static String num(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            return "0";
        }
        if (v == Math.rint(v) && Math.abs(v) < 1e9) {
            return Long.toString((long) v);
        }
        String s = String.format(Locale.ROOT, "%.2f", v);
        if (s.indexOf('.') >= 0) {
            int end = s.length();
            while (end > 0 && s.charAt(end - 1) == '0') {
                end--;
            }
            if (end > 0 && s.charAt(end - 1) == '.') {
                end--;
            }
            s = s.substring(0, end);
        }
        return s;
    }

    /** Шестнадцатеричный цвет RRGGBB без решётки. */
    public static boolean isHexColor(String s) {
        if (s == null || s.length() != 6) {
            return false;
        }
        for (int i = 0; i < 6; i++) {
            if (Character.digit(s.charAt(i), 16) < 0) {
                return false;
            }
        }
        return true;
    }

    /** Название шрифта, безопасное для вставки в CSS. */
    public static String fontFamily(String name) {
        if (name == null) {
            return null;
        }
        StringBuilder clean = new StringBuilder();
        for (int i = 0; i < Math.min(128, name.length()); i++) {
            char c = name.charAt(i);
            if (Character.isLetterOrDigit(c) || c == ' ' || c == '-' || c == '_') {
                clean.append(c);
            }
        }
        String n = clean.toString().trim();
        if (n.isEmpty()) {
            return null;
        }
        String lower = n.toLowerCase(Locale.ROOT);
        boolean serif = lower.contains("times") || lower.contains("cambria") || lower.contains("georgia")
                || lower.contains("garamond") || lower.contains("serif") && !lower.contains("sans");
        boolean mono = lower.contains("courier") || lower.contains("consolas") || lower.contains("mono");
        return "'" + n + "'," + (mono ? "monospace" : serif ? "serif" : "sans-serif");
    }

    // ------------------------------------------------------------------ страница

    private static final String BASE_CSS =
            "*{box-sizing:border-box}html{-webkit-text-size-adjust:100%;background:#e6e7eb}"
            + "body{margin:0;background:#e6e7eb;font-family:sans-serif;color:#000}"
            + "p:empty:before{content:'\\200b'}";

    private static final String TEXT_CSS =
            ".page{background:#fff;max-width:880px;margin:8px auto;padding:20px 18px 48px;"
            + "box-shadow:0 1px 4px rgba(0,0,0,.25);min-height:96vh;overflow-wrap:anywhere}"
            + ".page p{margin:0 0 6pt;white-space:pre-wrap;unicode-bidi:plaintext}"
            + ".page table{border-collapse:collapse;width:100%;margin:4px 0}"
            + ".page table.b td{border:1px solid #888}"
            + ".page td{vertical-align:top;padding:2px 4px}"
            + ".page td>p:last-child{margin-bottom:0}"
            + ".page img{max-width:100%;height:auto}"
            + ".page ul,.page ol{margin:0 0 6pt;padding-inline-start:1.6em}"
            + ".tab{display:inline-block;width:2.5em}"
            + ".mk{display:inline-block;text-indent:0}"
            + ".pb{border:0;border-top:1px dashed #bbb;margin:12px 0}"
            + ".noimg{color:#888;font-style:italic}";

    public static void checkSize(CharSequence content) {
        if (Thread.currentThread().isInterrupted() || content.length() > 4_000_000) {
            throw new IllegalArgumentException("Preview output limit reached");
        }
    }

    public static String page(String body) {
        checkSize(body);
        return "<!doctype html><html><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
                + "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; "
                + "img-src data:; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'\">"
                + "<style>" + BASE_CSS + TEXT_CSS
                + "</style></head><body>" + body + "</body></html>";
    }
}

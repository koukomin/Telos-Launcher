package de.mm20.launcher2.ui.webapp

import org.json.JSONObject

internal data class TelosWebPalette(
    val surface: Int, val onSurface: Int, val primary: Int, val onPrimary: Int, val outline: Int,
    val dark: Boolean,
)

private fun cssColor(color: Int): String = "#%06x".format(java.util.Locale.ROOT, color and 0xffffff)

/** INVARIANT: Removing this style must not remove a site's own CSS or the user's custom CSS. */
internal fun telosWebStyleScript(palette: TelosWebPalette?): String {
    val css = palette?.let {
        """
        :where(:root) { color-scheme: ${if (it.dark) "dark" else "light"}; accent-color: ${cssColor(it.primary)}; }
        :where(body) { background-color: ${cssColor(it.surface)}; color: ${cssColor(it.onSurface)}; }
        :where(input:not([type=checkbox]):not([type=radio]):not([type=submit]), select, textarea) {
            background-color: ${cssColor(it.surface)}; color: ${cssColor(it.onSurface)};
            border: 1px solid ${cssColor(it.outline)}; border-radius: 12px;
        }
        :where(button:not(:disabled), input[type=submit]:not(:disabled)) {
            background-color: ${cssColor(it.primary)}; color: ${cssColor(it.onPrimary)};
            border: 1px solid ${cssColor(it.primary)}; border-radius: 12px;
        }
        """.trimIndent()
    }
    val content = css?.let(JSONObject::quote) ?: "null"
    return """
        (function() {
            var id = '__telos_web_style';
            var style = document.getElementById(id);
            var css = $content;
            if (css === null) { if (style) style.remove(); return; }
            if (!document.head) return;
            if (!style) {
                style = document.createElement('style');
                style.id = id;
                document.head.insertBefore(style, document.head.firstChild);
            }
            style.textContent = css;
        })();
    """.trimIndent()
}

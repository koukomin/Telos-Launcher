package de.mm20.launcher2.ui.launcher.sheets

import de.mm20.launcher2.search.ResultScore

/** Filters one widget snapshot; successful app labels are reused only for this search. */
internal fun <T> filterAppWidgets(
    widgets: List<T>,
    normalizedQuery: String,
    widgetLabel: (T) -> String,
    packageName: (T) -> String,
    appLabel: (String) -> String?,
): List<T> {
    val query = ResultScore.prepare(normalizedQuery)
    val labelsByPackage = mutableMapOf<String, String>()
    return widgets.filter { widget ->
        val label = widgetLabel(widget)
        // INVARIANT: direct widget label matches do not require the app to be resolvable.
        if (label.contains(normalizedQuery)) return@filter true
        val pkg = packageName(widget)
        // Failed lookups are not cached: a package may become available during this search.
        val app = labelsByPackage[pkg] ?: appLabel(pkg)?.also { labelsByPackage[pkg] = it }
            ?: return@filter false
        query.score(primaryFields = listOf(label, app)).score >= 0.8f
    }
}

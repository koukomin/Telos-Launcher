package de.mm20.launcher2.ui.layout

import kotlin.math.floor

/** Constraint policy only; dimensions are available dp after parent padding/insets.
 * Font scale affects space budgets, never the density used to render text.
 */
object AdaptiveLayoutPolicy {
    const val MinimumTouchTarget = 48f
    const val CompactHeightThreshold = 480f
    const val ContentWidth = 840f
    const val Gap = 12f

    /** True on short viewports (phone landscape / split-screen) where vertical chrome must stay single-row. */
    fun isCompactHeight(heightDp: Float): Boolean =
        heightDp > 0f && heightDp < CompactHeightThreshold

    /** Keeps modal navigation drawers within 82% of narrow screens so a visible scrim tap target always remains. */
    fun boundedDrawerWidth(availableWidthDp: Float): Float =
        minOf(320f, (availableWidthDp * 0.82f).coerceAtLeast(200f))

    /** Wrap dialog action buttons vertically/flow when large font scales or narrow widths would clip labels. */
    fun shouldWrapDialogActions(availableWidthDp: Float, fontScale: Float): Boolean =
        fontScale >= 1.35f || availableWidthDp < 320f

    fun columns(width: Float, minimumCell: Float, preferred: Int = Int.MAX_VALUE): Int =
        minOf(preferred.coerceAtLeast(1), floor(width.coerceAtLeast(0f) / minimumCell.coerceAtLeast(MinimumTouchTarget)).toInt().coerceAtLeast(1))

    /** Fixed tab budget for a scrolling bar; wide bars still distribute space evenly. */
    fun navigationTabWidth(fontScale: Float): Float = 72f * fontScale.coerceAtLeast(1f)

    fun navigationTabsNeedScrolling(width: Float, count: Int, fontScale: Float, gap: Float): Boolean =
        count > 0 && width < count * navigationTabWidth(fontScale) + (count - 1) * gap

    fun stackPreference(width: Float, fontScale: Float): Boolean =
        width < 360f * fontScale.coerceAtLeast(1f)

    fun sideBySide(width: Float, height: Float, fontScale: Float): Boolean =
        width >= 2f * 320f * fontScale.coerceAtLeast(1f) + Gap &&
            height >= 320f * fontScale.coerceAtLeast(1f)

    /** Drawer columns retain the explicit choice when it fits; automatic mode fills wide windows. */
    fun drawerColumns(width: Float, iconSize: Float, fontScale: Float, preferred: Int, automatic: Boolean): Int {
        val minimumCell = maxOf(iconSize + 40f, 96f * fontScale.coerceAtLeast(1f))
        val capacity = columns(width, minimumCell, 12)
        return if (automatic && width >= 600f) capacity else minOf(preferred.coerceAtLeast(1), capacity)
    }

    fun keypadWidth(width: Float, columns: Int, fontScale: Float): Float =
        maxOf(width, columns * (72f * fontScale + 8f) + 24f)

    /** Center reading/form content without constraining media, editors or workspace canvases. */
    fun contentGutter(width: Float): Float = maxOf(Gap, (width - ContentWidth) / 2f)

    /**
     * Minimum cell for Stremio posters / TV channel tiles. Phone stays compact (~112 dp);
     * wider windows grow the cell so a tablet does not pack ten tiny columns.
     */
    fun mediaPosterMinDp(availableWidth: Float): Float = when {
        availableWidth >= ContentWidth -> 148f
        availableWidth >= 600f -> 132f
        else -> 112f
    }

    fun mediaLandscapePosterMinDp(availableWidth: Float): Float =
        mediaPosterMinDp(availableWidth) * 1.6f

    /**
     * Square photo/album thumbs. Font scale must not enlarge image cells; only window width does.
     * INVARIANT: thumbnailMinDp ignores fontScale.
     */
    fun thumbnailMinDp(availableWidth: Float): Float = when {
        availableWidth >= ContentWidth -> 120f
        availableWidth >= 600f -> 108f
        else -> 96f
    }

    fun thumbnailGridColumns(availableWidth: Float, preferred: Int = Int.MAX_VALUE): Int =
        columns(availableWidth, thumbnailMinDp(availableWidth), preferred)

    /** Library title + destination tabs stay one row; kind filters belong on TelosCommandHud. */
    fun compactLibraryChrome(heightDp: Float, fontScale: Float): Boolean =
        isCompactHeight(heightDp) || fontScale >= 1.3f

    /**
     * Extra start/end padding in the same dp space as [availableWidth] so a vertical hinge
     * crease does not sit under dock, search or popup content. Horizontal hinges return zeros;
     * callers still use measured height for short windows.
     */
    fun hingeHorizontalPadding(
        availableWidth: Float,
        hingeLeft: Float,
        hingeRight: Float,
        minClearance: Float = MinimumTouchTarget,
    ): Pair<Float, Float> {
        if (availableWidth <= 0f || hingeRight <= hingeLeft) return 0f to 0f
        val left = hingeLeft.coerceIn(0f, availableWidth)
        val right = hingeRight.coerceIn(0f, availableWidth)
        if (right - left <= 0f) return 0f to 0f
        val onStartEdge = left <= minClearance
        val onEndEdge = right >= availableWidth - minClearance
        if (onStartEdge && !onEndEdge) {
            return (right + minClearance).coerceAtMost(availableWidth) to 0f
        }
        if (onEndEdge && !onStartEdge) {
            return 0f to (availableWidth - left + minClearance).coerceAtMost(availableWidth)
        }
        return 0f to 0f
    }
}

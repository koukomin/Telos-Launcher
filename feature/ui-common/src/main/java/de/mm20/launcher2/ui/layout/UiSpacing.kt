package de.mm20.launcher2.ui.layout

import androidx.compose.ui.unit.dp

/** Shared layout rhythm. Colors, typography and shapes come from the user's MaterialTheme. */
object UiSpacing {
    val XSmall = 4.dp
    val Small = 8.dp
    val Medium = 12.dp
    val Gap = AdaptiveLayoutPolicy.Gap.dp
    val Content = 16.dp
    val Large = 24.dp
    val XLarge = 32.dp
    val TouchTarget = AdaptiveLayoutPolicy.MinimumTouchTarget.dp
}

/** Shared corner radii. Prefer these over hardcoded dp values in components. */
object UiRadius {
    val Small = 8.dp
    val Medium = 16.dp
    val Large = 24.dp
    val Pill = 999.dp
}

/** Shared motion durations in milliseconds. Respect the reduce-animations setting. */
object UiMotion {
    const val FastMs = 150
    const val MediumMs = 250
    const val SlowMs = 400
}

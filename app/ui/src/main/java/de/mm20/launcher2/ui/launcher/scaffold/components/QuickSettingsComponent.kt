package de.mm20.launcher2.ui.launcher.scaffold.components

import de.mm20.launcher2.base.R as BaseR

internal object QuickSettingsComponent : SystemPanelComponent(
    icon = BaseR.drawable.dashboard_2_24px,
    openPanel = { openQuickSettings() },
)

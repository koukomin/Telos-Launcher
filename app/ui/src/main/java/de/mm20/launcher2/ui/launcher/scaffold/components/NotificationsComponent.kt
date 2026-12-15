package de.mm20.launcher2.ui.launcher.scaffold.components

import de.mm20.launcher2.base.R as BaseR

internal object NotificationsComponent : SystemPanelComponent(
    icon = BaseR.drawable.notifications_24px,
    openPanel = { openNotificationDrawer() },
)

package de.mm20.launcher2.ui.utils

import androidx.annotation.DrawableRes
import de.mm20.launcher2.base.R as BaseR

@DrawableRes
internal fun batteryIcon(level: Int, charging: Boolean): Int = if (charging) {
    when (level) {
        in 0..25 -> BaseR.drawable.battery_charging_20_24px
        in 26..55 -> BaseR.drawable.battery_charging_30_24px
        in 56..85 -> BaseR.drawable.battery_charging_80_24px
        in 86..95 -> BaseR.drawable.battery_charging_90_24px
        else -> BaseR.drawable.battery_charging_full_24px
    }
} else {
    when (level) {
        in 0..12 -> BaseR.drawable.battery_0_bar_24px
        in 13..25 -> BaseR.drawable.battery_1_bar_24px
        in 26..37 -> BaseR.drawable.battery_2_bar_24px
        in 38..50 -> BaseR.drawable.battery_3_bar_24px
        in 51..63 -> BaseR.drawable.battery_4_bar_24px
        in 64..75 -> BaseR.drawable.battery_5_bar_24px
        in 76..88 -> BaseR.drawable.battery_6_bar_24px
        else -> BaseR.drawable.battery_full_24px
    }
}

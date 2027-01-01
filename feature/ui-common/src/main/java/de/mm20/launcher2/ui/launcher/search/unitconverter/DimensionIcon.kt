package de.mm20.launcher2.ui.launcher.search.unitconverter

import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.unitconverter.Dimension

fun getDimensionIcon(dimension: Dimension): Int {
    return when (dimension) {
        Dimension.Mass -> BaseR.drawable.weight_24px
        Dimension.Length -> BaseR.drawable.straighten_24px
        Dimension.Velocity -> BaseR.drawable.speed_24px
        Dimension.Volume -> BaseR.drawable.deployed_code_24px
        Dimension.Area -> BaseR.drawable.square_foot_24px
        Dimension.Currency -> BaseR.drawable.payments_24px
        Dimension.Data -> BaseR.drawable.hard_disk_24px
        Dimension.Bitrate -> BaseR.drawable.speed_24px
        Dimension.Pressure -> BaseR.drawable.device_thermostat_24px
        Dimension.Energy -> BaseR.drawable.bolt_24px
        Dimension.Frequency -> BaseR.drawable.bolt_24px
        Dimension.Temperature -> BaseR.drawable.device_thermostat_24px
        Dimension.Time -> BaseR.drawable.schedule_24px
    }
}

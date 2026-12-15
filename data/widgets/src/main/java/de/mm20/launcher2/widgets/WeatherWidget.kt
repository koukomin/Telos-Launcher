package de.mm20.launcher2.widgets
import de.mm20.launcher2.i18n.R as I18nR

import android.content.Context
import de.mm20.launcher2.database.entities.PartialWidgetEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID


@Serializable
data class WeatherWidgetConfig(
    val showForecast: Boolean = true,
    val height: Int? = null,
    val showPrecipitationChart: Boolean = false,
    val showRadarShortcut: Boolean = false,
)

data class WeatherWidget(
    override val id: UUID,
    override val stackId: UUID? = null,
    val config: WeatherWidgetConfig = WeatherWidgetConfig(),
) : Widget() {

    override fun toDatabaseEntity(): PartialWidgetEntity {
        return PartialWidgetEntity(
            id = id,
            type = Type,
            config = Json.encodeToString(config),
            stackId = stackId,
        )
    }

    override fun getLabel(context: Context): String {
        return context.getString(I18nR.string.widget_name_weather)
    }

    companion object {
        const val Type = "weather"
    }
}
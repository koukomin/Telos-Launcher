# Weather

The weather integration provides the weather data that is used by
the [weather widget](/docs/user-guide/widgets/weather-widget). It can be configured at Settings >
Integrations > Weather.

## Providers

The service that provides the weather data. Weather data might differ in quality depending on your
location so pick whatever is working best for you.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:f77ed755661fc6b25f1d45906c8eef1f40687898a1abf34caa539bf0f07adcbb -->

**Refresh** requests a new forecast without clearing the one already shown. While offline or waiting for the provider, the forecast keeps its original location label. Breezy Weather sends updates to Telos; refresh it from Breezy. Weather alert notifications open Telos Weather.

## Location

<!-- /coderabbit-ai-generated:v1 -->

You can either use your current location automatically (you need to grant location permission for
this) or set a fixed location manually.

### Cannot find any locations!

Some weather providers rely on the Android Geocoding API to convert location names to coordinates
and vice verca. This API is usually backed by the Google Play Services and Google Maps. It might not
be available if you use a degoogled Android distribution. In this case, you can try one of the
providers that ship their own geocoders (OpenWeatherMap or HERE), or you can specify the coordinates
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:2a595380a6ec26479abb37032e6218e1f6b4f6f7595c7155ad156ab40103998f -->

manually using the following format: `<lat> <lon> <display name>`. For example: `-90 0 South pole`

## Weather dashboard

Open Weather to see current conditions, the hourly forecast, daily temperature ranges and the precipitation chart. Tap a day for its hourly readings. Use the star next to a fixed location to save or remove it from the favorites row. The share button sends the displayed location name, temperature and condition as text. Use the settings menu to change the weather provider, refresh or adjust text size.

Forecast alerts appear in the dashboard when enabled in the weather settings. With Open-Meteo, the dashboard can show feels-like temperature, dew point, visibility, wind gusts, 15-minute precipitation amounts for the next hour, US AQI, pollen readings, sunrise and sunset, and local moon times and phases. Missing readings stay hidden or appear as a dash.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:69133cef7bfa3e0e28585712961bfc8b408dc6e4ce4669de5cb75c5106504cc2 -->

Tap **Open** in the weather radar section for the interactive Windy map. It opens only when requested and uses a rounded city center when the forecast has a confirmed location. You can switch layers in the map or open the full Windy site.

Use **Choose image** in the Weather menu to add a local photo to the current conditions card. Use **Delete photo** to return to the weather illustration, or **Share as image** to send the selected photo with a weather caption. Telos stores a smaller copy without the original metadata; it does not upload the photo. Image sharing is unavailable when Weather is password protected.

In **Settings > Integrations > Weather**, enable **Daily forecast** and tap the time to change it. Android runs the notification around that time when a recent forecast is available. It may run later when battery is low. This is separate from ongoing weather and threshold alerts.

Select National Weather Service as the provider for hourly forecasts in US coverage areas. The NOAA buttons show official advisories for the displayed coordinates or open the National Hurricane Center storm maps. Under Open-Meteo, you can also select ECMWF, UK Met Office or Météo-France directly. Model coverage and available metrics vary.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

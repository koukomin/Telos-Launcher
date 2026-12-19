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

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:d5dac8335cdbe68e3d058a1afba1bcc8b77adb7c05b1b1401f4266172c238793 -->

Choose a fixed location or grant location permission to use your current location.
If the provider cannot resolve a place name, the default label shows latitude first
(N or S), then longitude (E or W). For example, `51.5 -0.25` appears as `51°30'N 0°15'W`.
The label rounds to the nearest minute without changing the forecast location.

<!-- /coderabbit-ai-generated:v1 -->

### Cannot find any locations!

Some weather providers rely on the Android Geocoding API to convert location names to coordinates
and vice verca. This API is usually backed by the Google Play Services and Google Maps. It might not
be available if you use a degoogled Android distribution. In this case, you can try one of the
providers that ship their own geocoders (OpenWeatherMap or HERE), or you can specify the coordinates
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:2a595380a6ec26479abb37032e6218e1f6b4f6f7595c7155ad156ab40103998f -->

manually using the following format: `<lat> <lon> <display name>`. For example: `-90 0 South pole`

## Weather dashboard

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:13d8ba0b1c43096849a39d42701983b46bd539d61a8563e5a2d7c4635cb94b72 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:b0e81ea3785d39ecea29f6e6c6db850acbaded6264f22fdfa519a8332cf0756a -->

Open Weather to see current conditions, the hourly forecast, daily temperature ranges and the precipitation chart. The dashboard uses a large weather image and open sections with grouped detail readings. The dashboard and launcher use the latest forecast at or before the current time, followed by later forecasts; when the stored data is out of date, its latest available value remains visible until refresh succeeds. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:e7ab08504a2e3775a2b4c3578a36498a8178312d9b7ce0cd3be1a7fa54a7662c -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:843a8078e31b19f44fde4b044b59a855c8e48f520c2f63344aa519658399ec7a -->

The daily strip starts with the current available forecast day and keeps that day’s earlier readings for its high and low. Tap **Details** under hourly for up to 48 available forecast entries, or tap a day for that day’s detailed readings.

<!-- /coderabbit-ai-generated:v1 --> <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:7dd5fc5ff101ccc191743aea1896f51ab82bba79056dfa32709918dad15a2102 -->

The provider controls how frequently the forecast entries are spaced and which measurements are available. Open **Weather charts** for a full screen view of the next 24 hours, including precipitation chance and rate, temperature, wind, humidity, UV and pressure. Move the time slider to highlight the same reading on every chart. **Details** opens that forecast entry; **Share** sends the available readings for the selected time as text. Missing readings appear as gaps, and measurements the provider does not supply are omitted.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 --> Use the star next to a fixed location to save or remove it from the favorites row. The share button sends the displayed location name, temperature and condition as text. Use the settings menu to change the weather provider, refresh or adjust text size.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

Forecast alerts appear in the dashboard when enabled in the weather settings. With Open-Meteo, the dashboard can show feels-like temperature, dew point, visibility, wind gusts, 15-minute precipitation amounts for the next hour, US AQI, pollen readings, sunrise and sunset, and local moon times and phases. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:9ea748b19b0a16d8a5b86e406da42683fb5738fa741e1bbc23e9eb047c8042d3 -->

Missing readings stay hidden or appear as a dash. In Air Quality, tap Details to compare current PM2.5, PM10 and ozone in μg/m³ with daily highs and lows for up to six days. Each range uses available hourly samples in the location’s time zone; zero is a reading, not missing data.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:69133cef7bfa3e0e28585712961bfc8b408dc6e4ce4669de5cb75c5106504cc2 -->

Tap **Open** in the weather radar section for the interactive Windy map. It opens only when requested and uses a rounded city center when the forecast has a confirmed location. You can switch layers in the map or open the full Windy site.

Use **Choose image** in the Weather menu to add a local photo to the current conditions card. Use **Delete photo** to return to the weather illustration, or **Share as image** to send the selected photo with a weather caption. Telos stores a smaller copy without the original metadata; it does not upload the photo. Image sharing is unavailable when Weather is password protected.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:77bec4608e2dc0e3a7e4bfef43ab4ad8df74360554c17c585e3165545b2ed751 -->

In **Settings > Integrations > Weather**, enable **Daily forecast** and tap the time to change it. Android runs the notification around that time when a recent forecast is available. It may run later when battery is low. This is separate from ongoing weather and threshold alerts.

Expand the ongoing notification to see the Telos Weather badge, current conditions, the daily high and low, available weather metrics and hourly forecast columns. Hour labels follow your device's 12/24-hour setting. At larger text sizes there are fewer hours, and Android lays out the Refresh and Weather settings actions below the card. Refresh is only available for providers Telos can refresh itself. Android and the device manufacturer control the separate application name and icon in the notification shade's system header.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:b2c942b5e45b543695a650007312eee6d5730855d145485fe46e08e650ec0826 -->

Select National Weather Service as the provider for hourly forecasts in US coverage areas. The NOAA buttons show official advisories for the displayed coordinates or open the National Hurricane Center storm maps. Under Open-Meteo, you can also select ECMWF, UK Met Office or Météo-France directly. Model coverage and available metrics vary.

Choose **Tropical storm tracks** under Severe weather to see a plot of an active storm’s NOAA forecast track. This covers the Atlantic and eastern and central Pacific. The plotted line is a forecast path, and does not show the uncertainty cone. Follow the official NOAA link on the dashboard for the cone, watches, or warnings.

**Nearby photos** searches Wikimedia Commons around the forecast location. Telos sends a rounded location when you open the gallery. Each result shows its credit and license and opens the original file page. These are local-area photos, which may have been taken in different weather. **Flat weather icons** in the menu switches the dashboard to the flat version of the Telos icons.

Open-Meteo also offers NOAA GFS, DWD ICON, JMA, and ECCC GEM in the provider list. No API key is required for the public service; each model supplies its own forecast length and available measurements.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

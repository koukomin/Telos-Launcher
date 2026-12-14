# Weather Services

1. Copy the `weather/src/main/res/values/config_example.xml` to `weather/src/main/res/values/config.xml`

#### OpenWeatherMap

OpenWeatherMap offers 1 000 000 free API calls per month. However forecasts are only available for
the next 5 days and only every 3 hours. Also note that each weather update uses two API calls (
current weather + forecast).

1. Register at [OpenWeatherMap](https://openweathermap.org/)
1. Navigate to your user profile > API keys
1. Create a new API key
1. Uncomment the resource `openweather_key` in config.xml and paste your key as value.

#### Meteorologisk institutt[^1]

The Norwegian Meteorological Institute offers a free weather API. It has a rate limit of 20
requests/s. You do not need an API key, however they require an
identification and contact data to be present in the User Agent header in each request. Read the exact rules in their
[Terms of Service](https://api.met.no/doc/TermsOfService).

1. Uncomment `metno_contact` in config.xml. Fill in your contact data (an email address or a website
   where your contact data can be found). This will be sent in the User Agent header, which will be
   composed like
   this:
   ```
    User-Agent: "{app package name}/signature:{app siganture hash} {@string/metno_contact}"
   ```

#### Bright Sky / Deutscher Wetterdienst[^1]

Bright Sky is an API that converts data published by the Deutscher Wetterdienst to an easier
to work with JSON format. The API is free to use and requires no additional configuration, however
it only provides weather data for locations in Germany.

---

[^1]:
    These weather providers do not provide any means of geocoding or location lookup. Instead, the
    Android Geocoder API is used to lookup locations (in fixed location mode) and location names (in
    auto location mode). While most devices ship a Geocoder as part of the Google Play service, some
    might not have a Geocoder installed. In these cases, this provider might not work properly (no
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:bd38a6752efb38cc5e1a4c6ba011f3c07f71e348b1b3f4badb3e6109ad04f046 -->

    support for fixed locations and lat/lon values will be displayed instead of location names).

## Weather dashboard sources

The worker and database continue to own the cached forecast for all providers. Telos Weather requests additional current readings, 15-minute precipitation amounts and solar times from [Open-Meteo Forecast](https://open-meteo.com/en/docs) and air quality and pollen from [Open-Meteo Air Quality](https://open-meteo.com/en/docs/air-quality-api) only when the app is visible and the current Open-Meteo forecast has a confirmed location. The two requests fail independently and do not replace the shared forecast. Pollen availability varies by coverage and season. Moon events are calculated using the existing commons-suncalc dependency, in the forecast location’s time zone.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:3b97091eacf30b5088668d3b64ad73d8fc63a0f07bd8e808d50792a48b6a3979 -->

The radar panel uses the official [Windy web map](https://www.windy.com/) on demand. It sends rounded coordinates, preserves provider attribution, and uses a dedicated Android WebView without a JavaScript bridge or local file access.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:4ac62e6bd5f098fd58b5711dab7c6626bf15c22ad7e131b684ef95a62e3fb11f -->

National Weather Service forecasts query [api.weather.gov](https://www.weather.gov/documentation/services-web-api) for the local grid identifier and then request its hourly forecasts. The official advisory panel queries active advisories only on request. Provider failures leave the previously cached forecast in place. Open-Meteo model entries pass a specific model ID while keeping attribution and missing values. The daily summary uses WorkManager and the cached forecast; it does not request a new location or use an exact alarm.

Telos queries [NOAA National Hurricane Center](https://www.nhc.noaa.gov/gis/) for active storms and loads the selected storm’s KMZ forecast track on request. The archive is read into bounded memory without extracting files, and the plot handles tracks that cross the international date line. The storm panel remains separate from local forecast alerts.

The nearby gallery queries [Wikimedia Commons](https://commons.wikimedia.org/) on request using rounded forecast coordinates. It accepts photos with known licenses, shows attribution and source links, and downloads only thumbnails from Wikimedia hosts. It does not publish photos or need a Telos server.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

# Weather Widget

A widget that displays current and future weather data.

## Configuration

The weather widget can be configured by tapping "Edit widgets" and then selecting the <span class="material-symbols-rounded">tune</span> icon
on the weather widget.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:24894707c66c4c4ce7a3711849b059018b7476d490cd6343ee4192510edf9325 -->

- **Compact mode**: If enabled, the widget will only display the current weather data. Forecast data will be hidden.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:89b4439b12a78b6d0e316af596882e55a011e2576f51b6b3f6d7f367b9610385 -->

- **Chance of precipitation**: Add a chart for the selected day when the provider supplies precipitation probabilities. This option appears when compact mode is off.
- **Weather radar**: Add a button that opens the interactive radar in Weather. It works in compact mode and respects Weather’s app lock. The widget does not fetch radar while idle.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->
- **Weather integration settings**: A shortcut to [Settings > Integrations > Weather](/docs/user-guide/integrations/weather). This is where you can configure
  which weather provider to use and which location to get weather data for.

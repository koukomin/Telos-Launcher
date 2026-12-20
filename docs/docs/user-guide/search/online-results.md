# Online Results

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:5bcfcb00130708de232c0b3a5f0ac95103eae6982968ad279731b0cd0ed9c35e -->

Telos integrates with Wikipedia and OpenStreetMap. Plugins can add other online services.

OpenStreetMap places can have different opening hours on alternating weeks. Telos uses the current ISO week number to select the applicable hours. For example, a place open only on odd weeks will not show those hours in an even week.

For rules such as “first Friday” or “last Monday,” Telos uses the month of the day shown. A week that starts on Monday, June 29 and ends on Sunday, July 5 includes both the last Monday of June and the first Friday of July.

<!-- /coderabbit-ai-generated:v1 -->

In order to protect your privacy and to avoid unnecessary network traffic, online results are
disabled by default.

To enable online results, you need to enable the "Online results" filter.
You can customize the default filter to always include online results, but keep in mind that this
may have an impact on your privacy, since *all* search queries are sent to external services then.
See [Filters](filters) for more information. 
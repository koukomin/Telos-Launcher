package de.mm20.launcher2.weather

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/** Forecast for the current time followed by future entries; raw repository history is preserved. */
fun currentForecastWindow(forecasts: List<Forecast>, now: Long, limit: Int? = null): List<Forecast> =
    sortedForecastWindow(forecasts.sortedBy { it.timestamp }, now, limit)

private fun sortedForecastWindow(forecasts: List<Forecast>, now: Long, limit: Int?): List<Forecast> {
    if (forecasts.isEmpty()) return emptyList()
    val current = forecasts.indexOfLast { it.timestamp <= now }.coerceAtLeast(0)
    val available = forecasts.size - current
    val count = if (limit == null || limit < 0) available else minOf(limit, available)
    return forecasts.subList(current, current + count).toList()
}

/** Re-evaluate at minute boundaries even when the provider has not delivered another update. */
fun WeatherRepository.getCurrentForecasts(limit: Int? = null): Flow<List<Forecast>> {
    val ticks = flow {
        while (true) {
            val now = System.currentTimeMillis()
            emit(now)
            delay(60_000L - Math.floorMod(now, 60_000L))
        }
    }
    // Sort once per repository update, even when several minute ticks share that snapshot.
    val sorted = getForecasts().map { forecasts -> forecasts.sortedBy { it.timestamp } }
    return combine(sorted, ticks) { forecasts, now -> sortedForecastWindow(forecasts, now, limit) }
        .distinctUntilChanged()
}

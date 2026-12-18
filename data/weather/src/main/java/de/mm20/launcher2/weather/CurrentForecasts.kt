package de.mm20.launcher2.weather

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/** Forecast for the current time followed by future entries; raw repository history is preserved. */
fun currentForecastWindow(forecasts: List<Forecast>, now: Long, limit: Int? = null): List<Forecast> {
    return forecasts.sortedBy { it.timestamp }.windowFromSorted(now, limit)
}

private fun List<Forecast>.windowFromSorted(now: Long, limit: Int?): List<Forecast> {
    if (isEmpty() || limit == 0) return emptyList()
    val current = indexOfLast { it.timestamp <= now }.coerceAtLeast(0)
    if (limit == null || limit < 0) return drop(current)
    return subList(current, size).take(limit)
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
    // Minute ticks change the window, but only new provider data changes the ordering.
    val sorted = getForecasts().map { forecasts -> forecasts.sortedBy { it.timestamp } }
    return combine(sorted, ticks) { forecasts, now -> forecasts.windowFromSorted(now, limit) }
        .distinctUntilChanged()
}

package de.mm20.launcher2.weather

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/** Forecast for the current time followed by future entries; raw repository history is preserved. */
fun currentForecastWindow(forecasts: List<Forecast>, now: Long, limit: Int? = null): List<Forecast> {
    return sortedForecastWindow(forecasts.sortedBy { it.timestamp }, now, limit)
}

private fun sortedForecastWindow(sorted: List<Forecast>, now: Long, limit: Int?): List<Forecast> {
    if (sorted.isEmpty() || limit == 0) return emptyList()
    val current = sorted.indexOfLast { it.timestamp <= now }.coerceAtLeast(0)
    val remaining = sorted.size - current
    val count = limit?.takeIf { it in 0..remaining } ?: remaining
    return sorted.subList(current, current + count).toList()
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
    // Sort once per database emission, not once per minute for every widget.
    val sorted = getForecasts().map { forecasts -> forecasts.sortedBy { it.timestamp } }
    return combine(sorted, ticks) { forecasts, now -> sortedForecastWindow(forecasts, now, limit) }
        .distinctUntilChanged()
}

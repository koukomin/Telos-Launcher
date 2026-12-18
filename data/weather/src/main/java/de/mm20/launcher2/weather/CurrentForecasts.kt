package de.mm20.launcher2.weather

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow

/** Forecast for the current time followed by future entries; raw repository history is preserved. */
fun currentForecastWindow(forecasts: List<Forecast>, now: Long, limit: Int? = null): List<Forecast> {
    if (forecasts.isEmpty() || limit == 0) return emptyList()
    val sorted = forecasts.sortedBy { it.timestamp }
    val current = sorted.indexOfLast { it.timestamp <= now }.coerceAtLeast(0)
    if (limit == null || limit < 0) return sorted.drop(current)
    // Copy only the requested entries, even when a widget needs just one forecast.
    val count = minOf(limit, sorted.size - current)
    return List(count) { sorted[current + it] }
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
    return combine(getForecasts(), ticks) { forecasts, now -> currentForecastWindow(forecasts, now, limit) }
        .distinctUntilChanged()
}

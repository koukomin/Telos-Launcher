package de.mm20.launcher2.weather

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow

/** Forecast for the current time followed by future entries; raw repository history is preserved. */
fun currentForecastWindow(forecasts: List<Forecast>, now: Long, limit: Int? = null): List<Forecast> {
    if (forecasts.isEmpty()) return emptyList()
    val sorted = forecasts.sortedBy { it.timestamp }
    val current = sorted.indexOfLast { it.timestamp <= now }.coerceAtLeast(0)
    val window = sorted.drop(current)
    return if (limit != null && limit >= 0) window.take(limit) else window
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

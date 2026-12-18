package de.mm20.launcher2.weather

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/** Forecast for the current time followed by future entries; raw repository history is preserved. */
fun currentForecastWindow(forecasts: List<Forecast>, now: Long, limit: Int? = null): List<Forecast> =
    forecasts.sortedBy { it.timestamp }.windowFromNow(now, limit)

private fun List<Forecast>.windowFromNow(now: Long, limit: Int?): List<Forecast> {
    val current = indexOfLast { it.timestamp <= now }.coerceAtLeast(0)
    val remaining = size - current
    val count = if (limit == null || limit < 0) remaining else minOf(limit, remaining)
    return subList(current, current + count).toList()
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
    // Sort once per provider update, even when several minute ticks use the same data.
    val sorted = getForecasts().map { forecasts -> forecasts.sortedBy { it.timestamp } }
    return combine(sorted, ticks) { forecasts, now -> forecasts.windowFromNow(now, limit) }
        .distinctUntilChanged()
}

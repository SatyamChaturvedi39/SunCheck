package com.suncheck.edge.domain

import kotlin.math.abs

fun calibratedBrightness(lux: Double, dark: Double?, bright: Double?): Double? {
    if (dark == null || bright == null || !lux.isFinite() || !dark.isFinite() || !bright.isFinite() ||
        dark < 0 || lux < 0 || bright - dark < maxOf(5.0, dark * .1)) return null
    return ((lux - dark) / (bright - dark)).coerceIn(0.0, 1.0)
}

fun virtualWeather(brightness: Double, trainingWeather: List<Weather>): Weather {
    require(brightness in 0.0..1.0 && trainingWeather.isNotEmpty())
    val low = trainingWeather.minOf { it.irradiation }
    val high = trainingWeather.maxOf { it.irradiation }
    val target = low + (high - low) * brightness
    return trainingWeather.minBy { abs(it.irradiation - target) }
}

package com.suncheck.edge.domain

import java.time.Duration
import java.time.LocalDateTime
import kotlin.math.floor

data class Weather(val irradiation: Double, val ambient: Double, val module: Double) {
    fun values() = listOf(irradiation, ambient, module)
}

enum class Source { REPLAY, LAB, MANUAL, LIGHT, IMPORT }

data class Reading(
    val id: String,
    val time: LocalDateTime?,
    val weather: Weather,
    val actual: Double?,
    val source: Source,
    val original: Double? = null,
    val severity: Double = 0.0,
)

data class Prediction(val expected: Double, val clipped: Boolean = false)

data class Rules(
    val minIrradiation: Double,
    val minExpected: Double,
    val highLoss: Double,
    val recoveryLoss: Double,
    val alertSamples: Int,
    val recoverySamples: Int,
    val minutes: Long = 15,
    val warningLoss: Double = highLoss,
)

enum class Status(val label: String) {
    INVALID("Invalid reading"), OUT_OF_RANGE("Out of range"), EXPECTED_ONLY("Expected power only"),
    LOW_LIGHT("Low light"), NORMAL("Normal"), WATCH("Watch"), INSPECT("Inspect"), RECOVERING("Recovering"),
}

data class Assessment(
    val reading: Reading,
    val status: Status,
    val expected: Double? = null,
    val loss: Double? = null,
    val performance: Double? = null,
    val progress: Int = 0,
    val explanation: String? = null,
    val warning: Boolean = false,
)

class Detector(private val rules: Rules) {
    private var last: Assessment? = null
    private var active = false
    private var high = 0
    private var low = 0

    fun reset() {
        last = null
        clearCounters()
    }

    private fun clearCounters() {
        active = false
        high = 0
        low = 0
    }

    fun assess(reading: Reading, prediction: Prediction?, error: Status? = null): Assessment {
        val previous = last?.reading
        if (previous?.id == reading.id && previous.source == reading.source && reading.source != Source.MANUAL) {
            return checkNotNull(last)
        }
        val previousTime = previous?.time
        val time = reading.time
        val gap = previousTime != null && time != null && Duration.between(previousTime, time) != Duration.ofMinutes(rules.minutes)
        if (previous?.source != reading.source || gap || reading.source == Source.MANUAL) clearCounters()
        val expected = prediction?.expected
        val actual = reading.actual
        val blocked = when {
            error != null -> error
            expected == null || !expected.isFinite() || actual != null && (!actual.isFinite() || actual < 0) -> Status.INVALID
            prediction.clipped -> Status.OUT_OF_RANGE
            actual == null -> Status.EXPECTED_ONLY
            reading.weather.irradiation < rules.minIrradiation || expected < rules.minExpected -> Status.LOW_LIGHT
            else -> null
        }
        if (blocked != null) {
            clearCounters()
            return Assessment(reading, blocked, expected).also { last = it }
        }
        val validExpected = checkNotNull(expected)
        val validActual = checkNotNull(actual)
        val loss = (validExpected - validActual).coerceAtLeast(0.0) / validExpected
        val status = when {
            active && loss <= rules.recoveryLoss -> {
                low++
                if (low >= rules.recoverySamples) {
                    clearCounters()
                    Status.NORMAL
                } else Status.RECOVERING
            }
            active -> {
                low = 0
                Status.INSPECT
            }
            loss >= rules.highLoss -> {
                high++
                active = reading.source != Source.MANUAL && high >= rules.alertSamples
                if (active) Status.INSPECT else Status.WATCH
            }
            else -> {
                high = 0
                Status.NORMAL
            }
        }
        val progress = if (status == Status.RECOVERING) low else high
        return Assessment(reading, status, validExpected, loss, validActual / validExpected, progress,
            warning = validExpected - validActual >= rules.warningLoss * validExpected).also { last = it }
    }
}

fun simulate(reading: Reading, severity: Double): Reading {
    require(severity in 0.0..0.8)
    return reading.copy(source = Source.LAB, original = reading.actual,
        actual = reading.actual?.times(1.0 - severity), severity = severity)
}

data class Quantized(val byte: Byte, val clipped: Boolean)

fun quantize(standardized: Float, scale: Double, zeroPoint: Int): Quantized {
    require(standardized.isFinite() && scale.isFinite() && scale > 0 && zeroPoint in -128..127)
    val rounded = floor(standardized.toDouble() / scale + 0.5) + zeroPoint
    return Quantized(rounded.coerceIn(-128.0, 127.0).toInt().toByte(), rounded !in -128.0..127.0)
}

package com.suncheck.edge

import com.suncheck.edge.domain.Detector
import com.suncheck.edge.domain.Prediction
import com.suncheck.edge.domain.Reading
import com.suncheck.edge.domain.Rules
import com.suncheck.edge.domain.Source
import com.suncheck.edge.domain.Status
import com.suncheck.edge.domain.Weather
import com.suncheck.edge.domain.calibratedBrightness
import com.suncheck.edge.domain.quantize
import com.suncheck.edge.domain.simulate
import com.suncheck.edge.domain.virtualWeather
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DetectorTest {
    private val detector = Detector(Rules(.05, 10.0, .25, .15, 3, 2))
    private val day = LocalDateTime.parse("2020-06-10T10:00:00")
    private val weather = Weather(.4, 30.0, 40.0)
    private val expectation = Prediction(100.0)

    private fun reading(step: Int, actual: Double?, source: Source = Source.REPLAY) =
        Reading("$step", day.plusMinutes(15L * step), weather, actual, source)

    @Test fun earlyWarningDoesNotAdvanceInspectionOrScoreMissingValues() {
        val d = Detector(Rules(.05, 10.0, .20, .10, 3, 2, warningLoss = .07))
        assertTrue(!d.assess(reading(0, 93.1), expectation).warning)
        val result = d.assess(reading(1, 92.9), expectation)
        assertTrue(result.warning)
        assertEquals(0, result.progress)
        assertTrue(!d.assess(reading(2, null), expectation).warning)
        assertTrue(!d.assess(reading(3, 0.0), Prediction(5.0)).warning)
    }

    @Test fun persistenceIgnoresDuplicatesAndRecoversOnExactBoundary() {
        assertEquals(Status.WATCH, detector.assess(reading(0, 75.0), expectation).status)
        assertEquals(1, detector.assess(reading(0, 1.0), expectation).progress)
        assertEquals(Status.WATCH, detector.assess(reading(1, 75.0), expectation).status)
        assertEquals(Status.INSPECT, detector.assess(reading(2, 75.0), expectation).status)
        assertEquals(Status.RECOVERING, detector.assess(reading(3, 85.0), expectation).status)
        assertEquals(Status.INSPECT, detector.assess(reading(4, 84.0), expectation).status)
        assertEquals(Status.RECOVERING, detector.assess(reading(5, 85.0), expectation).status)
        assertEquals(Status.NORMAL, detector.assess(reading(6, 85.0), expectation).status)
    }

    @Test fun gapManualAndLowLightResetTheDetector() {
        repeat(3) { detector.assess(reading(it, 40.0), expectation) }
        assertEquals(Status.WATCH, detector.assess(reading(4, 40.0), expectation).status)
        assertEquals(Status.LOW_LIGHT, detector.assess(reading(5, 0.0).copy(weather = weather.copy(irradiation = .01)), Prediction(0.0)).status)
        repeat(3) { assertEquals(Status.WATCH, detector.assess(reading(it, 50.0, Source.MANUAL), expectation).status) }
        assertEquals(Status.EXPECTED_ONLY, detector.assess(reading(3, null, Source.MANUAL), expectation).status)
        assertEquals(Status.INVALID, detector.assess(reading(4, Double.NaN, Source.MANUAL), expectation).status)
        assertEquals(Status.OUT_OF_RANGE, detector.assess(reading(5, 50.0, Source.MANUAL), Prediction(100.0, true)).status)
    }

    @Test fun simulationIsNonDestructiveAndQuantizationIsSigned() {
        val original = reading(0, 100.0)
        val lower = simulate(original, .35)
        assertEquals(original.weather, lower.weather)
        assertEquals(100.0, original.actual!!, 0.0)
        assertEquals(65.0, lower.actual!!, 1e-8)
        assertEquals(-1, quantize(-1.5f, 1.0, 0).byte.toInt())
        assertEquals(2, quantize(1.5f, 1.0, 0).byte.toInt())
        assertEquals(-128, quantize(-140f, 1.0, 0).byte.toInt())
        assertTrue(quantize(-140f, 1.0, 0).clipped)
    }

    @Test fun lightCalibrationRejectsWeakSpansAndKeepsTrainingWeatherTuples() {
        assertEquals(null, calibratedBrightness(10.0, 10.0, 12.0))
        assertEquals(null, calibratedBrightness(Double.NaN, 10.0, 110.0))
        assertEquals(0.0, calibratedBrightness(4.0, 10.0, 110.0))
        assertEquals(0.5, calibratedBrightness(60.0, 10.0, 110.0))
        assertEquals(1.0, calibratedBrightness(160.0, 10.0, 110.0))
        val records = listOf(Weather(.05, 20.0, 22.0), weather, Weather(.8, 32.0, 54.0))
        assertEquals(weather, virtualWeather(.5, records))
    }
}

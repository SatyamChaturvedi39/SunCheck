package com.suncheck.edge

import android.Manifest
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.suncheck.edge.benchmark.benchmark
import com.suncheck.edge.data.Assets
import com.suncheck.edge.data.HistoryEntry
import com.suncheck.edge.data.REPLAY_HEADER
import com.suncheck.edge.data.doubles
import com.suncheck.edge.data.historyCsv
import com.suncheck.edge.data.parseReadings
import com.suncheck.edge.domain.Detector
import com.suncheck.edge.domain.Source
import com.suncheck.edge.domain.Status
import com.suncheck.edge.domain.Weather
import com.suncheck.edge.domain.quantize
import com.suncheck.edge.domain.simulate
import com.suncheck.edge.inference.LitePower
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RuntimeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val source = Assets(context.assets)
    private val meta = source.metadata

    @Test fun signedInt8MatchesThePythonGoldenVectors() {
        val vectors = source.golden().getJSONArray("vectors")
        assertTrue(vectors.length() >= 30)
        LitePower(context.assets, meta, meta.int8).use { engine ->
            for (index in 0 until vectors.length()) {
                val vector = vectors.getJSONObject(index)
                val raw = vector.doubles("raw")
                val weather = Weather(raw[0], raw[1], raw[2])
                val values = meta.standardized(weather)
                val spec = meta.int8.input
                val expectedInput = vector.getJSONArray("input_int8")
                values.forEachIndexed { column, value ->
                    assertEquals(vector.getJSONArray("standardized").getDouble(column), value.toDouble(), 1e-7)
                    assertEquals(expectedInput.getInt(column), quantize(value, spec.scale, spec.zero).byte.toInt())
                }
                val prediction = engine.predict(weather)
                assertTrue(abs(checkNotNull(engine.lastOutputByte) - vector.getInt("output_int8")) <= 1)
                assertEquals(vector.getDouble("expected"), prediction.expected, meta.int8.output.scale * meta.powerRef + 1e-7)
                assertEquals(vector.getBoolean("clipped"), prediction.clipped)
            }
        }
    }

    @Test fun historicalAndFaultLabUseTheBundledModel() {
        val rows = source.replay()
        assertTrue(rows.any { it.weather.irradiation == 0.0 })
        val start = rows.indexOfFirst { it.id == meta.labStart }
        assertTrue(start >= 0)
        val detector = Detector(meta.rules)
        LitePower(context.assets, meta, meta.int8).use { engine ->
            val recent = rows.drop(start).take(3)
            val result = recent.map { row ->
                val simulated = simulate(row, .8)
                assertEquals(row.actual!! * .2, simulated.actual!!, 1e-7)
                assertEquals(Source.LAB, simulated.source)
                detector.assess(simulated, engine.predict(row.weather)).status
            }
            assertEquals(listOf(Status.WATCH, Status.WATCH, Status.INSPECT), result)
            val lowLight = rows.first { it.id == meta.cloudyStart }
            assertEquals(Status.LOW_LIGHT, detector.assess(lowLight, engine.predict(lowLight.weather)).status)
        }
    }

    @Test fun verifiedAssetsAndManifestWorkWithoutInternetPermission() {
        @Suppress("DEPRECATION")
        val permissions = context.packageManager.getPackageInfo(context.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertFalse(Manifest.permission.INTERNET in permissions)
        assertEquals(meta.id, source.metrics().getString("inverter_id"))
    }

    @Test fun recordsRealAndroidBenchmark() {
        val output = benchmark(context, meta, source.replay().map { it.weather })
        val models = output.getJSONObject("models")
        for (name in listOf("int8", "fp32", "qat")) {
            val timing = models.getJSONObject(name).getJSONObject("inference")
            assertEquals(600, timing.getInt("samples"))
            assertTrue(timing.getDouble("p95_ns") > 0)
        }
        val outputDir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
            ?.let(::File)?.apply { mkdirs() } ?: context.filesDir
        File(outputDir, "instrumented-benchmark.json").writeText(output.toString(2))
    }

    @Test fun importedSequenceReturnsAnExportableAssessmentAndRejectsDuplicateTime() {
        val values = "2020-06-12T10:00:00,${meta.plant},${meta.id},0.4,30.0,40.0,4000.0,USER_PROVIDED"
        val csv = "$REPLAY_HEADER\n$values\n"
        val row = parseReadings(csv.reader(), meta, Source.IMPORT).single()
        assertEquals(Source.IMPORT, row.source)
        assertThrows(IllegalArgumentException::class.java) { parseReadings("$csv$values\n".reader(), meta, Source.IMPORT) }
        LitePower(context.assets, meta, meta.int8).use { engine ->
            assertTrue(meta.supported(row.weather))
            val result = Detector(meta.rules).assess(row, engine.predict(row.weather))
            assertTrue(result.expected!! > 0.0)
            val exported = historyCsv(listOf(HistoryEntry.from(result, meta)))
            assertTrue(exported.contains("IMPORT,0.4,30.0,40.0,"))
            assertTrue(exported.contains(meta.int8.hash))
        }
    }
}

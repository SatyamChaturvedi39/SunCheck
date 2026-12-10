package com.suncheck.edge

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.suncheck.edge.data.*
import com.suncheck.edge.domain.*
import com.suncheck.edge.inference.LiteLight
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReportTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val meta = Assets(ctx.assets).metadata

    @Test fun screenshotReadingsMatchBundledModels() {
        val lines = ctx.assets.suncheckBytes("replay.csv").decodeToString().lines()
        SurveyStore(ctx).use { db ->
            fun day(date: String) = db.analyze(date, (listOf(lines.first()) +
                lines.drop(1).filter { it.startsWith(date) }).joinToString("\n"), false, meta)
            val report = day("2020-06-14")
            assertEquals(41, report.eligible)
            assertEquals(54, report.low)
            assertEquals(96, report.recording.rows.size)
            assertEquals(0L, report.missing)
            val event = report.episodes.single()
            fun time(i: Int) = report.recording.rows[i].time.toLocalTime().toString()
            assertEquals("11:00", time(event.start))
            assertEquals("11:30", time(event.trigger))
            assertEquals("13:45", time(event.end))
            assertEquals(0.0, report.recording.rows[event.trigger].actual, 0.0)
            assertEquals(8091.7, report.evidence[event.trigger]!!.expected!!, 0.05)
            assertEquals(1.0, report.evidence[event.trigger]!!.loss!!, 0.0)
            val midnight = day("2020-06-12").evidence.first()!!
            assertEquals(Status.LOW_LIGHT, midnight.status)
            assertEquals(0.0, midnight.expected!!, 0.0)
            assertEquals(0.0, midnight.reading.actual!!, 0.0)
            assertNull(midnight.loss)
        }
        LiteLight(ctx.assets).use { model ->
            repeat(2) { model.step(50000.0) }
            assertTrue(model.on)
            repeat(2) { model.step(87.4) }
            assertFalse(model.on)
        }
    }

    @Test fun sharedLightModelMatchesNotebookAndLedSequence() {
        LiteLight(ctx.assets).use { model ->
            val vectors = model.info.getJSONArray("vectors")
            for (i in 0 until vectors.length()) {
                val v = vectors.getJSONObject(i)
                val lux = if (v.isNull("lux")) null else v.getDouble("lux")
                assertEquals(v.getBoolean("on"),model.step(lux))
                if(lux != null) {
                    assertEquals(v.getInt("input"),model.inputByte)
                    assertTrue(kotlin.math.abs(v.getInt("output")-model.outputByte)<=1)
                }
            }
        }
    }
    @Test fun realInverterSequenceAndReviewSurviveReimport() {
        val csv = buildString {
            appendLine(REPLAY_HEADER)
            val time=java.time.LocalDateTime.parse("2024-03-01T10:00:00")
            listOf(2500,2500,2500,5121,5121).forEachIndexed { i,power ->
                appendLine("${time.plusMinutes(i*15L)},${meta.plant},${meta.id},0.4,30,40,$power,USER_PROVIDED")
            }
        }
        val key = SurveyStore(ctx).use { db ->
            val s = db.analyze("QA inspection",csv,false,meta)
            assertEquals(Episode(0,2,4,true),s.episodes.single())
            db.save(s,csv); db.annotate(s,s.episodes.single(),Review("Verified, with note",true))
            db.save(s,csv); s.key
        }
        SurveyStore(ctx).use { db ->
            val restored = db.load(key,meta)
            assertEquals(Review("Verified, with note",true),db.review(restored,restored.episodes.single()))
            assertEquals(1,db.recent().count { it.first == key })
        }
    }
    @Test fun rawRecordingHandlesMissingWeatherGapAndDuplicates() {
        val csv="timestamp,inverter_id,plant_id,actual_dc_power\n2026-02-03T10:00:00,X,Y,12\n2026-02-03T10:30:00,X,Y,14\n"
        SurveyStore(ctx).use { db ->
            val s=db.analyze("Other inverter",csv,false,meta)
            assertEquals(1L,s.missing);assertEquals(0,s.eligible);assertTrue(s.evidence.all { it==null })
        }
        assertThrows(IllegalArgumentException::class.java) { recording(csv+"2026-02-03T10:30:00,X,Y,14") }
    }
    @Test fun largeRawRecordingRetainsPartialWeatherAcrossReload() {
        val start=java.time.LocalDateTime.parse("2023-01-01T00:00:00")
        val provenance="A".repeat(230)
        val csv=buildString {
            appendLine("timestamp,inverter_id,plant_id,actual_dc_power,ambient_temperature,provenance")
            repeat(8500) { i -> appendLine("${start.plusMinutes(i*15L)},Other,Plant,12,25,$provenance") }
        }
        assertTrue(csv.length>2_097_152)
        SurveyStore(ctx).use { db ->
            val survey=db.analyze("QA long recording",csv,false,meta)
            db.save(survey,csv)
            try {
                val rows=db.load(survey.key,meta).recording.rows
                assertEquals(8500,rows.size)
                assertNull(rows.last().weather)
                assertEquals(25.0,rows.last().ambient!!,0.0)
            } finally {
                db.writableDatabase.delete("recordings","id=?",arrayOf(survey.key))
            }
        }
    }
}

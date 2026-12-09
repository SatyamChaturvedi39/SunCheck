package com.suncheck.edge.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.suncheck.edge.domain.*
import com.suncheck.edge.inference.LitePower
import java.time.Duration
import java.time.LocalDateTime

data class LogRow(val line: Int, val time: LocalDateTime, val actual: Double,
    val irradiation: Double?, val ambient: Double?, val module: Double?, val provenance: String) {
    val weather = if (irradiation != null && ambient != null && module != null) Weather(irradiation, ambient, module) else null
}
data class Recording(val plant: String, val inverter: String, val rows: List<LogRow>)
data class Episode(val start: Int, val trigger: Int, val end: Int, val recovered: Boolean)
data class Review(val note: String = "", val reviewed: Boolean = false)
data class Survey(val key: String, val title: String, val profile: String, val recording: Recording,
    val evidence: List<Assessment?>, val episodes: List<Episode>, val simulated: Boolean) {
    val missing = Duration.between(recording.rows.first().time, recording.rows.last().time).toMinutes() / 15 + 1 - recording.rows.size
    val eligible = evidence.count { it?.loss != null }
    val low = evidence.count { it?.status == Status.LOW_LIGHT }
}

fun recording(csv: String): Recording {
    val lines = csv.trimStart('\uFEFF').lineSequence().iterator()
    require(lines.hasNext()) { "This file is empty." }
    val header = lines.next().trim().split(',').map(String::trim)
    require(header.distinct().size == header.size) { "Duplicate column names." }
    val required = listOf("timestamp","plant_id","inverter_id","actual_dc_power")
    require(header.containsAll(required)) { "Required columns: ${required.joinToString()}." }
    val rows = mutableListOf<LogRow>()
    var plant = ""
    var inverter = ""
    var number = 1
    for (line in lines) {
        number++
        if (line.isBlank()) continue
        require(rows.size < 10000) { "Maximum 10,000 readings per recording." }
        val fields = line.trimEnd().split(',').map(String::trim)
        require(fields.size == header.size) { "Line $number has the wrong number of columns." }
        fun value(name: String) = fields.getOrNull(header.indexOf(name)).orEmpty()
        fun numeric(name: String): Double? {
            val v = value(name)
            if (v.isBlank()) return null
            return v.toDoubleOrNull()?.takeIf { it.isFinite() } ?: error("Line $number has invalid $name.")
        }
        val time = runCatching { LocalDateTime.parse(value("timestamp")) }.getOrNull()
            ?: error("Line $number needs an ISO local timestamp.")
        require(time.minute % 15 == 0 && time.second == 0 && time.nano == 0 &&
            (rows.isEmpty() || time.isAfter(rows.last().time))) { "Line $number has a duplicate, unordered or off-grid timestamp." }
        if (rows.isEmpty()) { plant = value("plant_id"); inverter = value("inverter_id") }
        require(plant.isNotBlank() && inverter.isNotBlank() && plant == value("plant_id") && inverter == value("inverter_id")) {
            "Line $number needs the same plant and inverter as the rest of the recording."
        }
        val actual = numeric("actual_dc_power")
        require(actual != null && actual >= 0) { "Line $number needs nonnegative observed power." }
        val irr = numeric("irradiation")
        require(irr == null || irr >= 0) { "Line $number has negative irradiation." }
        val air = numeric("ambient_temperature")
        val module = numeric("module_temperature")
        rows += LogRow(number,time,actual,irr,air,module,value("provenance").ifBlank { "USER_PROVIDED" })
    }
    require(rows.isNotEmpty()) { "The file contains a header only." }
    return Recording(plant,inverter,rows)
}

fun inspectEpisodes(rows: List<LogRow>, evidence: List<Assessment?>): List<Episode> {
    val result = mutableListOf<Episode>()
    var watch = -1
    var trigger = -1
    fun close(end: Int, recovered: Boolean) {
        if (trigger >= 0) result += Episode(watch,trigger,end,recovered)
        watch = -1
        trigger = -1
    }
    for (i in rows.indices) {
        if (i > 0 && rows[i-1].time.plusMinutes(15) != rows[i].time) close(i-1,false)
        when (evidence[i]?.status) {
            Status.WATCH -> if (watch < 0) watch = i
            Status.INSPECT -> if (trigger < 0) { trigger = i; if (watch < 0) watch = i }
            Status.RECOVERING -> Unit
            Status.NORMAL -> close(i,true)
            else -> close(i-1,false)
        }
    }
    close(rows.lastIndex,false)
    return result
}

class SurveyStore(private val context: Context) : SQLiteOpenHelper(context,"suncheck-surveys.db",null,1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE recordings(id TEXT PRIMARY KEY,title TEXT NOT NULL, csv TEXT NOT NULL, simulated INTEGER NOT NULL, opened INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE reviews(recording TEXT NOT NULL, start TEXT NOT NULL, note TEXT NOT NULL, reviewed INTEGER NOT NULL, PRIMARY KEY(recording,start))")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    fun analyze(title: String, csv: String, simulated: Boolean, meta: ModelMetadata): Survey {
        val log = recording(csv)
        val supported = log.inverter == meta.id && log.plant == meta.plant
        val profile = if (supported) meta.int8.hash else "raw"
        val key = sha256(("$profile|$simulated|" + csv).encodeToByteArray())
        val detector = Detector(meta.rules)
        val evidence = LitePower(context.assets,meta,meta.int8).use { engine ->
            log.rows.map { row ->
                val weather = row.weather
                if (!supported || weather == null) { detector.reset(); null }
                else {
                    val reading = Reading(row.time.toString(),row.time,weather,row.actual,if (simulated) Source.LAB else Source.IMPORT)
                    if (meta.supported(weather)) detector.assess(reading,engine.predict(weather))
                    else detector.assess(reading,null,Status.OUT_OF_RANGE)
                }
            }
        }
        return Survey(key,title,profile,log,evidence,inspectEpisodes(log.rows,evidence),simulated)
    }
    fun save(s: Survey, csv: String) {
        val data = ContentValues().apply {
            put("id",s.key); put("title",s.title); put("csv",csv); put("simulated",if (s.simulated) 1 else 0)
            put("opened",System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("recordings",null,data,SQLiteDatabase.CONFLICT_REPLACE).also { check(it != -1L) }
    }
    fun recent(): List<Pair<String,String>> = readableDatabase.rawQuery("SELECT id,title FROM recordings ORDER BY opened DESC",null).use { c ->
        buildList { while (c.moveToNext()) add(c.getString(0) to c.getString(1)) }
    }
    fun load(id: String, meta: ModelMetadata): Survey {
        val db = readableDatabase
        val (title, simulated, length) = db.rawQuery(
            "SELECT title,simulated,length(csv) FROM recordings WHERE id=?", arrayOf(id)
        ).use { cursor ->
            check(cursor.moveToFirst())
            Triple(cursor.getString(0), cursor.getInt(1) == 1, cursor.getInt(2))
        }
        // A valid 3 MB recording can exceed Android's single-row CursorWindow.
        val csv = buildString {
            for (offset in 1..length step 128000) {
                db.rawQuery("SELECT substr(csv,?,128000) FROM recordings WHERE id=?",
                    arrayOf(offset.toString(), id)).use { cursor ->
                    check(cursor.moveToFirst())
                    append(cursor.getString(0))
                }
            }
        }
        return analyze(title, csv, simulated, meta)
    }
    fun review(s: Survey, e: Episode): Review = readableDatabase.rawQuery("SELECT note,reviewed FROM reviews WHERE recording=? AND start=?",
        arrayOf(s.key,s.recording.rows[e.start].time.toString())).use { if (it.moveToFirst()) Review(it.getString(0),it.getInt(1)==1) else Review() }
    fun annotate(s: Survey, e: Episode, review: Review) {
        val values = ContentValues().apply { put("recording",s.key); put("start",s.recording.rows[e.start].time.toString())
            put("note",review.note); put("reviewed",if (review.reviewed) 1 else 0) }
        check(writableDatabase.insertWithOnConflict("reviews",null,values,SQLiteDatabase.CONFLICT_REPLACE) != -1L)
    }
}

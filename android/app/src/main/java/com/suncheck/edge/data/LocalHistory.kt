package com.suncheck.edge.data

import android.content.Context
import com.suncheck.edge.domain.Assessment
import com.suncheck.edge.domain.Source
import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject

private val HISTORY_HEADER = listOf("checked_at_utc", "source_timestamp", "source", "irradiation", "ambient_temperature",
    "module_temperature", "expected_dc_power", "observed_dc_power", "original_dc_power", "simulated_loss_fraction",
    "estimated_loss_fraction", "state", "inverter_id", "model_sha256")

data class HistoryEntry(val checkedAt: String, val sourceTime: String?, val source: String, val irradiation: Double,
                        val ambient: Double, val module: Double, val expected: Double?, val observed: Double?,
                        val original: Double?, val severity: Double, val loss: Double?, val state: String,
                        val inverter: String, val modelHash: String) {
    fun fields(): List<Any?> = listOf(checkedAt, sourceTime, source, irradiation, ambient, module, expected,
        observed, original, severity, loss, state, inverter, modelHash)

    companion object {
        fun from(result: Assessment, meta: ModelMetadata): HistoryEntry {
            val row = result.reading
            val source = if (row.source == Source.LAB && row.severity > 0) "SIMULATED_FAULT" else row.source.name
            return HistoryEntry(Instant.now().toString(), row.time?.toString(), source, row.weather.irradiation,
                row.weather.ambient, row.weather.module, result.expected, row.actual, row.original, row.severity,
                result.loss, result.status.label, meta.id, meta.int8.hash)
        }

        fun read(row: JSONArray): HistoryEntry = HistoryEntry(row.getString(0), row.stringOrNull(1), row.getString(2),
            row.getDouble(3), row.getDouble(4), row.getDouble(5), row.numberOrNull(6), row.numberOrNull(7),
            row.numberOrNull(8), row.getDouble(9), row.numberOrNull(10), row.getString(11), row.getString(12), row.getString(13))
    }
}

private fun JSONArray.stringOrNull(index: Int): String? = if (isNull(index)) null else getString(index)
private fun JSONArray.numberOrNull(index: Int): Double? = if (isNull(index)) null else getDouble(index)

class LocalHistory(context: Context) {
    private val preferences = context.getSharedPreferences("suncheck_history_v1", Context.MODE_PRIVATE)

    fun load(): List<HistoryEntry> = runCatching {
        val rows = JSONArray(preferences.getString("rows", "[]"))
        (maxOf(0, rows.length() - LIMIT) until rows.length()).map { HistoryEntry.read(rows.getJSONArray(it)) }
    }.getOrDefault(emptyList())

    fun save(entries: List<HistoryEntry>) {
        val rows = JSONArray()
        for (entry in entries.takeLast(LIMIT)) {
            val row = JSONArray()
            for (value in entry.fields()) row.put(value ?: JSONObject.NULL)
            rows.put(row)
        }
        preferences.edit().putString("rows", rows.toString()).apply()
    }

    companion object { const val LIMIT = 96 }
}

fun historyCsv(entries: List<HistoryEntry>): String = buildString {
    appendLine(HISTORY_HEADER.joinToString(","))
    for (entry in entries) appendLine(entry.fields().joinToString(",") { value ->
        val cell = value?.toString().orEmpty()
        if (cell.any { it in ",\"\r\n" }) "\"${cell.replace("\"", "\"\"")}\"" else cell
    })
}

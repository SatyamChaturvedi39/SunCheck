package com.suncheck.edge.data

import android.content.res.AssetManager
import com.suncheck.edge.domain.Reading
import com.suncheck.edge.domain.Rules
import com.suncheck.edge.domain.Source
import com.suncheck.edge.domain.Weather
import java.io.Reader
import java.security.MessageDigest
import java.time.LocalDateTime
import org.json.JSONObject

data class TensorSpec(val shape: List<Int>, val dtype: String, val scale: Double, val zero: Int)
data class ModelSpec(val file: String, val hash: String, val bytes: Int, val input: TensorSpec, val output: TensorSpec)
data class ModelMetadata(
    val id: String,
    val plant: String,
    val powerRef: Double,
    val mean: List<Double>,
    val std: List<Double>,
    val min: List<Double>,
    val max: List<Double>,
    val rules: Rules,
    val int8: ModelSpec,
    val fp32: ModelSpec,
    val qat: ModelSpec,
    val replayDay: String,
    val labStart: String,
    val cloudyStart: String,
    val linearSlope: Double,
    val linearIntercept: Double,
    val virtualWeather: List<Weather>,
) {
    fun supported(weather: Weather): Boolean = weather.values().withIndex().all { (index, value) ->
        value.isFinite() && value in min[index]..max[index]
    }

    fun standardized(weather: Weather): FloatArray = FloatArray(3).also { output -> standardize(weather, output) }

    fun standardize(weather: Weather, output: FloatArray) {
        output[0] = ((weather.irradiation - mean[0]) / std[0]).toFloat()
        output[1] = ((weather.ambient - mean[1]) / std[1]).toFloat()
        output[2] = ((weather.module - mean[2]) / std[2]).toFloat()
    }
}

private const val ROOT = "suncheck/"

fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

fun AssetManager.suncheckBytes(file: String): ByteArray = open(ROOT + file).use { it.readBytes() }

fun JSONObject.doubles(key: String): List<Double> = getJSONArray(key).let { array ->
    List(array.length()) { array.getDouble(it) }
}

private fun tensor(json: JSONObject) = TensorSpec(
    json.getJSONArray("shape").let { array -> List(array.length()) { array.getInt(it) } },
    json.getString("dtype"), json.getDouble("scale"), json.getInt("zero_point"),
)

private fun spec(json: JSONObject) = ModelSpec(json.getString("file"), json.getString("sha256"),
    json.getInt("bytes"), tensor(json.getJSONObject("input")), tensor(json.getJSONObject("output")))

class Assets(private val manager: AssetManager) {
    private val json = JSONObject(manager.suncheckBytes("model_meta.json").decodeToString())

    init {
        require(json.getInt("schema_version") == 1 && json.getString("provenance") == "KAGGLE_PLANT_1")
        val features = json.getJSONArray("features")
        require(List(features.length()) { features.getString(it) } == listOf("irradiation", "ambient_temperature", "module_temperature"))
    }

    val comparison = JSONObject(verified("comparison.json").decodeToString()).also {
        require(it.getInt("schema") == 1)
        for (key in listOf("int8", "fp32", "qat")) {
            val entry = it.getJSONObject("models").getJSONObject(key)
            require(entry.getString("sha256") == json.getJSONObject("asset_hashes").getString(entry.getString("file")))
        }
    }

    val metadata: ModelMetadata = run {
        val detector = json.getJSONObject("detector")
        val powerRef = json.getDouble("p_scale").also { require(it.isFinite() && it > 0) }
        val mean = json.doubles("mean")
        val std = json.doubles("std")
        val min = json.doubles("raw_min")
        val max = json.doubles("raw_max")
        require(listOf(mean, std, min, max).all { row -> row.size == 3 && row.all { it.isFinite() } })
        require(std.all { it > 0 } && min.indices.all { min[it] <= max[it] })
        val models = json.getJSONObject("models")
        val linear = json.getJSONObject("linear")
        val virtual = json.getJSONArray("virtual_weather")
        ModelMetadata(json.getString("inverter_id"), json.getString("plant_id"), powerRef, mean, std, min, max,
            Rules(detector.getDouble("min_irradiation"), detector.getDouble("min_expected_normalized") * powerRef,
                detector.getDouble("high_loss"), detector.getDouble("recovery_loss"),
                detector.getInt("alert_samples"), detector.getInt("recovery_samples"), json.getLong("sample_minutes"),
                comparison.getDouble("threshold").also { require(it > 0 && it < 1) }),
            spec(models.getJSONObject("int8")), spec(models.getJSONObject("fp32")), spec(comparison.getJSONObject("models").getJSONObject("qat")),
            json.getString("replay_day"), json.getString("lab_start"), json.getString("cloudy_start"),
            linear.getDouble("slope"), linear.getDouble("intercept"),
            List(virtual.length()) { index -> virtual.getJSONArray(index).let { Weather(it.getDouble(0), it.getDouble(1), it.getDouble(2)) } })
    }

    private fun verified(file: String): ByteArray = manager.suncheckBytes(file).also {
        require(sha256(it) == json.getJSONObject("asset_hashes").getString(file)) { "Asset failed verification: $file" }
    }

    fun replay(): List<Reading> = verified("replay.csv").decodeToString().reader().use {
        parseReadings(it, metadata, Source.REPLAY)
    }

    fun metrics(): JSONObject = JSONObject(verified("metrics.json").decodeToString()).also { metrics ->
        metrics.put("comparison", comparison)
        val hashes = metrics.getJSONObject("model_hashes")
        require(hashes.getString("int8") == metadata.int8.hash && hashes.getString("fp32") == metadata.fp32.hash)
    }

    fun golden(): JSONObject = JSONObject(verified("golden_vectors.json").decodeToString())
}

const val REPLAY_HEADER = "timestamp,plant_id,inverter_id,irradiation,ambient_temperature,module_temperature,actual_dc_power,provenance"

fun parseReadings(reader: Reader, meta: ModelMetadata, source: Source): List<Reading> {
    require(source == Source.REPLAY || source == Source.IMPORT)
    val input = reader.buffered()
    require(input.readLine()?.trimStart('\uFEFF') == REPLAY_HEADER) { "CSV header does not match the SunCheck reading format." }
    val rows = mutableListOf<Reading>()
    input.lineSequence().filter { it.isNotBlank() }.forEachIndexed { index, line ->
        require(index < 10_000) { "CSV exceeds 10,000 readings." }
        val v = line.split(',')
        require(v.size == 8 && v[1] == meta.plant && v[2] == meta.id && v[7].isNotBlank() &&
            (source != Source.REPLAY || v[7] == "KAGGLE_PLANT_1")) { "Invalid source or inverter at row ${index + 2}." }
        val time = LocalDateTime.parse(v[0])
        require(time.minute % 15 == 0 && time.second == 0 && time.nano == 0 &&
            (rows.lastOrNull()?.time?.isBefore(time) ?: true)) { "Readings must be unique and ordered on 15-minute boundaries." }
        val values = v.subList(3, 7).map { it.toDouble() }
        require(values.all { it.isFinite() } && values[0] >= 0 && values[3] >= 0) { "Invalid numeric value at row ${index + 2}." }
        rows += Reading(v[0], time, Weather(values[0], values[1], values[2]), values[3], source)
    }
    require(rows.isNotEmpty()) { "CSV contains no readings." }
    return rows
}

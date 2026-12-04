package com.suncheck.edge.benchmark

import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.SystemClock
import com.suncheck.edge.BuildConfig
import com.suncheck.edge.data.ModelMetadata
import com.suncheck.edge.data.ModelSpec
import com.suncheck.edge.domain.Weather
import com.suncheck.edge.domain.quantize
import com.suncheck.edge.inference.LitePower
import java.io.File
import java.time.Instant
import kotlin.math.ceil
import org.json.JSONArray
import org.json.JSONObject
import org.tensorflow.lite.TensorFlowLite

private const val WARMUPS = 20
private const val TIMED = 200
private const val RUNS = 3

fun benchmark(context: Context, meta: ModelMetadata, candidates: List<Weather>): JSONObject {
    val tensor = meta.int8.input
    val inputs = candidates.filter { weather -> meta.supported(weather) &&
        meta.standardized(weather).none { quantize(it, tensor.scale, tensor.zero).clipped } }
    check(inputs.isNotEmpty()) { "The benchmark has no supported weather vectors." }
    val specs = mapOf("int8" to meta.int8, "fp32" to meta.fp32)
    val records = specs.keys.associateWith { mutableListOf<Run>() }
    val order = JSONArray()
    repeat(RUNS) { index ->
        val sequence = if (index % 2 == 0) listOf("int8", "fp32") else listOf("fp32", "int8")
        order.put(JSONArray(sequence))
        for (key in sequence) records.getValue(key) += runModel(context, meta, specs.getValue(key), inputs)
    }
    val models = JSONObject()
    for ((key, runs) in records) {
        val spec = specs.getValue(key)
        models.put(key, JSONObject().put("hash", spec.hash).put("model_bytes", spec.bytes)
            .put("load", timing(runs.map { it.load }))
            .put("inference", timing(runs.flatMap { it.invocation.asList() }))
            .put("end_to_end", timing(runs.flatMap { it.endToEnd.asList() }))
            .put("runs", JSONArray(runs.map { run ->
                JSONObject().put("load_ns", run.load).put("inference", timing(run.invocation.asList()))
                    .put("end_to_end", timing(run.endToEnd.asList()))
                    .put("output_sum", run.consumed)
                    .put("process_pss_before_kib", run.pssBefore ?: JSONObject.NULL)
                    .put("process_pss_after_kib", run.pssAfter ?: JSONObject.NULL)
                    .put("process_pss_delta_kib", if (run.pssBefore != null && run.pssAfter != null)
                        run.pssAfter - run.pssBefore else JSONObject.NULL)
            })))
    }
    val emulator = Build.FINGERPRINT.contains("generic") || Build.HARDWARE.contains("ranchu") || Build.MODEL.contains("sdk_gphone")
    return JSONObject().put("schema_version", 1).put("timestamp_utc", Instant.now().toString())
        .put("device", "${Build.MANUFACTURER} ${Build.MODEL}").put("emulator", emulator)
        .put("android", Build.VERSION.RELEASE).put("api", Build.VERSION.SDK_INT)
        .put("abi", Build.SUPPORTED_ABIS.firstOrNull()).put("app_version", BuildConfig.VERSION_NAME)
        .put("runtime_artifact", "LiteRT ${BuildConfig.LITERT_VERSION}")
        .put("runtime_version", TensorFlowLite.runtimeVersion()).put("backend", "Bundled CPU Interpreter")
        .put("threads", 1).put("delegates", "none; XNNPACK disabled")
        .put("warmups_per_run", WARMUPS).put("timed_per_run", TIMED).put("runs_per_model", RUNS)
        .put("valid_input_vectors", inputs.size).put("run_order", order)
        .put("memory_scope", "Whole app process PSS; includes runtime and the dashboard interpreter when present")
        .put("load_scope", "New interpreter including asset verification; OS file cache may be warm")
        .put("apk_bytes", File(context.applicationInfo.sourceDir).length()).put("models", models)
}

private data class Run(val load: Long, val invocation: LongArray, val endToEnd: LongArray,
                       val consumed: Double, val pssBefore: Int?, val pssAfter: Int?)

private fun pss(): Int? = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss.takeIf { it > 0 }

private fun runModel(context: Context, meta: ModelMetadata, model: ModelSpec, inputs: List<Weather>): Run {
    val invocation = LongArray(TIMED)
    val total = LongArray(TIMED)
    val before = pss()
    val start = SystemClock.elapsedRealtimeNanos()
    return LitePower(context.assets, meta, model).use { engine ->
        val load = SystemClock.elapsedRealtimeNanos() - start
        repeat(WARMUPS) { engine.predict(inputs[it % inputs.size]) }
        var consumed = 0.0
        repeat(TIMED) { index ->
            val weather = inputs[index % inputs.size]
            val time = SystemClock.elapsedRealtimeNanos()
            val prediction = engine.predict(weather)
            total[index] = SystemClock.elapsedRealtimeNanos() - time
            invocation[index] = engine.lastInvokeNs
            consumed += prediction.expected
        }
        check(consumed.isFinite())
        Run(load, invocation, total, consumed, before, pss())
    }
}

private fun timing(values: List<Long>): JSONObject {
    val ordered = values.sorted()
    val upper = ordered.size / 2
    val median = if (ordered.size % 2 == 0) (ordered[upper - 1] + ordered[upper]) / 2.0 else ordered[upper].toDouble()
    return JSONObject().put("samples", ordered.size).put("median_ns", median)
        .put("p95_ns", ordered[ceil(ordered.size * .95).toInt() - 1])
        .put("min_ns", ordered.first()).put("max_ns", ordered.last())
}

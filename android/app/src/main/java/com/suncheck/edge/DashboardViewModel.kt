package com.suncheck.edge

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.suncheck.edge.benchmark.benchmark
import com.suncheck.edge.data.Assets
import com.suncheck.edge.data.HistoryEntry
import com.suncheck.edge.data.LocalHistory
import com.suncheck.edge.data.ModelMetadata
import com.suncheck.edge.data.parseReadings
import com.suncheck.edge.domain.Assessment
import com.suncheck.edge.domain.Detector
import com.suncheck.edge.domain.Reading
import com.suncheck.edge.domain.Source
import com.suncheck.edge.domain.Status
import com.suncheck.edge.domain.Weather
import com.suncheck.edge.domain.simulate
import com.suncheck.edge.domain.virtualWeather
import com.suncheck.edge.inference.LitePower
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

enum class Page(val label: String) {
    REPLAY("Replay"), LAB("Simulate"), MANUAL("Manual"), MODEL("Model"),
    LIGHT("Virtual panel"), IMPORT("Import CSV"), HISTORY("History"),
}
enum class Preset(val label: String, val loss: Double) {
    ORIGINAL("Original output", 0.0), CLOUDY("Low light", 0.0),
    SOILING("35% drop", .35), SHADE("50% drop", .50),
}

data class Feed(val cursor: Int = 0, val history: List<Assessment> = emptyList(), val speed: Int = 1,
                val playing: Boolean = false, val finished: Boolean = false)

data class DashboardState(
    val page: Page = Page.REPLAY,
    val metadata: ModelMetadata? = null,
    val metrics: JSONObject? = null,
    val error: String? = null,
    val days: List<String> = emptyList(),
    val replayDay: String = "",
    val replay: Feed = Feed(),
    val guided: Boolean = true,
    val lab: Feed = Feed(),
    val preset: Preset = Preset.ORIGINAL,
    val severity: Double = 0.0,
    val manual: Assessment? = null,
    val busy: Boolean = false,
    val benchmarking: Boolean = false,
    val measured: JSONObject? = null,
    val savedReadings: List<HistoryEntry> = emptyList(),
    val imported: Feed = Feed(),
    val importedCount: Int = 0,
    val lightTrace: List<Assessment> = emptyList(),
)

class DashboardViewModel(application: Application) : AndroidViewModel(application) {
    private val mutable = MutableStateFlow(DashboardState())
    val state = mutable.asStateFlow()
    private val worker = Dispatchers.IO.limitedParallelism(1)
    private val context = application.applicationContext
    private var model: LitePower? = null // Accessed only on worker.
    private var playback: Job? = null
    private var lightTask: Job? = null
    private var lightSequence = 0L
    private var playbackRevision = 0
    private var readings: List<Reading> = emptyList()
    private var days: Map<String, List<Reading>> = emptyMap()
    private var importedRows: List<Reading> = emptyList()
    private val detectors = mutableMapOf<Page, Detector>()
    private val history = LocalHistory(context)
    private val benchmarkFile = File(application.filesDir, "benchmark.json")

    init {
        viewModelScope.launch {
            try {
                val (meta, replay, metrics) = withContext(worker) {
                    val assets = Assets(context.assets)
                    val assetMeta = assets.metadata
                    val rows = assets.replay()
                    val report = assets.metrics()
                    model = LitePower(context.assets, assetMeta, assetMeta.int8)
                    Triple(assetMeta, rows, report)
                }
                readings = replay
                days = replay.groupBy { it.id.substringBefore('T') }
                for (page in Page.entries) detectors[page] = Detector(meta.rules)
                val (cached, saved) = withContext(worker) {
                    val recorded = runCatching { JSONObject(benchmarkFile.readText()) }.getOrNull()?.takeIf {
                        it.optJSONObject("models")?.optJSONObject("int8")?.optString("hash") == meta.int8.hash &&
                            it.optJSONObject("models")?.optJSONObject("fp32")?.optString("hash") == meta.fp32.hash &&
                            it.optJSONObject("models")?.optJSONObject("qat")?.optString("hash") == meta.qat.hash &&
                            it.optString("app_version") == BuildConfig.VERSION_NAME
                    }
                    recorded to history.load()
                }
                mutable.update { it.copy(metadata = meta, metrics = metrics, days = days.keys.toList(),
                    replayDay = meta.replayDay, lab = Feed(cursor = labStart(meta.labStart)), measured = cached,
                    savedReadings = saved) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                fail(failure)
            } catch (failure: LinkageError) {
                fail(failure)
            }
        }
    }

    fun open(page: Page) {
        if (page == state.value.page) return
        pause()
        mutable.update { it.copy(page = page, error = null) }
    }

    fun day(value: String) {
        if (value !in days || value == state.value.replayDay) return
        pause()
        detectors.getValue(Page.REPLAY).reset()
        mutable.update { it.copy(replayDay = value, replay = Feed(speed = it.replay.speed)) }
        step()
    }

    fun labMode(guided: Boolean) {
        if (state.value.page != Page.LAB || state.value.guided == guided) return
        preset(Preset.ORIGINAL)
        reset()
        mutable.update { it.copy(guided = guided) }
    }

    fun guidedStep() {
        val current = state.value
        if (current.page != Page.LAB || !current.guided || current.busy || playback?.isActive == true) return
        val rules = current.metadata?.rules ?: return
        val count = current.lab.history.size
        if (count >= rules.alertSamples + rules.recoverySamples) {
            restore()
            reset()
            return
        }
        preset(if (count < rules.alertSamples) Preset.SHADE else Preset.ORIGINAL)
        step()
    }

    fun jumpToEleven() {
        val now = state.value
        if (now.page != Page.REPLAY || now.busy) return
        val index = days[now.replayDay]?.indexOfFirst { (it.time?.hour ?: -1) >= 11 } ?: return
        if (index < 0) return
        pause()
        detectors.getValue(Page.REPLAY).reset()
        mutable.update { it.copy(replay = Feed(cursor = index, speed = it.replay.speed)) }
        step()
    }

    fun preset(value: Preset) {
        val previous = state.value
        val switchedWeather = (previous.preset == Preset.CLOUDY) != (value == Preset.CLOUDY)
        if (switchedWeather) {
            pause()
            detectors.getValue(Page.LAB).reset()
        }
        mutable.update { it.copy(preset = value, severity = value.loss,
            lab = if (switchedWeather) Feed(labStart(value == Preset.CLOUDY), speed = it.lab.speed) else it.lab) }
    }

    fun severity(value: Double) {
        mutable.update { it.copy(severity = value.coerceIn(0.0, .8)) }
    }

    fun restore() {
        mutable.update { it.copy(severity = 0.0, preset = if (it.preset == Preset.CLOUDY) it.preset else Preset.ORIGINAL) }
    }

    fun speed(value: Int) {
        val page = state.value.page
        if (value in listOf(1, 2, 5) && page.isFeed()) updateFeed(page) { it.copy(speed = value) }
    }

    fun reset() {
        val page = state.value.page
        if (!page.isFeed()) return
        pause()
        detectors.getValue(page).reset()
        val start = if (page == Page.LAB) labStart(state.value.preset == Preset.CLOUDY) else 0
        updateFeed(page) { Feed(cursor = start, speed = it.speed) }
    }

    fun step() {
        val page = state.value.page
        if (!page.isFeed() || playback?.isActive == true || state.value.busy) return
        playback = viewModelScope.launch { guarded { next(page) } }
    }

    fun play() {
        val page = state.value.page
        if (!page.isFeed() || playback?.isActive == true || state.value.busy || state.value.feed(page).finished) return
        updateFeed(page) { it.copy(playing = true) }
        val revision = ++playbackRevision
        playback = viewModelScope.launch {
            try {
                guarded {
                    while (next(page)) delay(1000L / state.value.feed(page).speed)
                }
            } finally {
                if (revision == playbackRevision) updateFeed(page) { it.copy(playing = false) }
            }
        }
    }

    fun pause() {
        playbackRevision++
        playback?.cancel()
        playback = null
        lightTask?.cancel()
        lightTask = null
        mutable.update { it.copy(replay = it.replay.copy(playing = false), lab = it.lab.copy(playing = false),
            imported = it.imported.copy(playing = false)) }
    }

    private suspend fun next(page: Page): Boolean {
        val now = state.value
        val meta = now.metadata ?: return false
        val feed = now.feed(page)
        val rows = when (page) {
            Page.LAB -> readings
            Page.IMPORT -> importedRows
            else -> days[now.replayDay].orEmpty()
        }
        val row = rows.getOrNull(feed.cursor) ?: return false
        val reading = if (page == Page.LAB) simulate(row, now.severity) else row
        val result = assess(reading, meta, detectors.getValue(page))
        val end = feed.cursor + 1 >= rows.size
        updateFeed(page) { current -> current.copy(cursor = feed.cursor + 1,
            history = (current.history + result).takeLast(48), finished = end) }
        record(result, meta)
        return !end
    }

    fun analyze(weather: Weather, actual: Double?) {
        val meta = state.value.metadata ?: return
        if (state.value.busy) return
        mutable.update { it.copy(busy = true, error = null, manual = null) }
        viewModelScope.launch {
            try {
                guarded {
                    val result = assess(Reading("manual", null, weather, actual, Source.MANUAL), meta, Detector(meta.rules))
                    mutable.update { it.copy(manual = result) }
                    record(result, meta)
                }
            } finally {
                mutable.update { it.copy(busy = false) }
            }
        }
    }

    fun importFile(uri: Uri) {
        val meta = state.value.metadata ?: return
        if (state.value.busy) return
        pause()
        mutable.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                guarded {
                    val loaded = withContext(worker) {
                        val bytes = checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                            val output = ByteArrayOutputStream()
                            val buffer = ByteArray(8192)
                            var count = input.read(buffer)
                            while (count != -1) {
                                require(output.size() + count <= 2_097_152) { "CSV exceeds 2 MiB." }
                                output.write(buffer, 0, count)
                                count = input.read(buffer)
                            }
                            output.toByteArray()
                        }
                        bytes.decodeToString(throwOnInvalidSequence = true).reader().use { parseReadings(it, meta, Source.IMPORT) }
                    }
                    detectors.getValue(Page.IMPORT).reset()
                    importedRows = loaded
                    mutable.update { it.copy(imported = Feed(), importedCount = loaded.size) }
                }
            } finally {
                mutable.update { it.copy(busy = false) }
            }
        }
    }

    fun analyzeLight(brightness: Double, loss: Double) {
        val now = state.value
        val meta = now.metadata ?: return
        if (now.page != Page.LIGHT || now.busy || lightTask?.isActive == true) return
        val weather = virtualWeather(brightness, meta.virtualWeather)
        val original = (meta.linearSlope * weather.irradiation + meta.linearIntercept).coerceAtLeast(0.0) * meta.powerRef
        val row = Reading("light-${++lightSequence}", null, weather, original * (1 - loss), Source.LIGHT, original, loss)
        lightTask = viewModelScope.launch {
            guarded {
                val result = assess(row, meta, detectors.getValue(Page.LIGHT))
                mutable.update { it.copy(lightTrace = (it.lightTrace + result).takeLast(48)) }
                record(result, meta)
            }
        }
    }

    fun resetLight() {
        lightTask?.cancel()
        lightTask = null
        detectors.getValue(Page.LIGHT).reset()
        mutable.update { it.copy(lightTrace = emptyList()) }
    }

    private fun record(result: Assessment, meta: ModelMetadata) {
        val entries = (state.value.savedReadings + HistoryEntry.from(result, meta)).takeLast(LocalHistory.LIMIT)
        mutable.update { it.copy(savedReadings = entries) }
        viewModelScope.launch(worker) {
            runCatching { history.save(entries) }.onFailure { failure ->
                android.util.Log.w("SunCheck", "Could not save reading history", failure)
            }
        }
    }

    private suspend fun assess(reading: Reading, meta: ModelMetadata, engine: Detector): Assessment {
        if (!reading.weather.values().all { it.isFinite() } || reading.weather.irradiation < 0) {
            return engine.assess(reading, null, Status.INVALID)
        }
        if (!meta.supported(reading.weather)) return engine.assess(reading, null, Status.OUT_OF_RANGE)
        val result = withContext(worker) { checkNotNull(model).predict(reading.weather) }
        return engine.assess(reading, result)
    }

    fun runBenchmark() {
        val meta = state.value.metadata ?: return
        if (state.value.busy) return
        pause()
        mutable.update { it.copy(busy = true, benchmarking = true, error = null) }
        viewModelScope.launch {
            try {
                guarded {
                    val output = withContext(worker) {
                        benchmark(context, meta, readings.map { it.weather }).also { result ->
                            benchmarkFile.writeText(result.toString(2))
                        }
                    }
                    mutable.update { it.copy(measured = output) }
                }
            } finally {
                mutable.update { it.copy(busy = false, benchmarking = false) }
            }
        }
    }

    private fun labStart(cloudy: Boolean): Int {
        val meta = state.value.metadata
        return labStart(if (cloudy) meta?.cloudyStart else meta?.labStart)
    }

    private fun labStart(id: String?): Int = readings.indexOfFirst { it.id == id }.coerceAtLeast(0)

    private fun updateFeed(page: Page, action: (Feed) -> Feed) {
        mutable.update {
            when (page) {
                Page.LAB -> it.copy(lab = action(it.lab))
                Page.IMPORT -> it.copy(imported = action(it.imported))
                else -> it.copy(replay = action(it.replay))
            }
        }
    }

    private fun DashboardState.feed(page: Page): Feed = when (page) {
        Page.LAB -> lab
        Page.IMPORT -> imported
        else -> replay
    }
    private fun Page.isFeed(): Boolean = this == Page.REPLAY || this == Page.LAB || this == Page.IMPORT

    private suspend fun guarded(action: suspend () -> Unit) {
        try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            fail(failure)
        } catch (failure: LinkageError) {
            fail(failure)
        }
    }

    private fun fail(failure: Throwable) {
        android.util.Log.e("SunCheck", "Local operation failed", failure)
        mutable.update { it.copy(error = failure.message ?: "The local operation failed.") }
    }

    override fun onCleared() {
        pause()
        CoroutineScope(worker).launch { model?.close(); model = null }
        super.onCleared()
    }
}

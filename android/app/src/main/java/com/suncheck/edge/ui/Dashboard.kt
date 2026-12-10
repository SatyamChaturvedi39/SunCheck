package com.suncheck.edge.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suncheck.edge.BuildConfig
import com.suncheck.edge.DashboardState
import com.suncheck.edge.DashboardViewModel
import com.suncheck.edge.Feed
import com.suncheck.edge.Page
import com.suncheck.edge.Preset
import com.suncheck.edge.data.ModelMetadata
import com.suncheck.edge.domain.Assessment
import com.suncheck.edge.domain.Rules
import com.suncheck.edge.domain.Source
import com.suncheck.edge.domain.Status
import com.suncheck.edge.domain.Weather
import java.time.Duration
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
fun Dashboard(viewModel: DashboardViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.pause() }
    val selectedTab = when (state.page) {
        Page.LIGHT -> Page.LAB
        Page.IMPORT, Page.HISTORY -> Page.REPLAY
        else -> state.page
    }
    BackHandler(enabled = selectedTab != state.page) { viewModel.open(selectedTab) }
    Column(Modifier.fillMaxSize()) {
        androidx.compose.material3.ScrollableTabRow(
            selectedTabIndex = listOf(Page.LAB,Page.REPLAY,Page.MANUAL,Page.MODEL).indexOf(selectedTab).coerceAtLeast(0),
            edgePadding=12.dp) {
            listOf(Page.LAB,Page.REPLAY,Page.MANUAL,Page.MODEL).forEach { page ->
                androidx.compose.material3.Tab(selected=page==selectedTab,onClick={viewModel.open(page)},
                    text={Text(if(page==Page.LAB) "Fault lab" else page.label)})
            }
        }
        val meta = state.metadata
        key(state.page) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (state.page != Page.LAB) item { Masthead(meta) }
                state.error?.let { error -> item { Panel { Text(error, color = MaterialTheme.colorScheme.error) } } }
                if (meta == null && state.error == null) item { CircularProgressIndicator() }
                if (meta != null) when (state.page) {
                    Page.REPLAY -> {
                        item { ReplayHeader(state, viewModel) }
                        item { Playback(state.replay, state.busy, viewModel) }
                        item { Result(state.replay.history.lastOrNull(), meta.rules) }
                        if (state.replay.history.isNotEmpty()) item { PowerChart(state.replay.history) }
                        item { LocalTools(viewModel) }
                    }
                    Page.LAB -> {
                        item { LabHeader(state, viewModel) }
                        item { Playback(state.lab, state.busy, viewModel) }
                        if (state.lab.history.isNotEmpty()) item { PowerChart(state.lab.history, true) }
                        item { Result(state.lab.history.lastOrNull(), meta.rules) }
                        item { Panel { OutlinedButton(onClick = { viewModel.open(Page.LIGHT) }) { Text("Open Light Lab") } } }
                    }
                    Page.MANUAL -> item { Manual(meta, state, viewModel) }
                    Page.MODEL -> item { ModelScreen(meta, state, viewModel) }
                    Page.LIGHT -> item { LightLab(state, meta, viewModel) }
                    Page.IMPORT -> {
                        item { ImportHeader(state, meta, viewModel) }
                        if (state.importedCount > 0) {
                            item { Playback(state.imported, state.busy, viewModel) }
                            item { Result(state.imported.history.lastOrNull(), meta.rules) }
                            item { PowerChart(state.imported.history) }
                        }
                    }
                    Page.HISTORY -> {
                        item { HistoryHeader(state.savedReadings) }
                        items(state.savedReadings.asReversed()) { entry -> HistoryRow(entry) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Masthead(meta: ModelMetadata?) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(24.dp)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text("SunCheck Edge", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold)
        Text("Power estimates run offline on this phone", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (meta != null) Text("Plant ${meta.plant} · Inverter ${meta.id}", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun Panel(content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    }
}

@Composable
internal fun Heading(value: String) {
    Text(value, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
}

@Composable
private fun ReplayHeader(state: DashboardState, viewModel: DashboardViewModel) {
    var menu by remember { mutableStateOf(false) }
    Panel {
        Heading("Historical replay")
        Text("Replay a real day from this inverter. Step shows the next 15-minute reading. Play advances automatically.")
        Box {
            OutlinedButton(onClick = { menu = true }) { Text("Date ${state.replayDay}  ▾") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                state.days.forEach { day -> DropdownMenuItem(text = { Text(day) }, onClick = { menu = false; viewModel.day(day) }) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LabHeader(state: DashboardState, viewModel: DashboardViewModel) {
    Panel {
        Heading("Virtual Solar Lab")
        Text("Try Partial shading, then tap Step to see how the inverter would look with half its recorded output. The weather stays the same.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Preset.entries.forEach { value ->
                FilterChip(selected = state.preset == value, onClick = { viewModel.preset(value) }, label = { Text(value.label) })
            }
        }
        Text("Next reading · ${percent(state.severity)} simulated loss", fontWeight = FontWeight.SemiBold)
        Slider(value = state.severity.toFloat(), onValueChange = { viewModel.severity(it.toDouble()) }, valueRange = 0f..0.8f,
            modifier = Modifier.semantics { contentDescription = "Simulated power loss" })
        OutlinedButton(onClick = viewModel::restore, enabled = state.severity > 0) { Text("Restore observed power") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Playback(feed: Feed, busy: Boolean, viewModel: DashboardViewModel) {
    Panel {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { if (feed.playing) viewModel.pause() else viewModel.play() }, enabled = !busy && !feed.finished) {
                Text(if (feed.playing) "Pause" else "Play")
            }
            OutlinedButton(onClick = viewModel::step, enabled = !feed.playing && !feed.finished && !busy) { Text("Step") }
            OutlinedButton(onClick = viewModel::reset) { Text("Reset") }
            for (speed in listOf(1, 2, 5)) FilterChip(selected = speed == feed.speed,
                onClick = { viewModel.speed(speed) }, label = { Text("${speed}×") })
        }
        Text(if (feed.finished) "End of sequence" else "${feed.speed}× plays ${feed.speed} ${if (feed.speed == 1) "reading" else "readings"} per second", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun Result(data: Assessment?, rules: Rules) {
    Panel {
        if (data == null) {
            Text("Use Play or Step to analyze a reading.")
            return@Panel
        }
        Text(when (data.reading.source) {
            Source.REPLAY -> "Historical observation"
            Source.LAB -> if (data.reading.severity > 0) "Simulated fault · ${percent(data.reading.severity)} reduction" else "Unmodified historical baseline"
            Source.MANUAL -> "Manual · user provided"
            Source.LIGHT -> "Virtual PV power"
            Source.IMPORT -> "Imported · user provided"
        }, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
        data.reading.time?.let { Text(it.toString().replace('T', ' ') + " · source time", style = MaterialTheme.typography.bodySmall) }
        Surface(color = when (data.status) {
            Status.INSPECT, Status.INVALID -> MaterialTheme.colorScheme.errorContainer
            Status.WATCH, Status.RECOVERING -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.secondaryContainer
        }, shape = RoundedCornerShape(12.dp)) {
            Text(data.status.label, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), fontWeight = FontWeight.Bold,
                color = when (data.status) {
                    Status.INSPECT, Status.INVALID -> MaterialTheme.colorScheme.onErrorContainer
                    Status.WATCH, Status.RECOVERING -> MaterialTheme.colorScheme.onPrimaryContainer
                    else -> MaterialTheme.colorScheme.onSecondaryContainer
                })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Metric("Expected", number(data.expected), Modifier.weight(1f))
            Metric("Observed", number(data.reading.actual), Modifier.weight(1f))
            Metric("Loss", data.loss?.let(::percent) ?: "—", Modifier.weight(1f))
        }
        Text("Power in dataset units", style = MaterialTheme.typography.bodySmall)
        data.performance?.let { Text("Observed / expected ${percent(it)}", style = MaterialTheme.typography.bodySmall) }
        HorizontalDivider()
        Text(explanation(data, rules))
        val weather = data.reading.weather
        Text("Irradiation ${number(weather.irradiation, 3)} dataset units · Ambient ${number(weather.ambient)} °C · Module ${number(weather.module)} °C",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Metric(title: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)).padding(8.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium)
        Text(value, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
    }
}

private fun explanation(data: Assessment, rules: Rules): String = when (data.status) {
    Status.INVALID -> "Check that the reading contains finite weather values and nonnegative observed power."
    Status.OUT_OF_RANGE -> "The weather is outside the model’s supported range or saturated during quantization. Assessment is unavailable."
    Status.EXPECTED_ONLY -> "This is the weather estimate. Add the inverter’s measured power to see the difference."
    Status.LOW_LIGHT -> "Sunlight or expected output is too low for a meaningful comparison. The dash means the loss percentage was skipped."
    Status.NORMAL -> "There is no current underperformance alert. Review the observed and expected values for this reading."
    Status.WATCH -> if (data.reading.source == Source.MANUAL) "Loss reached ${percent(rules.highLoss)}. A single reading supports Watch."
        else "Loss reached ${percent(rules.highLoss)}. ${data.progress} of ${rules.alertSamples} consecutive readings toward inspection."
    Status.INSPECT -> "Persistent underperformance. Check for shading, soiling, equipment problems or a mismatch with the model before cleaning."
    Status.RECOVERING -> "Loss is at or below ${percent(rules.recoveryLoss)}. ${data.progress} of ${rules.recoverySamples} readings toward clearing the alert."
}

@Composable
internal fun PowerChart(history: List<Assessment>, lab: Boolean = false) {
    Panel {
        Heading("Power trace")
        if (history.isEmpty()) {
            Text("The trace updates as readings are analyzed.")
            return@Panel
        }
        val scheme = MaterialTheme.colorScheme
        val modelColor = scheme.primary
        val observedColor = scheme.secondary
        val originalColor = scheme.outline
        val guide = scheme.outline.copy(alpha = .3f)
        val alert = scheme.error
        val maxPower = history.flatMap { listOfNotNull(it.expected, it.reading.actual, it.reading.original) }.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
        val first = history.first().reading.time
        val last = history.last().reading.time
        val timeSpan = if (first != null && last != null) Duration.between(first, last).toMinutes().coerceAtLeast(15) else 1
        Text("${number(maxPower)} dataset power units", style = MaterialTheme.typography.labelSmall)
        Canvas(Modifier.fillMaxWidth().height(142.dp).semantics {
            contentDescription = "Power chart with ${history.size} readings. Latest expected ${number(history.last().expected)}, " +
                "observed ${number(history.last().reading.actual)}, ${history.last().status.label}."
        }) {
            val margin = 6.dp.toPx()
            val chartWidth = (size.width - margin * 2).coerceAtLeast(1f)
            val chartHeight = (size.height - margin * 2).coerceAtLeast(1f)
            val stroke = 2.dp.toPx()
            val dashed = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
            val dotted = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx()))
            repeat(3) { i ->
                val y = margin + chartHeight / 2 * i
                drawLine(guide, Offset(margin, y), Offset(size.width - margin, y), 1.dp.toPx())
            }
            fun point(index: Int, value: Double): Offset {
                val time = history[index].reading.time
                val x = if (first != null && time != null) Duration.between(first, time).toMinutes().toFloat() / timeSpan
                    else index.toFloat() / history.lastIndex.coerceAtLeast(1)
                return Offset(margin + chartWidth * x, margin + chartHeight * (1 - value / maxPower).toFloat())
            }
            fun track(color: Color, pattern: PathEffect?, value: (Assessment) -> Double?) {
                var previous: Offset? = null
                history.forEachIndexed { index, item ->
                    val next = value(item)?.let { point(index, it) }
                    val priorTime = history.getOrNull(index - 1)?.reading?.time
                    val time = item.reading.time
                    val consecutive = priorTime == null || time == null || Duration.between(priorTime, time).toMinutes() == 15L
                    val start = previous
                    if (next != null) {
                        if (start != null && consecutive) drawLine(color, start, next, stroke, pathEffect = pattern)
                        else drawCircle(color, 2.dp.toPx(), next)
                    }
                    previous = next
                }
            }
            if (lab) track(originalColor, dotted) { it.reading.original }
            track(modelColor, null) { it.expected }
            track(observedColor, dashed) { it.reading.actual }
            history.forEachIndexed { i, item ->
                val previous = history.getOrNull(i - 1)
                val marker = when {
                    item.status == Status.INSPECT && previous?.status == Status.WATCH -> alert
                    item.status == Status.NORMAL && previous?.status == Status.RECOVERING -> observedColor
                    lab && item.reading.severity > 0 && (previous?.reading?.severity ?: 0.0) == 0.0 -> originalColor
                    else -> null
                }
                if (marker != null) {
                    val x = point(i, 0.0).x
                    drawLine(marker, Offset(x, margin), Offset(x, chartHeight + margin), 1.dp.toPx(), pathEffect = dotted)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(first?.toLocalTime()?.toString() ?: "1", style = MaterialTheme.typography.labelSmall)
            Text(last?.toLocalTime()?.toString() ?: "${history.size}", style = MaterialTheme.typography.labelSmall)
        }
        Text("Solid expected · Dashed observed" + if (lab) " · Dotted original" else "", style = MaterialTheme.typography.bodySmall)
        if (lab) Text("Vertical markers show fault onset, inspection and recovery when they occur.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Manual(meta: ModelMetadata, state: DashboardState, viewModel: DashboardViewModel) {
    var irradiation by rememberSaveable { mutableStateOf("") }
    var ambient by rememberSaveable { mutableStateOf("") }
    var module by rememberSaveable { mutableStateOf("") }
    var actual by rememberSaveable { mutableStateOf("") }
    var checked by rememberSaveable { mutableStateOf(false) }
    val fields = listOf(irradiation, ambient, module, actual)
    val update = listOf<(String) -> Unit>({ irradiation = it }, { ambient = it }, { module = it }, { actual = it })
    val names = listOf("Irradiation · dataset units", "Ambient temperature · °C", "Module temperature · °C", "Observed DC power · optional")
    val values = fields.map { it.trim().replace(',', '.').toDoubleOrNull() }
    val errors = values.mapIndexed { index, value ->
        if (index == 3) fields[index].isNotBlank() && (value == null || !value.isFinite() || value < 0)
        else value == null || !value.isFinite() || value !in meta.min[index]..meta.max[index]
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Panel {
            Heading("Manual analysis")
            Text("Enter sunlight and temperatures to estimate power for inverter ${meta.id}. Use the recording’s sunlight scale. Phone lux uses a different scale.")
            OutlinedButton(onClick = { irradiation = "0.4"; ambient = "30"; module = "40"; actual = ""; checked = false }) { Text("Try example weather") }
            fields.forEachIndexed { index, field ->
                OutlinedTextField(field, update[index], Modifier.fillMaxWidth(), label = { Text(names[index]) },
                    supportingText = { Text(if (index == 3) "Add measured power in dataset units to compare it with the estimate" else
                        "Training range ${number(meta.min[index], 3)} to ${number(meta.max[index], 3)}") },
                    isError = checked && errors[index], singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
            Button(onClick = {
                checked = true
                if (errors.none { it }) viewModel.analyze(Weather(values[0]!!, values[1]!!, values[2]!!), values[3])
            }, enabled = !state.busy) { Text("Analyze reading") }
        }
        state.manual?.let { result ->
            if (result.reading.weather.values() == values.take(3) && result.reading.actual == values[3] && errors.none { it }) {
                Result(result, meta.rules)
            }
        }
    }
}

@Composable
private fun ModelScreen(meta: ModelMetadata, state: DashboardState, viewModel: DashboardViewModel) {
    val context = LocalContext.current
    val coroutine = rememberCoroutineScope()
    var exported by remember { mutableStateOf<String?>(null) }
    val result = state.measured
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null && result != null) coroutine.launch {
            exported = withContext(Dispatchers.IO) {
                runCatching {
                    checkNotNull(context.contentResolver.openOutputStream(uri)).bufferedWriter().use { it.write(result.toString(2)) }
                    "Benchmark saved"
                }.getOrElse { "Could not save benchmark: ${it.message}" }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Panel {
            Heading("Model and benchmark")
            Text("209 parameters · Bundled LiteRT ${BuildConfig.LITERT_VERSION} · CPU, one thread")
            Text("INT8 ${meta.int8.bytes} bytes · FP32 ${meta.fp32.bytes} bytes")
            Text("INT8 SHA-256 ${meta.int8.hash}", style = MaterialTheme.typography.bodySmall)
            Button(onClick = viewModel::runBenchmark, enabled = !state.busy) {
                Text(if (state.benchmarking) "Measuring…" else "Run device benchmark")
            }
            if (result == null) Text("Inference timing and memory appear after a benchmark run.")
            if (result != null) {
                Text("${result.getString("device")} · Android ${result.getString("android")}" +
                    if (result.getBoolean("emulator")) " · Emulator" else " · Physical device")
                Text("${result.getInt("runs_per_model")} runs · ${result.getInt("timed_per_run")} timed calls per run · APK ${result.getLong("apk_bytes")} bytes",
                    style = MaterialTheme.typography.bodySmall)
                val models = result.getJSONObject("models")
                for (name in listOf("int8", "fp32")) {
                    val model = models.getJSONObject(name)
                    HorizontalDivider()
                    Text(name.uppercase(Locale.ROOT), fontWeight = FontWeight.Bold)
                    Text("Inference ${timing(model, "inference")}\nEnd-to-end ${timing(model, "end_to_end")}\nInterpreter load ${timing(model, "load")}")
                    val run = model.getJSONArray("runs").getJSONObject(0)
                    if (!run.isNull("process_pss_after_kib")) Text("Process PSS ${number(run.getInt("process_pss_after_kib") / 1024.0)} MiB (first run)")
                }
                OutlinedButton(onClick = { export.launch("suncheck-benchmark.json") }) { Text("Export benchmark JSON") }
                exported?.let { Text(it) }
            }
        }
        state.metrics?.let { report ->
            Panel {
                Heading("Held-out laptop evaluation")
                val dates = report.getJSONObject("test_dates")
                Text("${dates.getString("first")} to ${dates.getString("last")} · ${dates.getInt("rows")} readings")
                val rows = report.getJSONObject("regression")
                for (name in listOf("linear", "fp32", "int8")) {
                    val row = rows.getJSONObject(name).getJSONObject("all")
                    Text("${name.uppercase(Locale.ROOT)}  MAE ${number(row.getDouble("mae"))} · RMSE ${number(row.getDouble("rmse"))} · R² ${number(row.getDouble("r2"), 3)}")
                }
                Text("Power errors use dataset units. Fault simulation used ${report.getInt("fault_windows")} paired windows.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun timing(model: JSONObject, key: String): String = model.getJSONObject(key).let {
    "${number(it.getDouble("median_ns") / 1e6, 3)} ms median · ${number(it.getDouble("p95_ns") / 1e6, 3)} ms p95"
}

internal fun number(value: Double?, precision: Int = 1): String = when {
    value == null || !value.isFinite() -> "—"
    abs(value) >= 10_000_000 -> String.format(Locale.ROOT, "%.3g", value)
    else -> String.format(Locale.ROOT, "%.${precision}f", value)
}

internal fun percent(value: Double): String = "${number(value * 100, 0)}%"

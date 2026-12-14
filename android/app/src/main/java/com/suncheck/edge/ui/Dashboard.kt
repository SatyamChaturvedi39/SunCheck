package com.suncheck.edge.ui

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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.semantics.liveRegion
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
fun Dashboard(viewModel: DashboardViewModel, go: (String) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.pause() }
    Column(Modifier.fillMaxSize()) {
        val meta = state.metadata
        key(state.page) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (state.page in listOf(Page.LIGHT, Page.IMPORT, Page.MANUAL, Page.HISTORY, Page.REPLAY)) item {
                    androidx.compose.material3.TextButton(onClick = { go(if (state.page == Page.LIGHT) "Light" else "Home") }) {
                        Text(if (state.page == Page.LIGHT) "‹  Light meter" else "‹  Home")
                    }
                }
                state.error?.let { error -> item { Panel { Text(error, color = MaterialTheme.colorScheme.error) } } }
                if (meta == null && state.error == null) item { CircularProgressIndicator() }
                if (meta != null) when (state.page) {
                    Page.REPLAY -> {
                        item { ReplayHeader(state, viewModel) }
                        item { Playback(state.replay, state.busy, viewModel) }
                        item { Result(state.replay.history.lastOrNull(), meta.rules) }
                        if (state.replay.history.isNotEmpty()) item { PowerChart(state.replay.history) }
                        item { LocalTools(go) }
                    }
                    Page.LAB -> {
                        item { Simulation(state, meta.rules, viewModel) }
                        if (!state.guided) {
                            item { LabHeader(state, viewModel) }
                            item { Playback(state.lab, state.busy, viewModel) }
                        }
                        if (state.lab.history.isNotEmpty()) {
                            item { Result(state.lab.history.last(), meta.rules) }
                            if (state.lab.history.size > 1) item { PowerChart(state.lab.history, true) }
                        } else item {
                            Panel {
                                Heading("What to look for")
                                Text("Watch means output is at least 20% below the estimate. Three such readings in a row trigger Inspect.")
                                Text("The drop is a test. SunCheck cannot tell whether shade, dirt or another issue caused a real drop.", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        item { Jump("Measure light", "Try the phone’s brightness model.", 1) { go("Light") } }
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
                        items(state.savedReadings.asReversed()) { entry -> HistoryRow(entry, meta) }
                    }
                }
            }
        }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReplayHeader(state: DashboardState, viewModel: DashboardViewModel) {
    var menu by remember { mutableStateOf(false) }
    Panel {
        Heading("Replay a day")
        Text("Replay real weather and output in 15-minute steps. Choose June 14, jump to 11:00 and tap Step twice to see the report alert.", style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            androidx.compose.material3.TextButton(onClick = viewModel::jumpToEleven, enabled = !state.busy) { Text("Jump to 11:00") }
            Box {
                OutlinedButton(onClick = { menu = true }) { Text("${state.replayDay}  ▾") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    state.days.forEach { day -> DropdownMenuItem(text = { Text(day) }, onClick = { menu = false; viewModel.day(day) }) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LabHeader(state: DashboardState, viewModel: DashboardViewModel) {
    Panel {
        Heading("Choose the reduction")
        Text("Each step keeps its recorded weather. Low light starts a different sequence. Switching tests starts over.", style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Preset.entries.forEach { value ->
                FilterChip(selected = state.preset == value && state.severity == value.loss, onClick = { viewModel.preset(value) }, label = { Text(value.label) })
            }
        }
        Text("Next reading · ${percent(state.severity)} simulated loss", fontWeight = FontWeight.SemiBold)
        Slider(value = state.severity.toFloat(), onValueChange = { viewModel.severity(it.toDouble()) }, valueRange = 0f..0.8f,
            modifier = Modifier.semantics { contentDescription = "Simulated power loss" })
        OutlinedButton(onClick = viewModel::restore, enabled = state.severity > 0) { Text("Restore original output") }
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
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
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
            Text("Play runs automatically. Step checks a single reading.")
            return@Panel
        }
        Text(when (data.reading.source) {
            Source.REPLAY -> "Recorded inverter output"
            Source.LAB -> if (data.reading.severity > 0) "Simulation · ${percent(data.reading.severity)} cut from original" else "Original recorded output"
            Source.MANUAL -> "Manual · user provided"
            Source.LIGHT -> "Virtual panel · simulated power"
            Source.IMPORT -> "Imported · user provided"
        }, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
        data.reading.time?.let { Text(it.toString().replace('T', ' ') + " · recording time", style = MaterialTheme.typography.bodySmall) }
        Surface(color = when (data.status) {
            Status.INSPECT, Status.INVALID -> MaterialTheme.colorScheme.errorContainer
            Status.WATCH, Status.RECOVERING -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.secondaryContainer
        }, shape = RoundedCornerShape(12.dp)) {
            Text(if (data.warning && data.status == Status.NORMAL) "Early warning" else data.status.label, Modifier.padding(horizontal = 12.dp, vertical = 8.dp).semantics {
                    liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite
                }, fontWeight = FontWeight.Bold,
                color = when (data.status) {
                    Status.INSPECT, Status.INVALID -> MaterialTheme.colorScheme.onErrorContainer
                    Status.WATCH, Status.RECOVERING -> MaterialTheme.colorScheme.onPrimaryContainer
                    else -> MaterialTheme.colorScheme.onSecondaryContainer
                })
        }
        if (data.warning && data.status == Status.NORMAL) {
            Text("Output fell at least ${percent(rules.warningLoss)} below the estimate. Check the next reading before drawing conclusions.")
        } else Text(explanation(data, rules))
        val r = data.reading
        val maxPower = maxOf(1.0, data.expected ?: 0.0, r.actual ?: 0.0, r.original ?: 0.0)
        val simulated = r.source == Source.LIGHT || r.source == Source.LAB
        PowerLine("Model estimate", data.expected, maxPower, MaterialTheme.colorScheme.secondary)
        if (r.actual != null) PowerLine(if (simulated) "Test output" else "Actual output", r.actual, maxPower, MaterialTheme.colorScheme.primary)
        data.loss?.let { loss ->
            Text(if (loss == 0.0) "Output met or exceeded the estimate." else "${number(loss * 100)}% below the estimate", fontWeight = FontWeight.Bold)
        }
        if (r.original != null && r.severity > 0.0) Text("Before the cut   ${number(r.original)}. The cut uses this value, so the gap from the estimate can differ.", style = MaterialTheme.typography.bodyMedium)
        HorizontalDivider()
        Text("Weather used for this estimate", style = MaterialTheme.typography.labelMedium)
        val weather = data.reading.weather
        Text("Sunlight ${number(weather.irradiation, 3)} · Air ${number(weather.ambient)} °C · Panel ${number(weather.module)} °C\nPower and sunlight use the dataset’s scale.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PowerLine(label: String, power: Double?, limit: Double, color: Color) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, Modifier.weight(1f))
        Text(number(power), color = color, fontWeight = FontWeight.Bold)
    }
    if (power != null) androidx.compose.material3.LinearProgressIndicator(
        progress = { (power / limit).toFloat().coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(7.dp), color = color)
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
    Status.LOW_LIGHT -> "Sunlight or expected output is too low for a meaningful comparison. Try a daytime reading."
    Status.NORMAL -> "No inspection is needed based on this reading."
    Status.WATCH -> if (data.reading.source == Source.MANUAL) "Output fell at least ${percent(rules.highLoss)} below the estimate. A single reading supports Watch."
        else "Output fell at least ${percent(rules.highLoss)} below the estimate. ${data.progress} of ${rules.alertSamples} consecutive readings toward inspection."
    Status.INSPECT -> "The drop lasted long enough to check. The alert alone cannot identify the cause."
    Status.RECOVERING -> "Loss is at or below ${percent(rules.recoveryLoss)}. ${data.progress} of ${rules.recoverySamples} readings toward clearing the alert."
}

@Composable
internal fun PowerChart(history: List<Assessment>, lab: Boolean = false) {
    Panel {
        Heading("Recent power readings")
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
        Text("Solid estimate · Dashed output" + if (lab) " · Dotted original" else "", style = MaterialTheme.typography.bodySmall)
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
    val names = listOf("Irradiation · dataset units", "Air temperature · °C", "Panel temperature · °C", "Observed DC power · optional")
    val values = fields.map { it.trim().replace(',', '.').toDoubleOrNull() }
    val errors = values.mapIndexed { index, value ->
        if (index == 3) fields[index].isNotBlank() && (value == null || !value.isFinite() || value < 0)
        else value == null || !value.isFinite() || value !in meta.min[index]..meta.max[index]
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Panel {
            Heading("Estimate one reading")
            Text("Enter sunlight and temperatures to estimate power for inverter ${meta.id}. Use the recording’s sunlight scale. Phone lux uses a different scale.")
            OutlinedButton(onClick = { irradiation = "0.4"; ambient = "30"; module = "40"; actual = ""; checked = false }) { Text("Try example weather") }
            fields.forEachIndexed { index, field ->
                OutlinedTextField(field, update[index], Modifier.fillMaxWidth(), label = { Text(names[index]) },
                    supportingText = { Text(if (index == 3) "Add measured power in dataset units to compare it with the estimate" else
                        "Training range ${number(meta.min[index], 3)} to ${number(meta.max[index], 3)}") },
                    isError = checked && errors[index], singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
            if (checked && errors.any { it }) Text("Check the highlighted inputs. Enter all three weather values within range and leave power blank if unknown.", color = MaterialTheme.colorScheme.error)
            Button(onClick = {
                checked = true
                if (errors.none { it }) viewModel.analyze(Weather(values[0]!!, values[1]!!, values[2]!!), values[3])
            }, enabled = !state.busy) { Text(if (actual.isBlank()) "Estimate power" else "Compare with estimate") }
        }
        state.manual?.let { result ->
            if (result.reading.weather.values() == values.take(3) && result.reading.actual == values[3] && errors.none { it }) {
                val focus = remember { BringIntoViewRequester() }
                Box(Modifier.bringIntoViewRequester(focus)) { Result(result, meta.rules) }
                LaunchedEffect(result) { focus.bringIntoView() }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
    val comparison = state.metrics?.getJSONObject("comparison") ?: return
    val all = comparison.getJSONObject("models")
    val variants = linkedMapOf("fp32" to "FP32", "int8" to "PTQ", "qat" to "QAT")
    var section by rememberSaveable { mutableStateOf("Speed") }
    var variant by rememberSaveable { mutableStateOf("int8") }
    var inspect by rememberSaveable { mutableStateOf(false) }
    val chosen = all.getJSONObject(variant)
    val warning = chosen.getJSONObject("warning")
    val tone = MaterialTheme.colorScheme
    val small = MaterialTheme.typography.bodySmall
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Title("Compare models")
        if (section != "Matrix") Text(
            if (section == "Speed") "Run three versions of the power model on this device. The app uses PTQ for everyday checks."
            else "How well did the model estimate power, and how often did the warning rule spot a simulated drop?",
            style = MaterialTheme.typography.bodyMedium)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (label in listOf("Speed", "Accuracy", "Matrix")) {
                FilterChip(selected = section == label, onClick = { section = label }, label = { Text(label) })
            }
        }
        if (section == "Speed") {
            Panel {
                Heading("Which runs fastest?")
                Text("Same weather, one CPU thread, 600 timed predictions per model. Smaller times are faster.")
                Button(onClick = viewModel::runBenchmark, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                    Text(if (state.benchmarking) "Measuring…" else "Run device benchmark")
                }
                if (result != null) {
                    Text("${result.getString("device")} · Android ${result.getString("android")}" +
                        if (result.getBoolean("emulator")) " · Emulator" else " · Physical device", style = small)
                    val timings = result.getJSONObject("models")
                    fun us(key: String, metric: String) = timings.getJSONObject(key).getJSONObject("inference").getDouble(metric) / 1000
                    val maxTime = variants.keys.maxOf { us(it, "median_ns") }.coerceAtLeast(.001)
                    val fastest = variants.keys.minBy { us(it, "median_ns") }
                    Text("${variants[fastest]} had the fastest median in the last run.", fontWeight = FontWeight.Bold)
                    for ((key, label) in variants) {
                        val median = us(key, "median_ns")
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(label, fontWeight = FontWeight.Bold)
                            Text("${number(median, 2)} µs median   ${number(us(key, "p95_ns"), 2)} µs p95", style = small)
                        }
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { (median / maxTime).toFloat() }, modifier = Modifier.fillMaxWidth().height(8.dp),
                            color = if (key == "int8") tone.primary else tone.secondary)
                    }
                    Text("Median is the middle time. 95% of calls finished within the p95 time. Times vary by device and run.", style = small)
                    OutlinedButton(onClick = { export.launch("suncheck-benchmark.json") }) { Text("Export benchmark JSON") }
                    exported?.let { Text(it) }
                }
            }
        }
        if (section == "Speed") {
            Panel {
                Heading("What changes?")
                Text("FP32 uses full precision. PTQ converts the trained model to 8-bit integers. QAT fine-tunes with 8-bit rounding in mind.", style = MaterialTheme.typography.bodyMedium)
                Text("Smaller numbers can save space. Check Accuracy to see the trade-off.", style = small)
            }
        }
        if (section == "Matrix") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!inspect, { inspect = false }, label = { Text("Early warning") })
                FilterChip(inspect, { inspect = true }, label = { Text("Inspection") })
            }
        }
        if (section == "Matrix" && inspect) {
            Text("PTQ · Inspection requires ${meta.rules.alertSamples} consecutive losses of ${percent(meta.rules.highLoss)} or more.")
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((key, label) in variants) FilterChip(variant == key, { variant = key }, label = { Text(label) })
            }
            if (section != "Matrix") Text(when (variant) {
                "int8" -> "PTQ · Signed INT8 after training · App default"
                "qat" -> "QAT · Signed INT8 with quantization-aware fine-tuning"
                else -> "FP32 · Original model before quantization"
            }, color = tone.secondary, fontWeight = FontWeight.SemiBold)
        }
        when (section) {
            "Matrix" -> {
                val counts = if (inspect) comparison.getJSONObject("inspection") else warning
                Panel {
                    Heading("Confusion matrix")
                    Text("${rate(counts,"accuracy")} correct", style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold, color = tone.secondary)
                    Text(if (inspect) "This stricter rule waits for a sustained drop. Brief drops can be missed." else "An early warning needs one reading at least ${percent(meta.rules.warningLoss)} below the estimate.", style = small)
                    val columns = listOf("Test input", "No flag", "Flag")
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        columns.forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge) }
                    }
                    for ((title, keys) in listOf("Original" to listOf("tn","fp"), "Loss added" to listOf("fn","tp"))) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                            for (key in keys) {
                                val correct = key == "tn" || key == "tp"
                                Surface(Modifier.weight(1f), shape = RoundedCornerShape(12.dp),
                                    color = if (correct) tone.secondaryContainer else tone.errorContainer) {
                                    Column(Modifier.padding(10.dp)) {
                                        Text(counts.getInt(key).toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                        Text(when (key) {
                                            "tp" -> "Detected"
                                            "tn" -> "Clear"
                                            "fp" -> "Flagged"
                                            else -> "Missed"
                                        }, style = small)
                                    }
                                }
                            }
                        }
                    }
                    Text("Of ${counts.getInt("fn") + counts.getInt("tp")} simulated drops, ${counts.getInt("tp")} were detected and ${counts.getInt("fn")} missed. A further ${counts.getInt("fp")} original readings raised a flag.")
                    Text("Original readings can contain real problems. This test only labels the added losses.", style = small)
                    Text("Precision counts how often flags matched added losses. Recall counts how many added losses were caught.", style = small)
                    Text("Precision ${rate(counts,"precision")}   ·   Recall ${rate(counts,"recall")}")
                    Text("F1 ${rate(counts,"f1")}   ·   Specificity ${rate(counts,"specificity")}")
                    if (!inspect) {
                        HorizontalDivider()
                        Text("Detection by simulated loss", fontWeight = FontWeight.Bold)
                        val rates = counts.getJSONObject("recall_by_loss")
                        for (level in listOf("10","20","35","50")) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("$level%", style = small)
                                androidx.compose.material3.LinearProgressIndicator(progress = { rates.getDouble(level).toFloat() }, modifier = Modifier.weight(1f))
                                Text(rate(rates, level), style = small)
                            }
                        }
                    }
                }
            }
            "Accuracy" -> {
                Panel {
                    Heading("Warning accuracy")
                    Text("Correct decisions across original and altered examples. These scores do not measure detection of real shade.", style = MaterialTheme.typography.bodyMedium)
                    for ((key, label) in variants) {
                        val model = all.getJSONObject(key)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(label, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                            Text("${model.getInt("bytes")} B", style = small)
                            Text(rate(model.getJSONObject("warning"),"accuracy"), style = MaterialTheme.typography.titleLarge,
                                color = if (variant == key) tone.primary else tone.onSurface)
                        }
                    }
                    Text("Validation selected a ${percent(meta.rules.warningLoss)} shortfall for the first warning. An inspection needs a larger, sustained drop.")
                }
                Panel {
                    val regression = chosen.getJSONObject("regression")
                    Heading("${variants[variant]} power prediction")
                    Text("On average, the estimate differed from recorded power by ${number(regression.getDouble("mae"))} source units.")
                    Text("${regression.getInt("rows")} real test readings · June 12–17, 2020")
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Metric("MAE", number(regression.getDouble("mae")), Modifier.weight(1f))
                        Metric("RMSE", number(regression.getDouble("rmse")), Modifier.weight(1f))
                        Metric("R²", number(regression.getDouble("r2"), 4), Modifier.weight(1f))
                    }
                    Text("MAE is the average absolute error in dataset power units. RMSE gives larger misses more weight. R² measures how much variation the model explains.", style = small)
                    HorizontalDivider()
                    Text("Irradiation, air and panel temperature feed two hidden layers of 16 and 8 neurons. One output estimates DC power for this inverter.")
                    Text("209 parameters · Chronological split\n2,101 training rows · 480 validation · 574 test", style = small)
                    Text("Source · Anik Kannal, Solar Power Generation Data, Kaggle", style = small)
                }
            }
            else -> Panel {
                Heading("${variants[variant]} details")
                Text("${chosen.getInt("bytes")} bytes · 209 parameters · LiteRT ${BuildConfig.LITERT_VERSION}")
                if (result != null) {
                    val model = result.getJSONObject("models").getJSONObject(variant)
                    Text("End-to-end ${timing(model, "end_to_end")}\nInterpreter load ${timing(model, "load")}")
                    val run = model.getJSONArray("runs").getJSONObject(0)
                    if (!run.isNull("process_pss_after_kib")) Text("Whole process PSS ${number(run.getInt("process_pss_after_kib") / 1024.0)} MiB · first run", style = small)
                    Text("3 rounds per model · 20 warm-ups then 200 timed calls · Rotating order · APK ${result.getLong("apk_bytes")} bytes", style = small)
                }
                Text("SHA-256 ${chosen.getString("sha256")}", style = small)
            }
        }
        if (section != "Speed") Panel {
            Heading("What the test measures")
            Text("${comparison.getInt("pairs")} original readings paired with simulated drops. The test reuses ${comparison.getInt("windows")} time windows for losses lasting 1, 3 or 6 readings.")
            Text("These are offline test results. Original readings may already contain faults. The flags cannot identify dirt or prove a panel is covered.", style = small)
        }
    }
}

private fun rate(row: JSONObject, key: String) = "${number(row.getDouble(key) * 100, 2)}%"

private fun timing(model: JSONObject, key: String): String = model.getJSONObject(key).let {
    "${number(it.getDouble("median_ns") / 1e6, 3)} ms median · ${number(it.getDouble("p95_ns") / 1e6, 3)} ms p95"
}

internal fun number(value: Double?, precision: Int = 1): String = when {
    value == null || !value.isFinite() -> "—"
    abs(value) >= 10_000_000 -> String.format(Locale.ROOT, "%.3g", value)
    else -> String.format(Locale.ROOT, "%.${precision}f", value)
}

internal fun percent(value: Double): String = "${number(value * 100, 0)}%"

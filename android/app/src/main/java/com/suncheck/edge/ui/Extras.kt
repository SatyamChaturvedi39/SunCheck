package com.suncheck.edge.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.suncheck.edge.DashboardState
import com.suncheck.edge.DashboardViewModel
import com.suncheck.edge.Page
import com.suncheck.edge.data.HistoryEntry
import com.suncheck.edge.data.ModelMetadata
import com.suncheck.edge.data.historyCsv
import com.suncheck.edge.domain.calibratedBrightness
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalTools(viewModel: DashboardViewModel) {
    Panel {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { viewModel.open(Page.IMPORT) }) { Text("Import CSV") }
            OutlinedButton(onClick = { viewModel.open(Page.HISTORY) }) { Text("Reading history") }
        }
    }
}

@Composable
internal fun ImportHeader(state: DashboardState, meta: ModelMetadata, viewModel: DashboardViewModel) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
        if (file != null) viewModel.importFile(file)
    }
    Panel {
        Heading("Import readings")
        Text("Select a SunCheck CSV for Plant ${meta.plant} and inverter ${meta.id}. Use source-local timestamps and dataset units.")
        Button(onClick = { picker.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream")) },
            enabled = !state.busy) { Text(if (state.busy) "Reading file…" else "Choose CSV file") }
        if (state.importedCount > 0) Text("${state.importedCount} readings loaded. Play or Step to run the model.")
        else Text("Required columns include timestamp, plant and inverter IDs, the three weather values, actual DC power, and provenance.",
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun HistoryHeader(entries: List<HistoryEntry>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            message = withContext(Dispatchers.IO) {
                runCatching {
                    checkNotNull(context.contentResolver.openOutputStream(uri)).bufferedWriter().use { it.write(historyCsv(entries)) }
                    "Reading history saved"
                }.getOrElse { "Could not save reading history: ${it.message}" }
            }
        }
    }
    Panel {
        Heading("Reading history")
        Text(if (entries.isEmpty()) "Analyzed readings appear here." else "${entries.size} readings stored on this device · latest first")
        OutlinedButton(onClick = { picker.launch("suncheck-reading-history.csv") }, enabled = entries.isNotEmpty()) {
            Text("Export history CSV")
        }
        message?.let { Text(it) }
    }
}

@Composable
internal fun HistoryRow(entry: HistoryEntry) {
    Panel {
        Text(entry.state, style = MaterialTheme.typography.titleMedium)
        Text("${entry.source.replace('_', ' ')} · ${entry.sourceTime ?: entry.checkedAt}", style = MaterialTheme.typography.bodySmall)
        Text("Expected ${number(entry.expected)} · Observed ${number(entry.observed)} · Loss ${entry.loss?.let(::percent) ?: "—"}")
    }
}

private data class LuxReading(val raw: Double, val smooth: Double, val timestamp: Long, val fresh: Boolean)

@Composable
private fun rememberLux(manager: SensorManager, sensor: Sensor?, enabled: Boolean): LuxReading? {
    var display by remember { mutableStateOf<LuxReading?>(null) }
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(manager, sensor, enabled) {
        var latest: Pair<Double, Long>? = null
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val raw = event.values.firstOrNull()?.toDouble() ?: return
                if (raw.isFinite() && raw >= 0 && event.timestamp > (latest?.second ?: 0)) latest = raw to event.timestamp
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        val registered = enabled && sensor != null && manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        val sampler = if (registered) scope.launch {
            while (isActive) {
                val next = latest
                val previous = display
                if (next != null) {
                    val fresh = SystemClock.elapsedRealtimeNanos() - next.second in 0L..8_000_000_000L
                    if (next.second != previous?.timestamp && fresh) {
                        val ema = previous?.smooth?.let { .2 * next.first + .8 * it } ?: next.first
                        display = LuxReading(next.first, ema, next.second, true)
                    } else if (previous != null && previous.fresh != fresh) display = previous.copy(fresh = fresh)
                }
                delay(1000)
            }
        } else null
        onPauseOrDispose {
            sampler?.cancel()
            if (registered) manager.unregisterListener(listener)
            display = null
        }
    }
    return display
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LightLab(state: DashboardState, meta: ModelMetadata, viewModel: DashboardViewModel) {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    val sensor = remember(manager) { manager.getDefaultSensor(Sensor.TYPE_LIGHT) }
    var sensorMode by rememberSaveable { mutableStateOf(false) }
    var brightness by rememberSaveable { mutableStateOf(.5f) }
    var loss by rememberSaveable { mutableStateOf(0f) }
    var dark by rememberSaveable { mutableStateOf<Double?>(null) }
    var bright by rememberSaveable { mutableStateOf<Double?>(null) }
    val useSensor = sensor != null && sensorMode
    val read = rememberLux(manager, sensor, useSensor)
    val factor = if (useSensor) read?.takeIf { it.fresh }?.let { calibratedBrightness(it.smooth, dark, bright) } else brightness.toDouble()
    LaunchedEffect(read?.timestamp, useSensor) {
        if (useSensor && factor != null) viewModel.analyzeLight(factor, loss.toDouble())
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Panel {
            Heading("Light Lab")
            Text("Virtual PV power", style = MaterialTheme.typography.titleMedium)
            Text("Light level sets virtual weather. An independent irradiance baseline generates simulated observed power.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!useSensor, onClick = { sensorMode = false; viewModel.resetLight() }, label = { Text("Brightness slider") })
                FilterChip(useSensor, onClick = { sensorMode = true; viewModel.resetLight() }, enabled = sensor != null,
                    label = { Text("Phone light sensor") })
            }
            if (sensor == null) Text("This device has no ambient-light sensor. Use the brightness slider.")
            if (useSensor) {
                Text("Live lux sensor", style = MaterialTheme.typography.titleMedium)
                when {
                    read == null -> Text("Waiting for a light reading. Cover or uncover the sensor gently.")
                    !read.fresh -> Text("Last reading ${number(read.raw)} lx. Change the light to refresh the sensor.")
                    else -> Text("${number(read.raw)} lx raw · ${number(read.smooth)} lx smoothed")
                }
                Text("Record a dim room reading and a brighter room reading to calibrate the virtual light range.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { dark = read?.raw; viewModel.resetLight() }, enabled = read?.fresh == true) { Text("Set room dark") }
                    OutlinedButton(onClick = { bright = read?.raw; viewModel.resetLight() }, enabled = read?.fresh == true) { Text("Set room bright") }
                }
                Text("Room dark ${number(dark)} lx · Room bright ${number(bright)} lx")
                if (dark != null && bright != null && calibratedBrightness(0.0, dark, bright) == null) {
                    Text("Use a larger gap between dim and bright readings, or switch to the slider.", color = MaterialTheme.colorScheme.error)
                }
                Text("Lux describes room illumination. The app maps it to a virtual input in the training range.", style = MaterialTheme.typography.bodySmall)
            } else {
                Text("Virtual brightness ${percent(brightness.toDouble())}")
                Slider(brightness, { brightness = it }, modifier = Modifier.semantics { contentDescription = "Virtual brightness" })
            }
            if (useSensor && factor != null) Text("Virtual brightness ${percent(factor)}")
            Text("Next virtual reading · ${percent(loss.toDouble())} simulated loss")
            Slider(loss, { loss = it }, valueRange = 0f..0.8f,
                modifier = Modifier.semantics { contentDescription = "Virtual power loss" })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { factor?.let { viewModel.analyzeLight(it, loss.toDouble()) } }, enabled = factor != null && !state.busy) {
                    Text("Step virtual reading")
                }
                OutlinedButton(onClick = viewModel::resetLight) { Text("Reset trace") }
            }
        }
        if (state.lightTrace.isNotEmpty()) {
            Result(state.lightTrace.last(), meta.rules)
            PowerChart(state.lightTrace, true)
        }
    }
}

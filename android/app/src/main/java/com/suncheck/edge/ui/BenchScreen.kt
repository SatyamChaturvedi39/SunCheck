package com.suncheck.edge.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.suncheck.edge.bench.*
import java.io.File
import java.util.Locale
import java.io.BufferedReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun units(value: Double?, unit: String) =
    value?.let { String.format(Locale.US, "%.1f %s", it, unit) } ?: "Unavailable"

private const val columns = "time_unix_ms,sequence,condition,lux,voltage_mV,current_mA,power_mW,reference_mW,state"

@Composable
fun BenchScreen() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val directory = remember { File(context.filesDir, "panel-sessions") }
    var latest by remember { mutableStateOf<PanelSample?>(null) }
    var message by remember { mutableStateOf("Ready to connect") }
    var active by remember { mutableStateOf(false) }
    var capture by remember { mutableStateOf<File?>(null) }
    var condition by rememberSaveable { mutableStateOf("uncovered") }
    var records by remember { mutableIntStateOf(0) }
    fun sessions() = directory.listFiles()?.filter { it.extension == "csv" }?.sortedByDescending { it.name }.orEmpty()
    var files by remember { mutableStateOf(sessions()) }
    var chosen by remember { mutableStateOf(files.firstOrNull()) }
    var savedMessage by remember { mutableStateOf("") }
    var replay by remember { mutableStateOf(false) }
    var replayRow by remember { mutableStateOf("") }
    var reader by remember { mutableStateOf<BufferedReader?>(null) }
    DisposableEffect(chosen, replay, active) {
        replayRow = ""
        val opened = if (replay && !active) runCatching {
            chosen?.bufferedReader()?.also { it.readLine() }
        }.getOrNull() else null
        reader = opened
        onDispose { opened?.close() }
    }
    val scope = rememberCoroutineScope()
    val link = remember {
        PanelLink(context, { info ->
            message = info
            active = info.startsWith("Searching") || info.startsWith("Connecting")
            if (!active) { latest = null; capture = null }
        }, { sample ->
            latest = sample
            active = true
            message = "Connected · live board readings"
            capture?.let { file ->
                val row = listOf(System.currentTimeMillis(),sample.sequence,condition,sample.lux,sample.millivolts,
                    sample.tenthsMa?.div(10.0),sample.powerMw,sample.expectedMw,sample.state.name)
                try {
                    file.appendText(row.joinToString(",") { it?.toString().orEmpty() } + "\n")
                    records++
                } catch (_: java.io.IOException) {
                    capture = null
                    savedMessage = "Recording stopped. The phone could not save the next sample."
                }
            }
        })
    }
    DisposableEffect(lifecycle,link) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && active) link.end("Paused. Reconnect to resume live readings.")
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); link.close() }
    }
    val permissions = remember {
        if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) link.start()
        else message = "Allow the requested permission to scan for your board."
    }
    var exportName by rememberSaveable { mutableStateOf("") }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            savedMessage = withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(context.contentResolver.openOutputStream(uri)).use { out ->
                        File(directory,exportName).inputStream().use { it.copyTo(out) }
                    }
                }.fold({ "CSV exported." }, { "Could not export this session." })
            }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Cover("Optional hardware · Bluetooth","Panel monitor","Requires the SunCheck ESP32-S3 firmware, a BH1750 light sensor and an INA219 with a loaded panel.")
        Text("Using the USB voltage demo? Read it in Serial Monitor on your computer. It cannot connect here.")
        Text(message)
        if (active) OutlinedButton(onClick = { link.end("Disconnected") }) { Text("Disconnect") }
        else Button(onClick = {
            if (permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) link.start()
            else request.launch(permissions)
        }) { Text("Find my board") }
        val sample = latest
        if (sample == null) {
            Text("Power the flashed ESP32 over USB and turn on Bluetooth. Keep this screen open to capture readings.")
            Text("After connecting, uncover the panel and hold BOOT for two seconds in steady light to set a reference.")
        } else {
            Panel {
                Heading(sample.state.label)
                Text("Measured panel power", style = MaterialTheme.typography.labelLarge)
                Text(units(sample.powerMw,"mW"), style = MaterialTheme.typography.headlineLarge)
                Text("Light  ${sample.lux?.let { "$it lx" } ?: "Unavailable"}")
                Text("Voltage  ${units(sample.millivolts?.toDouble(),"mV")}   ·   Current  ${units(sample.tenthsMa?.div(10.0),"mA")}")
                when(sample.state) {
                    PanelState.NEEDS_REFERENCE, PanelState.OUTSIDE_REFERENCE -> Text("Uncover the panel in steady light. Hold BOOT for two seconds and wait eight readings.")
                    PanelState.UNAVAILABLE -> Text("Check the sensor wiring, current direction and light sensor range.")
                    PanelState.LOW_LIGHT -> Text("Waiting for brighter light before comparing power.")
                    PanelState.CALIBRATING -> Text("Keep the panel uncovered and the light steady.")
                    else -> Text("Reference estimate  ${units(sample.expectedMw,"mW")}. A sustained drop prompts inspection.")
                }
            }
            Heading("Capture an experiment")
            Text("Label what you physically changed before recording.")
            listOf("uncovered" to "Uncovered", "panel_shaded" to "Panel shaded", "both_dimmed" to "Panel and sensor dimmed").forEach { (id,label) ->
                FilterChip(selected = id == condition, onClick = { condition = id }, label = { Text(label) })
            }
            Button(onClick = {
                if (capture != null) { capture = null; savedMessage = "Session saved on this phone." }
                else try {
                    directory.mkdirs()
                    val file = File.createTempFile("panel-${System.currentTimeMillis()}-", ".csv",directory)
                    file.writeText(columns + "\n")
                    records = 0; replay = false; capture = file; chosen = file; files = sessions(); savedMessage = ""
                } catch (_: java.io.IOException) { savedMessage = "Could not create a session." }
            }) { Text(if (capture == null) "Start recording" else "Stop recording · $records samples") }
        }
        if (files.isNotEmpty() && capture == null) {
            Heading("Saved sessions")
            var menu by remember { mutableStateOf(false) }
            fun title(file: File) = java.text.DateFormat.getDateTimeInstance().format(java.util.Date(file.lastModified()))
            Box {
                OutlinedButton(onClick = { menu = true }) { Text(chosen?.let(::title) ?: "Choose session") }
                DropdownMenu(expanded = menu, onDismissRequest = {menu = false}) {
                    files.forEach { file -> DropdownMenuItem(text = {Text(title(file))}, onClick = { chosen = file; menu = false }) }
                }
            }
            chosen?.let { file -> OutlinedButton(onClick = { exportName = file.name; export.launch(file.name) }) { Text("Export session CSV") } }
            if (!active) {
                TextButton(onClick = { replay = !replay }) { Text(if (replay) "Close replay" else "Replay saved session") }
                if (replay) {
                    Text(replayRow.ifEmpty { "Step through the measurements saved by this phone." })
                    OutlinedButton(enabled = reader != null, onClick = {
                        val row = runCatching { reader?.readLine() }.getOrNull()?.split(',')
                        if (row == null || row.size != 9) {
                            replayRow = "End of saved readings."
                            reader = null
                        } else {
                            val time = java.text.DateFormat.getTimeInstance().format(java.util.Date(row[0].toLong()))
                            replayRow = "$time · ${row[2].replace('_',' ')}\nMeasured ${units(row[6].toDoubleOrNull(),"mW")} · ${row[3].ifEmpty { "—" }} lx"
                        }
                    }) { Text("Next saved reading") }
                }
            }
        }
        if (savedMessage.isNotEmpty()) Text(savedMessage)
    }
}

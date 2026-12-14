package com.suncheck.edge.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.suncheck.edge.DashboardState
import com.suncheck.edge.DashboardViewModel
import com.suncheck.edge.domain.Rules

@Composable
internal fun Welcome(go: (String) -> Unit, ready: Boolean, start: () -> Unit) {
    val tone = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            NavGlyph(1, true)
            Text("SunCheck", Modifier.weight(1f).padding(start = 8.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Surface(shape = RoundedCornerShape(18.dp), color = tone.secondaryContainer) {
                Text("Runs offline", Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xff102e38))) {
            SolarField()
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("RECORDED DAY    /    14 JUN 2020", style = MaterialTheme.typography.labelMedium, color = Mint)
                Text("Was the midday drop worth checking?", color = Color.White, fontSize = 27.sp,
                    lineHeight = 31.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                Text("Compare one inverter’s output with what the model expected from the sunlight and temperatures that day.",
                    color = Color(0xffd9e9e2), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = start, enabled = ready, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xffffc97a), contentColor = Color(0xff352400))) {
                    Text("Open June 14 report   ›", fontWeight = FontWeight.Bold)
                }
            }
        }
        Heading("Try it yourself")
        Jump("ESP32 voltage demo", "Simulate the panel. Watch the LED respond to a drop or rise.", 3) { go("Voltage") }
        Jump("Simulate a power drop", "Cut output in half, then bring it back. See when the alert clears.", 2) { go("LAB") }
        Jump("Measure light", "Use your phone’s sensor or play a recorded day.", 1) { go("Light") }
        Jump("Compare models", "Time predictions and check how often warnings were correct.", 5) { go("MODEL") }
        Heading("Work with readings")
        Jump("Replay a day", "Step through real inverter readings every 15 minutes.", 0) { go("REPLAY") }
        Jump("Estimate one reading", "Enter weather values or try an example.", 1) { go("MANUAL") }
        Jump("Import CSV", "Analyze a compatible file one reading at a time.", 3) { go("IMPORT") }
        Jump("Reading history", "Review and export recent checks on this device.", 0) { go("HISTORY") }
        Heading("Optional hardware")
        Jump("Bluetooth panel monitor", "For a compatible ESP32-S3 kit only. USB voltage demos run separately.", 3) { go("Bench") }
    }
}

@Composable
internal fun Jump(title: String, description: String, icon: Int, onClick: () -> Unit) {
    val tone = MaterialTheme.colorScheme
    Surface(onClick = onClick, shape = RoundedCornerShape(18.dp), color = tone.surface) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.background(tone.primaryContainer, RoundedCornerShape(14.dp)).padding(10.dp)) { NavGlyph(icon, true) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(description, style = MaterialTheme.typography.bodyMedium, color = tone.onSurfaceVariant)
            }
            Text("›", fontSize = 25.sp, color = tone.primary)
        }
    }
}

@Composable
internal fun Simulation(state: DashboardState, rules: Rules, vm: DashboardViewModel) {
    val tone = MaterialTheme.colorScheme
    val count = state.lab.history.size
    val total = rules.alertSamples + rules.recoverySamples
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Title("Simulate a power drop")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(state.guided, { vm.labMode(true) }, label = { Text("Guided test") })
            FilterChip(!state.guided, { vm.labMode(false) }, label = { Text("Custom test") })
        }
        if (state.guided) Panel {
            Text("$count of $total readings   ·   15 minutes apart", color = tone.secondary, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(total) { i ->
                    val color = if (i < rules.alertSamples) tone.primary else tone.secondary
                    Spacer(Modifier.weight(1f).height(7.dp).background(if (i < count) color else tone.surfaceVariant, RoundedCornerShape(6.dp)))
                }
            }
            Text(when {
                count == 0 -> "Keep the recorded weather. Halve the inverter output for three readings, then restore it for two. No equipment needed."
                count < rules.alertSamples -> "One low reading can be temporary. Keep the 50% cut to test whether the drop lasts."
                count == rules.alertSamples -> "Now remove the simulated drop. The next reading uses the original inverter output."
                count < total -> "Check once more. Two readings within 10% of the estimate or above it clear the alert."
                else -> "Test complete. The model estimated power each time. Separate rules decided when to raise and clear the alert."
            }, style = MaterialTheme.typography.bodyMedium)
            Button(onClick = vm::guidedStep, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                Text(when {
                    count == 0 -> "Start with a 50% drop"
                    count < rules.alertSamples -> "Keep drop  ·  Reading ${count + 1}"
                    count == rules.alertSamples -> "Restore original output"
                    count < total -> "Check recovery"
                    else -> "Reset guided test"
                })
            }
        }
    }
}

package com.suncheck.edge.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.suncheck.edge.inference.Voltage
import com.suncheck.edge.inference.VoltageResult
import kotlinx.coroutines.delay
import java.util.Locale

private fun volts(v: Int) = String.format(Locale.US, "%.3f V", v/1000.0)
private val initial = intArrayOf(5000,5004,4996,5008,4992,5004,5000,5000)
private val cycle = intArrayOf(3000,3000,3000,3000,5000,5000,6000,6000,6000,6000,5000,5000)

@Composable
internal fun VoltageScreen(back: () -> Unit) {
    val assets = LocalContext.current.assets
    val monitor = remember { runCatching { Voltage(assets) }.getOrNull() }
    if (monitor == null) {
        Column(Modifier.padding(24.dp)) {
            Text("Voltage model unavailable. Reinstall the complete app.")
            TextButton(onClick=back) { Text("Back to Home") }
        }
        return
    }
    DisposableEffect(monitor) { onDispose { monitor.close() } }
    val history = remember { mutableStateListOf<VoltageResult>() }
    var auto by remember { mutableStateOf(false) }
    var cursor by remember { mutableIntStateOf(0) }
    var mv by remember { mutableIntStateOf(5000) }
    fun sample(v: Int) {
        mv = v
        history.add(monitor.step(v))
        if (history.size > 22) history.removeAt(0)
    }
    fun reset() {
        auto = false
        cursor = 0
        history.clear()
        monitor.reset()
        initial.forEach { sample(it) }
        sample(5000)
    }
    LaunchedEffect(monitor) { reset() }
    LaunchedEffect(auto) {
        if (auto) {
            while (cursor < cycle.size) {
                delay(1000)
                sample(cycle[cursor++])
            }
            auto = false
        }
    }
    val result = history.lastOrNull() ?: return
    val gap = (result.mv - result.forecast)*100.0/result.forecast
    val gapLabel = if (kotlin.math.abs(gap)<0.05) "Within 0.05% of forecast"
        else String.format(Locale.US,"%+.1f%% from forecast",gap)
    val text = when (result.status) {
        "Inspect low" -> "Voltage stayed low. Check for shade, a loose lead or a change in light."
        "Inspect high" -> "Voltage stayed high. Check the light and reference conditions."
        "Recovering" -> "One reading is back within 5%. One more clears the alert."
        "Normal" -> "Close to forecast. The model updates its eight-reading history."
        else -> "Off by at least 10% · "+result.count+" of 3 readings in this direction."
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("ESP32 voltage demo",fontSize=26.sp,lineHeight=31.sp,fontWeight=FontWeight.Bold)
        Text("Simulated panel  /  On-device INT8 prediction",color=MaterialTheme.colorScheme.primary,
            style=MaterialTheme.typography.labelMedium)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xff102e38)).padding(18.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(result.status, Modifier.weight(1f), color=Color.White,fontSize=25.sp,fontWeight=FontWeight.Bold)
                Indicator(result.status)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween) {
                Column {
                    Text("Forecast",color=Gold)
                    Text(volts(result.forecast),color=Color.White,fontWeight=FontWeight.Bold,fontSize=20.sp)
                }
                Column {
                    Text("Simulated",color=Mint)
                    Text(volts(result.mv),color=Color.White,fontWeight=FontWeight.Bold,fontSize=20.sp)
                }
            }
            Canvas(Modifier.fillMaxWidth().height(66.dp)) {
                for (i in 0..2) drawLine(Color(0xff30515a), Offset(0f,size.height*i/2), Offset(size.width,size.height*i/2))
                val ceiling=maxOf(8000,history.maxOf { it.forecast }+250)
                fun point(i:Int,v:Int)=Offset(4f+(size.width-8f)*(21-history.lastIndex+i)/21f,
                    size.height*(1f-v/ceiling.toFloat()))
                for (forecast in listOf(true,false)) {
                    val c=if(forecast) Gold else Mint
                    fun p(i:Int)=point(i,if(forecast) history[i].forecast else history[i].mv)
                    for(i in 1..history.lastIndex) {
                        if (!forecast || history[i-1].forecast>0) drawLine(c,p(i-1),p(i),2.dp.toPx())
                    }
                    drawCircle(c,3.dp.toPx(),p(history.lastIndex))
                }
            }
            Text(gapLabel,color=if(gap < -9.99 || gap > 9.99) Gold else Mint,
                fontWeight=FontWeight.Bold)
            Text(text,color=Color.White,style=MaterialTheme.typography.bodyMedium)
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Button(onClick={
                if(auto) auto=false else {
                    if(cursor==0 || cursor>=cycle.size) reset()
                    auto=true
                }
            }, modifier=Modifier.weight(1f)) {
                Text(if(auto) "Pause" else if(cursor in 1 until cycle.size) "Resume" else "Run 12-second demo")
            }
            OutlinedButton(onClick={ reset() }) { Text("Reset") }
        }
        Text("Try your own reading",fontWeight=FontWeight.Bold,fontSize=19.sp)
        Text("Each tap adds one reading. Try Low three times, then Normal twice.",style=MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            listOf("Low" to 3000, "Normal" to 5000, "High" to 6000).forEach { (name,v) ->
                OutlinedButton(onClick={ cursor=0; sample(v) },enabled=!auto,modifier=Modifier.weight(1f),
                    contentPadding=PaddingValues(4.dp)) { Text(name) }
            }
        }
        Text("Next sample   "+volts(mv),fontWeight=FontWeight.Medium)
        Slider(value=mv.toFloat(),onValueChange={mv=it.toInt()},valueRange=0f..7000f,enabled=!auto)
        OutlinedButton(onClick={ cursor=0; sample(mv) },enabled=!auto,modifier=Modifier.fillMaxWidth()) { Text("Add reading") }
        Text("How to read the LED",fontSize=19.sp,fontWeight=FontWeight.Bold)
        Text("Steady means normal. A slow blink means watch or recovery. Three low readings trigger fast blinking. Three high readings trigger a double flash.")
        Text("The phone starts with eight stable samples near 5 V. The same model runs on the ESP32 with live INA219 readings. A warning freezes the reference so a persistent drop stays visible.")
        Text("This measures voltage changes only. Power, dirt and cloud cover need different evidence.")
        Text("Model training",fontSize=19.sp,fontWeight=FontWeight.Bold)
        Text("8 weights · 1,136 bytes · 16,000 simulated windows. On 4,000 unseen simulations, average forecast error was 0.54% of reference voltage. Repeating the last value gave 0.75%. Field accuracy is unknown.")
        OutlinedButton(onClick=back) { Text("Back to Home") }
    }
}

@Composable
private fun Indicator(status:String) {
    val pattern = remember(status) { when(status) {
        "Normal" -> intArrayOf()
        "Inspect low" -> intArrayOf(125,125)
        "Inspect high" -> intArrayOf(100,100,100,700)
        else -> intArrayOf(500,500)
    } }
    var lit by remember(status) { mutableStateOf(true) }
    LaunchedEffect(status) {
        while(pattern.isNotEmpty()) for (ms in pattern) {
            delay(ms.toLong())
            lit = !lit
        }
    }
    val color = if(status=="Normal") Mint else Gold
    Text(when(status) { "Normal" -> "Steady"; "Inspect low" -> "Fast"; "Inspect high" -> "Double"; else -> "Slow" },
        color=color,style=MaterialTheme.typography.labelMedium)
    Spacer(Modifier.width(8.dp))
    Box(Modifier.size(22.dp).background(if(lit) color else Color(0xff49636a),CircleShape))
}

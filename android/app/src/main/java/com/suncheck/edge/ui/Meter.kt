package com.suncheck.edge.ui

import android.content.Context
import android.hardware.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.suncheck.edge.display
import com.suncheck.edge.inference.LiteLight
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.ln1p

@Composable internal fun Meter(models: () -> Unit, virtual: () -> Unit) {
    val context=LocalContext.current
    val manager=remember { context.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    val sensor=remember { manager.getDefaultSensor(Sensor.TYPE_LIGHT) }
    val engine=remember { LiteLight(context.assets) }
    DisposableEffect(engine) { onDispose { engine.close() } }
    var demo by rememberSaveable { mutableStateOf(sensor==null) }
    var lux by remember { mutableStateOf<Double?>(null) }
    var bright by remember {mutableStateOf(false)}
    var failure by remember {mutableStateOf(false)}
    val trace=remember { mutableStateListOf<Double>() }
    val scope=rememberCoroutineScope()
    LifecycleResumeEffect(demo) {
        engine.reset(); trace.clear(); lux=null; bright=false
        var last:Double?=null
        val listener=object:SensorEventListener {
            override fun onSensorChanged(event:SensorEvent) { last=event.values.firstOrNull()?.toDouble()?.takeIf { it.isFinite() && it>=0 } }
            override fun onAccuracyChanged(sensor:Sensor?,accuracy:Int) { if(accuracy==SensorManager.SENSOR_STATUS_UNRELIABLE) last=null }
        }
        val registered=!demo && sensor!=null && manager.registerListener(listener,sensor,SensorManager.SENSOR_DELAY_NORMAL)
        failure=!demo && !registered
        val recorded=engine.info.getJSONArray("trace_lux")
        val job=scope.launch {
            var tick=0
            while(true) {
                // TYPE_LIGHT is on-change. A steady valid reading can be sampled again.
                lux=if(demo) recorded.getDouble((tick++ / 2)%recorded.length()) else last
                bright=engine.step(lux)
                lux?.let { trace.add(it); if(trace.size>60) trace.removeAt(0) }
                delay(500)
            }
        }
        onPauseOrDispose {job.cancel(); if(registered) manager.unregisterListener(listener); engine.reset(); lux=null; bright=false}
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        Title("Light meter")
        Text("A separate 8-bit model checks brightness. The LED is a screen preview. This meter cannot measure panel power.", style=MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            FilterChip(!demo,{demo=false},label={Text("Phone sensor")},enabled=sensor!=null)
            FilterChip(demo,{demo=true},label={Text("Recorded day")})
        }
        LightDial(lux,bright,if(demo) "SRRL station / 7 October 2024" else "Phone ambient-light sensor")
        if(sensor==null || failure) Text("Phone sensor unavailable. Choose Recorded day to use station readings.")
        Text(if(demo) "Station data advances 30 minutes each second. The model runs here on your device."
            else "Cover the sensor near the top of your phone, then uncover it in bright light. Watch the lux value and LED.",style=MaterialTheme.typography.bodyMedium)
        Jump("Try a virtual panel", "Use brightness to simulate weather and test power output.", 3, virtual)
        Text("Last 30 seconds   ·   Higher means brighter", style=MaterialTheme.typography.labelLarge)
        Canvas(Modifier.fillMaxWidth().height(70.dp).semantics {contentDescription="Recent ambient illuminance history"}) {
            val max=trace.maxOrNull()?.let {ln1p(it)}?.coerceAtLeast(1.0) ?: 1.0
            fun point(i:Int)=Offset(size.width*i/(trace.size-1).coerceAtLeast(1),size.height*(1-ln1p(trace[i])/max).toFloat())
            for(i in 1 until trace.size) drawLine(Color(0xff238d70),point(i-1),point(i),3.dp.toPx())
        }
        Jump("Compare models", "See how the power model performs.", 5, models)
    }
}

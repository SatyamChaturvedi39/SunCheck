package com.suncheck.edge.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.suncheck.edge.*
import com.suncheck.edge.data.*
import kotlin.math.roundToInt
import java.time.Duration

private val Ink = Color(0xff102e38)
internal val Mint = Color(0xffa8e2ca)
internal val Gold = Color(0xfff6c16a)
private val Pine = Color(0xff167864)

@Composable
fun FieldApp(dashboard: DashboardViewModel = viewModel(), reports: Reports = viewModel()) {
    var screen by rememberSaveable { mutableStateOf("Home") }
    var fromReplay by rememberSaveable { mutableStateOf(false) }
    val state by reports.current.collectAsStateWithLifecycle()
    val tools by dashboard.state.collectAsStateWithLifecycle()
    fun go(destination: String) {
        dashboard.pause()
        fromReplay = false
        val tool = Page.entries.find { it.name == destination }
        if (tool != null) dashboard.open(tool)
        screen = if (tool == null) destination else "Tools"
    }
    val active = if (screen == "Tools") tools.page.name else screen
    val tabs = listOf("Home", "Report", "Light", "LAB", "MODEL")
    val labels = listOf("Home", "Report", "Light", "Simulate", "Models")
    val icons = listOf(4, 0, 1, 2, 5)
    BackHandler(enabled = screen != "Home") {
        when {
            screen == "Report" && state.selected != null -> reports.selectEpisode(null)
            active == "LIGHT" -> go("Light")
            fromReplay && (active == "IMPORT" || active == "HISTORY") -> go("REPLAY")
            else -> go("Home")
        }
    }
    Scaffold(bottomBar = {
        NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
            tabs.forEachIndexed { index, target ->
                val selected = active == target || (active == "LIGHT" && target == "Light") ||
                    (active == "Voltage" && target == "Home")
                NavigationBarItem(selected = selected, onClick = {
                    if (target == "Report" && state.selected != null) reports.selectEpisode(null)
                    go(target)
                }, icon = { NavGlyph(icons[index], selected) },
                    label = { Text(labels[index], fontSize = 11.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) })
            }
        }
    }) { inset ->
        Box(Modifier.fillMaxSize().padding(inset)) {
            when (screen) {
                "Home" -> Welcome(::go, !state.busy) { reports.sample(false); go("Report") }
                "Report" -> ReportScreen(reports, state) { go("LAB") }
                "Light" -> Meter({ go("MODEL") }) { dashboard.resetLight(); go("LIGHT") }
                "Bench" -> BenchScreen()
                "Voltage" -> VoltageScreen { go("Home") }
                else -> Dashboard(dashboard) { target ->
                    val nested = tools.page == Page.REPLAY && target in listOf("IMPORT", "HISTORY")
                    go(target)
                    fromReplay = nested
                }
            }
        }
    }
}

@Composable
internal fun NavGlyph(index: Int,active: Boolean) {
    val c=if(active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.size(22.dp)) {
        val u=size.width/20f
        fun line(x:Int,y:Int,x2:Int,y2:Int) = drawLine(c,Offset(x*u,y*u),Offset(x2*u,y2*u),1.6f*u,StrokeCap.Round)
        when(index) {
            0 -> { line(3,4,3,17);line(3,17,18,17);line(5,13,9,8);line(9,8,12,10);line(12,10,17,4) }
            1 -> { drawCircle(c,4*u,style=androidx.compose.ui.graphics.drawscope.Stroke(1.6f*u))
                for (i in 0..7) { val a=Math.PI*i/4; val x=kotlin.math.cos(a).toFloat();val y=kotlin.math.sin(a).toFloat()
                    drawLine(c,center+Offset(7*u*x,7*u*y),center+Offset(9*u*x,9*u*y),1.4f*u) } }
            2 -> { line(7,2,13,2);line(8,3,8,8);line(12,3,12,8);line(8,8,3,16);line(12,8,17,16);line(3,17,17,17);line(6,13,14,13) }
            4 -> { line(2,9,10,2); line(10,2,18,9); line(4,8,4,17); line(4,17,16,17); line(16,17,16,8); line(10,17,10,12) }
            5 -> { for ((x,y) in listOf(4 to 10,10 to 3,16 to 7)) drawLine(c,Offset(x*u,y*u),Offset(x*u,17*u),3*u,StrokeCap.Round) }
            else -> { line(2,5,18,5);line(18,5,16,15);line(16,15,1,15);line(1,15,2,5);line(7,5,6,15);line(13,5,12,15);line(2,10,17,10) }
        }
    }
}

@Composable internal fun Title(text:String) {
    Text(text,Modifier.semantics { heading() },style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReportScreen(vm: Reports, state: ReportState, simulate: () -> Unit) {
    val s=state.survey
    val open=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if(it!=null) vm.preview(it) }
    val pdf=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { if(it!=null) vm.export(it,true) }
    val csv=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { if(it!=null) vm.export(it,false) }
    var samples by rememberSaveable { mutableStateOf(false) }
    var archive by rememberSaveable { mutableStateOf(false) }
    val picker={ open.launch(arrayOf("text/*","application/octet-stream","application/vnd.ms-excel")) }
    if(samples) AlertDialog(onDismissRequest={samples=false},title={Text("Explore a sample day")},text={
        Column {
            TextButton(onClick={samples=false;vm.sample(false)}) {Text("Historical recording · June 14")}
            TextButton(onClick={samples=false;vm.sample(true)}) {Text("Simulated shading · June 12")}
        }
    },confirmButton={TextButton(onClick={samples=false}){Text("Close")}})
    if(archive) AlertDialog(onDismissRequest={archive=false},title={Text("Saved recordings")},text={
        Column(Modifier.verticalScroll(rememberScrollState())) { state.recent.forEach { (id,title) ->
            TextButton(onClick={archive=false;vm.selectSession(id)}) { Text(title) }
        } }
    },confirmButton={TextButton(onClick={archive=false}){Text("Close")}})
    state.preview?.let { p -> AlertDialog(onDismissRequest={if(!state.busy) vm.dismissPreview()},title={Text("Review import")},text={
        val r=p.log.rows
        val gaps=Duration.between(r.first().time,r.last().time).toMinutes()/15+1-r.size
        Text("${p.log.inverter}\n${r.first().time} — ${r.last().time}\n${r.size} readings · 15-minute grid\n$gaps missing slots · ${r.count { it.weather==null }} without full weather\nPower uses the recording’s source units. Confirm compatible dataset units before running inference.")
    },confirmButton={Button(onClick=vm::confirm,enabled=!state.busy){Text("Open report")}},dismissButton={TextButton(onClick=vm::dismissPreview,enabled=!state.busy){Text("Cancel")}}) }
    key(s?.key,state.selected) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=20.dp,vertical=14.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                Text("Daily report",fontSize=24.sp,fontWeight=FontWeight.ExtraBold,color=MaterialTheme.colorScheme.primary)
                if(state.recent.isNotEmpty()) TextButton(onClick={archive=true}){ Text("Recordings") }
            }
            if(state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.message?.let { Text(it,Modifier.semantics { liveRegion=LiveRegionMode.Polite },color=MaterialTheme.colorScheme.primary) }
            if(s!=null && state.selected!=null) {
                TextButton(onClick={vm.selectEpisode(null)}) { Text("‹  Back to report") }
                Detail(s,s.episodes[state.selected],state.review,vm::save)
            } else {
                if(s==null) {
                    Cover("Solar inspection","How did your inverter perform?","Open a day of generation and weather readings to see when output deserves a closer look.")
                    Button(onClick={vm.sample(false)},enabled=!state.busy,modifier=Modifier.fillMaxWidth()) {Text("Open June 14 report")}
                    OutlinedButton(onClick={vm.sample(true)},enabled=!state.busy,modifier=Modifier.fillMaxWidth()) {Text("Try simulated shading")}
                    OutlinedButton(onClick=picker,enabled=!state.busy,modifier=Modifier.fillMaxWidth()) {Text("Import recording")}
                } else {
                    val caption=when {
                        s.low==s.recording.rows.size -> "Low light throughout"
                        s.eligible==0 -> "Insufficient coverage"
                        s.episodes.isEmpty() -> "No sustained shortfall"
                        s.episodes.size==1 -> "One sustained drop in output"
                        else -> "${s.episodes.size} sustained drops in output"
                    }
                    Surface(color = Ink, shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(s.title, color = Mint, style = MaterialTheme.typography.labelLarge)
                            Text(caption, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(when {
                                s.simulated -> "A 50% cut imitates shading for six readings. The weather stays as recorded."
                                s.episodes.isNotEmpty() -> "Three readings in a row were at least 20% below the model estimate."
                                s.eligible == 0 -> "There were no readings the model could compare reliably."
                                else -> "The estimate uses sunlight, air temperature and panel temperature."
                            }, style = MaterialTheme.typography.bodyMedium, color = Color(0xffd9e9e2))
                        }
                    }
                    ReportChart(s)
                    if (s.episodes.isNotEmpty()) {
                        val first = s.episodes.first()
                        Button(onClick={vm.selectEpisode(0)}, modifier=Modifier.fillMaxWidth()) {
                            Text("Why was ${s.recording.rows[first.trigger].time.toLocalTime()} flagged?")
                        }
                    }
                    Jump("Simulate a power drop", "Try the same alert rules with a 50% drop.", 2, simulate)
                    Text("Inverter ${s.recording.inverter}", style=MaterialTheme.typography.labelMedium)
                    Text("Compared ${s.eligible} readings with the weather estimate. Skipped ${s.low} for low light or low expected output.")
                    val unsupported = s.recording.rows.size - s.eligible - s.low
                    if (unsupported > 0) Text("Other readings without a supported comparison: $unsupported")
                    if (s.missing > 0) Text("Missing 15-minute readings: ${s.missing}")
                    if(s.low==s.recording.rows.size) Text("Light stayed below the assessment threshold throughout this recording.")
                    else if(s.eligible==0) Text("Assessing a shortfall needs adequate light, matching weather, units and a supported inverter profile.")
                    if(s.episodes.isNotEmpty()) Title("Inspection periods")
                    s.episodes.forEachIndexed { i,e ->
                        Surface(onClick={vm.selectEpisode(i)},shape=RoundedCornerShape(16.dp),color=MaterialTheme.colorScheme.surfaceVariant) {
                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                Text("${s.recording.rows[e.start].time.toLocalTime()} – ${s.recording.rows[e.end].time.toLocalTime()}",fontSize=20.sp,fontWeight=FontWeight.Bold)
                                val peak=s.evidence.subList(e.start,e.end+1).mapNotNull { it?.loss }.maxOrNull() ?: 0.0
                                Text("${(100*peak).roundToInt()}% below expected at the worst reading. View period ›")
                            }
                        }
                    }
                    TextButton(onClick={samples=true}) {Text("Change sample day")}
                    OutlinedButton(onClick=picker,enabled=!state.busy){Text("Import recording")}
                }
            }
            if(s!=null) {
                HorizontalDivider()
                FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Button(onClick={pdf.launch("SunCheck-report.pdf")},enabled=!state.busy){Text("Save PDF")}
                    OutlinedButton(onClick={csv.launch("SunCheck-evidence.csv")},enabled=!state.busy){Text("Export CSV")}
                }
            }
        }
    }
}

@Composable
internal fun Cover(kicker:String,title:String,body:String) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Ink)) {
        SolarField()
        Column(Modifier.padding(horizontal=20.dp,vertical=16.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
            Text(kicker,color=Mint,fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.labelLarge)
            Text(title,color=Color.White,fontSize=28.sp,lineHeight=31.sp,fontWeight=FontWeight.Bold,modifier=Modifier.semantics { heading() })
            Text(body,color=Color(0xffd9e9e2),style=MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable private fun ReportChart(s: Survey) {
    val rows=s.recording.rows
    var pick by rememberSaveable(s.key) { mutableIntStateOf(s.episodes.firstOrNull()?.trigger ?: rows.indices.maxBy { rows[it].actual }) }
    val first=rows.first().time
    val total=Duration.between(first,rows.last().time).toMinutes().coerceAtLeast(1)
    val limit=maxOf(1.0,rows.maxOf { it.actual },s.evidence.maxOf { it?.expected ?: 0.0 })
    val grid=MaterialTheme.colorScheme.outline.copy(alpha=.35f)
    val observed=if(isSystemInDarkTheme()) Mint else Pine
    val expected=if(isSystemInDarkTheme()) Gold else Color(0xffa36105)
    Row(horizontalArrangement=Arrangement.spacedBy(16.dp)) {
        Text("━  Output",color=observed,fontWeight=FontWeight.Bold)
        Text("┄  Model estimate",color=expected,fontWeight=FontWeight.Bold)
    }
    Text("Tap the chart to inspect a time." + if (s.episodes.isEmpty()) "" else " Gold marks periods to check.",style=MaterialTheme.typography.bodySmall)
    Canvas(Modifier.fillMaxWidth().height(127.dp).semantics { contentDescription="Observed and expected power. Use the reading controls below." }.pointerInput(s.key) {
        detectTapGestures { p ->
            val t=p.x/size.width*total
            pick=rows.indices.minBy { kotlin.math.abs(Duration.between(first,rows[it].time).toMinutes()-t) }

        }
    }) {
        fun x(i:Int)=Duration.between(first,rows[i].time).toMinutes().toFloat()/total*size.width
        fun y(v:Double)=size.height-3-(v/limit).toFloat()*(size.height-8)
        for(k in 0..3) drawLine(grid,Offset(0f,size.height*k/3),Offset(size.width,size.height*k/3),1f)
        for(e in s.episodes) drawRect(Gold.copy(alpha=.23f),Offset(x(e.start),0f),androidx.compose.ui.geometry.Size((x(e.end)-x(e.start)).coerceAtLeast(2f),size.height))
        for(i in 1..rows.lastIndex) if(rows[i-1].time.plusMinutes(15)==rows[i].time) {
            drawLine(observed,Offset(x(i-1),y(rows[i-1].actual)),Offset(x(i),y(rows[i].actual)),2.8.dp.toPx())
            val a=s.evidence[i-1]?.expected;val b=s.evidence[i]?.expected
            if(a!=null && b!=null) drawLine(expected,Offset(x(i-1),y(a)),Offset(x(i),y(b)),1.7.dp.toPx(),pathEffect=PathEffect.dashPathEffect(floatArrayOf(7f,4f)))
        }
        drawLine(grid,Offset(x(pick),0f),Offset(x(pick),size.height),2.dp.toPx())
        drawCircle(observed,4.dp.toPx(),Offset(x(pick),y(rows[pick].actual)))
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
        Text(rows.first().time.toLocalTime().toString(),style=MaterialTheme.typography.labelMedium)
        Text(rows.last().time.toLocalTime().toString(),style=MaterialTheme.typography.labelMedium)
    }
    Surface(shape=RoundedCornerShape(16.dp),color=MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text("${rows[pick].time.toLocalTime()}   ·   Power in source units", style = MaterialTheme.typography.labelLarge)
            val loss = s.evidence[pick]?.loss
            Text(when {
                s.evidence[pick]?.status == com.suncheck.edge.domain.Status.LOW_LIGHT -> "Too little light or expected power to compare."
                s.evidence[pick]?.status == com.suncheck.edge.domain.Status.OUT_OF_RANGE -> "Weather outside the model’s range."
                loss == null -> "No reliable comparison for this reading."
                loss == 0.0 -> "Output met or exceeded the estimate."
                loss == 1.0 -> "Zero output when the model expected power."
                else -> "Output was ${number(loss * 100)}% below the estimate."
            })
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) { Text(if (s.simulated) "Simulated" else "Recorded",color=observed); Text(display(rows[pick].actual),fontWeight=FontWeight.Bold,fontSize=21.sp) }
                Column(Modifier.weight(1f)) { Text("Estimate",color=expected); Text(display(s.evidence[pick]?.expected),fontWeight=FontWeight.Bold,fontSize=21.sp) }
            }
        }
    }
    Row { TextButton(onClick={pick--},enabled=pick>0){Text("Previous reading")};TextButton(onClick={pick++},enabled=pick<rows.lastIndex){Text("Next reading")} }
}

@Composable private fun Detail(s:Survey,e:Episode,review:Review,save:(Review)->Unit) {
    var note by rememberSaveable(s.key,e.start,review.note) {mutableStateOf(review.note)}
    var checked by rememberSaveable(s.key,e.start,review.reviewed) {mutableStateOf(review.reviewed)}
    val rows=s.recording.rows
    Cover(if(s.simulated) "Simulated inspection" else "Inspection evidence",
        "${rows[e.start].time.toLocalTime()} – ${rows[e.end].time.toLocalTime()}",
        "${Duration.between(rows[e.start].time,rows[e.end].time).toMinutes()} minutes · ${if(e.recovered) "Recovery confirmed" else "Recovery unconfirmed"}")
    Heading("Why it was flagged")
    Text("At ${rows[e.trigger].time.toLocalTime()}, three consecutive eligible readings had fallen at least 20% below expected output. Compare the inverter log with local shade and weather. These numbers alone cannot identify the cause.")
    var first by rememberSaveable(s.key,e.start) { mutableIntStateOf(e.start) }
    for(i in first..minOf(first+7,e.end)) {
        val r=rows[i]; val a=s.evidence[i]
        Text("${r.time.toLocalTime()}   ·   ${a?.status?.label}",fontWeight=FontWeight.Bold)
        Text("Observed ${display(r.actual)}    Expected ${display(a?.expected)}\nIrradiation ${number(r.weather?.irradiation, 3)}   ·   Air ${display(r.weather?.ambient)} °C   ·   Panel ${display(r.weather?.module)} °C")
        HorizontalDivider()
    }
    if(e.end-e.start>=8) {
        Row {
            TextButton(onClick={first-=8},enabled=first>e.start){Text("Earlier evidence")}
            TextButton(onClick={first+=8},enabled=first+8<=e.end){Text("Later evidence")}
        }
    }
    OutlinedTextField(note,{note=it.take(4000)},label={Text("Inspection note")},modifier=Modifier.fillMaxWidth())
    Row(verticalAlignment=Alignment.CenterVertically) { Checkbox(checked,{checked=it});Text("Reviewed") }
    Button(onClick={save(Review(note,checked))}){Text("Save inspection")}
}

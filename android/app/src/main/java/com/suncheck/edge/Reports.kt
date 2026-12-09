package com.suncheck.edge

import android.app.Application
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.suncheck.edge.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.OutputStream
import java.util.Locale

data class Preview(val title: String, val csv: String, val log: Recording)
data class ReportState(val survey: Survey? = null, val preview: Preview? = null, val busy: Boolean = false,
    val message: String? = null, val recent: List<Pair<String,String>> = emptyList(), val selected: Int? = null,
    val review: Review = Review())

class Reports(app: Application): AndroidViewModel(app) {
    private val store = SurveyStore(app)
    private val assets by lazy { Assets(app.assets) }
    private val resolver = app.contentResolver
    private val state = MutableStateFlow(ReportState())
    val current = state.asStateFlow()
    private var task: Job? = null
    private fun work(block: suspend (ReportState) -> ReportState) {
        if (task?.isActive == true) return
        val initial = state.value
        state.value = initial.copy(busy=true,message=null)
        task = viewModelScope.launch {
            try {
                state.value = withContext(Dispatchers.IO) { block(initial.copy(message=null)) }.copy(busy=false)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { state.value = initial.copy(busy=false,message=e.message ?: "Could not read this recording.") }
        }
    }
    init { work { val list = store.recent(); it.copy(recent=list,survey=list.firstOrNull()?.let { r -> store.load(r.first,assets.metadata) }) } }
    fun sample(injected: Boolean) = work { initial ->
        val meta = assets.metadata
        val day = if (injected) meta.labStart.take(10) else "2020-06-14"
        val input = getApplication<Application>().assets.suncheckBytes("replay.csv").decodeToString().lines()
        val rows = input.drop(1).filter { it.startsWith(day) }.toMutableList()
        require(rows.isNotEmpty())
        if (injected) {
            val first = rows.indexOfFirst { it.startsWith(meta.labStart) }
            require(first >= 0 && first+6 <= rows.size)
            for (index in first until first+6) {
                val v = rows[index].split(',').toMutableList()
                v[6] = (v[6].toDouble()*.5).toString()
                v[7] = "SIMULATED_50_PERCENT"
                rows[index] = v.joinToString(",")
            }
        }
        val csv = (listOf(input.first()) + rows).joinToString("\n")
        val survey = store.analyze(if (injected) "Simulated shading · $day" else "Historical day · $day",csv,injected,meta)
        store.save(survey,csv)
        initial.copy(survey=survey,selected=null,preview=null,recent=store.recent())
    }
    fun preview(uri: Uri) = work {
        val bytes = resolver.openInputStream(uri)?.use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val size = input.read(buffer)
                if (size < 0) break
                require(output.size()+size <= 3_000_000) { "Select a CSV smaller than 3 MB." }
                output.write(buffer,0,size)
            }
            output.toByteArray()
        } ?: error("Could not open the selected file.")
        val csv = bytes.decodeToString(throwOnInvalidSequence=true)
        val log = recording(csv)
        it.copy(preview=Preview("Imported · ${log.rows.first().time.toLocalDate()}",csv,log))
    }
    fun dismissPreview() { state.value = state.value.copy(preview=null) }
    fun confirm() = work { initial ->
        val p = requireNotNull(initial.preview)
        val survey = store.analyze(p.title,p.csv,false,assets.metadata)
        store.save(survey,p.csv)
        initial.copy(survey=survey,preview=null,selected=null,recent=store.recent())
    }
    fun selectSession(key: String) = work {
        val survey = store.load(key,assets.metadata)
        store.writableDatabase.execSQL("UPDATE recordings SET opened=? WHERE id=?",arrayOf(System.currentTimeMillis(),key))
        it.copy(survey=survey,selected=null,recent=store.recent())
    }
    fun selectEpisode(i: Int?) = work { val s = requireNotNull(it.survey)
        it.copy(selected=i,review=i?.let { j -> store.review(s,s.episodes[j]) } ?: Review()) }
    fun save(review: Review) = work {
        val s = requireNotNull(it.survey)
        store.annotate(s,s.episodes[requireNotNull(it.selected)],review)
        it.copy(review=review,message="Inspection saved on this device.")
    }
    fun export(uri: Uri,pdf: Boolean) = work {
        val s = requireNotNull(it.survey)
        val notes = s.episodes.map { ep -> store.review(s,ep) }
        resolver.openOutputStream(uri,"wt")?.use { output ->
            if (pdf) reportPdf(s,notes,output) else output.bufferedWriter().use { writer ->
                writer.appendLine("source_line,timestamp,plant_id,inverter_id,irradiation,ambient_temperature,module_temperature,observed,expected,loss_fraction,state,episode,reviewed,note,provenance,model_sha256")
                for ((index,row) in s.recording.rows.withIndex()) {
                    val a=s.evidence[index]
                    val episode=s.episodes.indexOfFirst { index in it.start..it.end }
                    val note=notes.getOrNull(episode)
                    writer.appendLine(listOf(row.line,row.time,s.recording.plant,s.recording.inverter,row.irradiation,row.ambient,row.module,
                        row.actual,a?.expected,a?.loss,a?.status?.label ?: "Raw trace",episode.takeIf { n -> n>=0 }?.plus(1),
                        note?.reviewed,note?.note,row.provenance,s.profile).joinToString(",") { v -> "\"" + v.toStringOrEmpty().replace("\"","\"\"") + "\"" })
                }
            }
        } ?: error("Cannot write the selected document.")
        it.copy(message=if (pdf) "PDF report saved." else "Evidence CSV saved.")
    }
    private fun Any?.toStringOrEmpty() = this?.toString() ?: ""
    private fun reportPdf(s: Survey, notes: List<Review>, output: OutputStream) {
        val rules = assets.metadata.rules
        val doc = PdfDocument()
        try {
            var pageNumber = 1
            fun page() = doc.startPage(PdfDocument.PageInfo.Builder(595,842,pageNumber++).create())
            var page = page()
            var y = 50f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color=android.graphics.Color.rgb(24,49,66) }
            fun line(value: String,size: Float = 12f) {
                paint.textSize=size
                for (paragraph in value.lines()) {
                    var rest=paragraph
                    do {
                        if (y > 785) { doc.finishPage(page); page=page(); y=50f }
                        val n=paint.breakText(rest,true,495f,null).coerceAtLeast(1).coerceAtMost(rest.length)
                        page.canvas.drawText(rest.take(n),48f,y,paint)
                        y+=size+6; rest=rest.drop(n)
                    } while (rest.isNotEmpty())
                }
            }
            line("SunCheck  /  Solar inspection report",23f)
            line(s.title,16f); line("Plant ${s.recording.plant}   ·   Inverter ${s.recording.inverter}")
            line("${s.recording.rows.first().time} through ${s.recording.rows.last().time}")
            line("${s.recording.rows.size} readings   ·   ${s.missing} missing slots   ·   ${s.low} low light")
            line("${s.eligible} assessed for loss   ·   ${s.episodes.size} inspection periods")
            line("Power in dataset units. Model profile: ${s.profile}")
            line("Inspection: ${(rules.highLoss*100).toInt()}% loss for ${rules.alertSamples} readings. Recovery: ${(rules.recoveryLoss*100).toInt()}% or less for ${rules.recoverySamples}.")
            s.episodes.forEachIndexed { i,e ->
                val row=s.recording.rows[e.trigger]; val a=s.evidence[e.trigger]
                line("Inspection ${i+1}   ·   ${if (notes[i].reviewed) "Reviewed" else "Open"}",16f)
                line("${s.recording.rows[e.start].time} through ${s.recording.rows[e.end].time}")
                line("Triggered at ${row.time}. Expected ${display(a?.expected)}, observed ${display(row.actual)}.")
                line(if(e.recovered) "Recovery confirmed." else "Recovery unconfirmed at interruption or end of recording.")
                if(notes[i].note.isNotBlank()) line(notes[i].note)
            }
            doc.finishPage(page); doc.writeTo(output)
        } finally { doc.close() }
    }
    override fun onCleared() { store.close(); super.onCleared() }
}
fun display(v: Double?) = v?.let { String.format(Locale.US,"%,.1f",it) } ?: "—"

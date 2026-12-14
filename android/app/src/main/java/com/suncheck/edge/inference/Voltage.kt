package com.suncheck.edge.inference

import android.content.res.AssetManager
import com.suncheck.edge.data.sha256
import com.suncheck.edge.data.suncheckBytes
import org.json.JSONObject
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

data class VoltageResult(val mv: Int, val status: String, val forecast: Int = 0,
                         val output: Int = 0, val count: Int = 0)

class Voltage(assets: AssetManager) : AutoCloseable {
    private val history = ArrayList<Int>(8)
    private var base = 0
    private var alarm = 0
    private var good = 0
    private var streak = 0
    private var direction = 0
    private val input = ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder())
    private val output = ByteBuffer.allocateDirect(1).order(ByteOrder.nativeOrder())
    private val runtime: Interpreter
    init {
        val info = JSONObject(assets.suncheckBytes("voltage.json").decodeToString())
        val data = assets.suncheckBytes("voltage_int8.tflite")
        require(sha256(data) == info.getString("sha256"))
        val model = ByteBuffer.allocateDirect(data.size).order(ByteOrder.nativeOrder())
        model.put(data).rewind()
        runtime = Interpreter(model, Interpreter.Options().setUseXNNPACK(false).setNumThreads(1))
        val tensor = runtime.getInputTensor(0)
        require(tensor.dataType() == DataType.INT8 && tensor.numBytes() == 8 &&
            tensor.quantizationParams().scale == 1f && tensor.quantizationParams().zeroPoint == 0 &&
            runtime.getOutputTensor(0).dataType() == DataType.INT8 && runtime.getOutputTensor(0).numBytes() == 1)
    }

    fun reset() {
        history.clear()
        base = 0
        alarm = 0
        good = 0
        streak = 0
        direction = 0
    }

    // ml/voltage.py and SunCheckVoltage/voltage_monitor.h define the same stream semantics.
    fun step(mv: Int): VoltageResult {
        if (mv !in 0..26000) {
            reset()
            return VoltageResult(mv, "Sensor error")
        }
        if (base == 0) {
            if (mv < 500) {
                reset()
                return VoltageResult(mv, "Need light")
            }
            if (history.size == 8) history.removeAt(0)
            history.add(mv)
            if (history.size < 8 || (history.max() - history.min()) * 20 > history.min())
                return VoltageResult(mv, "Calibrating", count = history.size)
            base = (history.sum() + 4) / 8
            return VoltageResult(mv, "Ready", count = 8)
        }
        input.rewind()
        for (v in history) input.put(((v-base)*512+base).floorDiv(2*base).coerceIn(-128,127).toByte())
        input.rewind()
        output.rewind()
        runtime.run(input,output)
        val q = output.get(0).toInt()
        val params = runtime.getOutputTensor(0).quantizationParams()
        val expected = (base*(1.0+(q-params.zeroPoint)*params.scale.toDouble()/256)+0.5).toInt()
        val diff = mv-expected
        val next = if (abs(diff)*10 < expected) 0 else if (diff > 0) 1 else -1
        if (next != 0) {
            good = 0
            streak = if (next == direction) minOf(3, streak+1) else 1
            if (streak == 3) alarm = next
        } else {
            streak = 0
            if (alarm != 0) {
                good = if (abs(diff)*20 <= expected) good+1 else 0
                if (good >= 2) { alarm = 0; good = 0 }
            }
            if (alarm == 0) {
                history.removeAt(0)
                history.add(mv)
                if (abs(mv-base)*5 > base) base = maxOf(500, (history.sum()+4)/8)
            }
        }
        direction = next
        val label = when {
            good > 0 -> "Recovering"
            alarm < 0 -> "Inspect low"
            alarm > 0 -> "Inspect high"
            next < 0 -> "Watch low"
            next > 0 -> "Watch high"
            else -> "Normal"
        }
        return VoltageResult(mv,label,expected,q,if (good>0) good else streak)
    }
    override fun close() = runtime.close()
}

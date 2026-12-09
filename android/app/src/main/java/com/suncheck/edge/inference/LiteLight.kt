package com.suncheck.edge.inference

import android.content.res.AssetManager
import com.suncheck.edge.data.sha256
import com.suncheck.edge.data.suncheckBytes
import com.suncheck.edge.domain.quantize
import org.json.JSONObject
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

class LiteLight(assets: AssetManager): AutoCloseable {
    val info = JSONObject(assets.suncheckBytes("light.json").decodeToString())
    private val input = ByteBuffer.allocateDirect(1).order(ByteOrder.nativeOrder())
    private val output = ByteBuffer.allocateDirect(1).order(ByteOrder.nativeOrder())
    private val runtime: Interpreter
    private var count = 0
    var on = false
        private set
    var inputByte = 0
        private set
    var outputByte = 0
        private set
    init {
        val data = assets.suncheckBytes("light_int8.tflite")
        check(info.getString("sha256") == sha256(data))
        val buffer = ByteBuffer.allocateDirect(data.size).order(ByteOrder.nativeOrder())
        buffer.put(data).rewind()
        runtime = Interpreter(buffer,Interpreter.Options().setUseXNNPACK(false).setNumThreads(1))
        val tensor = runtime.getInputTensor(0)
        check(tensor.dataType() == DataType.INT8 && runtime.getOutputTensor(0).dataType() == DataType.INT8)
        check(tensor.shape().contentEquals(intArrayOf(1,1)) && info.getDouble("input_scale").toFloat()==tensor.quantizationParams().scale)
    }
    fun reset() { count=0; on=false }
    fun step(lux: Double?): Boolean {
        if (lux == null || lux < 0 || !lux.isFinite()) { reset(); return false }
        inputByte = quantize(Math.log1p(lux).toFloat(),info.getDouble("input_scale"),info.getInt("input_zero")).byte.toInt()
        input.put(0,inputByte.toByte()); input.rewind(); output.rewind()
        runtime.run(input,output)
        outputByte = output.get(0).toInt()
        val change = if (on) outputByte <= info.getInt("off_byte") else outputByte >= info.getInt("on_byte")
        count = if (change) count+1 else 0
        if (count == 2) { on = !on; count = 0 }
        return on
    }
    override fun close() = runtime.close()
}

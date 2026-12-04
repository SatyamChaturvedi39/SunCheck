package com.suncheck.edge.inference

import android.content.res.AssetManager
import android.os.SystemClock
import com.suncheck.edge.data.ModelMetadata
import com.suncheck.edge.data.ModelSpec
import com.suncheck.edge.data.TensorSpec
import com.suncheck.edge.data.sha256
import com.suncheck.edge.data.suncheckBytes
import com.suncheck.edge.domain.Prediction
import com.suncheck.edge.domain.Weather
import com.suncheck.edge.domain.quantize
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.Tensor

class LitePower(assets: AssetManager, private val meta: ModelMetadata, val spec: ModelSpec) : AutoCloseable {
    private val integer = spec.input.dtype == "int8"
    private val dtype = if (integer) DataType.INT8 else DataType.FLOAT32
    private val model = assets.suncheckBytes(spec.file)
    private val interpreter: Interpreter
    private val input = ByteBuffer.allocateDirect(if (integer) 3 else 12).order(ByteOrder.nativeOrder())
    private val output = ByteBuffer.allocateDirect(if (integer) 1 else 4).order(ByteOrder.nativeOrder())
    private val features = FloatArray(3)
    var lastInvokeNs = 0L
        private set
    var lastOutputByte: Int? = null
        private set

    init {
        require(model.size == spec.bytes && sha256(model) == spec.hash) { "Model failed verification: ${spec.file}" }
        val buffer = ByteBuffer.allocateDirect(model.size).order(ByteOrder.nativeOrder())
        buffer.put(model).rewind()
        val runtime = Interpreter(buffer, Interpreter.Options().setNumThreads(1).setUseXNNPACK(false))
        try {
            require(runtime.inputTensorCount == 1 && runtime.outputTensorCount == 1)
            validate(runtime.getInputTensor(0), spec.input, listOf(1, 3))
            validate(runtime.getOutputTensor(0), spec.output, listOf(1, 1))
        } catch (failure: Exception) {
            runtime.close()
            throw failure
        }
        interpreter = runtime
    }

    private fun validate(tensor: Tensor, expected: TensorSpec, shape: List<Int>) {
        require(tensor.dataType() == dtype && tensor.shape().toList() == shape && expected.shape == shape)
        if (integer) {
            val quantization = tensor.quantizationParams()
            require(expected.dtype == "int8" && expected.scale > 0 &&
                quantization.scale == expected.scale.toFloat() && quantization.zeroPoint == expected.zero)
        } else require(expected.dtype == "float32")
    }

    fun predict(weather: Weather): Prediction {
        meta.standardize(weather, features)
        input.rewind()
        output.rewind()
        var clipped = false
        for (value in features) {
            if (integer) {
                val quantized = quantize(value, spec.input.scale, spec.input.zero)
                input.put(quantized.byte)
                clipped = clipped || quantized.clipped
            } else input.putFloat(value)
        }
        input.rewind()
        val before = SystemClock.elapsedRealtimeNanos()
        interpreter.run(input, output)
        lastInvokeNs = SystemClock.elapsedRealtimeNanos() - before
        val normalized = if (integer) {
            val byte = output.get(0).toInt()
            lastOutputByte = byte
            (byte - spec.output.zero) * spec.output.scale
        } else output.getFloat(0).toDouble()
        return Prediction(normalized.coerceAtLeast(0.0) * meta.powerRef, clipped)
    }

    override fun close() = interpreter.close()
}

package com.suncheck.edge.bench

import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class PanelState(val label: String) {
    UNAVAILABLE("Sensor unavailable"), LOW_LIGHT("Low light"), NEEDS_REFERENCE("Set a reference"),
    CALIBRATING("Measuring the uncovered panel"), OUTSIDE_REFERENCE("Check reference conditions"),
    TRACKING("Tracking output"), WATCH("Output dip"), INSPECT("Inspect panel")
}

data class PanelSample(val sequence: Int, val lux: Int?, val millivolts: Int?,
                       val tenthsMa: Int?, val expectedMw: Double?, val state: PanelState) {
    val powerMw: Double? get() = millivolts?.let { mv -> tenthsMa?.let { mv * it.toDouble() / 10000 } }

    companion object {
        fun decode(bytes: ByteArray): PanelSample? {
            if (bytes.size != 14 || bytes[0].toInt() != 1) return null
            val state = PanelState.entries.getOrNull(bytes[1].toInt()) ?: return null
            val flags = bytes[2].toInt()
            if (flags !in 0..3 || bytes[3].toInt() != 0) return null
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            fun word(offset: Int) = buffer.getShort(offset).toInt() and 65535
            return PanelSample(word(4), word(6).takeIf { flags and 1 != 0 },
                word(8).takeIf { flags and 2 != 0 }, word(10).takeIf { flags and 2 != 0 },
                word(12).takeUnless { it == 65535 }?.div(10.0), state)
        }
    }
}

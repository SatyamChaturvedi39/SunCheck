package com.suncheck.edge

import com.suncheck.edge.bench.PanelSample
import com.suncheck.edge.bench.PanelState
import org.junit.Assert.*
import org.junit.Test

class PanelSampleTest {
    @Test fun benchFramePreservesUnitsAndUnavailableFields() {
        val frame = byteArrayOf(1, 7, 3, 0, -1, -1, -48, 7, -96, 15, -56, 0, -80, 4)
        val sample = PanelSample.decode(frame)!!
        assertEquals(PanelState.INSPECT, sample.state)
        assertEquals(65535, sample.sequence)
        assertEquals(2000, sample.lux)
        assertEquals(80.0, sample.powerMw!!, 0.0)
        assertEquals(120.0, sample.expectedMw!!, 0.0)
        frame[2] = 0; frame[12] = -1; frame[13] = -1
        val missing = PanelSample.decode(frame)!!
        assertNull(missing.powerMw)
        assertNull(missing.lux)
        assertNull(missing.expectedMw)
        frame[0] = 2
        assertNull(PanelSample.decode(frame))
        assertNull(PanelSample.decode(byteArrayOf()))
    }
}

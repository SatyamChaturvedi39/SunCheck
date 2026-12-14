package com.suncheck.edge

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.suncheck.edge.inference.Voltage
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VoltageTest {
    @Test fun int8VoltageGolden() {
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        val rows = JSONObject(assets.open("suncheck/voltage.json").bufferedReader().use { it.readText() }).getJSONArray("golden")
        Voltage(assets).use { monitor ->
            for (i in 0 until rows.length()) {
                val r = rows.getJSONArray(i)
                val v = monitor.step(r.getInt(0))
                assertEquals("sample $i",r.getString(1),v.status)
                assertEquals("forecast $i",r.getInt(2),v.forecast)
                assertEquals("byte $i",r.getInt(3),v.output)
            }
        }
    }
}

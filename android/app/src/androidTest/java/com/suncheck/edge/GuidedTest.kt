package com.suncheck.edge

import android.os.SystemClock
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.suncheck.edge.domain.Status
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GuidedTest {
    @Test fun guidedTestSurvivesAnotherToolAndResetsCleanly() {
        val runner = InstrumentationRegistry.getInstrumentation()
        val store = ViewModelStore()
        lateinit var vm: DashboardViewModel
        fun onMain(f: () -> Unit) = runner.runOnMainSync { f() }
        fun await(ready: (DashboardState) -> Boolean) {
            val deadline = SystemClock.elapsedRealtime() + 10000
            while (!ready(vm.state.value)) {
                assertNull(vm.state.value.error)
                assertTrue("Timed out waiting for inference", SystemClock.elapsedRealtime() < deadline)
                SystemClock.sleep(25)
            }
        }
        try {
            onMain {
                val factory = ViewModelProvider.AndroidViewModelFactory.getInstance(
                    runner.targetContext.applicationContext as android.app.Application)
                vm = ViewModelProvider(store, factory)[DashboardViewModel::class.java]
            }
            await { it.metadata != null }
            assertTrue(vm.state.value.replay.history.isEmpty())
            onMain { vm.open(Page.LAB) }
            val expected = listOf(Status.WATCH, Status.WATCH, Status.INSPECT, Status.RECOVERING, Status.NORMAL)
            expected.forEachIndexed { i, status ->
                if (i == 1) {
                    onMain { vm.open(Page.REPLAY); vm.step() }
                    await { it.replay.history.size == 1 }
                    assertEquals(Status.LOW_LIGHT, vm.state.value.replay.history.single().status)
                    onMain { vm.open(Page.LAB) }
                }
                onMain { vm.guidedStep() }
                await { it.lab.history.size == i + 1 }
                val assessment = vm.state.value.lab.history.last()
                assertEquals(status, assessment.status)
                assertEquals(if (i < 3) .5 else 0.0, assessment.reading.severity, 0.0)
                assertNotNull(assessment.expected)
            }
            onMain { vm.guidedStep() }
            assertTrue(vm.state.value.lab.history.isEmpty())
            onMain { vm.labMode(false); vm.preset(Preset.SOILING); vm.step() }
            await { it.lab.history.isNotEmpty() }
            onMain { vm.labMode(true); vm.guidedStep() }
            await { it.lab.history.isNotEmpty() }
            assertEquals(1, vm.state.value.lab.history.single().progress)
            onMain { vm.open(Page.REPLAY); vm.day("2020-06-14") }
            await { it.replay.history.size == 1 }
            onMain { vm.jumpToEleven() }
            await { it.replay.history.lastOrNull()?.reading?.time?.hour == 11 }
            assertEquals(Status.WATCH, vm.state.value.replay.history.single().status)
            repeat(2) { i ->
                onMain { vm.step() }
                await { it.replay.history.size == i + 2 }
            }
            assertEquals(Status.INSPECT, vm.state.value.replay.history.last().status)
        } finally {
            onMain { store.clear() }
        }
    }
}

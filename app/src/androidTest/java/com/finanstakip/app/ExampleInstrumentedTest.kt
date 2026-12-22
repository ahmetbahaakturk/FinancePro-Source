package com.finanstakip.app

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4

import org.junit.Test
import org.junit.runner.RunWith

import org.junit.Assert.*

/**
 * Instrumented test, which will execute on an Android device.
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
@RunWith(AndroidJUnit4::class)
class ExampleInstrumentedTest {
    @Test
    fun useAppContext() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val applicationId = instrumentation.targetContext.packageName
        assertEquals("${applicationId}.test", instrumentation.context.packageName)
        val authority = "${applicationId}.attachments"
        val provider = instrumentation.targetContext.packageManager.resolveContentProvider(authority, 0)
        assertEquals(applicationId, provider?.packageName)
    }
}

package com.nekospeak.tts.engine

import ai.onnxruntime.OnnxTensor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.FloatBuffer

@RunWith(AndroidJUnit4::class)
class OnnxSessionLifetimeTest {
    @Test fun overlappingReadersShareOneGraphWithoutInvalidatingLiveOwners() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val file = File.createTempFile("reader-lease-", ".onnx", instrumentation.targetContext.cacheDir)
        try {
            instrumentation.context.assets.open("identity.onnx").use { input -> file.outputStream().use { input.copyTo(it) } }
            OnnxRuntimeManager.acquire(file, 1).use { first ->
                OnnxRuntimeManager.acquire(file, 1).use { second ->
                    org.junit.Assert.assertSame(first.session, second.session)
                    first.close() // stale read/preview owner; close is idempotent
                    OnnxTensor.createTensor(OnnxRuntimeManager.getEnvironment(), FloatBuffer.wrap(floatArrayOf(42f)), longArrayOf(1)).use { input ->
                        second.session.run(mapOf("input" to input)).use { out ->
                            assertEquals(42f, (out[0] as OnnxTensor).floatBuffer.get(0), 0f)
                        }
                    }
                }
            }
        } finally { file.delete() }
    }

    @Test fun allGraphsRemainUsableUntilExplicitRelease() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val file = File(instrumentation.targetContext.cacheDir, "session-test.onnx")
        instrumentation.context.assets.open("identity.onnx").use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        val keys = (1..6).map { "session-test-$it" }
        try {
            val sessions = keys.map { OnnxRuntimeManager.getOrCreateSession(it, file, 1) }
            OnnxTensor.createTensor(OnnxRuntimeManager.getEnvironment(), FloatBuffer.wrap(floatArrayOf(42f)), longArrayOf(1)).use { input ->
                // The old four-entry LRU had already closed sessions 1 and 2.
                sessions.forEach { session ->
                    session.run(mapOf("input" to input)).use { output ->
                        assertEquals(42f, (output[0] as OnnxTensor).floatBuffer.get(0), 0f)
                    }
                }
                OnnxRuntimeManager.releaseSession(keys.first())
                sessions.last().run(mapOf("input" to input)).use { output ->
                    assertEquals(42f, (output[0] as OnnxTensor).floatBuffer.get(0), 0f)
                }
            }
        } finally {
            keys.forEach(OnnxRuntimeManager::releaseSession)
            file.delete()
        }
    }
}

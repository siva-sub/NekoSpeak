package com.nekospeak.tts.engine

import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.engine.kitten2.Kitten2Engine
import android.os.Bundle
import android.os.SystemClock
import kotlinx.coroutines.runBlocking
import java.io.File
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class KittenCpuBenchmark {
    @Test fun compareIntraOpThreads() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation(); val ctx=inst.targetContext
        val model = InstrumentationRegistry.getArguments().getString("qaModel")
        assumeTrue(ctx.packageName.endsWith(".handsetqa") && model in listOf("kitten2_mini_en","kitten2_nano_en"))
        for (threads in listOf(1,2,4,4,2,1)) {
            val sessions = object : OnnxSessions by OnnxRuntimeManager {
                override fun acquire(modelFile: File, threadCount: Int) = OnnxRuntimeManager.acquire(modelFile,threads)
            }
            val engine=Kitten2Engine(ctx,sessions,model!!)
            try {
                assertTrue(engine.initialize())
                repeat(3) { i ->
                    val start=SystemClock.elapsedRealtime(); var first=-1L; var count=0
                    engine.synthesize(SynthesisRequest("The red kite flew over the garden on a sunny afternoon.",voice="kitten2:en:eleanor"), object : TtsAudioSink {
                        override fun getSampleRate()=24000; override fun isCancelled()=false
                        override fun onAudioAvailable(samples:FloatArray):Boolean { count+=samples.size; if(first<0 && samples.any { it!=0f }) first=SystemClock.elapsedRealtime()-start;return true }
                    })
                    val elapsed=SystemClock.elapsedRealtime()-start;assertTrue(count>2400 && first>=0)
                    inst.sendStatus(0,Bundle().apply {putString("stream","\nmodel=$model threads=$threads i=$i firstMs=$first elapsedMs=$elapsed samples=$count rtf=${elapsed*24.0/count}\n")})
                }
            } finally { engine.release() }
        }
    }
}

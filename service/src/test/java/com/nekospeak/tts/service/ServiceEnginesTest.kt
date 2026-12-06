package com.nekospeak.tts.service

import com.nekospeak.tts.engine.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ServiceEnginesTest {
    private class Fake(val init: suspend () -> Boolean = { true }) : TtsEngine {
        val releases = AtomicInteger()
        val released = CompletableDeferred<Unit>()
        override suspend fun initialize() = init()
        override fun isInitialized() = releases.get() == 0
        override fun release() { releases.incrementAndGet(); released.complete(Unit) }
        override fun getSampleRate() = 16000
        override fun getVoices() = listOf("example")
        override suspend fun synthesize(request: SynthesisRequest, sink: TtsAudioSink) = Unit
    }

    @Test(timeout = 10000) fun failedOrThrowingInitializationReleasesCandidateAndKeepsWorkingEngine() = runBlocking {
        val failures = mutableListOf<Throwable>()
        val owner = ServiceEngines(this, failures::add)
        val working = Fake()
        owner.reload { working }; owner.awaitLoading(5000)
        for (bad in listOf(Fake { false }, Fake { error("load failed") })) {
            owner.reload { bad }; owner.awaitLoading(5000)
            assertSame(working, owner.current)
            assertEquals(1, bad.releases.get())
        }
        assertEquals("load failed", failures.single().message)
        owner.close()
        assertEquals(1, working.releases.get())
    }

    @Test(timeout = 10000) fun failedReplacementCannotSpeakUsingPreviousModelIdentity() = runBlocking {
        val owner = ServiceEngines(this) { throw it }
        val piper = Fake(); owner.reload("piper") { piper }; owner.awaitLoading(5000)
        owner.reload("phonon") { Fake { false } }; owner.awaitLoading(5000)
        owner.use("phonon") { assertNull(it) }; owner.use("piper") { assertSame(piper,it) }
        owner.close()
    }

    @Test(timeout = 10000) fun lateNativeInitializationCannotReplaceNewSelection() = runBlocking {
        val entered = CompletableDeferred<Unit>(); val finish = CompletableDeferred<Unit>()
        val late = Fake { entered.complete(Unit); withContext(NonCancellable) { finish.await() }; true }
        val owner = ServiceEngines(this) { throw it }
        owner.reload { late }; entered.await()
        val fresh = Fake(); owner.reload { fresh }; owner.awaitLoading(5000)
        finish.complete(Unit); late.released.await()
        assertSame(fresh, owner.current); assertEquals(1, late.releases.get())
        owner.close()
    }

    @Test(timeout = 10000) fun replacementDoesNotReleaseAnEngineInsideItsSynthesisLease() = runBlocking {
        val owner = ServiceEngines(this) { throw it }
        val a = Fake(); owner.reload { a }; owner.awaitLoading(5000)
        val initialized = CompletableDeferred<Unit>()
        val b = Fake { initialized.complete(Unit); true }
        owner.use { leased ->
            assertSame(a, leased); owner.reload { b }; initialized.await()
            assertSame(a, owner.current); assertEquals(0, a.releases.get())
        }
        owner.awaitLoading(5000)
        assertSame(b, owner.current); assertEquals(1, a.releases.get())
        owner.close()
    }

    @Test fun alternateIsWarmWithoutReplacingSavedModel()=runBlocking {
        val owner=ServiceEngines(this){throw it};val primary=Fake();val other=Fake();owner.reload("saved"){primary};owner.awaitLoading(2000)
        owner.useRouted("tamil",{other}){assertSame(other,it)};owner.useRouted("tamil",{error("should not reload")}){assertSame(other,it)}
        assertSame(primary,owner.current);owner.dropAlternate();assertEquals(1,other.releases.get());assertEquals(0,primary.releases.get());owner.close()
    }

    @Test(timeout = 10000) fun destroyingServiceRejectsLateAndFutureLoads() = runBlocking {
        val started = CompletableDeferred<Unit>(); val resume = CompletableDeferred<Unit>()
        val late = Fake { started.complete(Unit); withContext(NonCancellable) { resume.await() }; true }
        val owner = ServiceEngines(this) { throw it }
        owner.reload { late }; started.await(); owner.close()
        resume.complete(Unit); late.released.await()
        owner.reload { error("service already closed") }; assertNull(owner.current)
        assertEquals(1, late.releases.get())
    }
}

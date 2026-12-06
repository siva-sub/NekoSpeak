package com.nekospeak.tts.engine

import android.os.Bundle
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.*
import com.nekospeak.tts.engine.pocket.PocketTtsEngine
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking
import java.io.File

/** QA only. Two separate instrumentation launches with the same token prove process persistence. */
class CloneLifecycleMeasurementTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val marker:File get() {
        require(ctx.packageName.endsWith(".handsetqa")); val run=InstrumentationRegistry.getArguments().getString("qaCloneRun")!!
        require(run.matches(Regex("[0-9a-f-]{36}"))); return File(ctx.cacheDir,"clone-proof-$run")
    }
    private fun report(s:String) = inst.sendStatus(0,Bundle().apply {putString("stream","\n$s\n")})
    @Test fun encodeFreshSyntheticWav() = runBlocking {
        val m=marker;check(!m.exists());val reference=File(ctx.cacheDir,"synthetic-reference.wav");require(reference.isFile)
        val clone=PocketTtsEngine(ctx, cloneOnly=true);val start=SystemClock.elapsedRealtime()
        try { assertTrue(clone.initialize());val initMs=SystemClock.elapsedRealtime()-start
            val t=SystemClock.elapsedRealtime();val id=requireNotNull(clone.cloneVoice(reference.path,"Bench synthetic"));val ms=SystemClock.elapsedRealtime()-t
            assertTrue(PocketCloneFiles.exists(ctx.filesDir,id));check(InstalledReaderVoices.names(ctx,"pocket_v1")!!.contains(id));
            check(m.createNewFile());m.writeText("${android.os.Process.myPid()}\n$id");report("clone=$id initMs=$initMs encodeAndSaveMs=$ms bytes=${File(ctx.filesDir,"pocket/cloned_voices/$id.bin").length()}")
        } finally { clone.release() }
    }
    @Test fun freshProcessDiscoversSpeaksDeletes() {
        val m=marker;val (pid,id)=m.readLines();assertNotEquals(pid.toInt(),android.os.Process.myPid());val prefs=PrefsManager(ctx)
        val t=SystemClock.elapsedRealtime();assertTrue(InstalledReaderVoices.names(ctx,"pocket_v1")!!.contains(id));val discover=SystemClock.elapsedRealtime()-t
        try {
            assertEquals(id,prefs.selectModel("pocket_v1",id));prefs.selectModel("kitten2_nano_en");assertEquals(id,PrefsManager(ctx).selectModel("pocket_v1"))
            assertEquals(24000,readerWaveSampleRate(ctx.packageName,null,"A red kite.",90));
            assertFalse(PocketCloneFiles.delete(ctx.filesDir,"../$id"));assertTrue(PocketCloneFiles.delete(ctx.filesDir,id));
            assertFalse(InstalledReaderVoices.names(ctx,"pocket_v1")!!.contains(id));prefs.selectModel("kitten2_nano_en");assertEquals("alba",prefs.selectModel("pocket_v1"));report("differentPid=true persisted=true discoveryMs=$discover speechHz=24000 deleted=true fallback=alba")
        } finally { PocketCloneFiles.delete(ctx.filesDir,id);prefs.selectModel(SpeechModelIdentity.PARADEE_ENGLISH_ID);m.delete() }
    }
    @Test fun remembersDistinctBanksAndRestoresDefaults() {
        require(ctx.packageName.endsWith(".handsetqa"));val p=PrefsManager(ctx)
        assertEquals("kitten2:en:danny",p.selectModel("kitten2_nano_en","kitten2:en:danny"));assertEquals("kitten2:en:diana",p.selectModel("kitten2_mini_en","kitten2:en:diana"));
        assertEquals("kitten2:en:danny",PrefsManager(ctx).selectModel("kitten2_nano_en"));assertEquals("kitten2:en:eleanor",p.selectModel("kitten2_nano_en","kitten2:en:diana"));
        assertEquals("kitten2:en:diana",p.selectModel("kitten2_mini_en"));assertEquals("en_US-amy-low",p.selectModel(EngineSelection.BUNDLED_PIPER));
    }
}

package com.nekospeak.tts.engine

import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.*
import com.nekospeak.tts.engine.pocket.PocketTtsEngine
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Temporary consented stock reference; never access or remove any existing human clone. */
class ReaderCloneFixtureTest {
    @Test
    fun fixture() = runBlocking {
        val i = InstrumentationRegistry.getInstrumentation()
        val c = i.targetContext
        val action = InstrumentationRegistry.getArguments().getString("catalogClone")
        assumeTrue(c.packageName.endsWith(".handsetqa") && action in listOf("create", "remove"))
        val marker = File(c.cacheDir, "catalog-synthetic-clone-id")
        if (action == "remove") {
            val id = marker.readText()
            check(PocketCloneFiles.delete(c.filesDir, id))
            assertFalse(id in InstalledReaderVoices.names(c, "pocket_v1").orEmpty())
            check(marker.delete())
            return@runBlocking
        }
        check(!marker.exists())
        val engine = PocketTtsEngine(c, cloneOnly = true)
        try {
            assertTrue(engine.initialize())
            val id =
                requireNotNull(
                    engine.cloneVoice(
                        File(c.filesDir, "pocket/voices/alba.wav").path,
                        "Benchmark fixture " + java.util.UUID.randomUUID(),
                    ),
                )
            marker.writeText(id)
            assertTrue(
                PocketCloneFiles.displayName(c.filesDir, id)?.startsWith("Benchmark fixture") ==
                    true,
            )
            assertTrue(id in InstalledReaderVoices.names(c, "pocket_v1").orEmpty())
            assertEquals("en", ReaderVoices.voiceIdToLocale(id).language)
        } finally {
            engine.release()
        }
    }
}

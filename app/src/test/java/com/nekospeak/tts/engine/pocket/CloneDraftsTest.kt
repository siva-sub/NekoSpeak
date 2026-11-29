package com.nekospeak.tts.engine.pocket

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CloneDraftsTest {
    @get:Rule val temp = TemporaryFolder()
    @Test fun recorderDisposalCannotDeleteTransferredRecordingAndClaimIsOneShot() {
        val store = CloneDrafts(temp.newFolder())
        val source = temp.newFile().apply { writeText("RIFF....WAVEpayload") }
        val id = store.takeRecording(source)
        source.delete()
        val owned = store.claim(id)!!
        assertEquals("RIFF....WAVEpayload", owned.readText())
        assertNull(store.claim(id))
        assertNull(store.claim("../other"))
    }

    @Test fun rejectNonWaveAndCleanUp() {
        val dir = temp.newFolder()
        val store = CloneDrafts(dir)
        assertTrue(runCatching { store.importWav("not a recorded wav".byteInputStream()) }.isFailure)
        assertTrue(dir.listFiles()!!.isEmpty())
        val id = store.importWav("RIFF....WAVEdata".byteInputStream())
        assertNotNull(store.claim(id))
    }
}

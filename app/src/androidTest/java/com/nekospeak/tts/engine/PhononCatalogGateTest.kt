package com.nekospeak.tts.engine

import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.*
import org.junit.Assert.*
import org.junit.Test

class PhononCatalogGateTest {
    @Test fun spanishSpeakerWorksThroughAndroidReaderAfterTerms() {
        val c=InstrumentationRegistry.getInstrumentation().targetContext; require(c.packageName.endsWith(".handsetqa"))
        val p=PrefsManager.forApp(c);val previous=p.currentModel to p.currentVoice
        val id=PhononLibrary.MULTI; val speaker=PhononLibrary.starters.first { it.language=="es" }.multiId
        val terms=c.getSharedPreferences("model_terms",android.content.Context.MODE_PRIVATE);val key="$id:9375004a";val original=terms.getBoolean(key,false)
        try {terms.edit().remove(key).commit();assertFalse(PhononTerms.allowed(c,id));assertFalse(kotlinx.coroutines.runBlocking { com.nekospeak.tts.engine.phonon.MultiPhononEngine(c).initialize() });PhononTerms.accept(c,id);p.selectModel(id);p.currentVoice=speaker
        assertEquals(24000,readerWaveSampleRate(c.packageName,null,"Los niños leen un libro después de la escuela.",frameworkVoice=speaker,expectedLanguage="es-ES",saveWave=java.io.File(c.cacheDir,"phonon-framework-es.wav")))
        } finally {p.selectModel(previous.first);p.currentVoice=previous.second;terms.edit().putBoolean(key,original).commit()}
    }
    @Test
    fun bundledVoiceFilesMatchTheOfficialDigestsAndRouteToCorrectLanguage() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        require(c.packageName.endsWith(".handsetqa"))
        assertEquals(102, PhononLibrary.entries.size)
        assertEquals(102, PhononLibrary.entries.map { it.id }.toSet().size)
        assertEquals(37, PhononLibrary.entries.count { it.language == "en" })
        assertEquals(5, PhononLibrary.starters.size)
        val bank = InstalledReaderVoices.names(c, PhononLibrary.MULTI).orEmpty()
        check(ModelRepository.isInstalled(c, PhononLibrary.MULTI)) {
            "Provision the QA multilingual model"
        }
        for (e in PhononLibrary.starters) {
            assertTrue(e.multiId in bank)
            assertEquals(e.language, ReaderVoices.voiceIdToLocale(e.multiId).language)
            val f = PhononLibrary.voiceFile(c, e.multiId)
            assertEquals(PhononLibrary.BYTES.toLong(), f.length())
            assertEquals(
                e.sha256,
                java.security.MessageDigest.getInstance("SHA-256")
                    .digest(f.readBytes())
                    .joinToString("") { "%02x".format(it) },
            )
        }
        val raw = PhononLibrary.entries.first { it !in PhononLibrary.starters }
        assertFalse(SpeechModelDefaults.acceptsVoice(PhononImport.ID, raw.multiId))
    }
}

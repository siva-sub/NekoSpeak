package com.nekospeak.tts.data

import org.junit.Assert.*
import org.junit.Test

class ModelCatalogTest {
    @Test fun languageComponentsAreNeverSelectableSpeechEngines() {
        if (DistributionModels.offlineOnly) {
            val starter = SpeechModelIdentity.PARADEE_ENGLISH_ID
            assertEquals(listOf(starter), ModelRepository.models.map { it.id })
            assertEquals(listOf(starter), ModelRepository.speechModels.map { it.id })
            assertTrue(ModelRepository.languageComponents.isEmpty())
            assertTrue(ModelRepository.isBundled(starter))
            assertTrue(DistributionModels.permitsExternalId(starter))
            for (id in listOf(EngineSelection.BUNDLED_PIPER, "pocket_v1", "mithi_tiny", "supertonic", "reverb_q8", PhononImport.ID, PhononLibrary.MULTI)) {
                assertFalse(id, ModelRepository.isBundled(id))
                assertFalse(id, DistributionModels.permitsExternalId(id))
            }
            assertTrue(PocketVoiceRepository.celebrityVoices.isEmpty())
            assertTrue(VoiceDefinitions.CELEBRITY_VOICES.isEmpty())
            return
        }
        assertEquals(setOf("libtashkeel", "misaki_bart"), ModelRepository.languageComponents.map { it.id }.toSet())
        assertEquals(setOf("phonon_40m_en", "phonon_multi_onnx", "pocket_v1", "kitten2_nano_en", "kitten2_mini_en", "supertonic", "kokoro_v1.0", SpeechModelIdentity.PARADEE_ENGLISH_ID) + SpeechModelIdentity.indicModels + setOf("mithi_tiny", "mithi_edge", "mithi_flash", "reverb_q8"), ModelRepository.speechModels.map { it.id }.toSet())
        assertTrue(ModelRepository.speechModels.all { it.isSpeechEngine })
        assertEquals(ModelRepository.models.size, ModelRepository.speechModels.size + ModelRepository.languageComponents.size)
    }

    @Test fun indicBanksArePinnedAndNeverAdvertiseAnotherLanguage() {
        assertEquals(12, IndicCatalog.models.size)
        for (bank in IndicCatalog.models) {
            assertEquals(5,bank.files.size)
            val lang = bank.id.substringAfterLast('_')
            assertTrue(bank.files.all { it.downloadUrl.contains(Regex("/resolve/[0-9a-f]{40}/")) && IndicCatalog.fingerprints.containsKey(it.fileName) })
            assertEquals("indic:$lang:female",SpeechModelDefaults.voice(bank.id))
            assertTrue(SpeechModelDefaults.acceptsVoice(bank.id,"indic:$lang:male"))
            assertFalse(SpeechModelDefaults.acceptsVoice(bank.id,"af_heart"))
            assertEquals(lang,ReaderVoices.voiceIdToLocale(SpeechModelDefaults.voice(bank.id)).language)
        }
        if (!DistributionModels.offlineOnly) {
            val p = ModelRepository.models.single { it.id == PhononImport.ID }
            assertTrue(p.files.all { it.downloadUrl.startsWith(PhononImport.MIRROR + "/") })
        }
    }

    @Test fun presetsBelongToTheirOwnRelease() {
        assertEquals(11, VoiceDefinitions.KITTEN2_VOICES.size)
        assertEquals(10, VoiceDefinitions.getVoicesForModel("kitten2_nano_en").size)
        assertFalse(SpeechModelDefaults.acceptsVoice("kitten2_nano_en", "kitten2:en:diana"))
        assertFalse(ModelRepository.speechModels.any { it.id == "kitten_nano" })
        assertEquals(8, VoiceDefinitions.PARADEE_VOICES.size)
        assertTrue(SpeechModelDefaults.acceptsVoice("kitten2_mini_en", "kitten2:en:danny"))
        assertFalse(SpeechModelDefaults.acceptsVoice("kitten2_mini_en", "expr-voice-2-f"))
        assertTrue(SpeechModelDefaults.acceptsVoice(PhononImport.ID, "phonon:en:default"))
        assertFalse(SpeechModelDefaults.acceptsVoice(PhononImport.ID, "alba"))
        assertFalse(ModelRepository.speechModels.any { it.id == "moss_nano" })
        assertEquals(16,VoiceDefinitions.getVoicesForModel("reverb_q8").size)
        assertTrue(SpeechModelDefaults.acceptsVoice("reverb_q8","reverb:es_male_standard_1"))
        assertFalse(SpeechModelDefaults.acceptsVoice("reverb_q8","phonon:en:default"))
        assertFalse(SpeechModelDefaults.acceptsVoice("mithi_tiny","mithi:ta:ahana"))
        assertTrue(SpeechModelDefaults.acceptsVoice("mithi_flash","mithi:ta:ahana"))
    }

    @Test fun staleComponentSelectionsRecoverWithoutChangingValidEngineIds() {
        if (DistributionModels.offlineOnly) {
            for (stale in listOf(null, "moss_nano", "pocket_v1", "piper_en_US-amy-low"))
                assertEquals(SpeechModelIdentity.PARADEE_ENGLISH_ID, PrefsManager.speechEngineId(stale))
            assertEquals(SpeechModelIdentity.PARADEE_ENGLISH_ID, PrefsManager.offlineStarter)
            return
        }
        assertEquals(EngineSelection.BUNDLED_PIPER, PrefsManager.speechEngineId(null))
        assertEquals(EngineSelection.BUNDLED_PIPER, PrefsManager.speechEngineId("moss_nano"))
        for (id in listOf( "libtashkeel", "misaki_bart", "misaki", "espeak", "espeak-ng")) {
            assertEquals("kokoro_v1.0", PrefsManager.speechEngineId(id))
        }
        for (id in ModelRepository.speechModels.map { it.id } + "piper_en_US-amy-low") {
            assertEquals(id, PrefsManager.speechEngineId(id))
        }
    }
}

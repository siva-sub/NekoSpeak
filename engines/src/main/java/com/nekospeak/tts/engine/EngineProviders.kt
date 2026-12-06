package com.nekospeak.tts.engine

import android.content.Context
import com.nekospeak.tts.data.EngineSettings
import com.nekospeak.tts.data.SpeechModelIdentity
import com.nekospeak.tts.engine.piper.PiperEngine
import com.nekospeak.tts.engine.pocket.PocketTtsEngine
import com.nekospeak.tts.engine.supertonic.SupertonicEngine

/** Registered constructors only. No preference migration, installation, or experimental registration. */
object EngineProviders {
    private val kokoro: (Context, String, EngineSettings, OnnxSessions) -> TtsEngine = { c, _, s, sessions -> KokoroEngine(c, s, sessions) }
    private val piper: (Context, String, EngineSettings, OnnxSessions) -> TtsEngine = { c, id, s, sessions -> PiperEngine(c, id.removePrefix("piper_"), s, sessions) }
    private val providers = mapOf<SpeechModelIdentity, (Context, String, EngineSettings, OnnxSessions) -> TtsEngine>(
        SpeechModelIdentity.Kokoro to kokoro, SpeechModelIdentity.Kitten to kokoro,
        SpeechModelIdentity.Reverb to { c, _, _, _ -> com.nekospeak.tts.engine.reverb.ReverbEngine(c) },
        SpeechModelIdentity.Mithi to { c, id, _, sessions -> com.nekospeak.tts.engine.mithi.MithiEngine(c,sessions,id) },
        SpeechModelIdentity.IndicTiny to { c, id, _, sessions -> com.nekospeak.tts.engine.indic.IndicTinyEngine(c, sessions, id) },
        SpeechModelIdentity.PhononMultilingual to { c, _, _, _ -> com.nekospeak.tts.engine.phonon.MultiPhononEngine(c) },
        SpeechModelIdentity.Phonon to { c, _, _, _ -> com.nekospeak.tts.engine.phonon.PhononEngine(c) },
        SpeechModelIdentity.Kitten2 to { c, id, s, sessions -> com.nekospeak.tts.engine.kitten2.Kitten2Engine(c, sessions, id, s.cpuThreads) },
        SpeechModelIdentity.ParadeeEnglish to { c, _, _, sessions -> com.nekospeak.tts.engine.paradee.ParadeeEngine(c,
            java.io.File(c.filesDir, com.nekospeak.tts.data.ModelRepository.PARADEE_DIRECTORY), bundled = true, sessions = sessions) },
        SpeechModelIdentity.PiperVoice to piper, SpeechModelIdentity.LegacyPiper to piper,
        SpeechModelIdentity.Pocket to { c, _, s, sessions -> PocketTtsEngine(c, prefs = s, sessions = sessions) },
        SpeechModelIdentity.Supertonic to { c, _, s, sessions -> SupertonicEngine(c, s, sessions) },
    )

    fun create(context: Context, selected: String, settings: EngineSettings, sessions: OnnxSessions = OnnxRuntimeManager): TtsEngine {
        val family = SpeechModelIdentity.from(selected)
        val provider = when (family) {
            SpeechModelIdentity.Unknown, SpeechModelIdentity.RemovedOmniVoice -> kokoro
            else -> checkNotNull(providers[family]) { "Model not registered: $family" }
        }
        return provider(context, selected, settings, sessions)
    }
}

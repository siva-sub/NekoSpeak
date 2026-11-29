package com.nekospeak.tts.engine

import com.nekospeak.tts.engine.misaki.SpacyTokenizer
import com.nekospeak.tts.engine.paradee.ParadeeEngine

// The app instrumentation APK also exercises bundled assets and JNI. Keep its introspection out of release.
fun tokenizerWordsForTest(text: String): List<String> = SpacyTokenizer().tokenize(text).map { it.text }

data class ParadeeTestInput(val phones: String, val ids: LongArray, val voice: Int)
fun ParadeeEngine.encodeForTest(request: SynthesisRequest): ParadeeTestInput =
    encode(request).let { ParadeeTestInput(it.phones, it.ids, it.voice) }

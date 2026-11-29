package com.nekospeak.tts.engine.paradee

import com.nekospeak.tts.engine.SynthesisRequest
import com.nekospeak.tts.engine.TtsAudioSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Standalone Android shell test: no APK assets, French JNI, factory or audio framework. */
suspend fun main(args: Array<String>) {
    val dir = File(args.single())
    val engine = ParadeeEngine(dir, { JSONObject(File(dir, "${it}_gold.json").readText()) }, { error("English only") })
    try {
        check(engine.initialize() && engine.getSampleRate() == 24000)
        val rows = JSONArray(File(dir, "cases.json").readText())
        check(rows.length() > 0)
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val request = SynthesisRequest(row.getString("text"), row.getString("voice"), language = row.getString("language"))
            val encoded = engine.encode(request)
            val ids = row.getJSONArray("input_ids")
            check(encoded.ids.contentEquals(LongArray(ids.length()) { ids.getLong(it) })) { "ID mismatch: ${request.text}" }
            check(encoded.phones == row.getString("phonemes") && encoded.voice == row.getInt("voice_index"))
            var count = 0
            engine.synthesize(request, object : TtsAudioSink {
                override fun isCancelled() = false
                override fun getSampleRate() = 24000
                override fun onAudioAvailable(samples: FloatArray): Boolean {
                    check(samples.all(Float::isFinite) && samples.sumOf { it.toDouble() * it } / samples.size >= 1e-10)
                    count += samples.size
                    return true
                }
            })
            check(count == row.getInt("samples"))
            println("${request.language}: ${request.text} => $count @ 24000 Hz")
        }
        for (bad in listOf("", "Room 42.", "Qzxwp.")) {
            check(runCatching { engine.encode(SynthesisRequest(bad, "af_heart", language = "en-us")) }.exceptionOrNull() is IllegalArgumentException)
        }
    } finally { engine.release() }
}

package com.nekospeak.tts.engine

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.PrefsManager
import com.nekospeak.tts.data.SpeechModelDefaults
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Characterizes model construction and voice acceptance, not model loading or synthesis. */
@RunWith(AndroidJUnit4::class)
class LegacyRoutingDeviceTest {
    @Test
    fun factoryAndVoicePolicyMatchLegacyVectors() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val vectors = instrumentation.context.assets.open("engine_vectors/legacy.json")
            .bufferedReader().use { JSONArray(it.readText()) }
        // Use the real preference implementation, but never touch the user's model selection.
        val context = object : ContextWrapper(instrumentation.targetContext) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                instrumentation.context.getSharedPreferences("legacy_routing_$name", mode)
        }
        val raw = context.getSharedPreferences("nekospeak_prefs", Context.MODE_PRIVATE)
        val prefs = PrefsManager(context)
        check(vectors.length() > 0) { "Missing legacy route vectors" }
        try {
            for (i in 0 until vectors.length()) {
                val v = vectors.getJSONObject(i)
                val label = v.getString("case")
                raw.edit().clear().putString("current_model", v.nullableString("stored")).apply()
                val explicit = v.nullableString("explicit")
                val selected = explicit ?: prefs.currentModel
                assertEquals("$label: model before construction", v.getString("selected"), selected)
                val engine = EngineFactory.createEngine(context, explicit)
                try {
                    assertEquals("$label: actual engine", v.getString("engine"), engine.javaClass.simpleName)
                    if (v.has("engineVoice")) {
                        assertEquals("$label: Piper voice", listOf(v.getString("engineVoice")), engine.getVoices())
                    }
                    assertEquals("$label: raw model after construction", v.nullableString("after"), raw.getString("current_model", null))
                    assertEquals("$label: compatible voice", v.getBoolean("accepts"), SpeechModelDefaults.acceptsVoice(selected, v.getString("voice")))
                } finally {
                    engine.release()
                }
            }
        } finally {
            raw.edit().clear().apply()
        }
    }

    private fun JSONObject.nullableString(key: String): String? = if (get(key) == JSONObject.NULL) null else getString(key)
}

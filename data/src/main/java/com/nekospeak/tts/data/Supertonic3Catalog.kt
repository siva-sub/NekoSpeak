package com.nekospeak.tts.data

import java.io.File
import java.security.MessageDigest

/**
 * Stable Android voice IDs, immutable v3 artifacts. Never infer the model generation from an old
 * folder name.
 */
object Supertonic3Catalog {
    const val OFFICIAL =
        "https://huggingface.co/Supertone/supertonic-3/resolve/3cadd1ee6394adea1bd021217a0e650ede09a323"
    data class Part(val path: String, val url: String, val size: Long, val sha: String)

    val parts =
        listOf(
            Part(
                "supertonic/v3/onnx/duration_predictor.onnx",
                "$OFFICIAL/onnx/duration_predictor.onnx",
                3700147L,
                "c3eb91414d5ff8a7a239b7fe9e34e7e2bf8a8140d8375ffb14718b1c639325db",
            ),
            Part(
                "supertonic/v3/onnx/text_encoder.onnx",
                "$OFFICIAL/onnx/text_encoder.onnx",
                36416150L,
                "c7befd5ea8c3119769e8a6c1486c4edc6a3bc8365c67621c881bbb774b9902ff",
            ),
            Part(
                "supertonic/v3/onnx/vector_estimator.onnx",
                "$OFFICIAL/onnx/vector_estimator.onnx",
                256534781L,
                "883ac868ea0275ef0e991524dc64f16b3c0376efd7c320af6b53f5b780d7c61c",
            ),
            Part(
                "supertonic/v3/onnx/vocoder.onnx",
                "$OFFICIAL/onnx/vocoder.onnx",
                101424195L,
                "085de76dd8e8d5836d6ca66826601f615939218f90e519f70ee8a36ed2a4c4ba",
            ),
            Part(
                "supertonic/v3/onnx/tts.json",
                "$OFFICIAL/onnx/tts.json",
                8253L,
                "42078d3aef1cd43ab43021f3c54f47d2d75ceb4e75f627f118890128b06a0d09",
            ),
            Part(
                "supertonic/v3/onnx/unicode_indexer.json",
                "$OFFICIAL/onnx/unicode_indexer.json",
                277676L,
                "9bf7346e43883a81f8645c81224f786d43c5b57f3641f6e7671a7d6c493cb24f",
            ),
            Part(
                "supertonic/v3/voice_styles/F1.json",
                "$OFFICIAL/voice_styles/F1.json",
                292046L,
                "bbdec6ee00231c2c742ad05483df5334cab3b52fda3ba38e6a07059c4563dbc2",
            ),
            Part(
                "supertonic/v3/voice_styles/F2.json",
                "$OFFICIAL/voice_styles/F2.json",
                292423L,
                "7c722c6a72707b1a77f035d67f0d1351ba187738e06f7683e8c72b1df3477fc6",
            ),
            Part(
                "supertonic/v3/voice_styles/F3.json",
                "$OFFICIAL/voice_styles/F3.json",
                290794L,
                "12f6ef2573baa2defa1128069cb59f203e3ab67c92af77b42df8a0e3a2f7c6ab",
            ),
            Part(
                "supertonic/v3/voice_styles/F4.json",
                "$OFFICIAL/voice_styles/F4.json",
                291808L,
                "c2fa764c1225a76dfc3e2c73e8aa4f70d9ee48793860eb34c295fff01c2e032b",
            ),
            Part(
                "supertonic/v3/voice_styles/F5.json",
                "$OFFICIAL/voice_styles/F5.json",
                291479L,
                "45966e73316415626cf41a7d1c6f3b4c70dbc1ba2bee5c1978ef0ce33244fc8d",
            ),
            Part(
                "supertonic/v3/voice_styles/M1.json",
                "$OFFICIAL/voice_styles/M1.json",
                291748L,
                "e35604687f5d23694b8e91593a93eec0e4eca6c0b02bb8ed69139ab2ea6b0a5b",
            ),
            Part(
                "supertonic/v3/voice_styles/M2.json",
                "$OFFICIAL/voice_styles/M2.json",
                292055L,
                "b76cbf62bac707c710cf0ae5aba5e31eea1a6339a9734bfae33ab98499534a50",
            ),
            Part(
                "supertonic/v3/voice_styles/M3.json",
                "$OFFICIAL/voice_styles/M3.json",
                290198L,
                "ea1ac35ccb91b0d7ecad533a2fbd0eec10c91513d8951e3b25fbba99954e159b",
            ),
            Part(
                "supertonic/v3/voice_styles/M4.json",
                "$OFFICIAL/voice_styles/M4.json",
                291522L,
                "ca8eefad4fcd989c9379032ff3e50738adc547eeb5e221b82593a6d7b3bac303",
            ),
            Part(
                "supertonic/v3/voice_styles/M5.json",
                "$OFFICIAL/voice_styles/M5.json",
                291469L,
                "dd22b92740314321f8ae11c5e87f8dd60d060f15dd3a632b5adf77f471f77af2",
            ),
        )
    val files = parts.map { ModelFile(it.path, it.url, it.path.substringAfterLast('/')) }
    val fingerprints = parts.associate { it.path to (it.size to it.sha) }
    // Only remove exact bytes from the old managed mobile bank after a verified v3 install.
    fun retireMobileGraphs(artifacts:ModelArtifacts){
        Part("supertonic/duration_predictor.int8.onnx","",1281963L,"e83ca3cadfcd91a3919c4dc62280cbfbe28c57a71319e7539e792a8d756bfe9e").also { p -> val f=artifacts.resolve(p.path); if(valid(p,f))f.delete() }
        Part("supertonic/text_encoder.int8.onnx","",9805085L,"40cec03cc9944f1718a24b46089e4c56af7ada8972bf0f54b6e145ed6eeb595d").also { p -> val f=artifacts.resolve(p.path); if(valid(p,f))f.delete() }
        Part("supertonic/vector_estimator.int8.onnx","",65360765L,"23a2100f2984e0af8705a99664eded73979b6ef2398e8b28f3f65afe5b856846").also { p -> val f=artifacts.resolve(p.path); if(valid(p,f))f.delete() }
        Part("supertonic/vocoder.int8.onnx","",25642382L,"33ff71746dc1be4f9dafd31af6084b3badd7a4d5c871d539bfebe06dcb3dcb82").also { p -> val f=artifacts.resolve(p.path); if(valid(p,f))f.delete() }
    }

    private val verified = mutableMapOf<String, Pair<Long, Long>>()

    @Synchronized
    fun valid(part: Part, file: File): Boolean {
        if (!file.isFile || file.length() != part.size) return false
        val stamp = file.length() to file.lastModified()
        val key = file.absolutePath + "|" + part.sha
        if (verified[key] == stamp) return true
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val b = ByteArray(65536)
            while (true) {
                val n = input.read(b)
                if (n < 0) break
                digest.update(b, 0, n)
            }
        }
        val ok = digest.digest().joinToString("") { "%02x".format(it) } == part.sha
        if (ok) verified[key] = stamp
        return ok
    }
}

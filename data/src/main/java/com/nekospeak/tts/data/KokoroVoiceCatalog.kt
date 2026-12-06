package com.nekospeak.tts.data

import android.content.Context
import java.io.File
import java.util.Locale
import java.util.zip.ZipFile

object KokoroVoiceCatalog {
    const val DEFAULT_VOICE_ID = "af_heart"
    private const val VOICE_PACK_FILE = "voices-v1.0.bin"

    private val knownNames =
        mapOf(
            // American English (af_ = American female, am_ = American male)
            "af_heart" to "Heart",
            "af_alloy" to "Alloy",
            "af_aoede" to "Aoede",
            "af_bella" to "Bella",
            "af_jessica" to "Jessica",
            "af_kore" to "Kore",
            "af_nicole" to "Nicole",
            "af_nova" to "Nova",
            "af_river" to "River",
            "af_sarah" to "Sarah",
            "af_sky" to "Sky",
            "am_adam" to "Adam",
            "am_echo" to "Echo",
            "am_eric" to "Eric",
            "am_fenrir" to "Fenrir",
            "am_liam" to "Liam",
            "am_michael" to "Michael",
            "am_onyx" to "Onyx",
            "am_puck" to "Puck",
            "am_santa" to "Santa",
            // British English
            "bf_alice" to "Alice",
            "bf_emma" to "Emma",
            "bf_isabella" to "Isabella",
            "bf_lily" to "Lily",
            "bm_daniel" to "Daniel",
            "bm_fable" to "Fable",
            "bm_george" to "George",
            "bm_lewis" to "Lewis",
            // NOTE: This map is *cosmetic only*. Every voice present in the installed
            // `voices-v1.0.bin` pack is auto-discovered by `loadAvailableVoiceIds`, so
            // additional languages (Spanish ef_/em_, French ff_/fm_, Italian if_/im_,
            // Portuguese pf_/pm_, Japanese jf_/jm_, Chinese zf_/zm_, Korean kf_/km_,
            // Vietnamese vf_/vm_, Hindi hf_/hm_) are all supported even if they have no
            // entry here — their display names fall back to a title-cased form of the id.
            // Add entries above only to give a voice a nicer human-readable name.
            // Addresses: https://github.com/siva-sub/NekoSpeak/issues/5
        )

    private val familyMeta =
        mapOf(
            "af" to VoiceMeta("en-us", "US", "English"),
            "am" to VoiceMeta("en-us", "US", "English"),
            "bf" to VoiceMeta("en-gb", "UK", "English"),
            "bm" to VoiceMeta("en-gb", "UK", "English"),
            "ef" to VoiceMeta("es-es", "Spain", "Spanish"),
            "em" to VoiceMeta("es-es", "Spain", "Spanish"),
            "ff" to VoiceMeta("fr-fr", "France", "French"),
            "fm" to VoiceMeta("fr-fr", "France", "French"),
            "if" to VoiceMeta("it-it", "Italy", "Italian"),
            "im" to VoiceMeta("it-it", "Italy", "Italian"),
            "pf" to VoiceMeta("pt-br", "Brazil", "Portuguese"),
            "pm" to VoiceMeta("pt-br", "Brazil", "Portuguese"),
            "jf" to VoiceMeta("ja-jp", "Japan", "Japanese"),
            "jm" to VoiceMeta("ja-jp", "Japan", "Japanese"),
            "zf" to VoiceMeta("zh-cn", "China", "Chinese"),
            "zm" to VoiceMeta("zh-cn", "China", "Chinese"),
            "kf" to VoiceMeta("ko-kr", "Korea", "Korean"),
            "km" to VoiceMeta("ko-kr", "Korea", "Korean"),
            "vf" to VoiceMeta("vi-vn", "Vietnam", "Vietnamese"),
            "vm" to VoiceMeta("vi-vn", "Vietnam", "Vietnamese"),
            "hf" to VoiceMeta("hi-in", "India", "Hindi"),
            "hm" to VoiceMeta("hi-in", "India", "Hindi"),
        )

    private val fallbackVoiceIds = listOf(DEFAULT_VOICE_ID, "af_bella", "am_adam")
    val fallbackVoiceDefinitions: List<VoiceDefinition>
        get() = fallbackVoiceIds.map(::toVoiceDefinition)

    data class VoiceMeta(
        val languageTag: String,
        val region: String,
        val languageName: String,
    )

    fun loadAvailableVoiceIds(context: Context): List<String> {
        val file = File(context.filesDir, VOICE_PACK_FILE)
        if (!file.isFile) return emptyList()
        // Read only the central directory; no decompression of speaker embeddings during discovery.
        return runCatching { ZipFile(file).use { zip -> zip.entries().asSequence()
            .map { it.name }.filter { it.endsWith(".npy") }.map { it.removeSuffix(".npy") }
            .filter(::isKokoroVoiceId).distinct().sorted().toList() } }.getOrDefault(emptyList())
    }

    fun toVoiceDefinition(id: String): VoiceDefinition {
        val family = familyCode(id)
        val meta = familyMeta[family] ?: VoiceMeta("und", "Unknown", "Unknown")
        val gender =
            when (family.getOrNull(1)) {
                'f' -> "Female"
                'm' -> "Male"
                else -> "Unknown"
            }
        val name = knownNames[id] ?: displayNameFromId(id)
        return VoiceDefinition(
            id = id,
            name = name,
            gender = gender,
            region = meta.region,
            description = "${meta.languageName} (${meta.languageTag})",
            sampleUrl = null,
            modelType = "kokoro_v1.0",
        )
    }

    fun getVoiceDefinitions(
        context: Context,
        fallbackIfMissing: Boolean = true,
    ): List<VoiceDefinition> {
        val ids = loadAvailableVoiceIds(context)
        val mapped = ids.map(::toVoiceDefinition)
        if (mapped.isNotEmpty()) {
            return mapped
        }
        return if (fallbackIfMissing) fallbackVoiceDefinitions else emptyList()
    }

    fun isKokoroVoiceId(voiceId: String): Boolean {
        val idx = voiceId.indexOf('_')
        if (idx != 2 || voiceId.length < 4) return false
        val family = voiceId.substring(0, idx).lowercase(Locale.US)
        return familyMeta.containsKey(family)
    }

    fun inferLanguageTag(voiceId: String): String = familyMeta[familyCode(voiceId)]?.languageTag ?: "und"

    private fun familyCode(voiceId: String): String {
        val idx = voiceId.indexOf('_')
        return if (idx > 0) voiceId.substring(0, idx).lowercase(Locale.US) else ""
    }

    private fun displayNameFromId(voiceId: String): String {
        val tail = voiceId.substringAfter('_', voiceId)
        return tail
            .replace('-', ' ')
            .replace('_', ' ')
            .split(' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { token ->
                token.replaceFirstChar { c ->
                    if (c.isLowerCase()) c.titlecase(Locale.US) else c.toString()
                }
            }
    }
}

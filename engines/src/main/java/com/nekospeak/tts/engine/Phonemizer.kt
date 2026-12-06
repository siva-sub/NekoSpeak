package com.nekospeak.tts.engine

import com.nekospeak.tts.data.EngineSettings
import com.nekospeak.tts.data.DistributionModels
import com.nekospeak.tts.data.engineSettings

import android.content.Context
import android.util.Log
import com.nekospeak.tts.engine.kokoro.KokoroVocab
import com.nekospeak.tts.engine.misaki.AndroidG2pResources
import com.nekospeak.tts.engine.misaki.BartFallback
import com.nekospeak.tts.engine.misaki.EnglishNumberDetector
import com.nekospeak.tts.engine.misaki.EspeakG2pMapping
import com.nekospeak.tts.engine.misaki.G2P
import com.nekospeak.tts.engine.misaki.HeG2P
import com.nekospeak.tts.engine.misaki.JaG2P
import com.nekospeak.tts.engine.misaki.JaTextNormalizer
import com.nekospeak.tts.engine.misaki.KoG2P
import com.nekospeak.tts.engine.misaki.KoJamoIpa
import com.nekospeak.tts.engine.misaki.Lexicon
import com.nekospeak.tts.engine.misaki.MToken
import com.nekospeak.tts.engine.misaki.OutputMode
import com.nekospeak.tts.engine.misaki.PosTagger
import com.nekospeak.tts.engine.misaki.TokenContext
import com.nekospeak.tts.engine.misaki.ViData
import com.nekospeak.tts.engine.misaki.ViG2P
import com.nekospeak.tts.engine.misaki.ZhG2P
import com.nekospeak.tts.engine.misaki.ZhTextNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.*

class Phonemizer(
    private val context: Context,
    private val prefsManager: EngineSettings = engineSettings(context),
) {
    private val resources by lazy { AndroidG2pResources(context) }

    companion object {
        private const val TAG = "Phonemizer"
        private const val MAX_PHONEME_LENGTH = KokoroVocab.MAX_PHONEMES
        private const val JA_PUNCT = "、。！？!?.,:;（）()「」『』・«»"
        private fun punctuatedKana(text: String) = text.any { it in JA_PUNCT } &&
            text.all { it.isWhitespace() || it in JA_PUNCT || isKana(it) }
        private val JA_KANA_RUN = Regex("[ぁ-ゖァ-ヺー]+")
        private fun isKana(c: Char) = c in 'ぁ'..'ゖ' || c in 'ァ'..'ヺ' || c == 'ー'

        // Arabic Unicode range for diacritization preprocessing
        // Fixes: https://github.com/siva-sub/NekoSpeak/issues/8
        private val ARABIC_REGEX = Regex("[\\u0600-\\u06FF\\u0750-\\u077F\\u08A0-\\u08FF\\uFB50-\\uFDFF\\uFE70-\\uFEFF]")
    }

    // Language detector for script detection and Hanzi disambiguation
    private val languageDetector: LanguageDetector by lazy { LanguageDetector() }


    // English number detector for converting numbers to words before G2P
    private val englishNumberDetector: EnglishNumberDetector by lazy { EnglishNumberDetector() }

    // BART neural fallback (faithful port of upstream misaki FallbackNetwork, PR #74).
    // Used for out-of-dictionary English words BEFORE eSpeak so the phoneme inventory
    // matches the rest of the Misaki pipeline. Two variants (US/GB). Lazy + tolerant:
    // returns null if the model isn't downloaded, so eSpeak remains the secondary fallback.
    private val bartFallbackUS: BartFallback by lazy {
        Log.i(TAG, "Lazy loading BART fallback (US)")
        BartFallback(context.applicationContext, british = false, prefs = prefsManager)
    }
    private val bartFallbackGB: BartFallback by lazy {
        Log.i(TAG, "Lazy loading BART fallback (GB)")
        BartFallback(context.applicationContext, british = true, prefs = prefsManager)
    }

    // Kokoro-82M v1.0 phoneme vocabulary, generated verbatim from upstream config.json.
    //
    // The previous table was the LEGACY v0.19 vocab ('$'=0, A=17, B=18, ...). It is wrong
    // for `voices-v1.0.bin`: it disagrees on 76 of 177 ids and does not contain the
    // combining tilde (U+0303), the affricate ligatures ʣ/ʥ/ʦ/ʨ, ᵝ/ꭧ or ᵊ at all, so every
    // multilingual voice (ja/zh/es/fr/hi/it/pt) was fed the wrong embeddings.
    // See KokoroVocab for the full contract (id 0 = BOS/EOS pad, unknowns dropped).
    private val defaultVocab: Map<String, Int> = KokoroVocab.vocab

    // Lazy-loaded G2P engines - initialize on first use for memory efficiency
    // Espeak is shared by multiple engines, initialized first
    private val espeak: EspeakWrapper by lazy {
        val wrapper = EspeakWrapper()
        val initRes = wrapper.initializeSafe(context.filesDir.absolutePath)
        if (initRes < 0) {
            Log.e(TAG, "Espeak init failed: $initRes")
        } else {
            Log.i(TAG, "Espeak initialized with data in ${context.filesDir.absolutePath}")
        }
        wrapper
    }

    // Both dictionaries use the same immutable spaCy tagger tensors. Query buffers are local.
    private val englishPosTagger by lazy { if (DistributionModels.offlineOnly) null else PosTagger.create(resources) }

    private val g2pUS: G2P by lazy {
        Log.i(TAG, "Lazy loading US English G2P engine")
        val lexicon = Lexicon(resources, british = false)
        runBlocking { lexicon.load() }
        G2P(lexicon, fallback = { text ->
            // 1) BART neural fallback (upstream-faithful, same phoneme inventory),
            // 2) eSpeak secondary fallback (different inventory, but always available).
            (if (DistributionModels.offlineOnly) null else bartFallbackUS.invoke(text)?.first)
                ?: try {
                    val rawUs = espeak.textToPhonemesSafe(text, "en-us", tie = true)
                    if (rawUs == null) null else EspeakG2pMapping.english(rawUs, british = false)
                } catch (e: Exception) {
                    null
                }
        }, posTagger = englishPosTagger)
    }

    private val g2pGB: G2P by lazy {
        Log.i(TAG, "Lazy loading British English G2P engine")
        val lexicon = Lexicon(resources, british = true)
        runBlocking { lexicon.load() }
        G2P(lexicon, fallback = { text ->
            (if (DistributionModels.offlineOnly) null else bartFallbackGB.invoke(text)?.first)
                ?: try {
                    val rawGb = espeak.textToPhonemesSafe(text, "en-gb", tie = true)
                    if (rawGb == null) null else EspeakG2pMapping.english(rawGb, british = true)
                } catch (e: Exception) {
                    null
                }
        }, posTagger = englishPosTagger)
    }

    private val jaTextNormalizer: JaTextNormalizer by lazy {
        Log.i(TAG, "Lazy loading Japanese text normalizer")
        JaTextNormalizer(resources).also { it.load() }
    }

    private val zhTextNormalizer: ZhTextNormalizer by lazy {
        Log.i(TAG, "Lazy loading Chinese text normalizer")
        ZhTextNormalizer(com.nekospeak.tts.engine.misaki.traditionalToSimplified())
    }

    /**
     * Faithful misaki Korean frontend (`misaki/ko.py` -> bundled `misaki/g2pkc`).
     *
     * `phonemize` returns DECOMPOSED JAMO, which is exactly what upstream returns.
     * `KoJamoIpa` is an app-side adapter and NOT upstream: Kokoro v1.0 ships no
     * Korean voice and its vocab contains no Hangul, so feeding raw jamo would drop
     * every character and yield silence. The parity-tested jamo output is what is
     * asserted against upstream; the IPA form is what an engine consumes.
     */
    private val koG2P: KoG2P by lazy {
        Log.i(TAG, "Lazy loading Korean G2P engine")
        KoG2P().also { it.load(context.assets::open) }
    }

    private val jaG2P: JaG2P by lazy {
        Log.i(TAG, "Lazy loading Japanese G2P (misaki cutlet port)")
        JaG2P().also { it.loadDictionary(resources) }
    }

    private fun writtenKana(value: String): String = value.filterNot { it.isWhitespace() || it in "'’" }.map {
        if (it in 'ァ'..'ヶ') (it.code - 0x60).toChar() else it
    }.joinToString("")

    // Cutlet owns punctuation placement; preserve lexical readings only where they differ.
    private fun punctuatedKanaPhones(text: String): String {
        val withReadings = JA_KANA_RUN.replace(text) { match ->
            val reading = openJtalkWrapper.textToKana(match.value)
            if (reading.isBlank() || writtenKana(reading) == writtenKana(match.value)) match.value else reading
        }
        return jaG2P.phonemize(withReadings)
    }

    /**
     * Japanese: OpenJTalk supplies kanji readings, cutlet turns them into phonemes.
     *
     * Kokoro's `j` voices use misaki `cutlet` ([jaG2P], byte-exact for kana), but cutlet
     * reads kanji from the unidic dictionary, which cannot ship on Android (526MB), so it
     * emits nothing at all for `世界`. OpenJTalk has a Japanese dictionary and, since the
     * `openjtalkjni` fix, actually loads - so its reading is used as the kanji->kana step
     * and cutlet does the phonemising.
     *
     * That yields ONE phoneme inventory for all Japanese. Previously kanji was phonemised
     * with OpenJTalk's own inventory or, while the JNI layer was silently dead, by eSpeak -
     * which mixed inventories inside a single utterance, worse than either alone.
     *
     * OpenJTalk is absent on non-arm64 ABIs, so without it we fall back to cutlet on the
     * raw text (still correct for kana-only input), then OpenJTalk's own phonemes, then
     * eSpeak.
     */
    private fun jaPhonemize(text: String): String {
        // Access the lazy wrapper before checking readiness. textToKana guards failed
        // initialization itself; a global isReady() check here skipped the first call.
        val kana = openJtalkWrapper.textToKana(text)
        // OpenJTalk annotates devoicing and morpheme breaks. If it did not change the
        // actual kana reading, let Cutlet segment the original (e.g. です, ごめんなさい).
        // Keep the bridge for kanji and genuinely different lexical/long-vowel readings.
        if (kana.isNotBlank() && writtenKana(kana) == writtenKana(text)) {
            val fromText = jaG2P.phonemize(text)
            if (fromText.isNotBlank()) return fromText
        }
        if (kana.isNotBlank()) {
            val fromKana = jaG2P.phonemize(kana)
            if (fromKana.isNotBlank()) return fromKana
        }
        val direct = jaG2P.phonemize(text)
        if (direct.isNotBlank()) return direct
        val fromLabels = openJtalkWrapper.textToKana(text, kana = false)
        if (fromLabels.isNotBlank()) return fromLabels
        return espeakPhonemize(text, "ja") ?: ""
    }

    /**
     * Faithful misaki Chinese frontend (`misaki/zh.py` legacy_call path).
     *
     * This REPLACED the earlier `ZhG2pNative` shortcut (now deleted), which used
     * `android.icu.text.Transliterator("Han-Latin")`
     * plus a 16-word hand-curated phrase list. That is not a misaki port: ICU's transliterator
     * is not pypinyin, and 16 phrases cannot disambiguate polyphonic characters the way
     * upstream's 47,111 phrase overrides do (银行 -> yin2 hang2, not yin2 xing2).
     *
     * Tables come from `assets/misaki/zh/` (generated by scripts/g2p/gen_zh_*.py) and are
     * loaded once on first Chinese use, not on unrelated English-only sessions.
     */
    private val zhG2P: ZhG2P by lazy {
        Log.i(TAG, "Lazy loading faithful Chinese G2P (misaki zh.py port)")
        ZhG2P().also { it.loadTables(resources) }
    }

    private val openJtalkWrapper: OpenJtalkWrapper by lazy {
        Log.i(TAG, "Lazy loading Japanese G2P engine (Open JTalk)")
        OpenJtalkWrapper().also {
            if (!it.initializeSafe(context)) {
                Log.e(TAG, "Open JTalk initialization failed, Japanese will fall back to eSpeak")
            }
        }
    }

    /**
     * Raw eSpeak-ng phonemization — used by the KittenTTS frontend, which is
     * trained on raw eSpeak output (en-us, stress + punctuation preserved).
     * NO misaki inventory mapping is applied here; see [EspeakG2pMapping] for
     * the misaki-inventory path used by Kokoro/Kitten… NOT this one.
     */
    fun rawEspeak(
        text: String,
        language: String = "en-us",
    ): String = espeakPhonemize(text, language) ?: ""

    /**
     * Fallback to eSpeak for phonemization when native engine fails.
     */
    private fun espeakPhonemize(
        text: String,
        language: String,
    ): String? =
        try {
            val result = espeak.textToPhonemesSafe(text, language)
            if (result.isNotBlank()) result else null
        } catch (e: Exception) {
            Log.w(TAG, "eSpeak fallback failed for '$language'", e)
            null
        }

    /**
     * Get pitch accent data for Japanese text.
     * Returns null for non-Japanese languages.
     */
    fun getPitchData(
        text: String,
        language: String = "ja",
    ): FloatArray? {
        if (language != "ja") return null

        if (!OpenJtalkWrapper.isReady()) {
            Log.w(TAG, "OpenJtalkWrapper not ready for pitch extraction")
            return null
        }

        return try {
            val labels = openJtalkWrapper.g2p(text)
            if (labels.isNotEmpty()) {
                openJtalkWrapper.extractPitchData(labels)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Pitch extraction failed", e)
            null
        }
    }

    /**
     * Phonemize Japanese text and extract pitch accent data.
     * Returns pair of (phonemes, pitch_per_mora).
     * Pitch data is null for non-Japanese languages.
     */
    fun phonemizeWithPitch(
        text: String,
        language: String = "ja",
    ): Pair<String, FloatArray?> {
        if (language != "ja") {
            return phonemize(text, language) to null
        }

        val phonemes = phonemize(text, language)

        // Try to get pitch data from OpenJtalkWrapper
        val pitch =
            try {
                if (OpenJtalkWrapper.isReady()) {
                    val labels = openJtalkWrapper.g2p(text)
                    if (labels.isNotEmpty()) {
                        openJtalkWrapper.extractPitchData(labels)
                    } else {
                        null
                    }
                } else {
                    null
                }
            } catch (e: Exception) {
                Log.w(TAG, "Pitch extraction failed", e)
                null
            }

        return phonemes to pitch
    }

    // Share immutable tables, not the dialect choice: the user can change it between requests.
    private val viData by lazy {
        ViData.load { name -> context.assets.open("misaki/vi/$name").bufferedReader().use { it.readText() } }
    }
    private val viNorth by lazy { vietnamese("north") }
    private val viCentral by lazy { vietnamese("central") }
    private val viSouth by lazy { vietnamese("south") }
    private val viG2P: ViG2P
        get() = when (prefsManager.vietnameseDialect) {
            "south" -> viSouth
            "central" -> viCentral
            else -> viNorth
        }

    private fun vietnamese(dialect: String) = ViG2P(
        data = viData,
        enG2P = { token ->
            try { espeak.textToPhonemesSafe(token, "en-us") } catch (_: Exception) { null }
        },
        dialect = dialect,
    )

    /**
     * Faithful misaki Hebrew frontend, byte-exact against upstream over 511 fixture
     * cases (niqqud words, geresh/sin/shin/dagesh/beged-kefet, vocal-shva, the three
     * dictionaries, numbers, dates, times).
     *
     * Gated on niqqud deliberately. Upstream expects DIACRITIZED input: given bare
     * consonants it faithfully returns a vowel-less skeleton (`שלום` -> `ʃˈlm`), which
     * is correct port behaviour but sounds broken in a TTS voice. eSpeak inserts
     * Hebrew vowels, so undiacritized text is left to the eSpeak fallback rather than
     * shipped as consonants-only audio.
     */
    private val heG2P: HeG2P by lazy {
        Log.i(TAG, "Lazy loading Hebrew G2P engine (misaki port)")
        HeG2P()
    }

    // Arabic diacritizer (Libtashkeel ONNX). Lazy-loaded only when Arabic text is
    // encountered. No-op (returns original text) if the model is not downloaded,
    // so Arabic TTS degrades gracefully rather than failing.
    // Addresses: https://github.com/siva-sub/NekoSpeak/issues/8
    private val arabicDiacritizer: ArabicDiacritizer by lazy {
        Log.i(TAG, "Lazy loading Arabic diacritizer (Libtashkeel)")
        ArabicDiacritizer(context.applicationContext) { prefsManager.cpuThreads }
    }

    /**
     * Initialize phonemizer - extracts espeak-ng-data if needed.
     * G2P engines are loaded lazily on first use for memory efficiency.
     */
    suspend fun load() =
        withContext(Dispatchers.IO) {
            // Extract espeak-ng-data if not present
            val dataDir = java.io.File(context.filesDir, "espeak-ng-data")
            if (!dataDir.exists()) {
                Log.i(TAG, "Extracting espeak-ng-data...")
                com.nekospeak.tts.utils.AssetUtils
                    .extractAssets(context, "espeak-ng-data", context.filesDir)
            }
            Log.i(TAG, "Phonemizer ready - remaining G2P engines load on demand")
        }

    /**
     * Detect if text contains Arabic characters.
     * Arabic text requires diacritization (tashkeel) before phonemization.
     * Prerequisite for Libtashkeel integration (Issue #8).
     */
    private fun containsArabic(text: String): Boolean = ARABIC_REGEX.containsMatchIn(text)

    fun phonemize(
        text: String,
        language: String = "en-us",
    ): String {
        return try {
            val normalizedLanguage = normalizeLanguage(language)

            // Arabic diacritization (tashkeel). Unvocalized Arabic is unusable for TTS;
            // Libtashkeel predicts the missing harakat before phonemization. If the
            // model isn't downloaded this is a graceful no-op (returns original text).
            // Addresses: https://github.com/siva-sub/NekoSpeak/issues/8
            val arabicPreprocessed =
                if (!DistributionModels.offlineOnly && (normalizedLanguage == "ar" || containsArabic(text))) {
                    arabicDiacritizer.diacritize(text)
                } else {
                    text
                }

            val normalizedText = normalizeTextForLanguage(arabicPreprocessed, normalizedLanguage)
            val parity = phonemizeStrictParity(normalizedText, normalizedLanguage)
            if (parity.isNotBlank()) {
                return parity // KokoroPipeline chunks the full result; never truncate here.
            }

            Log.w(TAG, "Strict parity route returned empty for '$normalizedLanguage', using fallback")
            phonemizeFallback(normalizedText, normalizedLanguage)
        } catch (e: Exception) {
            // Ordinary spelling is not phonemes. The previous raw-text fallback hid
            // Android tokenizer failures and made the model pronounce letter names.
            throw IllegalStateException("Phonemization failed for '$language'", e)
        }
    }

    /** Mithi sends only ASCII Latin runs to US English; never guess the language of native script. */
    internal fun mithiPhones(text:String,language:String):String {
        val runs=Regex("""[A-Za-z][A-Za-z']*(?:\s+[A-Za-z][A-Za-z']*)*|[,.;:!?—…“”"()]|[^A-Za-z,.;:!?—…“”"()]+""")
        return runs.findAll(text).map { it.value.trim() }.filter { it.isNotEmpty() }.map { s ->
            when { s.length==1 && s[0] in ",.;:!?—…“”\"()" -> s; s[0] in 'A'..'Z' || s[0] in 'a'..'z' -> phonemizeTokenForLanguage(s,"en-us");else -> espeakG2p(s,language).let { if(language=="hi") it.replace("r.","ɽ").replace(".","") else it } }
        }.joinToString(" ").replace(Regex("""\s+([,.;:!?])"""),"$1").replace("ɭ","l").replace("ʉ","u").replace("̩","").replace("+","")
    }

    private fun phonemizeStrictParity(
        text: String,
        language: String,
    ): String = phonemizeMixedByPrimaryLanguage(text, language)

    private fun phonemizeMixedByPrimaryLanguage(
        text: String,
        primaryLanguage: String,
    ): String {
        if (text.isBlank()) return ""
        // Keep sentence context when a single frontend owns the script. Splitting Latin
        // on ASCII boundaries cuts Vietnamese syllables in half; splitting punctuation
        // away from Han inserts spurious spaces into the model token sequence.
        // Keep word boundaries and counters inside the native sentence frontend. Mixed-script
        // utterances still fall through to the existing router; bare Hebrew still uses eSpeak.
        fun ownsLetters(script: Character.UnicodeScript): Boolean =
            text.codePoints().allMatch { !Character.isLetter(it) || Character.UnicodeScript.of(it) == script }
        if (primaryLanguage == "ja" && punctuatedKana(text)) {
            return punctuatedKanaPhones(text)
        }
        if (primaryLanguage == "ko" && ownsLetters(Character.UnicodeScript.HANGUL)) {
            return KoJamoIpa.transliterate(koG2P.phonemize(text))
        }
        if (primaryLanguage == "he" && ownsLetters(Character.UnicodeScript.HEBREW) &&
            HeG2P.hasNiqqud(text) && text.split(Regex("\\s+")).none { word ->
                word.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HEBREW && it.isLetter() } &&
                    !HeG2P.hasNiqqud(word)
            }
        ) return heG2P.phonemize(text)
        if (primaryLanguage in setOf("es", "fr", "it", "pt", "pt-br") && ownsLetters(Character.UnicodeScript.LATIN) ||
            primaryLanguage == "hi" && ownsLetters(Character.UnicodeScript.DEVANAGARI)
        ) return espeakG2p(text, primaryLanguage)
        if (primaryLanguage == "vi" && text.none { it.isLetter() && Character.UnicodeScript.of(it.code) != Character.UnicodeScript.LATIN }) {
            return viG2P.phonemize(text)
        }
        if (primaryLanguage == "zh" && text.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN } &&
            text.none { it.isLetter() && Character.UnicodeScript.of(it.code) != Character.UnicodeScript.HAN }) {
            return zhG2P.phonemize(text)
        }
        if (primaryLanguage in setOf("en-us", "en-gb") &&
            text.none {
                it.isLetter() && Character.UnicodeScript.of(it.code) != Character.UnicodeScript.LATIN
            }
        ) {
            // spaCy's POS CNN and Misaki's context lookahead need a sentence, not
            // independent words (e.g. noun 'wind' versus verb 'wind'). Misaki itself
            // owns number/abbreviation normalization; don't rewrite its input first.
            return if (primaryLanguage == "en-gb") g2pGB.phonemize(text) else g2pUS.phonemize(text)
        }
        val parts = mutableListOf<String>()

        // Use LanguageDetector to segment text by language. primaryLanguage is passed as the
        // Han fallback so the caller's explicit language decides ambiguous Han runs: with a
        // Japanese voice, kanji must reach the Japanese path (OpenJTalk reading -> cutlet)
        // rather than the Chinese pinyin path.
        val segments = languageDetector.segmentByLanguage(text, primaryLanguage)

        for ((lang, segment) in segments) {
            if (segment.isBlank()) continue

            // Determine which G2P engine to use for this segment
            val ipa =
                when (lang) {
                    "ja" -> {
                        jaPhonemize(segment)
                    }

                    "zh" -> {
                        preferNativeThenEspeak(segment, primaryLanguage) { zhG2P.phonemize(segment) }
                    }

                    "ko" -> {
                        preferNativeThenEspeak(segment, "ko") { KoJamoIpa.transliterate(koG2P.phonemize(segment)) }
                    }

                    "he" -> {
                        preferNativeThenEspeak(segment, "he") {
                            // "" sends undiacritized text through to eSpeak; see heG2P.
                            if (HeG2P.hasNiqqud(segment)) heG2P.phonemize(segment) else ""
                        }
                    }

                    "vi" -> {
                        preferNativeThenEspeak(segment, "vi") { viG2P.phonemize(segment) }
                    }

                    "en" -> {
                        val englishFallbackLanguages = setOf("ja", "ko", "zh", "zh-yue", "he")
                        val languageForToken =
                            if (primaryLanguage in englishFallbackLanguages) {
                                if (primaryLanguage == "en-gb") "en-gb" else "en-us"
                            } else {
                                primaryLanguage
                            }
                        phonemizeTokenForLanguage(segment, languageForToken)
                    }

                    else -> {
                        // NEVER pass raw text through as if it were phonemes. Raw input is
                        // non-blank, so it would satisfy the isNotBlank() check below, skip the
                        // fallback entirely, and then KokoroVocab.ids would drop every character
                        // and emit an empty id list - no audio, and nothing logged above Log.d.
                        // Devanagari, Arabic, Cyrillic and Greek all land here, because
                        // SCRIPT_MAP covers only kana/Hangul/Hebrew/Latin, and Kokoro ships
                        // Hindi voices, so this was silence where audio used to come out.
                        // Route to eSpeak using the requested language, as this arm did before
                        // the per-language routing was split out.
                        Log.w(TAG, "No native G2P for '$lang' segment; using eSpeak ($primaryLanguage)")
                        espeakPhonemize(segment, primaryLanguage) ?: ""
                    }
                }

            if (ipa.isNotBlank()) {
                parts += ipa
            }
        }

        return parts.joinToString(" ").replace(Regex("\\s+"), " ").trim()
    }

    private fun preferNativeThenEspeak(
        token: String,
        language: String,
        native: () -> String,
    ): String {
        val nativeIpa = native().trim()
        if (nativeIpa.isNotBlank()) return nativeIpa

        val espeakIpa =
            try {
                espeak.textToPhonemesSafe(token, language)
            } catch (_: Exception) {
                ""
            }
        return espeakIpa.trim()
    }

    private fun preferEspeakThenNative(
        token: String,
        language: String,
        native: () -> String,
    ): String {
        val espeakIpa =
            try {
                espeak.textToPhonemesSafe(token, language)
            } catch (_: Exception) {
                ""
            }.trim()
        if (espeakIpa.isNotBlank()) return espeakIpa

        return native().trim()
    }

    private fun phonemizeTokenForLanguage(
        text: String,
        language: String,
    ): String =
        when (language) {
            "en-us" -> {
                // Route English text through number detector before G2P
                val converted = englishNumberDetector.detectAndConvert(text)
                g2pUS.phonemize(converted)
            }

            "en-gb" -> {
                // Route English text through number detector before G2P
                val converted = englishNumberDetector.detectAndConvert(text)
                g2pGB.phonemize(converted)
            }

            "zh", "zh-yue" -> {
                zhG2P.phonemize(text)
            }

            "ja" -> {
                jaPhonemize(text)
            }

            "ko" -> {
                KoJamoIpa.transliterate(koG2P.phonemize(text))
            }

            "vi" -> {
                viG2P.phonemize(text)
            }

            "he" -> {
                // Undiacritized Hebrew keeps the eSpeak path; see the heG2P declaration.
                if (HeG2P.hasNiqqud(text)) heG2P.phonemize(text) else espeakG2p(text, language)
            }

            else -> {
                espeakG2p(text, language)
            }
        }

    /**
     * Faithful port of `misaki.espeak.EspeakG2P.__call__` — the frontend Kokoro uses for
     * the espeak-ng voice languages `e`/`f`/`h`/`i`/`p` (es, fr-fr, hi, it, pt-br).
     *
     * Upstream steps, in order:
     *  1. `«`/`»` -> curly quotes, then `(`/`)` -> `«`/`»` (so eSpeak does not treat
     *     parentheses as prosodic markers)
     *  2. eSpeak with `preserve_punctuation=True, with_stress=True, tie='^'`,
     *     `language_switch='remove-flags'`
     *  3. the `e2m` diphthong/affricate table (a^ɪ→I, t^s→ʦ, t^ʃ→ʧ, d^ʒ→ʤ, e^ɪ→A,
     *     o^ʊ→O, ə^ʊ→Q, s^s→S, ɔ^ɪ→Y, a^ʊ→W, d^z→ʣ)
     *  4. strip the remaining tie chars; drop `-` (misaki < 2.0) or U+0329/U+032A (2.0)
     *  5. `«`/`»` back to `(`/`)`
     *
     * Kokoro constructs this with `version=None`, i.e. the non-2.0 branch. Note it does
     * NOT apply `EspeakFallback`'s English-only rules — in particular `ɾ` is preserved
     * (Kokoro id 125), so Spanish "señor" keeps its trill instead of being flapped to `T`.
     */
    private fun espeakG2p(
        text: String,
        language: String,
    ): String {
        val protected = EspeakG2pMapping.protectPunctuation(text)
        val raw = if (language in setOf("es", "fr", "hi", "it", "pt", "pt-br")) {
            EspeakG2pMapping.withClausePunctuation(protected) { espeak.textToPhonemesSafe(it, language, tie = true) }
        } else espeak.textToPhonemesSafe(protected, language, tie = true)
        if (raw.isBlank()) return ""
        return EspeakG2pMapping.restoreParens(EspeakG2pMapping.generic(raw, version2 = false))
    }

    private fun phonemizeFallback(
        text: String,
        language: String,
    ): String =
        try {
            when (language) {
                "en-us" -> g2pUS.phonemize(text)
                "en-gb" -> g2pGB.phonemize(text)
                else -> espeakG2p(text, language).ifBlank { g2pUS.phonemize(text) }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Fallback phonemization failed for '$language', using en-us", e)
            g2pUS.phonemize(text)
        }

    private fun normalizeLanguage(language: String): String {
        val lang = language.trim().lowercase(Locale.US).replace('_', '-')
        return when (lang) {
            "en", "eng", "en-us", "a" -> "en-us"
            "en-gb", "en-uk", "b" -> "en-gb"
            "en-au" -> "en-au"
            "en-in" -> "en-in"
            "fr", "fra", "fr-fr" -> "fr"
            "de", "deu", "de-de" -> "de"
            "es", "spa", "es-es" -> "es"
            "it", "ita", "it-it" -> "it"
            "pt-br" -> "pt-br"
            "pt", "por", "pt-pt" -> "pt"
            "ru", "rus" -> "ru"
            "nl", "nld" -> "nl"
            "pl", "pol" -> "pl"
            "sv", "swe" -> "sv"
            "cs", "ces" -> "cs"
            "fi", "fin" -> "fi"
            "el", "gre" -> "el"
            "hu", "hun" -> "hu"
            "tr", "tur" -> "tr"
            "ar", "ara" -> "ar"
            "zh", "zh-cn", "zh-hans", "zho", "cmn" -> "zh"
            "zh-tw", "zh-hant" -> "zh-yue"
            "ja", "jpn", "ja-jp" -> "ja"
            "ko", "kor", "ko-kr" -> "ko"
            "vi", "vie", "vi-vn" -> "vi"
            "he", "heb", "he-il", "iw" -> "he"
            "ta", "tam" -> "ta"
            "hi", "hi-in" -> "hi"
            else -> lang
        }
    }

    private fun normalizeTextForLanguage(
        text: String,
        language: String,
    ): String =
        when (language) {
            // ViG2P owns ViCleaner. A separate legacy pre-pass can change acronyms and punctuation twice.
            "vi" -> text

            "ja" -> jaTextNormalizer.normalize(text)

            "zh", "zh-yue" -> zhTextNormalizer.normalize(text)

            // Upstream has no Korean pre-normalization: KoG2P.phonemize already runs
            // idioms/English/number conversion internally, so a pre-pass here would
            // double-apply those rules and corrupt the input.
            "ko" -> text

            else -> text
        }

    /**
     * Upstream `KModel.forward` tokenisation, verbatim:
     * ```python
     * input_ids = list(filter(lambda i: i is not None, map(self.vocab.get, phonemes)))
     * input_ids = torch.LongTensor([[0, *input_ids, 0]])
     * ```
     *
     * Every Kokoro vocab key is exactly ONE character, so this is a straight
     * per-character lookup where unknown characters are **dropped**. The previous
     * implementation did a greedy longest-match (3 -> 1) against the legacy table,
     * which could consume multi-character slices that have no id in the model at all.
     */
    fun tokenize(phonemes: String): List<Int> = KokoroVocab.ids(phonemes.take(MAX_PHONEME_LENGTH)).toList()

    // Accented vowels that indicate inherent stress
    // Reference: misaki/en.py lines 95-120
    private val ACCENTED_VOWELS =
        setOf(
            'à',
            'á',
            'â',
            'ä',
            'å',
            'ã',
            'æ',
            'ç',
            'è',
            'é',
            'ê',
            'ë',
            'ì',
            'í',
            'î',
            'ï',
            'ñ',
            'ò',
            'ó',
            'ô',
            'ö',
            'ø',
            'õ',
            'ù',
            'ú',
            'û',
            'ü',
            'ý',
            'ÿ',
            'À',
            'Á',
            'Â',
            'Ä',
            'Å',
            'Ã',
            'Æ',
            'È',
            'É',
            'Ê',
            'Ë',
            'Ì',
            'Í',
            'Î',
            'Ï',
            'Ñ',
            'Ò',
            'Ó',
            'Ô',
            'Ö',
            'Ø',
            'Õ',
            'Ù',
            'Ú',
            'Û',
            'Ü',
            'Ý',
        )

    // Regex adaptations
    // Note: Java regex requires double escaping backslashes.
    // Python subtokenize regex:
    // r"^['‘’]+|\p{Lu}(?=\p{Lu}\p{Ll})|(?:^-)?(?:\d?[,.]?\d)+|[-_]+|['‘’]{2,}|\p{L}*?(?:['‘’]\p{L})*?\p{Ll}(?=\p{Lu})|\p{L}+(?:['‘’]\p{L})*|[^-_\p{L}'‘’\d]|['‘’]+$"
    private val SUBTOKEN_REGEX =
        java.util.regex.Pattern.compile(
            "^['‘’]+|\\p{Lu}(?=\\p{Lu}\\p{Ll})|(?:^-)?(?:\\d?[,.]?\\d)+|[-_]+|['‘’]{2,}|\\p{L}*?(?:['‘’]\\p{L})*?\\p{Ll}(?=\\p{Lu})|\\p{L}+(?:['‘’]\\p{L})*|[^-_\\p{L}'‘’\\d]|['‘’]+$",
        )

    private val LINK_REGEX =
        java.util.regex.Pattern
            .compile("\\[([^\\]]+)\\]\\(([^\\)]*)\\)")

    private val PUNCT_TAGS = setOf(".", ",", "-LRB-", "-RRB-", "``", "\"\"", "''", ":", "$", "#", "NFP")
    private val PUNCTS = setOf(";", ":", ",", ".", "!", "?", "—", "…", "\"", "“", "”")
    private val NON_QUOTE_PUNCTS = PUNCTS.filter { !it.contains("\"") && !it.contains("“") && !it.contains("”") }.toSet()
    private val PUNCT_TAG_PHONEMES =
        mapOf(
            "-LRB-" to "(",
            "-RRB-" to ")",
            "``" to "\u201C",
            "\"\"" to "\u201D",
            "''" to "\u201D",
        )

    private val TOKEN_REGEX =
        java.util.regex.Pattern
            .compile("\\s+|\\p{L}+(?:['‘’]\\p{L}+)*|\\d+(?:[.,]\\d+)*|[^\\p{L}\\d\\s]")
    private val ORDINAL_REGEX = Regex("\\b(\\d+)(st|nd|rd|th)\\b", RegexOption.IGNORE_CASE)
    private val DECIMAL_REGEX = Regex("\\b(\\d+)\\.(\\d+)\\b")
    private val CURRENCY_REGEX = Regex("([$£€])(\\d+(?:[.,]\\d+)?)")
    private val NUMBER_COMMAS_REGEX = Regex("\\b(\\d{1,3}(?:,\\d{3})+)\\b")

    /**
     * Detect stress from word characteristics.
     * Returns: 2.0 for ALL CAPS, 1.0 for diacritics, 0.5 for Title case, null for normal
     * Reference: misaki/en.py apply_stress() lines 95-120
     */
    private fun detectStress(word: String): Double? {
        if (word.isBlank() || !word.any { it.isLetter() }) return null

        // Check for accented vowels (inherent stress)
        if (word.any { it in ACCENTED_VOWELS }) {
            return 1.0
        }

        // Check for ALL CAPS (primary stress)
        // Word like "NASA" where all letters are uppercase
        if (word == word.uppercase() && word.length > 1 && word.all { it.isLetterOrDigit() || it == '\'' || it == '-' }) {
            return 2.0
        }

        // Check for Title case (secondary stress)
        // Word like "Apple" (first letter uppercase, rest lowercase)
        if (word.length > 1 && word[0].isUpperCase() && word.substring(1).all { it.isLowerCase() || it == '\'' || it == '-' }) {
            return 0.5
        }

        return null
    }

    private fun simpleTokenize(text: String): List<MToken> {
        val tokens = mutableListOf<MToken>()
        val matcher = TOKEN_REGEX.matcher(text)

        while (matcher.find()) {
            val part = matcher.group() ?: continue
            if (part.isEmpty()) continue

            if (part.first().isWhitespace()) {
                if (tokens.isNotEmpty()) {
                    tokens[tokens.lastIndex].whitespace += part
                }
                continue
            }

            val parts = splitPunctuation(part)
            for (piece in parts) {
                if (piece.isBlank()) continue
                tokens +=
                    MToken(
                        text = piece,
                        tag = guessTag(piece),
                        whitespace = "",
                    )
            }
        }

        return tokens
    }

    private fun splitPunctuation(word: String): List<String> {
        if (word.length == 1) return listOf(word)
        val p =
            java.util.regex.Pattern
                .compile("^(\\p{Punct}*)(.*?)(\\p{Punct}*)$")
        val m = p.matcher(word)
        if (m.find()) {
            val pre = m.group(1) ?: ""
            val mid = m.group(2) ?: ""
            val post = m.group(3) ?: ""
            val res = mutableListOf<String>()
            if (pre.isNotEmpty()) res.add(pre)
            if (mid.isNotEmpty()) res.add(mid)
            if (post.isNotEmpty()) res.add(post)
            return res
        }
        return listOf(word)
    }

    private fun guessTag(word: String): String {
        if (word.all { !it.isLetterOrDigit() }) {
            if (word in PUNCT_TAG_PHONEMES) return word
            if (word == ".") return "."
            if (word == ",") return ","
            return ":"
        }
        if (word.all { it.isDigit() }) return "CD"
        if (word.equals("the", ignoreCase = true)) return "DT"
        if (word.equals("a", ignoreCase = true) || word.equals("an", ignoreCase = true)) return "DT"
        if (word.endsWith("ing")) return "VBG"
        if (word.endsWith("ed")) return "VBD"
        if (word.endsWith("ly")) return "RB"
        if (word.isNotEmpty() && word[0].isUpperCase()) return "NNP" // Proper noun guess
        return "NN" // Default noun
    }

    private val NUMBER_REGEX =
        java.util.regex.Pattern
            .compile("\\d+")

    private fun preprocess(text: String): Triple<String, List<String>, Map<Int, Any>> {
        // 1. Remove Markdown Links [text](url) -> text
        val matcher = LINK_REGEX.matcher(text)
        val sb = StringBuffer()
        while (matcher.find()) {
            // Must quote replacement to handle $ or \ in matched text
            matcher.appendReplacement(
                sb,
                java.util.regex.Matcher
                    .quoteReplacement(matcher.group(1) ?: ""),
            )
        }
        matcher.appendTail(sb)
        var processedText = sb.toString()

        // 2. Normalize currency/number forms closer to Misaki en.py behavior
        processedText =
            CURRENCY_REGEX.replace(processedText) { m ->
                val symbol = m.groupValues[1]
                val number = m.groupValues[2].replace(",", "")
                val value = number.toDoubleOrNull() ?: return@replace m.value
                val intPart = value.toLong()
                val frac = ((value - intPart) * 100).toInt()
                val major =
                    when (symbol) {
                        "$" -> if (intPart == 1L) "dollar" else "dollars"
                        "£" -> if (intPart == 1L) "pound" else "pounds"
                        "€" -> if (intPart == 1L) "euro" else "euros"
                        else -> ""
                    }
                val minor =
                    when (symbol) {
                        "$", "€" -> if (frac == 1) "cent" else "cents"
                        "£" -> if (frac == 1) "penny" else "pence"
                        else -> ""
                    }
                if (frac > 0) {
                    "${com.nekospeak.tts.engine.misaki.Num2Words.convert(
                        intPart,
                    )} $major ${com.nekospeak.tts.engine.misaki.Num2Words.convert(frac.toLong())} $minor"
                } else {
                    "${com.nekospeak.tts.engine.misaki.Num2Words.convert(intPart)} $major"
                }
            }
        processedText = NUMBER_COMMAS_REGEX.replace(processedText) { it.groupValues[1].replace(",", "") }
        processedText =
            ORDINAL_REGEX.replace(processedText) { m ->
                val n = m.groupValues[1].toLongOrNull() ?: return@replace m.value
                com.nekospeak.tts.engine.misaki.Num2Words
                    .toOrdinalWords(n)
            }
        processedText =
            DECIMAL_REGEX.replace(processedText) { m ->
                val left = m.groupValues[1]
                val right = m.groupValues[2]
                val lhs =
                    com.nekospeak.tts.engine.misaki.Num2Words
                        .convert(left.toLong())
                val rhs =
                    right
                        .map { c ->
                            com.nekospeak.tts.engine.misaki.Num2Words
                                .convert(c.digitToInt().toLong())
                        }.joinToString(" ")
                "$lhs point $rhs"
            }

        // 3. Normalize remaining integers
        val numMatcher = NUMBER_REGEX.matcher(processedText)
        val sbNum = StringBuffer()
        while (numMatcher.find()) {
            try {
                val numStr = numMatcher.group()
                // Avoid massive numbers
                if (numStr.length < 18) {
                    val num = numStr.toLong()
                    val words =
                        com.nekospeak.tts.engine.misaki.Num2Words
                            .convert(num)
                    // Must quote replacement to handle $ or \ in number words
                    numMatcher.appendReplacement(
                        sbNum,
                        java.util.regex.Matcher
                            .quoteReplacement(words),
                    )
                }
            } catch (e: Exception) {
                // ignore conversion errors
            }
        }
        numMatcher.appendTail(sbNum)
        processedText = sbNum.toString()

        return Triple(processedText, emptyList(), emptyMap())
    }

    private fun retokenize(tokens: List<MToken>): List<MToken> {
        val result = mutableListOf<MToken>()
        for (token in tokens) {
            val subMatcher = SUBTOKEN_REGEX.matcher(token.text)
            val subs = mutableListOf<String>()
            while (subMatcher.find()) {
                subs.add(subMatcher.group())
            }

            if (subs.isEmpty()) {
                result.add(token)
            } else {
                for ((i, sub) in subs.withIndex()) {
                    val newT = token.copy(text = sub, whitespace = if (i == subs.size - 1) token.whitespace else "")
                    newT.attributes.isHead = i == 0
                    result.add(newT)
                }
            }
        }
        return result
    }

    private fun inferFutureVowel(
        tokens: List<MToken>,
        index: Int,
    ): Boolean? {
        for (i in (index + 1) until tokens.size) {
            val t = tokens[i].text
            if (t.isBlank()) continue
            if (t.length == 1 && NON_QUOTE_PUNCTS.contains(t)) return null
            if (!t[0].isLetter()) continue
            val first = t.lowercase()[0]
            return first in setOf('a', 'e', 'i', 'o', 'u')
        }
        return null
    }

    private fun inferFutureTo(
        tokens: List<MToken>,
        index: Int,
    ): Boolean {
        for (i in (index + 1) until tokens.size) {
            val t = tokens[i].text
            if (t.isBlank()) continue
            return t.equals("to", ignoreCase = true)
        }
        return false
    }
}

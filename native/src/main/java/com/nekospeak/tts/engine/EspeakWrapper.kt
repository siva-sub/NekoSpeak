package com.nekospeak.tts.engine

import android.util.Log

class EspeakWrapper {
    companion object {
        private const val TAG = "EspeakWrapper"

        private val globalLock = Any()

        @Volatile private var isLibraryLoaded: Boolean = false

        @Volatile private var isNativeInitialized: Boolean = false

        @Volatile private var initResult: Int = Int.MIN_VALUE // unknown

        init {
            isLibraryLoaded =
                try {
                    System.loadLibrary("nekospeak")
                    true
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to load native lib 'nekospeak'", t)
                    false
                }
        }

        fun isReady(): Boolean = isLibraryLoaded && isNativeInitialized

        fun lastInitResult(): Int = initResult

        /**
         * eSpeak's legacy API returns sample rate 0 when data is missing (with
         * DONT_EXIT) and a stale rate when re-initialized warm. Success is only a
         * positive sample rate; everything else is `-1` and stays retryable.
         * A `res >= 0` check once logged a missing-data failure as initialized.
         */
        internal fun classifyInitResult(res: Int): Int = if (res > 0) res else -1

        /**
         * Strip eSpeak language-switch markers from phoneme output.
         *
         * eSpeak emits language change markers like "(en)", "(ru)", "(fr)" when
         * it detects multilingual text or switches phonemization language mid-sentence.
         * These markers are metadata, not phonemes — if passed to a TTS model, they
         * get spoken aloud as literal words ("en", "ru", etc.) instead of being
         * silently ignored.
         *
         * This regex removes:
         *   - Parenthesized language codes: (en), (en-us), (ru), (fr), etc.
         *   - eSpeak lang:xx attributes
         *
         * Ported from upstream Misaki's EspeakG2P which uses
         * `language_switch='remove-flags'` in phonemizer. Since our eSpeak JNI
         * doesn't support that parameter, we strip the markers post-hoc.
         *
         * Reference: https://github.com/hexgrad/misaki (espeak.py)
         * Fixes: https://github.com/siva-sub/NekoSpeak/issues/6
         */
        // Stress followed by letters is phonetic content, not a language flag:
        // e.g. Russian привет ends in ˈet. Only strip explicit metadata forms.
        private val LANGUAGE_MARKER_REGEX =
            Regex("""\([a-z]{2}(?:-[a-z]{2,6})?\)|lang:[a-z]{2}(?:-[a-z]{2,6})?""")

        /**
         * Clean eSpeak phoneme output by removing language-switch markers
         * and normalizing whitespace.
         */
        fun cleanPhonemes(rawPhonemes: String): String =
            rawPhonemes
                .replace(LANGUAGE_MARKER_REGEX, "")
                .replace(Regex("\\s+"), " ")
                .trim()
    }

    private external fun initialize(dataPath: String): Int

    private external fun textToPhonemes(
        text: String,
        language: String,
        tie: Boolean,
    ): String

    /**
     * Initialise eSpeak native layer. Safe to call multiple times.
     * Returns the original init result (eg sample rate) once initialised.
     */
    fun initializeSafe(dataPath: String): Int =
        synchronized(globalLock) {
            if (!isLibraryLoaded) {
                initResult = -1
                return initResult
            }

            if (isNativeInitialized) {
                return initResult
            }

            val res =
                try {
                    initialize(dataPath)
                } catch (t: Throwable) {
                    Log.e(TAG, "Native initialize() threw", t)
                    -1
                }

            // The bundled eSpeak returns 0 when initialization fails with DONT_EXIT.
            // Success is a positive sample rate, not merely a non-negative result.
            initResult = classifyInitResult(res)
            if (initResult > 0) {
                isNativeInitialized = true
                Log.i(TAG, "eSpeak initialized successfully, result=$res")
            } else {
                // keep false, allow retry
                isNativeInitialized = false
                Log.e(TAG, "eSpeak init failed, result=$res")
            }
            return initResult
        }

    private external fun readerPcm(utf8: ByteArray, language: String, rate:Int): ShortArray?

    fun readAloud(text:String, language:String, rate:Int):ShortArray? = synchronized(globalLock) {
        if (!isReady()) null else readerPcm(text.toByteArray(Charsets.UTF_8),language,rate.coerceIn(80,450))
    }

    fun textToPhonemesSafe(
        text: String,
        language: String,
        tie: Boolean = false,
    ): String =
        synchronized(globalLock) {
            if (!isLibraryLoaded) {
                Log.w(TAG, "textToPhonemesSafe: native library not loaded")
                return ""
            }
            if (!isNativeInitialized) {
                Log.w(TAG, "textToPhonemesSafe: eSpeak not initialized")
                return ""
            }
            return try {
                val raw = textToPhonemes(text, language, tie)
                // Always strip eSpeak language markers to prevent them from being spoken aloud.
                // Fixes: https://github.com/siva-sub/NekoSpeak/issues/6
                cleanPhonemes(raw)
            } catch (t: Throwable) {
                Log.e(TAG, "Native textToPhonemes() threw", t)
                ""
            }
        }
}

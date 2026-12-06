package com.nekospeak.tts.engine

import android.content.Context
import android.util.Log
import com.nekospeak.tts.utils.AssetUtils
import java.io.File

/**
 * JNI wrapper for Open JTalk Japanese text-to-phoneme conversion with pitch accent.
 *
 * This class provides:
 * - Kanji-to-kana conversion via MeCab morphological analysis
 * - Full-context label generation for TTS synthesis
 * - Per-mora pitch accent extraction
 *
 * Thread-safe implementation following the pattern from EspeakWrapper.
 * Lazy initialization to minimize memory usage.
 *
 * Note: Requires libopenjtalk.so native library (pre-compiled).
 * Dictionary extracted from assets on first use.
 */
class OpenJtalkWrapper {
    companion object {
        private const val TAG = "OpenJtalkWrapper"
        private const val DIC_ASSET_PATH = "open_jtalk_dic"
        private const val DIC_DIR_NAME = "open_jtalk_dic"

        /**
         * Revision of the dictionary shipped in `assets/open_jtalk_dic`.
         *
         * Bump this whenever those assets change. The extracted copy lives in filesDir and
         * outlives app updates, and [AssetUtils] skips files that already exist, so without a
         * revision check a stale dictionary would be reused forever (and the old one could not
         * read kanji at all). Revision 1 was the original plain-MeCab dictionary with no
         * Open J Talk accent columns; revision 2 is the correct Open J Talk dictionary.
         */
        private const val DIC_REVISION = 2
        private const val DIC_REVISION_FILE = ".revision"

        /**
         * Name of the JNI wrapper library. This is deliberately NOT "openjtalk":
         * libopenjtalk.so is the pre-compiled pure open_jtalk engine that the wrapper
         * links against. Both ship in lib/<abi>/; loading the engine's name here would
         * resolve zero Java_com_nekospeak_tts_engine_OpenJtalkWrapper_* entry points.
         */
        private const val JNI_LIBRARY_NAME = "openjtalkjni"

        @Volatile
        private var isLibraryLoaded: Boolean = false

        @Volatile
        private var isNativeInitialized: Boolean = false

        /** Reason lib$JNI_LIBRARY_NAME.so failed to load, or null when it loaded. */
        @Volatile
        private var libraryLoadError: String? = null

        /** Guards [logNotReadyOnce] so the "not ready" failure is reported once per process. */
        @Volatile
        private var hasLoggedNotReady: Boolean = false

        private val globalLock = Any()

        init {
            try {
                System.loadLibrary(JNI_LIBRARY_NAME)
                isLibraryLoaded = true
                Log.i(TAG, "lib$JNI_LIBRARY_NAME.so loaded successfully")
            } catch (t: Throwable) {
                libraryLoadError = "${t.javaClass.simpleName}: ${t.message}"
                Log.e(TAG, "Failed to load lib$JNI_LIBRARY_NAME.so ($libraryLoadError)", t)
                isLibraryLoaded = false
            }
        }

        /**
         * Check if native library is initialized and ready.
         */
        fun isReady(): Boolean = isLibraryLoaded && isNativeInitialized

        /**
         * Check if native library loaded successfully.
         */
        fun isLibraryLoaded(): Boolean = isLibraryLoaded

        /**
         * Human-readable reason the JNI library failed to load, or null when it loaded.
         */
        fun loadError(): String? = libraryLoadError
    }

    // Native method declarations
    private external fun initialize(dictionaryPath: String): Int

    private external fun g2pFullcontext(text: String): Array<String>?

    private external fun extractPitch(fullcontextLabels: Array<String>): FloatArray?

    private external fun textToKanaNative(text: String): String?

    private external fun cleanup()

    private var initialized = false
    private val initLock = Any()

    /**
     * Initialize Open JTalk with Japanese dictionary.
     * Extracts dictionary from assets on first call.
     *
     * Thread-safe. Returns true if already initialized or successfully initialized.
     * Returns false if library not loaded or initialization failed.
     */
    fun initializeSafe(context: Context): Boolean =
        synchronized(initLock) {
            if (!isLibraryLoaded) {
                Log.e(TAG, "Native library not loaded")
                return false
            }

            if (initialized) {
                return true
            }

            try {
                // Verify/re-extract the dictionary. This is a no-op only when the extracted copy is
                // present AND matches DIC_REVISION; otherwise a stale copy is replaced (see
                // extractDictionary - AssetUtils will not overwrite existing files on its own).
                val dicDir = File(context.filesDir, DIC_DIR_NAME)
                extractDictionary(context, dicDir)

                // Verify dictionary exists
                if (!dicDir.exists() || !dicDir.isDirectory) {
                    Log.e(TAG, "Dictionary directory not found: ${dicDir.absolutePath}")
                    return false
                }

                // Initialize native library
                val result = initialize(dicDir.absolutePath)

                if (result >= 0) {
                    initialized = true
                    isNativeInitialized = true
                    Log.i(TAG, "Open JTalk initialized successfully with dictionary: ${dicDir.absolutePath}")
                    true
                } else {
                    Log.e(TAG, "Open JTalk initialization failed with error code: $result")
                    false
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to initialize Open JTalk", t)
                false
            }
        }

    /**
     * Convert Japanese text to full-context labels.
     *
     * Full-context labels contain phoneme information, accent position, and other
     * linguistic features needed for TTS synthesis.
     *
     * @param text Japanese text (can contain Kanji, Hiragana, Katakana)
     * @return Array of full-context label strings, or empty array if not initialized
     */
    fun g2p(text: String): Array<String> {
        if (!initialized) {
            logNotReadyOnce("g2p")
            return emptyArray()
        }

        return try {
            g2pFullcontext(text) ?: emptyArray()
        } catch (t: Throwable) {
            Log.e(TAG, "g2p failed for text: ${text.take(50)}", t)
            emptyArray()
        }
    }

    /**
     * Extract pitch accent data from full-context labels.
     *
     * Japanese pitch accent is crucial for natural-sounding TTS.
     * Returns per-mora pitch values that can be used by TTS engines.
     *
     * @param fullcontextLabels Full-context labels from g2p()
     * @return Array of pitch values per mora (0.0-1.0), or empty array on failure
     */
    fun extractPitchData(fullcontextLabels: Array<String>): FloatArray {
        if (!initialized) {
            return floatArrayOf()
        }

        if (fullcontextLabels.isEmpty()) {
            return floatArrayOf()
        }

        return try {
            extractPitch(fullcontextLabels) ?: floatArrayOf()
        } catch (t: Throwable) {
            Log.e(TAG, "extractPitchData failed", t)
            floatArrayOf()
        }
    }

    /**
     * Convert Japanese text to its kana pronunciation.
     *
     * This is the kanji bridge. [textToKanaNative] runs the full NJD pipeline and
     * returns each node's kana reading, so kanji that the misaki cutlet port cannot
     * read (it has no unidic) still gets a pronunciation. The caller feeds that kana
     * back through the cutlet port, giving all Japanese text one phoneme inventory.
     *
     * @param text Japanese text (kanji, hiragana, katakana)
     * @param kana If true, return Open J Talk's kana pronunciation. If false, return
     *   Open J Talk's OWN phoneme sequence (its native inventory, not misaki's).
     * @return Kana (or phoneme) string, empty string when not initialized or on failure
     */
    fun textToKana(
        text: String,
        kana: Boolean = true,
    ): String {
        if (!initialized) {
            logNotReadyOnce("textToKana")
            return ""
        }

        return try {
            if (kana) {
                textToKanaNative(text) ?: ""
            } else {
                g2p(text).joinToString("") { label -> phonemeOfLabel(label) }.trim()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "textToKana failed for text: ${text.take(50)}", t)
            ""
        }
    }

    /**
     * Get full-context labels with pitch data for TTS synthesis.
     * Combines g2p and pitch extraction in a single call for efficiency.
     *
     * @param text Japanese text
     * @return Pair of (full-context labels, per-mora pitch values)
     */
    fun g2pWithPitch(text: String): Pair<Array<String>, FloatArray> {
        val labels = g2p(text)
        val pitch = if (labels.isNotEmpty()) extractPitchData(labels) else floatArrayOf()
        return Pair(labels, pitch)
    }

    /**
     * Cleanup native resources.
     * Call this when the wrapper is no longer needed to free memory.
     */
    fun destroy() {
        synchronized(initLock) {
            if (initialized) {
                try {
                    cleanup()
                    Log.i(TAG, "Open JTalk cleanup complete")
                } catch (t: Throwable) {
                    Log.e(TAG, "Error during cleanup", t)
                }
                initialized = false
                isNativeInitialized = false
            }
        }
    }

    // Private helper methods

    /**
     * Logs once per process that a call is degrading because the JNI layer is not ready.
     * A silent fall-through to eSpeak is how a completely unloaded JNI library stayed
     * unnoticed; this makes the degradation explicit in logcat.
     */
    private fun logNotReadyOnce(caller: String) {
        if (hasLoggedNotReady) return
        hasLoggedNotReady = true
        val reason = libraryLoadError?.let { ", load error=$it" } ?: ""
        Log.e(
            TAG,
            "Open JTalk is not ready; $caller degraded (libraryLoaded=$isLibraryLoaded, " +
                "nativeInitialized=$isNativeInitialized$reason)",
        )
    }

    /** Current phone in prevprev^prev-current+next=nextnext/A:... (not prevprev). */
    private fun phonemeOfLabel(label: String): String {
        val phone = Regex("^[^^]*\\^[^-]*-([^+]+)\\+").find(label)?.groupValues?.get(1)
        return when (phone) {
            null, "sil", "xx" -> ""
            "pau" -> " "
            else -> phone
        }
    }

    /**
     * Extract dictionary from assets to filesDir.
     *
     * No-op only when the extracted copy is present AND at the current [DIC_REVISION]. A stale
     * copy (e.g. one left by a previous app version) is deleted first: [AssetUtils] skips files
     * that already exist, so re-extracting over it would silently keep the old data.
     */
    private fun extractDictionary(
        context: Context,
        targetDir: File,
    ) {
        try {
            // Already extracted and current?
            if (targetDir.exists() && verifyDictionary(targetDir)) {
                Log.i(TAG, "Dictionary already extracted: ${targetDir.absolutePath}")
                return
            }

            if (targetDir.exists()) {
                Log.i(TAG, "Replacing stale Open J Talk dictionary at ${targetDir.absolutePath}")
                if (!targetDir.deleteRecursively()) {
                    Log.w(TAG, "Could not fully delete stale dictionary: ${targetDir.absolutePath}")
                }
            }

            Log.i(TAG, "Extracting Open J Talk dictionary from assets...")

            // Extract using AssetUtils pattern
            AssetUtils.extractAssets(context, DIC_ASSET_PATH, targetDir.parentFile!!)

            // Verify extraction succeeded
            if (!targetDir.exists() || !targetDir.isDirectory) {
                throw IllegalStateException("Dictionary directory not created: ${targetDir.absolutePath}")
            }

            // Verify required files
            if (!verifyDictionaryFiles(targetDir)) {
                throw IllegalStateException("Dictionary extraction incomplete - missing required files")
            }

            // Record the revision so a later run can tell a current copy from a stale one.
            File(targetDir, DIC_REVISION_FILE).writeText(DIC_REVISION.toString())

            Log.i(TAG, "Dictionary extraction complete: ${targetDir.absolutePath}")
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to extract dictionary", t)
            throw t
        }
    }

    /**
     * Verify the extracted dictionary is present and at the current [DIC_REVISION].
     *
     * @param dicDir Dictionary directory
     * @return true if all required files are present and the revision matches
     */
    private fun verifyDictionary(dicDir: File): Boolean {
        if (!verifyDictionaryFiles(dicDir)) return false
        val revision = File(dicDir, DIC_REVISION_FILE).takeIf { it.exists() }?.readText()?.trim()
        if (revision != DIC_REVISION.toString()) {
            Log.i(TAG, "Dictionary revision '$revision' != '$DIC_REVISION'; will re-extract")
            return false
        }
        return true
    }

    /**
     * Verify the required dictionary files exist.
     *
     * @param dicDir Dictionary directory
     * @return true if all required files present
     */
    private fun verifyDictionaryFiles(dicDir: File): Boolean {
        val requiredFiles = listOf("sys.dic", "matrix.bin")
        return requiredFiles.all { file ->
            val f = File(dicDir, file)
            val exists = f.exists()
            if (!exists) {
                Log.w(TAG, "Missing required file: $file")
            }
            exists
        }
    }
}

package com.nekospeak.tts.data

import java.io.File

/** Shared installed-file layout for the downloader and inference, independent of Android Context.
 * Resolution does not create, download, extract, select or delete anything. */
class ModelArtifacts(private val root: File) {
    fun resolve(relative: String): File {
        require(relative.isNotBlank() && !File(relative).isAbsolute && ".." !in relative.split('/')) {
            "Expected a relative model artifact path"
        }
        return File(root, relative)
    }

    companion object {
        const val KOKORO_MODEL = "kokoro-v1.0.int8.onnx"
        const val KOKORO_VOICES = "voices-v1.0.bin"
        const val KITTEN_MODEL = "kitten_tts_nano_v0_8.onnx"
        const val KITTEN_VOICES = "voices.npz"
        const val KITTEN_CONFIG = "kitten_config.json"
        const val POCKET_MODELS = "pocket/models"
        const val POCKET_CLONES = "pocket/cloned_voices"
        const val POCKET_DOWNLOADS = "pocket/downloaded_voices"
    }
}

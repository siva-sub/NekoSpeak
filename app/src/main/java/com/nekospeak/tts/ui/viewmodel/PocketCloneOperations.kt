package com.nekospeak.tts.ui.viewmodel

import android.content.Context
import android.net.Uri
import com.nekospeak.tts.data.PocketCloneFiles
import com.nekospeak.tts.engine.pocket.CloneDrafts
import com.nekospeak.tts.engine.pocket.PocketTtsEngine
import com.nekospeak.tts.support.SupportLogStore
import java.io.File
import java.io.IOException

/** Private sample and encoder lifetime. Never selects the clone or starts playback. Invoke on IO. */
internal class PocketCloneOperations(private val context: Context) {
    private val drafts = CloneDrafts(File(context.cacheDir, "clone_drafts"))

    fun import(uri: Uri): String = context.contentResolver.openInputStream(uri)?.use(drafts::importWav)
        ?: throw IOException("Cannot open this WAV file.")

    suspend fun encode(id: String, name: String): String {
        val sample = drafts.claim(id) ?: throw IOException("Sample no longer available. Record again or import another WAV file.")
        try {
            val engine = PocketTtsEngine(context, cloneOnly = true)
            try {
                if (!engine.initialize()) throw IOException("Voice cloning failed. The cloning engine could not be initialized.")
                val voice = engine.cloneVoice(sample.absolutePath, name)
                    ?: throw IOException("Voice cloning failed. Please try again with a clearer recording.")
                SupportLogStore.log(context, "PocketClone", "Clone succeeded")
                return voice
            } finally { engine.release() }
        } finally { sample.delete() }
    }

    fun delete(id: String): Boolean = PocketCloneFiles.delete(context.filesDir, id)
}

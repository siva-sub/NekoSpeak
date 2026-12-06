package com.nekospeak.tts.data

import java.io.File

/**
 * Persisted artifacts must be removed together or on-demand voice loading can revive a deleted
 * clone.
 */
object PocketCloneFiles {
    private val validId = Regex("cloned_[A-Za-z0-9_-]+")

    fun exists(filesDir: File, id: String) =
        validId.matches(id) && File(filesDir, "pocket/cloned_voices/$id.bin").isFile

    /**
     * Read only the small PKVS header, never the speaker embedding, to label an installed clone.
     */
    fun displayName(filesDir: File, id: String): String? {
        if (!exists(filesDir, id)) return null
        return runCatching {
            java.io
                .DataInputStream(
                    File(filesDir, "pocket/cloned_voices/$id.bin").inputStream().buffered(1024),
                )
                .use { input ->
                    fun int() = Integer.reverseBytes(input.readInt())
                    fun text(length: Int): String {
                        require(length in 1..256)
                        return ByteArray(length).also(input::readFully).toString(Charsets.UTF_8)
                    }
                    val first = int()
                    val length =
                        if (first == 0x53564B50) {
                            input.readInt()
                            int()
                        } else first
                    require(text(length) == id)
                    text(int()).trim().takeIf { it.isNotEmpty() }
                }
        }
            .getOrNull()
    }

    fun delete(filesDir: File, id: String): Boolean {
        if (!validId.matches(id)) return false
        val state = File(filesDir, "pocket/cloned_voices/$id.bin")
        val embedding = File(filesDir, "pocket/voice_cache/$id.emb")
        val removed = !state.exists() || state.delete()
        val cacheRemoved = !embedding.exists() || embedding.delete()
        return removed && cacheRemoved
    }
}

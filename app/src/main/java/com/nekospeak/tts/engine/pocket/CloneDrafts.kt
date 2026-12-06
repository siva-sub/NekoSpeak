package com.nekospeak.tts.engine.pocket

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID

/** Private inputs have one owner. A successful claim cannot be replayed after rotation. */
internal class CloneDrafts(private val dir: File) {
    private fun destination(): File {
        if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) throw IOException("Cannot prepare recording storage")
        // A killed process cannot run finally. Do not keep abandoned speech samples indefinitely.
        val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        dir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
        return File(dir, "${UUID.randomUUID()}.wav")
    }

    fun takeRecording(source: File): String {
        val draft = destination()
        if (!source.renameTo(draft)) throw IOException("Could not keep recording. Please try again.")
        return draft.nameWithoutExtension
    }

    fun importWav(input: InputStream): String {
        val dest = destination()
        try {
            dest.outputStream().use { output ->
                val buf = ByteArray(8192)
                var size = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    size += n
                    require(size <= 64L * 1024 * 1024) { "Choose a WAV smaller than 64 MiB." }
                    output.write(buf, 0, n)
                }
            }
            val header = ByteArray(12)
            java.io.DataInputStream(dest.inputStream()).use { it.readFully(header) }
            require(String(header, 0, 4, Charsets.US_ASCII) == "RIFF" && String(header, 8, 4, Charsets.US_ASCII) == "WAVE") { "Choose a RIFF/WAVE audio file." }
            return dest.nameWithoutExtension
        } catch (t: Throwable) { dest.delete(); throw t }
    }

    fun claim(id: String): File? {
        if (runCatching { UUID.fromString(id).toString() }.getOrNull() != id) return null
        val file = File(dir, "$id.wav")
        val claimed = File(dir, "$id.processing.wav")
        return claimed.takeIf { file.renameTo(it) }
    }
}

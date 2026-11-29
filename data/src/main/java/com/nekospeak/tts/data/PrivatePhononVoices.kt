package com.nekospeak.tts.data

import android.content.Context
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import org.json.JSONObject

/**
 * Only local enrollment creates this private format. A directory rename commits voice and label
 * together.
 */
internal object PrivatePhononVoices {
    val idPattern = Regex("phmulti:(en|es|fr|de|pt):c[a-f0-9]{32}")

    private fun root(c: Context) = File(c.filesDir, "custom_voices/${PhononLibrary.MULTI}")

    private fun folder(c: Context, id: String): File {
        require(idPattern.matches(id))
        return File(root(c), id.substringAfterLast(':'))
    }

    fun entry(c: Context, id: String): PhononLibrary.Entry? {
        if (!idPattern.matches(id)) return null
        val f = folder(c, id)
        val lang = id.split(':')[1]
        return if (
            File(f, "locale").takeIf { it.isFile }?.readText() == lang && File(f, "voice").isFile
        )
            PhononLibrary.Entry(f.name, File(f, "name").readText(), lang, "", "")
        else null
    }

    fun list(c: Context) =
        root(c)
            .listFiles()
            .orEmpty()
            .filter { it.name.matches(Regex("c[a-f0-9]{32}")) }
            .mapNotNull { f ->
                val lang = File(f, "locale").takeIf { it.isFile }?.readText()
                entry(c, "phmulti:$lang:${f.name}")
            }
            .sortedBy { it.name }

    fun file(c: Context, id: String): File {
        requireNotNull(entry(c, id)) { "Unknown private Phonon voice" }
        return File(folder(c, id), "voice")
    }

    fun remove(c: Context, id: String) = entry(c, id) != null && folder(c, id).deleteRecursively()

    fun add(c: Context, src: File, name: String, lang: String): String {
        require(
            lang in setOf("en", "fr", "de", "es", "pt") &&
                name.trim().length in 1..80 &&
                !name.contains(0.toChar()),
        )
        require(src.length() in 256010..321544)
        val bytes = src.readBytes()
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val h = b.long
        require(h in 2..65536 && h <= b.remaining())
        val head = ByteArray(h.toInt())
        b.get(head)
        val json = JSONObject(head.toString(Charsets.UTF_8))
        require(
            json.keys().asSequence().filter { it != "__metadata__" }.toList() ==
                listOf("speaker_wavs"),
        )
        val spec = json.getJSONObject("speaker_wavs")
        val sh = spec.getJSONArray("shape")
        val off = spec.getJSONArray("data_offsets")
        require(
            spec.getString("dtype") == "F32" &&
                sh.length() == 3 &&
                sh.getInt(0) == 1 &&
                sh.getInt(1) == 512 &&
                sh.getInt(2) == 125 &&
                off.length() == 2 &&
                off.getInt(0) == 0 &&
                off.getInt(1) == 256000 &&
                b.remaining() == 256000,
        )
        while (b.hasRemaining()) require(b.float.isFinite())
        val root = root(c)
        check(root.isDirectory || root.mkdirs())
        val key = "c" + UUID.randomUUID().toString().replace("-", "")
        val stage = java.nio.file.Files.createTempDirectory(root.toPath(), "stage-").toFile()
        try {
            File(stage, "voice").writeBytes(bytes)
            File(stage, "name").writeText(name.trim())
            File(stage, "locale").writeText(lang)
            check(stage.renameTo(File(root, key)))
            return "phmulti:$lang:$key"
        } finally {
            stage.deleteRecursively()
        }
    }
}

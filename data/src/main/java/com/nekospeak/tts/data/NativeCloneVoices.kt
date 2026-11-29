package com.nekospeak.tts.data

import android.content.Context
import android.net.Uri
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import org.json.JSONObject

/**
 * Local, model-specific voice references. Never upload a recording or interpret a display name as a
 * path.
 */
object NativeCloneVoices {
    const val REVERB = "reverb_q8"
    val languages = listOf("en", "de", "es", "fr", "it", "pl", "pt")
    private val token = Regex("c[a-f0-9]{32}")

    private fun root(c: Context, m: String): File {
        require(m == REVERB || m == PhononImport.ID)
        return File(c.filesDir, "custom_voices/$m")
    }

    private fun key(id: String) =
        id.substringAfterLast(':').substringAfterLast('_').takeIf(token::matches)

    private fun folder(c: Context, m: String, id: String) = key(id)?.let { File(root(c, m), it) }

    fun ids(c: Context, m: String): List<String> {
        if (m != REVERB && m != PhononImport.ID) return emptyList()
        return root(c, m)
            .listFiles()
            .orEmpty()
            .filter { token.matches(it.name) && it.isDirectory }
            .sortedBy { it.name }
            .flatMap { f ->
                if (m == REVERB) languages.map { "reverb:${it}_${f.name}" }
                else listOf("phonon:en:${f.name}")
            }
    }

    fun name(c: Context, m: String, id: String): String? =
        folder(c, m, id)?.let { File(it, "name").takeIf(File::isFile)?.readText() }

    fun reference(c: Context, id: String): Pair<File, String>? =
        folder(c, REVERB, id)?.let {
            val w = File(it, "reference.wav")
            if (w.isFile) w to File(it, "transcript").readText() else null
        }

    fun linkPhonon(c: Context) {
        val voices = File(c.filesDir, "phonon40/voices")
        for (id in ids(c, PhononImport.ID)) {
            val key = key(id)!!
            val f = File(voices, "$key.safetensors")
            if (!f.isFile) {
                voices.mkdirs()
                val stage = File.createTempFile("import-", ".tmp", voices)
                try {
                    File(folder(c, PhononImport.ID, id), "voice").copyTo(stage, true)
                    check(stage.renameTo(f))
                } finally {
                    stage.delete()
                }
            }
        }
    }

    /** Delete a saved Phonon/Reverb voice and clear only selections that point at it. */
    fun removeSaved(c: Context, model: String, id: String): Boolean {
        val aliases = when (model) {
            PhononLibrary.MULTI -> if (PhononLibrary.customName(c, id) != null) setOf(id) else return false
            PhononImport.ID, REVERB -> {
                if (id !in ids(c, model)) return false
                if (model == REVERB) languages.map { "reverb:${it}_${key(id)}" }.toSet() else setOf(id)
            }
            else -> return false
        }
        val removed = if (model == PhononLibrary.MULTI) PhononLibrary.removeCustom(c, id) else remove(c, model, id)
        if (removed) {
            PrefsManager(c).forgetDeletedVoices(model, aliases)
            val reader = ReaderPreferences(c)
            for (lang in reader.languages()) {
                val choice = reader.preferred(lang) ?: continue
                if (choice.model == model && choice.voice in aliases) reader.forget(lang)
            }
        }
        return removed
    }

    @Synchronized
    fun remove(c: Context, m: String, id: String): Boolean {
        val folder = folder(c, m, id) ?: return false
        if (m == PhononImport.ID) {
            val linked = File(c.filesDir, "phonon40/voices/${folder.name}.safetensors")
            if (linked.exists() && !linked.delete()) return false
        }
        return folder.deleteRecursively()
    }

    @Synchronized
    fun add(c: Context, m: String, uri: Uri, name: String, text: String): String {
        require(name.trim().length in 1..80)
        require(m != REVERB || (text.trim().length in 1..1000 && !text.contains(0.toChar()))) {
            "Enter the exact reference transcript"
        }
        val root = root(c, m)
        root.mkdirs()
        val tmp = java.nio.file.Files.createTempDirectory(root.toPath(), "stage-").toFile()
        val k = "c" + UUID.randomUUID().toString().replace("-", "")
        try {
            val dest = File(tmp, if (m == REVERB) "reference.wav" else "voice")
            requireNotNull(c.contentResolver.openInputStream(uri)).use { src ->
                dest.outputStream().use { out ->
                    val b = ByteArray(16384)
                    var count = 0
                    while (true) {
                        val n = src.read(b)
                        if (n < 0) break
                        count += n
                        require(count <= 4 * 1024 * 1024) { "Reference exceeds 4 MiB" }
                        out.write(b, 0, n)
                    }
                }
            }
            if (m == REVERB) {
                validateWave(dest)
                File(tmp, "transcript").writeText(text.trim())
            } else validateVoice(c, dest)
            File(tmp, "name").writeText(name.trim())
            check(tmp.renameTo(File(root, k)))
            return if (m == REVERB) "reverb:en_$k" else "phonon:en:$k"
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Synchronized internal fun addLibraryVoice(c:Context, entry:PhononLibrary.Entry, bytes:ByteArray):String {
        val id=entry.localId
        if(name(c,PhononImport.ID,id)!=null)return id
        val base=root(c,PhononImport.ID);base.mkdirs()
        val tmp=java.nio.file.Files.createTempDirectory(base.toPath(),"catalog-").toFile()
        try {
            val file=File(tmp,"voice");file.writeBytes(bytes);validateVoice(c,file)
            File(tmp,"name").writeText(entry.name)
            check(tmp.renameTo(requireNotNull(folder(c,PhononImport.ID,id))))
            return id
        }finally{tmp.deleteRecursively()}
    }

    private fun validateVoice(c: Context, f: File) {
        val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val h = b.long
        require(h in 2..65536 && h <= b.remaining())
        val data = ByteArray(h.toInt())
        b.get(data)
        val header = JSONObject(data.toString(Charsets.UTF_8))
        val t = header.keys().asSequence().filter { it != "__metadata__" }.single()
        require(t == "emb" || t == "speaker_wavs")
        val spec = header.getJSONObject(t)
        val shape = spec.getJSONArray("shape")
        val off = spec.getJSONArray("data_offsets")
        require(shape.length() == 3 && shape.getInt(0) == 1 && spec.getString("dtype") == "F32")
        val channels = if (t == "emb") 2 else 1
        val frames = shape.getInt(3 - channels)
        require(
            shape.getInt(channels) == 512 &&
                frames in 1..512 &&
                b.remaining() == 4 * 512 * frames &&
                off.length() == 2 &&
                off.getInt(0) == 0 &&
                off.getInt(1) == b.remaining(),
        )
        val ext = header.optJSONObject("__metadata__")?.optString("model_ext").orEmpty()
        val accepted =
            JSONObject(File(c.filesDir, "phonon40/config.json").readText())
                .getJSONArray("embeddings_ext")
        require(ext.isEmpty() || (0 until accepted.length()).any { accepted.getString(it) == ext })
        while (b.hasRemaining()) require(b.float.isFinite())
    }

    private fun validateWave(f: File) {
        val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        fun tag() = ByteArray(4).also { b.get(it) }.toString(Charsets.US_ASCII)
        require(tag() == "RIFF")
        b.int
        require(tag() == "WAVE")
        var rate = 0
        while (b.remaining() >= 8) {
            val t = tag()
            val n = b.int
            require(n >= 0 && n <= b.remaining())
            val pos = b.position()
            if (t == "fmt ") {
                require(n >= 16 && b.short.toInt() == 1 && b.short.toInt() == 1)
                rate = b.int
                require(rate in 8000..48000)
                b.int
                b.short
                require(b.short.toInt() == 16)
            }
            if (t == "data") {
                require(rate > 0 && n % 2 == 0 && n / 2 in 3 * rate..10 * rate) {
                    "Use 3–10 seconds of mono 16-bit PCM WAV"
                }
                return
            }
            b.position(pos + n + (n and 1))
        }
        error("Missing WAV audio")
    }
}

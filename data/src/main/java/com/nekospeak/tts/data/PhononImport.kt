package com.nekospeak.tts.data

import android.content.Context
import android.net.Uri
import java.io.File
import java.security.MessageDigest

/** Offline import of a user-authorized snapshot. Identify files by digest, never trust provider filenames. */
object PhononImport {
    const val ID = "phonon_40m_en"
    const val SOURCE = "https://huggingface.co/gradium/phonon-40m-en/tree/bc7e8ae7e543a7a3e4604753e42fbda76ddf0781"
    const val MIRROR = "https://huggingface.co/sivasub987/nekospeak-phonon-offline/resolve/a1340bcc7c2b4fa7cd5c59f5f6dfe5c89630299b/english"
    const val LICENSE = "https://creativecommons.org/licenses/by-nc/4.0/"
    val files = mapOf(
        "config.json" to (4634L to "3e89e90b9e7ae5a74c6b4e694960c37fd2ec85906d84adfcc1440c64307aa4f1"),
        "tokenizer.json" to (277967L to "691a00068fa7b989f2f3e5ae5daa2d1a5bb319f2d5360deafcfb19a8bb6e7936"),
        "model.q8.gguf" to (74553568L to "f6acc8f43cb296be31341b4428a6f01b6402659cd0039b624c4aea224936cf95"),
        "default-voice.safetensors" to (256136L to "0de1098d1051686a138d068e83ff09deb5053328bc74ec9541a1fdb90bfc24da"),
    )
    fun supported(context: Context) = File(context.applicationInfo.nativeLibraryDir, "libptts_ffi.so").isFile ||
        (android.os.Process.is64Bit() && android.os.Build.SUPPORTED_ABIS.any { it == "arm64-v8a" })
    @Synchronized fun install(context: Context, uris: List<Uri>, checkActive: () -> Unit = {}) {
        require(supported(context) && uris.size == files.size) { "Select the four listed files on an ARM64 installation." }
        val target = File(context.filesDir, "phonon40")
        require(!ModelRepository.isInstalled(context, ID)) { "Already installed" }
        val stage = java.nio.file.Files.createTempDirectory(context.filesDir.toPath(), "phonon-import-").toFile()
        try {
            for (uri in uris) {
                val hash = MessageDigest.getInstance("SHA-256"); val tmp = File(stage, "incoming")
                var size = 0L
                requireNotNull(context.contentResolver.openInputStream(uri)).use { src -> tmp.outputStream().use { dst ->
                    val buffer = ByteArray(65536)
                    while (true) { checkActive(); val n = src.read(buffer); if (n < 0) break; size += n
                        require(size <= 74553568L) { "Unexpected file size" }; hash.update(buffer,0,n); dst.write(buffer,0,n) }
                } }
                val digest = hash.digest().joinToString("") { "%02x".format(it) }
                val entry = files.entries.singleOrNull { it.value == (size to digest) } ?: error("File does not match the pinned Phonon release")
                val dest = File(stage,entry.key); require(!dest.exists() && tmp.renameTo(dest)) { "Duplicate file" }
            }
            checkActive()
            if (target.isDirectory && target.list()?.isEmpty() == true) target.delete()
            check(stage.renameTo(target)) { "Cannot install complete bundle; remove partial files before retrying." }
        } finally { stage.deleteRecursively() }
    }
}

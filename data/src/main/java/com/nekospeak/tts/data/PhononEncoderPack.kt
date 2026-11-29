package com.nekospeak.tts.data

import android.content.Context
import java.io.File
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Explicit, optional public model download; no API for uploading or sending audio. */
object PhononEncoderPack {
    private const val REVISION = "b2f6b084f7c04c44769c05821d2b4afa73c19da7"
    const val BYTES = 66844058L
    const val SHA256 = "8d87985b644f276e4cf5332de959074e60966e8f1c7c17da7e0fb811d845f772"
    val SOURCE =
        "https://huggingface.co/sivasub987/nekospeak-phonon-offline/blob/$REVISION/enrollment/README.md"
    private const val NAME = "phonon-reference-encoder-v1.onnx"
    private val lock = Mutex()

    fun file(c: Context) = File(c.filesDir, "phonon_enrollment/$NAME")

    fun ready(c: Context) = file(c).let { it.isFile && it.length() == BYTES }

    suspend fun download(c: Context, onProgress: (Long, Long) -> Unit) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                if (ready(c)) return@withLock
                val dest = file(c)
                val dir = requireNotNull(dest.parentFile)
                check(dir.isDirectory || dir.mkdirs())
                val temp = File.createTempFile("enrollment-", ".part", dir)
                val conn =
                    URL(
                            "https://huggingface.co/sivasub987/nekospeak-phonon-offline/resolve/$REVISION/enrollment/$NAME",
                        )
                        .openConnection() as HttpsURLConnection
                try {
                    conn.connectTimeout = 20000
                    conn.readTimeout = 30000
                    require(conn.responseCode == 200) {
                        "Encoder download failed (HTTP ${conn.responseCode})."
                    }
                    val md = MessageDigest.getInstance("SHA-256")
                    var size = 0L
                    var published = 0L
                    conn.inputStream.use { input ->
                        temp.outputStream().use { out ->
                            val buffer = ByteArray(65536)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val n = input.read(buffer)
                                if (n < 0) break
                                size += n
                                require(size <= BYTES) { "Unexpected encoder length." }
                                md.update(buffer, 0, n)
                                out.write(buffer, 0, n)
                                if (size - published >= 524288) {
                                    onProgress(size, BYTES)
                                    published = size
                                }
                            }
                            out.fd.sync()
                        }
                    }
                    require(
                        size == BYTES &&
                            md.digest().joinToString("") { "%02x".format(it) } == SHA256,
                    ) {
                        "Incomplete or invalid encoder download; please retry."
                    }
                    currentCoroutineContext().ensureActive()
                    android.system.Os.rename(temp.absolutePath, dest.absolutePath)
                    onProgress(size, BYTES)
                } finally {
                    conn.disconnect()
                    temp.delete()
                }
            }
        }
}

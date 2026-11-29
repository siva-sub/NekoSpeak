package com.nekospeak.tts.data

import kotlinx.coroutines.CancellationException
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlinx.coroutines.runBlocking
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/** Exercises the production transport with a test-owned, loopback-only HTTP fixture. */
class ModelRepositoryDownloadTest {
    private data class Response(
        val status: Int = 200,
        val body: ByteArray = byteArrayOf(),
        val location: String? = null,
        val extraHeaders: String = "",
        val sendLength: Boolean = true,
    )

    private lateinit var server: ServerSocket
    private lateinit var worker: Thread
    private lateinit var root: File
    private lateinit var base: String
    private val routes = ConcurrentHashMap<String, (Map<String, String>) -> Response>()
    private val body = "{\"model\":\"valid-small-config\"}".toByteArray()

    @Before fun setup() {
        root = Files.createTempDirectory("model-download-test").toFile()
        server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        base = "http://127.0.0.1:${server.localPort}"
        routes["/payload"] = { Response(body = body) }
        worker =
            thread(name = "model-download-http-test", isDaemon = true) {
                try {
                    while (!server.isClosed) {
                        server.accept().use { socket ->
                            socket.soTimeout = 5000
                            val reader = socket.getInputStream().bufferedReader()
                            val path = reader.readLine().split(' ')[1]
                            val requestHeaders = mutableMapOf<String, String>()
                            while (true) {
                                val line = reader.readLine()
                                if (line.isNullOrEmpty()) break
                                requestHeaders[line.substringBefore(':').lowercase()] = line.substringAfter(':').trim()
                            }
                            val response = routes[path]?.invoke(requestHeaders) ?: Response(404)
                            val headers =
                                buildString {
                                    append("HTTP/1.1 ${response.status} Test\r\nConnection: close\r\n")
                                    if (response.sendLength) append("Content-Length: ${response.body.size}\r\n")
                                    response.location?.let { append("Location: $it\r\n") }
                                    append(response.extraHeaders)
                                    append("\r\n")
                                }
                            socket.getOutputStream().apply {
                                write(headers.toByteArray())
                                write(response.body)
                                flush()
                            }
                        }
                    }
                } catch (error: SocketException) {
                    if (!server.isClosed) throw error
                }
            }
    }

    @After fun cleanup() {
        server.close()
        worker.join(6000)
        root.deleteRecursively()
        assertFalse("HTTP fixture worker must terminate", worker.isAlive)
    }

    private fun download(
        path: String,
        target: File,
        progress: (Float) -> Unit = {},
    ) {
        runBlocking {
            ModelRepository.downloadFile(base + path, target) { _, bytes, total ->
                progress(total?.let { bytes.toFloat() / it } ?: 0f)
            }
        }
    }

    @Test fun unknownLengthReportsRealBytesAndRetryAttempt() {
        val requests = AtomicInteger()
        routes["/unknown"] = {
            if (requests.incrementAndGet() == 1) Response(503) else Response(body = body, sendLength = false)
        }
        val updates = mutableListOf<Triple<Int, Long, Long?>>()
        runBlocking {
            ModelRepository.downloadFile(base + "/unknown", File(root, "config.json")) { attempt, bytes, total ->
                updates.add(Triple(attempt, bytes, total))
            }
        }
        assertEquals(2, requests.get())
        assertEquals(Triple(2, body.size.toLong(), null), updates.last())
    }

    @Test fun followsHuggingFaceStyleRelativeRedirectAndKeepsSmallSidecar() {
        routes["/relative"] = { Response(307, location = "/payload") }
        val target = File(root, "config.json")
        download("/relative", target)
        assertTrue("Relative redirect must reach the payload", target.isFile)
        assertArrayEquals(body, target.readBytes())
    }

    @Test fun doesNotPublishTheDestinationWhileTransferIsInProgress() {
        val target = File(root, "config.json")
        var exposedEarly = false
        download("/payload", target) { exposedEarly = exposedEarly || target.exists() }
        assertFalse("Partial bytes must not look installed", exposedEarly)
        assertArrayEquals(body, target.readBytes())
    }

    @Test fun resumesOnlyAtTheConfirmedRangeOffset() {
        val range = AtomicReference<String>()
        val target = File(root, "config.json")
        File(target.path + ".part").writeBytes(body.take(4).toByteArray())
        routes["/resume"] = { headers ->
            range.set(headers["range"])
            Response(206, body.drop(4).toByteArray(), extraHeaders = "Content-Range: bytes 4-${body.size - 1}/${body.size}\r\n")
        }
        download("/resume", target)
        assertEquals("bytes=4-", range.get())
        assertArrayEquals(body, target.readBytes())
        assertFalse(File(target.path + ".part").exists())
    }

    @Test fun droppedResponseResumesFromPersistedBytesOnTheNextAttempt() {
        val target = File(root, "config.json")
        val requests = AtomicInteger()
        val secondRange = AtomicReference<String>()
        routes["/drop"] = { headers ->
            if (requests.incrementAndGet() == 1) {
                Response(body = body.copyOf(5), sendLength = false, extraHeaders = "Content-Length: ${body.size}\r\n")
            } else {
                secondRange.set(headers["range"])
                Response(206, body.copyOfRange(5, body.size), extraHeaders = "Content-Range: bytes 5-${body.lastIndex}/${body.size}\r\n")
            }
        }
        val attempts = mutableSetOf<Int>()
        runBlocking {
            ModelRepository.downloadFile(base + "/drop", target) { attempt, _, _ ->
                assertFalse("Destination is not visible mid-transfer", target.exists())
                attempts += attempt
            }
        }
        assertEquals(setOf(1, 2), attempts)
        assertEquals("bytes=5-", secondRange.get())
        assertArrayEquals(body, target.readBytes())
    }

    @Test fun serverIgnoringRangeRestartsWithoutAppending() {
        val target = File(root, "config.json")
        File(target.path + ".part").writeText("discard this prefix")
        download("/payload", target)
        assertArrayEquals(body, target.readBytes())
    }

    @Test fun incorrectContentRangeCannotPublishCorruptData() {
        val target = File(root, "config.json")
        val partial = File(target.path + ".part")
        partial.writeText("abcd")
        routes["/bad-range"] = {
            Response(206, body, extraHeaders = "Content-Range: bytes 0-${body.size - 1}/${body.size}\r\n")
        }
        assertTrue(runCatching { download("/bad-range", target) }.isFailure)
        assertFalse(target.exists())
        assertEquals("abcd", partial.readText())
    }

    @Test fun cancellationIsNotRetriedAndLeavesOnlyPartialBytes() {
        val requests = AtomicInteger()
        routes["/cancel"] = {
            requests.incrementAndGet()
            Response(body = body)
        }
        val target = File(root, "config.json")
        val error =
            runCatching {
                download("/cancel", target) { if (it > 0f) throw CancellationException("cancel test") }
            }.exceptionOrNull()
        assertTrue(error is CancellationException)
        assertEquals(1, requests.get())
        assertFalse(target.exists())
        assertArrayEquals(body, File(target.path + ".part").readBytes())
    }

    @Test fun installationAcceptsSmallJsonButRejectsEmptyAndPartialFiles() {
        val config = File(root, "config.json")
        config.writeBytes(body)
        assertTrue(ModelRepository.isValidModelFile(config))
        config.writeText("not JSON")
        assertFalse(ModelRepository.isValidModelFile(config))
        config.writeText("")
        assertFalse(ModelRepository.isValidModelFile(config))
        val partial = File(root, "model.onnx.part")
        partial.writeBytes(ByteArray(2048))
        assertFalse(ModelRepository.isValidModelFile(partial))
    }

    @Test fun rangeRejectionUsesTheFiniteRetryBudget() {
        val requests = AtomicInteger()
        routes["/range-rejected"] = {
            if (requests.incrementAndGet() <= 3) Response(416) else Response(body = body)
        }
        val target = File(root, "config.json")
        runCatching { download("/range-rejected", target) }
        assertEquals("416 must not recursively bypass retry limits", 3, requests.get())
        assertFalse(target.exists())
    }
}

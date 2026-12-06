package com.nekospeak.tts.engine

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.util.Log
import java.io.File

object OnnxRuntimeManager : OnnxSessions {
    private const val TAG = "OnnxRuntimeManager"

    private val lock = Any()

    private val envBacking: OrtEnvironment by lazy {
        Log.d(TAG, "Creating OrtEnvironment")
        OrtEnvironment.getEnvironment()
    }

    // These are live resources, not disposable cached values. Pocket needs five
    // graphs and MOSS needs six simultaneously; LRU eviction closed their encoders
    // while the engines still held them. Owners explicitly release their keys.
    private val sessionCache = LinkedHashMap<String, CachedSession>()

    private data class CachedSession(
        val session: OrtSession,
        val modelPath: String,
        val threadCount: Int,
    ) {
        fun close() {
            try {
                session.close()
            } catch (e: Exception) {
                Log.w(TAG, "Error closing session", e)
            }
        }
    }

    override fun getEnvironment(): OrtEnvironment = synchronized(lock) { envBacking }

    fun createSessionOptions(threadCount: Int = 4): OrtSession.SessionOptions = OrtModelLoader.createSessionOptions(threadCount)

    override fun getOrCreateSession(
        key: String,
        modelFile: File,
        threadCount: Int,
    ): OrtSession =
        synchronized(lock) {
            val absolutePath = modelFile.absolutePath

            val existing = sessionCache[key]
            if (existing != null && existing.modelPath == absolutePath && existing.threadCount == threadCount) {
                Log.d(TAG, "Reusing cached session: key=$key path=$absolutePath")
                return existing.session
            }

            if (existing != null) {
                Log.d(TAG, "Invalidating stale session: key=$key (path or threadCount changed)")
                existing.close()
                sessionCache.remove(key)
            }

            Log.d(TAG, "Creating new session: key=$key path=$absolutePath threads=$threadCount")
            val session =
                createSessionOptions(threadCount).use { options ->
                    OrtModelLoader.loadModel(envBacking, modelFile, options)
                }

            sessionCache[key] =
                CachedSession(
                    session = session,
                    modelPath = absolutePath,
                    threadCount = threadCount,
                )

            return session
        }

    private data class FileVersion(val path: String, val size: Long, val modified: Long, val threads: Int)
    private class Shared(val session: OrtSession, var owners: Int = 0)
    private val leased = mutableMapOf<FileVersion, Shared>()

    /** Same file/revision/options can share a graph, but each reader closes only its own lease. */
    override fun acquire(modelFile: File, threadCount: Int): SessionLease = synchronized(lock) {
        val key = FileVersion(modelFile.absolutePath, modelFile.length(), modelFile.lastModified(), threadCount)
        val shared = leased.getOrPut(key) {
            Shared(createSessionOptions(threadCount).use { OrtModelLoader.loadModel(envBacking, modelFile, it) })
        }
        shared.owners++
        object : SessionLease {
            override val session = shared.session
            private var closed = false
            override fun close() {
                synchronized(lock) {
                    if (closed) return
                    closed = true
                    if (--shared.owners == 0) {
                        leased.remove(key)
                        shared.session.close()
                    }
                }
            }
        }
    }

    override fun getSession(key: String): OrtSession? =
        synchronized(lock) {
            sessionCache[key]?.session
        }

    override fun releaseSession(key: String) {
        synchronized(lock) {
            sessionCache.remove(key)?.close()
            Log.d(TAG, "Released session: key=$key")
        }
    }

    fun releaseAll() =
        synchronized(lock) {
            Log.d(TAG, "Releasing all sessions (${sessionCache.size})")
            sessionCache.values.forEach { it.close() }
            sessionCache.clear()
        }

    fun cachedSessionCount(): Int = synchronized(lock) { sessionCache.size + leased.size }

    fun isSessionCached(key: String): Boolean = synchronized(lock) { sessionCache.containsKey(key) }
}

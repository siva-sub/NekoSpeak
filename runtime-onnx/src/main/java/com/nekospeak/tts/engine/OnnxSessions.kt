package com.nekospeak.tts.engine

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File

interface SessionLease : AutoCloseable {
    val session: OrtSession
}

/** Per-model session access. Global shutdown, counts and trim policy are deliberately not engine operations. */
interface OnnxSessions {
    fun getEnvironment(): OrtEnvironment
    fun getOrCreateSession(key: String, modelFile: File, threadCount: Int = 4): OrtSession
    fun acquire(modelFile: File, threadCount: Int): SessionLease
    fun getSession(key: String): OrtSession?
    fun releaseSession(key: String)
}

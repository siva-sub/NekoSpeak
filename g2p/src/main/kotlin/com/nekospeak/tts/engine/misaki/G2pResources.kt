package com.nekospeak.tts.engine.misaki

import java.io.File
import java.io.InputStream

/** Frontends read bundled dictionaries and, when supported, installed overrides. */
interface G2pResources {
    val filesDir: File
    fun open(path: String): InputStream
    fun log(level: String, tag: String, message: String, cause: Throwable? = null) {}
}

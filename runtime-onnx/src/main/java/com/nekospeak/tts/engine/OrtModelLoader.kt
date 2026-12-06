package com.nekospeak.tts.engine

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.util.Log
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/** Use ORT’s direct-buffer entry point in a 32-bit ARM process; native ARMv7 device validation is still required. */
object OrtModelLoader {
    private const val TAG = "OrtModelLoader"


    /**
     * Check if running on 32-bit ARM architecture.
     * 32-bit ARM has memory alignment requirements that can cause SIGBUS
     * with mmap'd INT8 models.
     */
    fun is32BitArm(): Boolean {
        if(android.os.Process.is64Bit())return false
        val abi = android.os.Build.SUPPORTED_32_BIT_ABIS.firstOrNull() ?: ""
        return abi == "armeabi-v7a" || abi == "armeabi"
    }

    /**
     * Create session options appropriate for the current architecture.
     *
     * On 32-bit ARM:
     *   - Disables memory pattern optimization (prevents ORT from using mmap)
     *   - Uses ALL_OPT optimization level for compute graph optimization
     *
     * On 64-bit:
     *   - Enables memory pattern optimization for faster repeated inference
     *   - Uses ALL_OPT optimization level
     */
    fun createSessionOptions(threadCount: Int = 4): OrtSession.SessionOptions {
        return OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(threadCount)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)

            if (is32BitArm()) {
                // Disable memory pattern optimization on 32-bit ARM.
                // This prevents ONNX Runtime from creating memory-mapped buffers
                // that can trigger SIGBUS on unaligned INT8 tensor data.
                setMemoryPatternOptimization(false)
                Log.d(TAG, "32-bit ARM: Memory pattern optimization disabled")
            } else {
                // Safe on 64-bit architectures where alignment is not enforced by hardware
                setMemoryPatternOptimization(true)
            }
        }
    }

    /**
     * Load an ONNX model with architecture-appropriate safety measures.
     *
     * On 32-bit ARM:
     *   - Reads the model into a page-aligned ByteBuffer to ensure proper alignment
     *   - This avoids discarding the alignment in a second Java array copy
     *
     * On 64-bit:
     *   - Uses efficient file-path loading (ORT uses mmap internally, which is safe)
     *
     * @param env The ONNX Runtime environment
     * @param modelFile The model file to load
     * @param options Session options (should be created via createSessionOptions for proper 32-bit config)
     * @return An initialized OrtSession
     */
    fun loadModel(
        env: OrtEnvironment,
        modelFile: File,
        options: OrtSession.SessionOptions
    ): OrtSession {
        val sizeInMB = modelFile.length() / 1024 / 1024
        Log.d(TAG, "Loading model: ${modelFile.absolutePath} (${sizeInMB}MB)")

        return if (is32BitArm()) {
            Log.d(TAG, "32-bit ARM: Using page-aligned ByteBuffer loading (SIGBUS prevention)")
            loadAligned(env, modelFile, options)
        } else {
            Log.d(TAG, "64-bit: Using efficient file-path loading")
            env.createSession(modelFile.absolutePath, options)
        }
    }

    // A read-only mapping at offset zero is page-aligned by the OS and can be passed
    // directly to ORT 1.27. No extra full-size direct allocation or Java heap copy.
    private fun loadAligned(env:OrtEnvironment, modelFile:File, options:OrtSession.SessionOptions):OrtSession =
        RandomAccessFile(modelFile,"r").use { file ->
            val channel=file.channel;require(channel.size() in 1..Int.MAX_VALUE.toLong()){ "Graph exceeds 32-bit buffer limit" }
            val graph=channel.map(FileChannel.MapMode.READ_ONLY,0L,channel.size())
            env.createSession(graph,options)
        }
}
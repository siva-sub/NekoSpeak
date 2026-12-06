package com.nekospeak.tts.engine.litert

import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.TensorBuffer
import java.io.Closeable
import java.io.File

/** CPU float-graph resource owner. Callers serialize run/close; no hidden jobs. */
internal class LiteRtFloatGraph private constructor(
    private val model: CompiledModel,
    private val inputs: List<TensorBuffer>,
    private val outputs: List<TensorBuffer>,
) : Closeable {
    private var closed = false

    fun run(vararg values: FloatArray): List<FloatArray> {
        check(!closed) { "Graph is closed" }
        require(values.size == inputs.size) { "Expected ${inputs.size} inputs, got ${values.size}" }
        values.forEachIndexed { index, value -> inputs[index].writeFloat(value) }
        model.run(inputs, outputs)
        // Readback is part of inference, including when measuring a future GPU path.
        return outputs.map { it.readFloat() }
    }

    override fun close() {
        if (closed) return
        closed = true
        var failure: Throwable? = null
        for (resource in (listOf(model) + inputs + outputs).asReversed()) {
            try {
                resource.close()
            } catch (error: Throwable) {
                if (failure == null) failure = error else failure.addSuppressed(error)
            }
        }
        failure?.let { throw it }
    }

    companion object {
        fun open(file: File): LiteRtFloatGraph {
            require(file.isFile && file.length() > 0) { "Missing model: $file" }
            val options = CompiledModel.Options(Accelerator.CPU)
            options.cpuOptions = CompiledModel.CpuOptions(4, null, null)
            val model = CompiledModel.create(file.absolutePath, options, null)
            var inputs: List<TensorBuffer> = emptyList()
            try {
                inputs = model.createInputBuffers()
                return LiteRtFloatGraph(model, inputs, model.createOutputBuffers())
            } catch (failure: Throwable) {
                for (resource in (listOf(model) + inputs).asReversed()) {
                    try {
                        resource.close()
                    } catch (closeFailure: Throwable) {
                        failure.addSuppressed(closeFailure)
                    }
                }
                throw failure
            }
        }
    }
}

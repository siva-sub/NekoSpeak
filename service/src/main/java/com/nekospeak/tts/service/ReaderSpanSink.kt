package com.nekospeak.tts.service

import com.nekospeak.tts.engine.TtsAudioSink

/** Adapt one engine span to a single utterance clock and original Android character offsets. */
internal class ReaderSpanSink(
    private val output: TtsAudioSink,
    private val sourceRate: Int,
    private val offset: Int,
) : TtsAudioSink {
    var frames = 0L
        private set

    private var inputFrames = 0L
    private var previous = 0f

    override fun getSampleRate() = sourceRate

    override fun isCancelled() = output.isCancelled()

    override fun reportRange(charStart: Int, charEnd: Int) =
        output.reportRange(offset + charStart, offset + charEnd)

    override fun onAudioAvailable(samples: FloatArray): Boolean {
        if (samples.isEmpty()) return !isCancelled()
        val dest = output.getSampleRate()
        if (dest == sourceRate) {
            frames += samples.size
            return output.onAudioAvailable(samples)
        }
        val end = inputFrames + samples.size
        val n = ((end - 1) * dest / sourceRate + 1 - frames).toInt()
        val converted =
            FloatArray(n) { i ->
                val time = (frames + i) * sourceRate
                val index = (time / dest - inputFrames).toInt()
                val fraction = (time % dest).toFloat() / dest
                val a = if (index < 0) previous else samples[index]
                val b = samples[(index + 1).coerceIn(samples.indices)]
                a + (b - a) * fraction
            }
        previous = samples.last()
        inputFrames = end
        frames += n
        return output.onAudioAvailable(converted)
    }
}

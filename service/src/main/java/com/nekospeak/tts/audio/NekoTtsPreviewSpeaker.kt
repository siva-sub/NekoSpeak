package com.nekospeak.tts.audio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.nekospeak.tts.data.PrefsManager

/**
 * Plays in-app voice previews on the user-selected audio stream.
 *
 * Adapted from sriharshaguthikonda/NekoSpeak. Wraps [TextToSpeech.speak] with:
 *  - stream selection from [PrefsManager.audioStream]
 *  - optional loudspeaker routing for the CALL stream
 *  - guaranteed route cleanup on completion / error / stop
 */
object NekoTtsPreviewSpeaker {
    private val routes = PreviewRoute()

    fun dispose(client: TextToSpeech) = routes.dispose(client)

    fun speak(
        context: Context,
        prefs: PrefsManager,
        tts: TextToSpeech?,
        text: String,
        voiceId: String,
        modelId:String?=null,
        onFinished: (Boolean) -> Unit = {},
    ): Int {
        if (tts == null || text.isBlank()) return TextToSpeech.ERROR

        val audioStream = NekoAudioStream.fromPref(prefs.audioStream)
        val id = routes.begin(tts) {
            val token = NekoAudioRouting.applyPreferredSpeaker(context, audioStream, prefs.preferSpeakerForCallStream)
            return@begin { NekoAudioRouting.clearPreferredSpeaker(context, token) }
        }

        tts.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onDone(utteranceId: String?) {
                    if (utteranceId == id && routes.finish(tts, id)) onFinished(true)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    if (utteranceId == id && routes.finish(tts, id)) onFinished(false)
                }

                override fun onError(
                    utteranceId: String?,
                    errorCode: Int,
                ) {
                    if (utteranceId == id && routes.finish(tts, id)) onFinished(false)
                }

                override fun onStop(
                    utteranceId: String?,
                    interrupted: Boolean,
                ) {
                    if (utteranceId == id) routes.finish(tts, id)
                }
            },
        )

        val params =
            Bundle().apply {
                // Engine-specific params must be namespaced. Android's current
                // default Voice must not override the card the user previewed.
                putString("${context.packageName}.previewVoice", voiceId)
                if(modelId!=null)putString("${context.packageName}.modelId",modelId)
                audioStream.applyTo(this)
            }

        tts.setSpeechRate(prefs.speechSpeed)
        val result =
            tts.speak(
                text,
                TextToSpeech.QUEUE_FLUSH,
                params,
                id,
            )

        if (result == TextToSpeech.ERROR) {
            routes.finish(tts, id)
        }

        return result
    }
}

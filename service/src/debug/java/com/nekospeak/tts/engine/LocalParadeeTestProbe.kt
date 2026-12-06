package com.nekospeak.tts.engine

import android.content.Context

// Never include this test-only path around public registration in release variants.
fun localParadeeForTest(context: Context, modelId: String): TtsEngine =
    EngineFactory.createEngine(context, modelId)

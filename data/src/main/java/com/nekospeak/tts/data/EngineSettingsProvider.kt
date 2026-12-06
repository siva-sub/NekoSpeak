package com.nekospeak.tts.data

import android.content.Context

/** Defaults for Android callers; tests and engine factories may inject any [EngineSettings]. */
fun engineSettings(context: Context): EngineSettings = PrefsManager.forApp(context)

package com.nekospeak.tts.data

/** Live engine settings. Read init-only values during initialization and tunables at request time. */
interface EngineSettings {
    val cpuThreads: Int
    val currentModel: String
    var currentVoice: String
    val kokoroGenerationMode: String
    val streamTokenSize: Int
    val vietnameseDialect: String
    val pocketLsdSteps: Int
    val pocketFramesAfterEos: Int
    val pocketTemperature: Float
    val pocketDecodingMode: String
    val pocketDecodeChunkSize: Int
    val supertonicSteps: Int
}

/** A one-shot reader override must not resolve files from or repair the saved voice/model. */
fun EngineSettings.forRequest(model: String): EngineSettings = object : EngineSettings by this {
    override val currentModel = model
    override var currentVoice = this@forRequest.currentVoice
}

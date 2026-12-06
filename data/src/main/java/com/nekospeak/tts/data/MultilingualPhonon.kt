package com.nekospeak.tts.data

object MultilingualPhonon {
    private const val base =
        "https://huggingface.co/sivasub987/nekospeak-phonon-offline/resolve/a1340bcc7c2b4fa7cd5c59f5f6dfe5c89630299b/multilingual/"
    val fingerprints =
        mapOf(
            "phonon_multi/assets/chat_template.jinja" to
                (1513L to "7dbe65d426b02c082cdbb61e7db1d58a7a1f6152328dc929d971e3ce3ad932cc"),
            "phonon_multi/assets/config.json" to
                (4674L to "e312ab694d5ec1f79ccea520a2eeec989969ce07e9b4189ae7e9ad8e035ef82e"),
            "phonon_multi/assets/default-voice.safetensors" to
                (256136L to "dc537478eaadc1a5257fcda2e3501ab81e14c111a5d95a5838f350db2afd0f1a"),
            "phonon_multi/assets/generation_config.json" to
                (220L to "ffb086e8f531b10a43bfd17a56069f90b649171a55aae98b5e9a28c8411cffc0"),
            "phonon_multi/assets/processor_config.json" to
                (747L to "1ba08d75f0aba95fb494e8264e65e6b3e6b0b50981e1d49f183cb70eed58cfee"),
            "phonon_multi/assets/tokenizer.json" to
                (277749L to "a5e8c6060bf927ed367314f21355148fdf4acff6fadb94e49c86bc7182449433"),
            "phonon_multi/assets/tokenizer.model" to
                (65303L to "6ff32b815a8325c2989b1b140794cb18ec4ffabda8fc80df955fa336cd58b162"),
            "phonon_multi/assets/tokenizer_config.json" to
                (575L to "17d12cf8dee2891506648bb1d5657e26fb165263686d0e2ef311513488d6446f"),
            "phonon_multi/models/fp32/codec_decoder.onnx" to
                (41391396L to "87fe044ced8bd4dabcd173416a01d254f752186be6e629fa1913d56531788a9f"),
            "phonon_multi/models/fp32/core.onnx" to
                (123043825L to "5a7383d3ffdfc3e7c55114a106663fc5e5c1026a478f106d3c1ae45900d71b37"),
            "phonon_multi/models/fp32/flow.onnx" to
                (38045439L to "bbfdf22a25bfc85d17ee4b2d27b60e0f6e992d2ee0c1434213e3c66496410751"),
        )
    val model =
        ModelInfo(
            PhononLibrary.MULTI,
            "Phonon 40M · Multilingual ONNX",
            "203.1 MB FP32 · English, French, German, Portuguese and Spanish · 24 kHz. Gradium Phonon, unmodified melser ONNX conversion. By downloading you agree to CC BY-NC 4.0 (attribution required; noncommercial use only).",
            fingerprints.keys.map {
                ModelFile(it, base + it.removePrefix("phonon_multi/"), it.substringAfterLast('/'))
            },
            version = "9375004",
        )
}

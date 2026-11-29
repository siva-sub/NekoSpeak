package com.nekospeak.tts.data

/** Pin both the transfer bytes and uncompressed lengths of the publisher’s gzip exports. */
object MithiCatalog {
    data class Part(
        val upstream: String,
        val size: Int,
        val expanded: Int,
        val sha: String,
        val download: String? = null,
    ) {
        val name
            get() = upstream.substringAfterLast('/')
    }

    private data class Pack(val info: ModelInfo, val parts: List<Part>)

    private fun pack(variant: String, repo: String, rev: String, parts: List<Part>): Pack {
        val id = "mithi_$variant"
        val title =
            when (variant) {
                "tiny" -> "Tiny"
                "edge" -> "v1 Edge"
                else -> "v2 Flash"
            }
        return Pack(
            ModelInfo(
                id,
                "Mithi $title",
                "Oomni · Apache 2.0 · Hindi, English, Bengali, Gujarati, Kannada, Malayalam, Marathi, Odia, Punjabi, Tamil, Telugu · 24 kHz. Native-script experimental reader; CPU. ${if(variant=="flash") "Community FP32 ONNX by AXEUS6354 with original Oomni conditioning." else "Oomni mobile ONNX."} ${(parts.sumOf { it.size } / 1e6).toInt()} MB download.",
                parts.map {
                    ModelFile(
                        "$id/${it.name}",
                        it.download
                            ?: "https://huggingface.co/Oomni/$repo/resolve/$rev/${it.upstream}",
                        it.name,
                    )
                },
            ),
            parts,
        )
    }

    private val packs =
        listOf(
            pack(
                "flash",
                "mithi-v2-flash",
                "1fc0dd68496a2483508ec764d310146c41ff90be",
                listOf(
                    Part(
                        "config.json",
                        3812,
                        3812,
                        "d8fb1c38620ae5c334149fe62f82e39525ac3fbb7155d63fe6ff34a55f775f95",
                        "https://huggingface.co/Oomni/mithi-v2-flash/resolve/1fc0dd68496a2483508ec764d310146c41ff90be/config.json",
                    ),
                    Part(
                        "voices.safetensors",
                        2611992,
                        2611992,
                        "8d0fac38a44762260e2177c188328659fc06c549bd3ff1064ea978d050c6c37f",
                        "https://huggingface.co/Oomni/mithi-v2-flash/resolve/1fc0dd68496a2483508ec764d310146c41ff90be/voices.safetensors",
                    ),
                    Part(
                        "writer.safetensors",
                        37711456,
                        37711456,
                        "b64ad7c92e8bfe66797f519ad508532a6a314edb51e2c1cc08003d84ea486562",
                        "https://huggingface.co/Oomni/mithi-v2-flash/resolve/1fc0dd68496a2483508ec764d310146c41ff90be/writer.safetensors",
                    ),
                    Part(
                        "indic_encoder/spiece.model",
                        5646064,
                        5646064,
                        "3a1173c2b6e144a02c001e289a05b5dbefddf247c50d4dcf42633158b2968fcb",
                        "https://huggingface.co/Oomni/mithi-v2-flash/resolve/1fc0dd68496a2483508ec764d310146c41ff90be/indic_encoder/spiece.model",
                    ),
                    Part(
                        "indic_encoder/old2new.npy",
                        1600128,
                        1600128,
                        "5aafbba764e27ff63fad04dbb5a297cc00fb01cb63b29a0efcd4a532a8d3aa54",
                        "https://huggingface.co/Oomni/mithi-v2-flash/resolve/1fc0dd68496a2483508ec764d310146c41ff90be/indic_encoder/old2new.npy",
                    ),
                    Part(
                        "onnx/indic_encoder.onnx",
                        1524532,
                        1524532,
                        "1069538f46bc017984780a8442738785689b6efab7694d47196e65e38d9460de",
                        "https://huggingface.co/AXEUS6354/mithi-v2-flash-onnx/resolve/29c78433de07369d6da987fad0a60d645eb4aa0f/onnx/indic_encoder.onnx",
                    ),
                    Part(
                        "onnx/indic_encoder.onnx.data",
                        82897408,
                        82897408,
                        "4c54d17264e0bb24e94c453ac0956d19aa1e026f3b7be0087f8c1c18aa17bb76",
                        "https://huggingface.co/AXEUS6354/mithi-v2-flash-onnx/resolve/29c78433de07369d6da987fad0a60d645eb4aa0f/onnx/indic_encoder.onnx.data",
                    ),
                    Part(
                        "onnx/kokoro_decode.onnx",
                        2060945,
                        2060945,
                        "016e6ccee9766295ef04319baa8357b36290721c630692b7fd3066483514ef01",
                        "https://huggingface.co/AXEUS6354/mithi-v2-flash-onnx/resolve/29c78433de07369d6da987fad0a60d645eb4aa0f/onnx/kokoro_decode.onnx",
                    ),
                    Part(
                        "onnx/kokoro_decode.onnx.data",
                        213289600,
                        213289600,
                        "c60208ede47b6543ed5823999463db04cadc60932ba75d625c11d2e41e8c4e06",
                        "https://huggingface.co/AXEUS6354/mithi-v2-flash-onnx/resolve/29c78433de07369d6da987fad0a60d645eb4aa0f/onnx/kokoro_decode.onnx.data",
                    ),
                    Part(
                        "onnx/kokoro_text.onnx",
                        86872,
                        86872,
                        "0a754e0a96dafef68e02257ca326229383905bd2d454634b1efd3745e6c9684a",
                        "https://huggingface.co/AXEUS6354/mithi-v2-flash-onnx/resolve/29c78433de07369d6da987fad0a60d645eb4aa0f/onnx/kokoro_text.onnx",
                    ),
                    Part(
                        "onnx/kokoro_text.onnx.data",
                        22427648,
                        22427648,
                        "832f6273c434d51dc1c689a934b9747c35505c25e5cca5576180a7fdbe8ddbb3",
                        "https://huggingface.co/AXEUS6354/mithi-v2-flash-onnx/resolve/29c78433de07369d6da987fad0a60d645eb4aa0f/onnx/kokoro_text.onnx.data",
                    ),
                    Part(
                        "onnx/writer_read.onnx",
                        345467,
                        345467,
                        "a0bf575796a0c0fb8301857691eca1c974fa121e8c5bb83e838b9f89d7d00f63",
                        "https://huggingface.co/AXEUS6354/mithi-v2-flash-onnx/resolve/29c78433de07369d6da987fad0a60d645eb4aa0f/onnx/writer_read.onnx",
                    ),
                    Part(
                        "onnx/writer_read.onnx.data",
                        29896704,
                        29896704,
                        "98125bbdcea786164cdcea30229e9c31cc748a0ae44fbed69cee0ad59c0c05c5",
                        "https://huggingface.co/AXEUS6354/mithi-v2-flash-onnx/resolve/29c78433de07369d6da987fad0a60d645eb4aa0f/onnx/writer_read.onnx.data",
                    ),
                    Part(
                        "onnx/writer_step.onnx",
                        673400,
                        673400,
                        "6c0df79d308be3e51c9f8e66d51ecd08bd7108477bf4ac078b8de9ebda9c4f32",
                        "https://huggingface.co/AXEUS6354/mithi-v2-flash-onnx/resolve/29c78433de07369d6da987fad0a60d645eb4aa0f/onnx/writer_step.onnx",
                    ),
                    Part(
                        "onnx/writer_step.onnx.data",
                        39275520,
                        39275520,
                        "611ccd12f9adbb7a57d93e11950506a960b6c2258c35b44b1ea6a7ef606367ee",
                        "https://huggingface.co/AXEUS6354/mithi-v2-flash-onnx/resolve/29c78433de07369d6da987fad0a60d645eb4aa0f/onnx/writer_step.onnx.data",
                    ),
                ),
            ),
            pack(
                "tiny",
                "mithi-tiny",
                "7015ece3e202cac76dfb12e1c73bf8225570666a",
                listOf(
                    Part(
                        "config.json",
                        3775,
                        3775,
                        "289b6b49595d7620f3666b2b827fd627997ac4c0349cd32c6c2741bafee40b38",
                    ),
                    Part(
                        "onnx/decoder.onnx.gz",
                        6915215,
                        11111589,
                        "79c4778baf7ba5fe7eb6e866302b7bd8ee40293e64d2816fa10ff107b3ae8d12",
                    ),
                    Part(
                        "onnx/depth.bin.gz",
                        615166,
                        661124,
                        "1b0ed26b1077b841014246949f5aeae2b26cb72facf6a67f563585ca4e64b84b",
                    ),
                    Part(
                        "onnx/depth.json",
                        8596,
                        8596,
                        "b3bdd65a8544a6abb143df1013857df71dcaa89c0767620c591dbd8c6d22f337",
                    ),
                    Part(
                        "onnx/mithi.json",
                        5118,
                        5118,
                        "7d488d209a04528f19cd3e3d1dc410dcee12b87e8b9f37195415213c55836a59",
                    ),
                    Part(
                        "onnx/reader.onnx.gz",
                        934318,
                        1029260,
                        "bc7ecf52d343fb3a1fcc484c0124fd8de9cc4d49e44becf3c8d54c5b61680a17",
                    ),
                    Part(
                        "onnx/voices.json",
                        5373,
                        5373,
                        "5c7e1b11c6df8a28ef07040177d9213c16a2a46e2e5f4783c2175e54e7fc7090",
                    ),
                    Part(
                        "onnx/word_encoder.onnx.gz",
                        494120,
                        940844,
                        "04ef0bb28cf4b7167e6df0d52285636ce296df4934de245b86c69bf3beb7cd64",
                    ),
                    Part(
                        "onnx/writer_kv.onnx.gz",
                        1168452,
                        1289148,
                        "df96fd864b7fb721538f5caf4d01c783e6d8e67e0ac2f120b0fc4af496b86229",
                    ),
                    Part(
                        "onnx/writer_mem.onnx.gz",
                        147445,
                        159494,
                        "2e69eb098a6de135f2351459189183961f55d9b2e7fc6994a32972561bfc9767",
                    ),
                ),
            ),
            pack(
                "edge",
                "mithi-v1-edge",
                "7daa03162a35644293950c8db367d9690e9552ee",
                listOf(
                    Part(
                        "config.json",
                        3787,
                        3787,
                        "7454ea366ab9e58a5d671a64f063df28657206199c493fc8c90c5d662ab90dcf",
                    ),
                    Part(
                        "onnx/bert.onnx.gz",
                        10513200,
                        12247666,
                        "163c4b569cfa1c28bcd04a6a1f97a03906292c2f1d7781936b4b9334f7d9f35c",
                    ),
                    Part(
                        "onnx/decoder.onnx.gz",
                        17829547,
                        20046176,
                        "d6639c04b9a9c960d5b8af1158987bf3899d08ab99614b65ec7db81496e8d7b8",
                    ),
                    Part(
                        "onnx/depth.bin.gz",
                        1032156,
                        1120708,
                        "64553d52166a79379f9f09f34f6536277bef0bbe9cf72607f7c699ce92a19a66",
                    ),
                    Part(
                        "onnx/depth.json",
                        8616,
                        8616,
                        "c60daf21acbe9c3ba2f6fa6288d1aa763eaf82354e6dcec79a4a0f21afbee4ca",
                    ),
                    Part(
                        "onnx/mithi.json",
                        832,
                        832,
                        "912c4e690a6c85e68ac2ccc934e282e7162a373ee765707f6618cd39dd76f276",
                    ),
                    Part(
                        "onnx/old2new.npy.gz",
                        247546,
                        1600128,
                        "6f4f5b925eecd742de74571f608ff9a3390c89cae0af30aa378190b04d317855",
                    ),
                    Part(
                        "onnx/reader.onnx.gz",
                        2474726,
                        2731825,
                        "27d8b298d8cf781d1b408bcd92a124819d41b07be5d1b1aed7a730b8a022035a",
                    ),
                    Part(
                        "onnx/spiece.model.gz",
                        2238533,
                        5646064,
                        "9c56eb78e7e3e7a1a6e9158b201538adc01b8805ed8441b1abfe2943daa95081",
                    ),
                    Part(
                        "onnx/voices.json",
                        26751,
                        26751,
                        "9511b76a336483848a0ea1964c8d02610f685805b3b0edf27eac398690812c08",
                    ),
                    Part(
                        "onnx/writer_kv.onnx.gz",
                        2824544,
                        3123826,
                        "224023d18da48907ab1198b827798de31d442da1a8e1d05db78c012a0fe6cb8f",
                    ),
                    Part(
                        "onnx/writer_mem.onnx.gz",
                        384181,
                        414079,
                        "f293561b49c6fac73cdf08e83397fc4d6b00a8a05b1d84104a7dac00f8c5416d",
                    ),
                ),
            ),
        )
    val models = packs.map { it.info }
    val hashes =
        packs
            .flatMap { p ->
                p.parts.map { "${p.info.id}/${it.name}" to (it.size.toLong() to it.sha) }
            }
            .toMap()

    fun files(id: String) = packs.single { it.info.id == id }.parts
}

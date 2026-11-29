---
license: cc-by-nc-4.0
base_model: software-mansion/Reverb-TTS
pipeline_tag: text-to-speech
library_name: audio.cpp
language: [en, de, fr, es, it, pl, pt]
tags: [gguf, tts, text-to-speech, voice-cloning, audio.cpp, reverb]
---

# Reverb-TTS GGUF for audio.cpp

GGUF packages of [software-mansion/Reverb-TTS](https://huggingface.co/software-mansion/Reverb-TTS)
(weights `v1.0.0`) for the `reverb` family of [audio.cpp](https://github.com/0xShug0/audio.cpp):
zero-shot voice-cloning text-to-speech in English, German, French, Spanish, Italian, Polish and
Portuguese, with the 16 upstream preset voices. Each file is self-contained: generator, the Higgs
Audio v2 codec ([eustlb/higgs-audio-v2-tokenizer](https://huggingface.co/eustlb/higgs-audio-v2-tokenizer)
`0e3a9177`), tokenizer, config and preset voices.

**Not affiliated with Software Mansion.** Reverb-TTS is by Software Mansion AI Labs. These files
are a format conversion only; no weights were retrained.

| File | Size | Generator | Codec |
|---|---|---|---|
| `reverb-tts-q8_0.gguf` | 875 MB | Q8_0 | audio.cpp Q8 selection |
| `reverb-tts-f16.gguf` | 1.0 GB | F16 | F16 |

Checksums are in `SHA256SUMS`.

## Use

```sh
audiocpp_cli --task tts --family reverb --model reverb-tts-q8_0.gguf \
  --text "Hello from Reverb." --request-option voice_id=en_male_narrator_1 --out out.wav

audiocpp_cli --task clon --family reverb --model reverb-tts-q8_0.gguf \
  --text "Text to speak." --voice-ref reference.wav \
  --request-option "reference_text=Exact transcript of the reference." --out clone.wav
```

Send spoken-form text: audio.cpp does not include upstream's Verbalis normalizer, so write numbers
and symbols out as words. See the audio.cpp [model guide](https://github.com/0xShug0/audio.cpp/blob/main/docs/models/reverb.md)
for options and validation.

## How these were made

```sh
python tools/gguf/reverb_prepare.py --reverb Reverb-TTS --codec higgs-audio-v2-tokenizer --output Reverb-TTS-package
audiocpp_gguf --family reverb --root Reverb-TTS-package \
  --input weights=Reverb-TTS-package/model.safetensors \
  --input audio_tokenizer_weights=Reverb-TTS-package/audio_tokenizer/model.safetensors \
  --output reverb-tts-<type>.gguf --type <f16|q8_0>
```

## License

The Reverb-TTS weights are licensed [CC BY-NC 4.0](https://creativecommons.org/licenses/by-nc/4.0/)
by Software Mansion: **non-commercial use only**, with attribution. The bundled Higgs Audio v2
tokenizer is under the Boson Higgs Audio 2 Community License. Reverb's own code is Apache-2.0.

Upstream asks that you clone only voices you have the right to use and tell listeners when
speech is synthetic.

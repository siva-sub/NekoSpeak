# NekoSpeak: Mithi, Indic Tiny, Reverb and Phonon

**Historical handset report (1.5.0 candidate).** For current setup and cloning options, see [model settings](../../model-settings.md) and [voice creation](../../model-voice-cloning.md).

## What is installable

| App download | Model source | Transfer / device behavior |
|---|---|---|
| Mithi Tiny | [Oomni, pinned](https://huggingface.co/Oomni/mithi-tiny/tree/7015ece3e202cac76dfb12e1c73bf8225570666a) | 10.30 MB: char word encoder, reader, cached autoregressive writer, 13 depth heads and waveform decoder. Satvik and Charvi. |
| Mithi v1 Edge | [Oomni, pinned](https://huggingface.co/Oomni/mithi-v1-edge/tree/7daa03162a35644293950c8db367d9690e9552ee) | 37.58 MB: IndicBERT unigram word encoder, reader, cached writer, depth heads and decoder. 10 speakers. |
| Mithi v2 Flash | [Oomni](https://huggingface.co/Oomni/mithi-v2-flash/tree/1fc0dd68496a2483508ec764d310146c41ff90be) + [community FP32 conversion](https://huggingface.co/AXEUS6354/mithi-v2-flash-onnx/tree/29c78433de07369d6da987fad0a60d645eb4aa0f) | 440.05 MB. Five ONNX graphs with external data; the original BF16 writer supplies the 13 prosody heads and the original voice table supplies the length-dependent 128-element style. 10 speakers. This is not an official Oomni ONNX export. |
| Indic Tiny TTS | [Sulabh Katiyar collection](https://huggingface.co/collections/sulabhkatiyar/indic-tiny-tts-models) | 12 independent language downloads, about 91 MB each; two voices per language. Text encoder, four-step flow decoder, Vocos + inverse FFT. Model weights CC BY 4.0; Vocos MIT. The two dataset entries in the collection are not voice banks. |
| Reverb-TTS Q8 | [JRufer GGUF](https://huggingface.co/JRufer/Reverb-TTS-GGUF/tree/180f437fe7970f1cb2a5e09bea4c168ee67899e0) from [Software Mansion](https://huggingface.co/software-mansion/Reverb-TTS) | 875,481,472 bytes; self-contained transformer, tokenizer, codec and 16 presets in seven languages. A separate APK-signed [audio.cpp Reverb renderer](https://github.com/JRufer/audio.cpp/tree/bb8c03348d2a01cee1ff0bedc6e51f10a3c658d4) runs offline. ARM64 Android 9+; slow on CPU, not the recommended low-latency reader. Presets only, no cloning UI. |
| Phonon 40M English | [ldenoue mirror](https://huggingface.co/ldenoue/phonon-40m-en/tree/d6bddbc82c1674cc3fdf81f164fd239687f0e54d) | Four files, 75,092,305 bytes; SHA-256 matches the pinned Gradium release. Tap Download; no file picker or token. The card says that tapping Download means agreeing to comply with [CC BY-NC 4.0](https://creativecommons.org/licenses/by-nc/4.0/) (noncommercial use; attribution required). ARM64. |

**Yes, there is a [Reverb ONNX export](https://huggingface.co/melser/Reverb-TTS-onnx/tree/ca95b327a5624f0988511e192510970885430421).** Its four transformer graphs alone are ~1.22 GB; inference also needs the host-side sampler, tokenizer, presets and separate Higgs codec. The app links this export but plays the smaller self-contained Q8 GGUF; it does not claim to run the melser ONNX or the F16 GGUF. The Reverb model is noncommercial; the separate [Boson Higgs agreement](https://huggingface.co/bosonai/higgs-audio-v2-tokenizer/blob/main/LICENSE) includes Meta terms and a 100,000 annual active user threshold. Original notices and codec licenses are included in the APK.

All three Mithi models are Apache-2.0 and advertise the same 11 languages. This Android adaptation uses a native-script eSpeak/Misaki route with ASCII Latin runs sent to English. It is not a full port of the publisher’s Maya normalizer. Prefer native script and spelled-out numbers; mixed-language, names, digits and unusual punctuation are not comprehensively validated. No Python, downloaded code, or network speech service runs on the handset.

## Physical-device listening evidence

OnePlus CPH2663, Android 16, ARM64. A disposable QA variant requested a named language, enumerated installed Android voices, selected the exact voice, and used stock `TextToSpeech.synthesizeToFile`. All 41 recordings are 24 kHz mono PCM. The model downloader was used on the handset for every bank including the Mithi FP32 conversion and Q8 GGUF. Phonon additionally passed a native playback smoke test following its mirror download.

For the 22 non-English Indic Tiny sentences, **10/22** independent transcripts exactly matched the requested text after NFC, punctuation and whitespace normalization. Mithi: **9/12** in four native scripts across the three models. Reverb: **2/2** Spanish/French samples matched. These are clip comparisons, not general accuracy scores. The other five captures are English controls.

Blind recognizers: [IndicConformer language-specific CTC](https://huggingface.co/NiranjanYadavIN/indicconformer-sherpa-onnx/tree/dc0fe4b4f11c4970a76b2935a4191d7da3d128cc) for the Indian languages; [multilingual Whisper small](https://huggingface.co/Systran/faster-whisper-small) for Spanish, French and English. Recognition ran locally, with a language hint/model but no expected sentence, prompt, or translation. An ASR error can be a pronunciation issue, recognition issue or spelling variation; no native-speaker MOS or listening panel was conducted. For example, all three Mithi models yielded Tamil பள்ளிக்கு rather than the requested பள்ளிக்குச். Gujarati and Assamese had more substantial omissions. The ZIP has every WAV, a CSV, and an offline listening index.

| Bank | Language / voice | Requested text | Blind transcript | Seconds |
|---|---|---|---|---:|
| Indic Tiny  | Hindi · female | आज सुबह बच्चे स्कूल गए। | आज सुबह बच्चे स्कूल गय | 2.29 |
| Indic Tiny  | Hindi · male | बगीचे में लाल फूल खिले हैं। | बगीचे में लाल फूल खिले हैं | 2.07 |
| Indic Tiny  | Tamil · female | இன்று காலை குழந்தைகள் பள்ளிக்குச் சென்றார்கள். | காலை குழந்தைகள் பள்ளிக்குச் சென்றார்கள் | 2.95 |
| Indic Tiny  | Tamil · male | தோட்டத்தில் சிவப்பு மலர்கள் உள்ளன. | தோட்டத்தில் சிவப்பு மலர்கள் உள்ளன | 2.29 |
| Indic Tiny  | Bengali · female | আজ সকালে আমরা বাজারে গেলাম। | আজ সকালে আমরা বাজারে গেলাম | 2.13 |
| Indic Tiny  | Bengali · male | বাগানে লাল ফুল ফুটেছে। | বাগানে লাল ফুল ফুটেছে | 1.72 |
| Indic Tiny  | Telugu · female | ఈ రోజు పిల్లలు పాఠశాలకు వెళ్లారు. | రోజు పిల్లలు పాఠశాలకు వెళ్లారు | 2.33 |
| Indic Tiny  | Telugu · male | తోటలో ఎర్రని పూలు ఉన్నాయి. | తోటలు ఎర్రని పూలు ఉన్నాయి | 1.64 |
| Indic Tiny  | Malayalam · female | ഇന്ന് രാവിലെ കുട്ടികൾ സ്കൂളിൽ പോയി. | ഇന്ന് രാവിലെ കുട്ടികൾ സ്കൂളിൽ പോയി | 2.13 |
| Indic Tiny  | Malayalam · male | തോട്ടത്തിൽ ചുവന്ന പൂക്കൾ ഉണ്ട്. | തോട്ടത്തിൽ ചുവന്ന പൂക്കളുണ്ട് | 1.81 |
| Indic Tiny  | Gujarati · female | આજે સવારે બાળકો શાળાએ ગયા. | સવારે બાળકો શાળાઈ ગયા | 2.44 |
| Indic Tiny  | Gujarati · male | બગીચામાં લાલ ફૂલો છે. | લાલ ભૂલો છે | 1.78 |
| Indic Tiny  | Punjabi · female | ਅੱਜ ਸਵੇਰੇ ਬੱਚੇ ਸਕੂਲ ਗਏ। | ਅੱਜ ਸਵੇਰੇ ਬੱਚੇ ਸਕੂਲ ਗਏ | 2.04 |
| Indic Tiny  | Punjabi · male | ਬਾਗ ਵਿੱਚ ਲਾਲ ਫੁੱਲ ਹਨ। | ਬਾਗ਼ ਵਿੱਚ ਲਾਲ ਫੁੱਲ ਹਨ | 2.49 |
| Indic Tiny  | Kannada · female | ಇಂದು ಬೆಳಿಗ್ಗೆ ಮಕ್ಕಳು ಶಾಲೆಗೆ ಹೋದರು. | ಇಂದು ಬೆಳಿಗ್ಗೆ ಮಕ್ಕಳು ಶಾಲೆಗೆ ಹೋದರು | 3.26 |
| Indic Tiny  | Kannada · male | ತೋಟದಲ್ಲಿ ಕೆಂಪು ಹೂವುಗಳಿವೆ. | ತೋಟದಲ್ಲಿ ಕೆಂಪು ಹೂಗಳಿವೆ | 1.71 |
| Indic Tiny  | Marathi · female | आज सकाळी मुले शाळेत गेली. | आज सकाळी मुले शाळेत गेली | 2.41 |
| Indic Tiny  | Marathi · male | बागेत लाल फुले आहेत. | बागेत लाल फुले आहेत | 1.96 |
| Indic Tiny  | Assamese · female | আজি ৰাতিপুৱা লৰা ছোৱালীবোৰ বিদ্যালয়লৈ গল। | ৰাতিপুৱা ল ৰা ছোৱালীবোৰ বিদ্যালয় ল গ ল | 3.40 |
| Indic Tiny  | Assamese · male | বাৰীত ৰঙা ফুল ফুলিছে। | ৰঙা ফুল ফুলিছে | 2.11 |
| Indic Tiny  | Odia · female | ଆଜି ସକାଳେ ପିଲାମାନେ ବିଦ୍ୟାଳୟକୁ ଗଲେ। | ଆଜି ସକାଳେ ପିଲାମାନେ ବିଦ୍ୟାଳୟକୁ ଗଲେ | 2.71 |
| Indic Tiny  | Odia · male | ବଗିଚାରେ ଲାଲ ଫୁଲ ଅଛି। | ବଗିଚାରେ ଲାଲ୍ ଫୁଲ୍ ଅଛି | 1.59 |
| Indic Tiny  | English · female | Please bring the red flowers inside. | Please bring the red flowers inside. | 2.71 |
| Indic Tiny  | English · male | The children walked to school today. | The children walked to school today. | 2.23 |
| Mithi tiny | Bengali · charvi | আজ সকালে আমরা বাজারে গেলাম | আজ সকালে আমরা বাজারে গেলাম | 2.05 |
| Mithi tiny | Hindi · charvi | आज सुबह बच्चे स्कूल गए | आज सुबह बच्चे स्कूल गए | 1.68 |
| Mithi tiny | Kannada · charvi | ಇಂದು ಬೆಳಿಗ್ಗೆ ಮಕ್ಕಳು ಶಾಲೆಗೆ ಹೋದರು | ಇಂದು ಬೆಳಿಗ್ಗೆ ಮಕ್ಕಳು ಶಾಲೆಗೆ ಹೋದರು | 2.45 |
| Mithi tiny | Tamil · charvi | இன்று காலை குழந்தைகள் பள்ளிக்குச் சென்றார்கள் | இன்று காலை குழந்தைகள் பள்ளிக்கு சென்றார்கள் | 3.02 |
| Mithi tiny | English · charvi | Please bring the red flowers inside. | Please bring the red flowers inside. | 2.17 |
| Mithi edge | Bengali · charvi | আজ সকালে আমরা বাজারে গেলাম | আজ সকালে আমরা বাজারে গেলাম | 2.00 |
| Mithi edge | Hindi · charvi | आज सुबह बच्चे स्कूल गए | आज सुबह बच्चे स्कूल गए | 1.65 |
| Mithi edge | Kannada · charvi | ಇಂದು ಬೆಳಿಗ್ಗೆ ಮಕ್ಕಳು ಶಾಲೆಗೆ ಹೋದರು | ಇಂದು ಬೆಳಿಗ್ಗೆ ಮಕ್ಕಳು ಶಾಲೆಗೆ ಹೋದರು | 2.50 |
| Mithi edge | Tamil · charvi | இன்று காலை குழந்தைகள் பள்ளிக்குச் சென்றார்கள் | இன்று காலை குழந்தைகள் பள்ளிக்கு சென்றார்கள் | 2.73 |
| Mithi edge | English · charvi | Please bring the red flowers inside. | Please bring the red flowers inside. | 2.20 |
| Mithi flash | Bengali · charvi | আজ সকালে আমরা বাজারে গেলাম | আজ সকালে আমরা বাজারে গেলাম | 1.90 |
| Mithi flash | Hindi · charvi | आज सुबह बच्चे स्कूल गए | आज सुबह बच्चे स्कूल गए | 1.60 |
| Mithi flash | Kannada · charvi | ಇಂದು ಬೆಳಿಗ್ಗೆ ಮಕ್ಕಳು ಶಾಲೆಗೆ ಹೋದರು | ಇಂದು ಬೆಳಿಗ್ಗೆ ಮಕ್ಕಳು ಶಾಲೆಗೆ ಹೋದರು | 2.35 |
| Mithi flash | Tamil · charvi | இன்று காலை குழந்தைகள் பள்ளிக்குச் சென்றார்கள் | இன்று காலை குழந்தைகள் பள்ளிக்கு சென்றார்கள் | 2.77 |
| Mithi flash | English · charvi | Please bring the red flowers inside. | Please bring the red flowers inside. | 2.20 |
| Reverb Q8  | Spanish · es_male_standard_1 | Las flores rojas están en el jardín. | Las flores rojas están en el jardín. | 2.12 |
| Reverb Q8  | French · fr_female_standard | Les enfants vont à la maison. | Les enfants vont à la maison | 1.72 |

## Reproduction / scope

- Production downloads verify pinned raw asset sizes and SHA-256 before installation. The release APK contains runtime code and notices, not any of the new downloadable weights. Indic banks are separate, so the shared vocoder occupies space in each installed bank.
- APK: signed ARM64 `com.nekospeak.tts` 1.5.0 (17), SHA-256 `a9da8653ae97123b88259839c951d2f47114c94797eb44fec4e530a3c8340167`. Built debug/test and minified signed release; core, data, service and engine tests passed. Physical multilingual instrumentation used the equivalent QA build; the signed alternate was installed side-by-side, not used as the system default.
- Examples of reproducible instrumentation class names: `ModelDownloadDeviceTest` with `modelDownloadIds`; `MultilingualReaderTest` with `indicLanguage`; `MithiLanguageTest` with `mithiModel` and `mithiLanguage`; `ReverbLanguageTest` with `reverbLanguage`. All recordings used published presets, not personal voices.
- Source for Indic inference: [pinned Tamil ONNX reference](https://huggingface.co/sulabhkatiyar/indic-tiny-tts-tamil/blob/c3a32ece466031c8a18e72047ab37f5c143cd2b0/indic_tiny_tts/export/onnx_infer.py). Every language has its own pinned files and credits. For Phonon see [Gradium model setup](https://github.com/gradium-ai/xn-ptts#model-setup); the mirror is not an official endorsement.

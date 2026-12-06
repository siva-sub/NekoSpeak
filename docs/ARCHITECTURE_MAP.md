# NekoSpeak Architecture Discovery Map

This document provides a concrete, file-by-file mapping of the NekoSpeak v2 codebase architectures, highlighting key integration points, runtime engines, ONNX usage patterns, and spelling out the critical path for the v2 re-implementation.

---

## 1. Android System TTS Integration

NekoSpeak acts as a system-wide text-to-speech engine. The integration occurs through Android system interfaces and binder transactions.

### Key Components

* **`app/src/main/AndroidManifest.xml`**:
  * Declares the TTS Service (`com.nekospeak.tts.NekoTtsService`) with the `android.intent.action.TTS_SERVICE` intent-filter and binds it using the `android.permission.BIND_TEXT_SERVICE` permission.
  * Specifies engine metadata via `<meta-data android:name="android.speech.tts" android:resource="@xml/tts_engine" />`.
  * Declares metadata activities `CheckVoiceData`, `GetSampleText`, `InstallVoiceData`, and the settings entrypoint `MainActivity` with the `android.speech.tts.engine.CONFIGURE_ENGINE` intent-filter.
* **`com.nekospeak.tts.NekoTtsService`**:
  * Inherits from `android.speech.tts.TextToSpeechService` and implements `ComponentCallbacks2` for memory optimization.
  * Handles binder requests for voice queries, default engine parameters, language settings, and active synthesis:
    * `onIsLanguageAvailable(lang, country, variant)`: Queries supported locale matching (with fallback logic for system-wide recognition).
    * `onGetDefaultVoiceNameFor(lang, country, variant)`: Matches preferred languages with available voice packs (Kokoro, Pocket, Piper).
    * `onLoadVoice(voiceName)`: Dynamically updates the active voice in `PrefsManager`.
    * `onIsValidVoiceName(voiceName)`: Validates that a voice name exists in the static definitions or active engine catalogs (critical for compatibility with reader apps like ReadEra).
    * `onSynthesizeText(request, callback)`: The main synthesis thread boundary. Uses a thread-safe `synthMutex` to serialize synthesis and engine reloads. Buffers floats and streams them to the system `SynthesisCallback` as 16-bit little-endian PCM.
  * Manages a foreground service notification via `startForegroundPlayback` for high-priority background media playback compliance.
  * Implements cache eviction inside `onTrimMemory` to prevent Out-Of-Memory (OOM) crashes under low memory conditions.
* **`com.nekospeak.tts.CheckVoiceData`**:
  * Responds to the system check `android.speech.tts.engine.CHECK_TTS_DATA` request.
  * Builds a list of all supported ISO3 language/country pairs (e.g., `eng-USA`, `kor-KOR`) and reports them via `EXTRA_AVAILABLE_VOICES` so that the Android TTS system exposes NekoSpeak as available for these languages.
* **`com.nekospeak.tts.GetSampleText`**:
  * Provides localized demo strings (via `EXTRA_SAMPLE_TEXT`) to Settings when testing engine quality.
* **`com.nekospeak.tts.InstallVoiceData`**:
  * Responds to `android.speech.tts.engine.INSTALL_TTS_DATA`. Since models and voice packs are side-loaded or downloaded via in-app UI, this returns `RESULT_OK` immediately as a no-op.

---

## 2. Engine Runtime

The engine execution pipeline separates the caller context from underlying backend models using an engine-agnostic adapter design.

### Class Layout & Design Patterns

```mermaid
classDiagram
    class TtsEngine {
        <<interface>>
        +initialize() Boolean
        +generate(text, speed, voice, callback)
        +getSampleRate() Int
        +getVoices() List~String~
        +isInitialized() Boolean
        +stop()
        +release()
    }
    class KokoroEngine {
        -ortEnv: OrtEnvironment
        -ortSession: OrtSession
        -phonemizer: Phonemizer
        +generate(...)
    }
    class PiperEngine {
        -ortEnv: OrtEnvironment
        -ortSession: OrtSession
        +generate(...)
    }
    class PocketTtsEngine {
        -mimiEncoder: OrtSession
        -textConditioner: OrtSession
        -flowLmMain: OrtSession
        -flowLmFlow: OrtSession
        -mimiDecoder: OrtSession
        +generate(...)
    }
    class EngineFactory {
        +createEngine(context, modelType) TtsEngine
    }
    
    TtsEngine <|.. KokoroEngine
    TtsEngine <|.. PiperEngine
    TtsEngine <|.. PocketTtsEngine
    EngineFactory ..> TtsEngine : creates
```

* **`com.nekospeak.tts.engine.TtsEngine`**:
  * V1 base interface defining model initialization, cancellation flags, and flow generation callback streams.
  * *Note*: The current `generate` interface takes a block callback `(FloatArray) -> Unit`. In NekoSpeak v2 (FN-055), this will be enhanced with cancellation support, thread-safety, and explicit voice/model contracts.
* **`com.nekospeak.tts.engine.EngineFactory`**:
  * Maps strings (`pocket_v1`, `kokoro_v1.0`, `kitten_nano`, `piper_*`) to concrete instances.
  * *Note*: The `omnivoice` model id is intentionally recognized only to reset stale preferences to Kokoro. OmniVoice was deprecated and fully removed (FN-058) — it was never shipped with implementation code, was far too large (~3GB) to run on-device, and its phantom downloads caused issues #12-15.
* **`com.nekospeak.tts.engine.KokoroEngine`**:
  * Loads ONNX sessions for Kokoro / Kitten TTS models.
  * Implements an adaptive batch and stream splitting mechanism via `SentenceBuffer`.
  * Synchronizes and caches raw float vectors (voices-v1.0.bin Zip file parser) for style conditioning.
  * Includes automatic post-synthesis audio clipping/trimming of silent padding to prevent crackles.
* **`com.nekospeak.tts.engine.piper.PiperEngine`**:
  * Loads Piper models and processes phonemes using eSpeak/Misaki rules mapped to Piper-compatible IPA representation.
* **`com.nekospeak.tts.engine.pocket.PocketTtsEngine`**:
  * A pipeline consisting of five distinct ONNX models: Mimi Encoder, Text Conditioner, Flow LM Main, Flow LM Flow, and Mimi Decoder.
  * Utilizes a local denoising filter `GtcrnDenoiser` to suppress artifacts during live voice cloning.

---

## 3. Model Download & Storage

TTS models and voice packs are stored inside the app sandbox to guarantee zero-network offline functionality.

### Key Components

* **`com.nekospeak.tts.data.ModelRepository`**:
  * Maintains the metadata definitions for all engines: file locations, download sources (HuggingFace LFS, custom GitHub release assets), and dependencies.
  * Ensures directories are nested properly in `context.filesDir`.
  * Contains manual redirection logic (`HttpURLConnection` with LFS URL resolution) to successfully stream massive weights down to disk.
* **`com.nekospeak.tts.data.VoiceDownloader`**:
  * Taps into Android's system `DownloadManager` for Piper/Kokoro LFS background downloads.
  * Exposes progress updates and handles partial failures gracefully.
* **`com.nekospeak.tts.data.PrefsManager`**:
  * Stores active preference keys (`current_model`, `current_voice`, `cpu_threads`, `stream_token_size`, etc.).
  * Provides backing settings UI configurations.

---

## 4. ONNX Runtime (ORT) Usage

NekoSpeak utilizes ONNX Runtime to execute deep neural networks directly on the device.

### Memory & Execution Architecture

* **`OrtEnvironment`**:
  * Instantiated as a shared thread-safe singleton inside engine locks to prevent heavy memory leaks and native initialization overhead.
* **`OrtSession`**:
  * Holds the compiled compute graph. Created with specific thread count limits.
  * Reused/cached as a warm session across short service bounds.
* **`com.nekospeak.tts.engine.OrtModelLoader`**:
  * Addresses unaligned uncompressed INT8 weights that trigger `SIGBUS` crashes on old 32-bit ARM (ARMv7/armeabi-v7a) CPUs during memory-mapped file operations.
  * **32-bit ARM mitigation**:
        1. Allocates a page-aligned (4KB) direct `ByteBuffer`.
        2. Reads model binary data directly into the aligned buffer manually.
        3. Initializes the `OrtSession` using a byte array extracted from the aligned address space.
        4. Forces `setMemoryPatternOptimization(false)` to prevent internal runtime MMAP operations.
  * **64-bit ARM behavior**:
    * Loads sessions directly via absolute paths, leveraging zero-copy kernel memory mapping.

---

## 5. Kotlin Misaki G2P

Grapheme-to-Phoneme (G2P) conversion transforms raw input characters into phonetic tokens.

### Pipeline Architecture

```
[Input Text] ──> [Preprocess: Links/Numbers] ──> [Simple Tokenizer (Regex)]
                                                            │
[G2P String] <── [Resolve Stress & Combine] <── [Lexicon Lookup / JNI Fallback]
```

* **`com.nekospeak.tts.engine.misaki.G2P`**:
  * A pure Kotlin port of the python-based `Misaki` pipeline.
  * *Preprocessing*: Strips markdown links and runs a number-to-words parser (`Num2Words`).
  * *Tokenization*: Replaces python's spaCy dependency with a regex-driven subtokenizer (`SUBTOKEN_REGEX`) that splits compound words.
  * *Lexicon Mapping*: Resolves tokens via English dictionary lookups (`CmuDict.kt`).
  * *Native JNI Fallback*: If a token is not in the dictionary, G2P delegates to `EspeakWrapper` (JNI backend) to perform phonemization rather than failing.
  * *OutputMode*:
    * `OutputMode.KOKORO`: Converts `ɾ` to `T` and `ʔ` to `t` to match the phoneme schema expected by Kokoro-based TTS models.
    * `OutputMode.IPA`: Generates standard International Phonetic Alphabet representations for Piper.

---

## 6. Manifest Metadata & System Binder Contract

The binding between the Android System TTS engine and NekoSpeak is established through intent filters and meta-data tags in the manifest:

```xml
<service
    android:name=".NekoTtsService"
    android:exported="true"
    android:foregroundServiceType="mediaPlayback"
    android:permission="android.permission.BIND_TEXT_SERVICE"
    android:label="@string/app_name">
    <intent-filter>
        <action android:name="android.intent.action.TTS_SERVICE" />
        <category android:name="android.intent.category.DEFAULT" />
    </intent-filter>
    <meta-data
        android:name="android.speech.tts"
        android:resource="@xml/tts_engine" />
</service>
```

* **`xml/tts_engine`**: Provides description assets to the TTS engine settings panel.
* **Binder Interface**:
  * `CheckVoiceData` registers for `android.speech.tts.engine.CHECK_TTS_DATA` to populate voice parameters.
  * `GetSampleText` registers for `android.speech.tts.engine.GET_SAMPLE_TEXT`.
  * `InstallVoiceData` registers for `android.speech.tts.engine.INSTALL_TTS_DATA`.
  * `MainActivity` registers for `android.speech.tts.engine.CONFIGURE_ENGINE` to handle user routing when tapping "settings" beside NekoSpeak in the System TTS settings screen.

---

## 7. Exact Execution Order for v2 Work

The re-implementation must follow a strict dependencies-first critical path.

```mermaid
graph TD
    %% Waves
    subgraph Wave 0 [Wave 0: Foundations & Cleanup]
        FN-054[FN-054: Architecture Map]
        FN-058[FN-058: Remove OmniVoice ✓ DONE]
        FN-073[FN-073: Release Keystore Fix]
    end

    subgraph Wave 1 [Wave 1: Core System Contracts]
        FN-055[FN-055: TtsEngine v2 Contract]
        FN-056[FN-056: ONNX Runtime Upgrade]
        FN-057[FN-057: Model Catalog + Checksums]
    end

    subgraph Wave 2 [Wave 2: Misaki G2P Expansion]
        FN-129[FN-129: Misaki G2P Re-drive]
        FN-075[FN-075: Misaki BART Fallback]
    end

    subgraph Wave 3 [Wave 3: Engine Adapters]
        FN-066[FN-066: Android System TTS Fix]
        FN-067[FN-067: Read-Aloud Fixes]
        FN-063[FN-063: Piper Runtime Alignment]
        FN-089[FN-089: Kokoro Routing]
    end

    subgraph Wave 4 [Wave 4: MOSS Engine]
        FN-094[FN-094: MOSS Engine Adapter]
        FN-095[FN-095: MOSS EngineFactory]
    end

    subgraph Wave 5 [Wave 5: Supertonic]
        FN-096[FN-096: Supertonic Engine]
        FN-097[FN-097: Supertonic EngineFactory]
    end

    subgraph Wave 6 [Wave 6: UI & Settings]
        FN-074[FN-074: Model Manager UI Upgrade]
        FN-088[FN-088: Engine-Specific Settings UI]
    end

    subgraph Wave 7 [Wave 7: Verification]
        FN-090[FN-090: Integration Verification]
    end

    %% Dependencies
    FN-054 --> FN-055
    FN-058 --> FN-055
    FN-073 --> FN-055

    FN-055 --> FN-056
    FN-055 --> FN-057

    FN-056 --> FN-129
    FN-056 --> FN-075

    FN-129 --> FN-066
    FN-129 --> FN-067
    FN-129 --> FN-063
    FN-129 --> FN-089

    FN-089 --> FN-094
    FN-094 --> FN-095

    FN-095 --> FN-096
    FN-096 --> FN-097

    FN-097 --> FN-074
    FN-074 --> FN-088

    FN-088 --> FN-090
```

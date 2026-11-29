# NekoSpeak modularization & refactor plan

**Status:** draft for maintainer review (no code changes made by this document).
**Date:** 2026-11-28 (Asia/Singapore).
**Baseline analyzed:** local branch `fix/all-github-issues` at `7da75c4` plus the dirty working tree (see [1.9](#19-upstream-and-working-tree-state)).
**Upstream at analysis time:** `origin/main` = `8248728` (v1.5.0 release line), `origin/fix/all-github-issues` = `73673cd`; remote heads unchanged when fetched with `git ls-remote`.
**Scope:** restructure for modularity without changing observable TTS behavior, model IDs, preference keys, or engine algorithms. Backend work stays governed by [ADR-006](../adr/ADR-006-additive-model-backends.md).

---

## 0. TL;DR

| Decision | Recommendation |
|---|---|
| Overall direction | Treat the app as 4 layers with one data-driven model catalog: **contracts -> (catalog, g2p, audio) -> (engines, data, native/onnx runtime) -> service -> ui -> app composition root**. Enforce the direction with Gradle modules + a cheap import-rule test. |
| Start from | A committed, reproducible baseline of the current tree, not `main`. Freeze parallel file moves first (the tree is mid-refactor and 135 paths dirty). |
| First real change | Finish the identity consolidation already started in `SpeechModelIdentity`/`SpeechModelDefaults` by promoting a single `ModelCatalog` + `EngineProvider` seam; this removes the largest source of scattered `when` branches. |
| Biggest testability win | Move `misaki` G2P (~11.3k LOC, the most actively changed subsystem) and pure audio/DSP into **JVM modules** so oracle/parity tests run in seconds instead of needing a device. |
| Biggest immediate build win | Drop build-only dictionary copies from packaged assets: `assets/open_jtalk-1.11/mecab-naist-jdic` (113.4 MB raw, 24.9 MB compressed) duplicates `cpp/open_jtalk/src/mecab-naist-jdic`; `assets/open_jtalk-1.11.tar.gz` (19.5 MB) is also packaged. Expected APK reduction ~40+ MB, zero behavior change. |
| Do **not** | Big-bang rewrite, runtime plugin loading, KMP, a DI framework, per-screen modules, renaming IDs/prefs keys, or mixing this with new backend integration. |
| Deliverable shape | Phases 0-4 (baseline/guards, seams-in-place, JVM modules, Android modules + thin service, UI state holders), each shippable on its own. Each phase has explicit behavior gates; stop after any phase and the tree is still shippable. |

---

## 1. The project from scratch

### 1.1 What it is

NekoSpeak is an **offline Android system TTS engine** plus a Compose control app. It registers `NekoTtsService` as a `TextToSpeechService`, so any reader app (ReadEra, MoonReader, Librera, @Voice) can speak through it with no network at synthesis time. Multiple neural backends are bundled or downloaded on demand; heavy models are stored in app-private storage and executed with ONNX Runtime on CPU. The app also offers onboarding, voice browsing/cloning, a model download manager, audio-routing settings and an in-app preview.

**Execution surfaces**

| Surface | Entry point | Responsibility |
|---|---|---|
| Android TTS service | [`NekoTtsService.kt`](../../service/src/main/java/com/nekospeak/tts/NekoTtsService.kt#L50) | Bind, voice/language queries, synthesize, foreground notification, engine lifecycle |
| TTS engine metadata | [`AndroidManifest.xml`](../../app/src/main/AndroidManifest.xml), [`res/xml/tts_engine.xml`](../../app/src/main/res/xml/tts_engine.xml), `CheckVoiceData`, `GetSampleText`, `InstallVoiceData` | Discovery and locale claims by the system and reader apps |
| In-app UI | [`MainActivity`](../../app/src/main/java/com/nekospeak/tts/ui/MainActivity.kt) -> [`MainScreen`](../../app/src/main/java/com/nekospeak/tts/ui/MainScreen.kt#L38) NavHost | Onboarding, Voices, Settings, Audio output, Recorder, Model manager |
| In-app preview | [`NekoTtsPreviewSpeaker`](../../service/src/main/java/com/nekospeak/tts/audio/NekoTtsPreviewSpeaker.kt#L18) | Speaks through the system `TextToSpeech` API with a namespaced `previewVoice` parameter and a chosen audio stream |

### 1.2 How one utterance flows

```mermaid
flowchart LR
  Reader[Reader app] --> FW[Android TTS framework]
  FW --> Svc[NekoTtsService.onSynthesizeText]
  Svc --> Sel[Model id: explicit param or saved pref]
  Sel --> Eng[TtsEngine instance]
  Eng --> G2P[Phonemizer + eSpeak / OpenJTalk JNI]
  G2P --> Ort[ONNX Runtime sessions]
  Ort --> Float[FloatArray PCM chunks]
  Float --> Sink[SynthesisCallbackPipeline]
  Sink --> CB[callback.start / audioAvailable / done]
  CB --> FW
```

The service-side path, in order (all in [`NekoTtsService.kt`](../../service/src/main/java/com/nekospeak/tts/NekoTtsService.kt)):

1. `onSynthesizeText` (L533) reads the optional namespaced request params (`$packageName.modelId`, `$packageName.previewVoice`) and the saved model from prefs.
2. A **Paradee debug branch** (L546) constructs `ParadeeEngine` directly, initializes it with `runBlocking`, and returns early on failure.
3. Blank text short-circuits to `start` + `done` (L578).
4. Explicit legacy model IDs from other apps are checked against a **hard-coded allowlist** (L589) and get a throw-away engine instance.
5. `synthesizeSelected` (L605) waits for the async engine init (`initJob`, 30 s timeout), otherwise **falls back to bundled Piper Amy Low** (fallback construction at L636).
6. Voice resolution (L697-L720): preview voice, then request voice, then saved voice, with a **Pocket-specific special case** where the saved voice is passed blindly.
7. Language is derived from the voice ID (`voiceIdToLanguageTag` L974, `normalizeLanguage` L1080), the sample rate comes from the engine, and `SynthesisCallbackPipeline` is created (L723).
8. Under `synthMutex`, the engine's `synthesize(SynthesisRequest, pipeline)` is called; then `done` or `error`, the pipeline is cleared, and the foreground notification is stopped.

### 1.3 The engine contract today

[`TtsEngine`](../../core/src/main/kotlin/com/nekospeak/tts/engine/TtsEngine.kt#L26-L67) is already a decent, small seam: `synthesize(request, sink)`, `initialize`, `getSampleRate`, `getVoices`, `release`, `stop`, `isInitialized`, plus optional voice-cloning methods with defaults. `SynthesisRequest` and `TtsAudioSink` are plain Kotlin. The problem is not the interface; it is what implementations reach for behind it (Context, prefs, hard-coded file paths, other engines' helpers).

### 1.4 Backends in the tree

Eight concrete engine classes serve nine model identities: `KokoroEngine` covers both Kokoro and Kitten, while Matcha and NanoEdge are not reachable from the factory and Paradee is debug-gated. The table below is the state a modular refactor has to preserve, not a support matrix; only factory-reachable ids are user-selectable.

| Model id (external) | Implementation | Runtime / graphs | Sample rate | Voices | Registered in factory | Main LOC |
|---|---|---|---|---|---|---|
| `kokoro_v1.0` | [`KokoroEngine`](../../engines/src/main/java/com/nekospeak/tts/engine/KokoroEngine.kt#L29) | ONNX, 1 graph + `voices-v1.0.bin` voice pack | 24000 (engine constant) | discovered by scanning the pack | yes | 763 |
| `kitten_nano` | same class, different assets/branch | ONNX + `voices.npz` + `config.json` | 24000 | 8 aliases | yes | reused |
| `piper_<voice>` | [`PiperEngine`](../../engines/src/main/java/com/nekospeak/tts/engine/piper/PiperEngine.kt#L24) | ONNX, 1 graph + voice json | from voice config (~22050) | 1 per model | yes (prefix rule) | 422 |
| `pocket_v1` | [`PocketTtsEngine`](../../engines/src/main/java/com/nekospeak/tts/engine/pocket/PocketTtsEngine.kt#L33) | ONNX, 5 graphs + tokenizer + WAV encoder + denoiser | 24000 (constant) | built-in, celebrity, cloned | yes | 1830 |
| `supertonic` | [`SupertonicEngine`](../../engines/src/main/java/com/nekospeak/tts/engine/supertonic/SupertonicEngine.kt#L47) | ONNX, 4 graphs + config | from config | 10 built-in ids | yes | 565 |
| `moss_nano` | [`MossNanoEngine`](../../engines/src/main/java/com/nekospeak/tts/engine/moss/MossNanoEngine.kt#L50) | ONNX, autoregressive TTS + audio-tokenizer graphs | from codec config | default + cloned | yes | 765 |
| `matcha` (local only) | [`MatchaTtsEngine`](../../app/src/main/java/com/nekospeak/tts/engine/matcha/MatchaTtsEngine.kt) | LiteRT graphs + Matcha frontend | 22050 | 1 | **no** | 481 (package) |
| `nanoedge` (local only) | [`NanoEdgeEngine`](../../app/src/main/java/com/nekospeak/tts/engine/nanoedge/NanoEdgeEngine.kt) | LiteRT, 3 graphs + English frontend | 24000 | 2 ids | **no** | 225 (package) |
| `paradee_v1.3_en` (local only) | [`ParadeeEngine`](../../engines/src/main/java/com/nekospeak/tts/engine/paradee/ParadeeEngine.kt) | ONNX, 1 graph + misaki dictionaries | 24000 | 3 ids | debug-gated only | 137 |

Sample rates above are read from engine code/README claims; they are not re-measured on device by this plan. A release gate remains per model under ADR-006: not registered means not selectable.

### 1.5 G2P: the largest and most active subsystem

`engine/misaki` is a faithful Kotlin port of Misaki plus dictionaries, tokenizers, number-to-words, tone sandhi and language-specific tables: **37 files / 11,291 LOC** - about 36% of all main Kotlin code. [`Phonemizer`](../../engines/src/main/java/com/nekospeak/tts/engine/Phonemizer.kt#L31) is a 1,024-line facade that lazily constructs every frontend (English `G2P` + POS tagger + BART fallback, Japanese cutlet/OpenJTalk, Chinese, Korean, Vietnamese, Hebrew, Arabic diacritizer), routes by language (`phonemize`, L377), normalizes text (L619-L786), and exposes pitch data for Japanese. [`G2pCache`](../../engines/src/main/java/com/nekospeak/tts/engine/G2pCache.kt) is owned by the service; `KokoroEngine` keeps a static shared `Phonemizer`. Tests are split between 22 JVM test files under `app/src/test` and device tests, with oracle fixtures under `app/src/androidTest/assets/misaki_fixtures/` and a documented host-compile workaround in [`docs/refactor/behavior.md`](behavior.md).

### 1.6 Model, voice and preference data

| Piece | File | What it owns | Coupling |
|---|---|---|---|
| Catalog + installer | [`ModelRepository`](../../data/src/main/java/com/nekospeak/tts/data/ModelRepository.kt#L36) (662 LOC) | model list (`models` L65, `speechModels` L382), install check L402, HTTP download with resume L413-L649, delete L650 | singleton object, Android `Context`, `HttpURLConnection`, Gson; mixes metadata, transport and filesystem |
| Preferences | [`PrefsManager`](../../data/src/main/java/com/nekospeak/tts/data/PrefsManager.kt#L8) (136 LOC) | 18 keys, legacy id migration L35, reactive theme counter only | concrete class constructed in ~10 places; engines read it directly |
| Piper voice index | [`VoiceRepository`](../../data/src/main/java/com/nekospeak/tts/data/VoiceRepository.kt#L47) | parses bundled `piper/voices.json`, builds HF URLs, download state | Android Context; 500+ voices; UI-only today |
| Piper downloads | [`VoiceDownloader`](../../data/src/main/java/com/nekospeak/tts/data/VoiceDownloader.kt) | Android `DownloadManager`, status prefs | UI-only |
| Pocket voices | [`PocketVoiceRepository`](../../data/src/main/java/com/nekospeak/tts/data/PocketVoiceRepository.kt), [`VoiceDefinitions`](../../data/src/main/java/com/nekospeak/tts/data/VoiceDefinitions.kt) | celebrity list, static voice lists | `VoiceDefinitions` also used by service voice validation and view model defaults |
| Kokoro voices | [`KokoroVoiceCatalog`](../../data/src/main/java/com/nekospeak/tts/data/KokoroVoiceCatalog.kt#L8) | scans voice pack, family-to-locale map, display names | used by UI, `Phonemizer` language resolution, engine, service |
| Identity (WIP) | [`SpeechModelIdentity`](../../core/src/main/kotlin/com/nekospeak/tts/data/SpeechModelIdentity.kt), [`SpeechModelDefaults`](../../data/src/main/java/com/nekospeak/tts/data/SpeechModelDefaults.kt) | first consolidation attempt: model kind, default voice, voice acceptance | untracked; still a parallel truth next to factory/service/UI |

Engines resolve artifacts themselves by hard-coded paths under `Context.filesDir`: `kokoro` files at the root (`File(context.filesDir, modelFileName)`, [`KokoroEngine`](../../engines/src/main/java/com/nekospeak/tts/engine/KokoroEngine.kt#L416)), `supertonic/`, `moss/...`, `pocket/models/`, `misaki_bart/`, `arabic/`, `espeak-ng-data/`, `open_jtalk_dic/`. The download catalog and the engine path constants are separate truths.

### 1.7 UI

16 files / 5,130 LOC under `ui/`. `MainScreen` owns a `NavHost` with string routes; only `VoicesViewModel` (762 LOC) exists as a state holder. Screens construct `PrefsManager` and repository objects directly during composition, e.g. [`SettingsScreen`](../../app/src/main/java/com/nekospeak/tts/ui/screens/SettingsScreen.kt#L63) reads `ModelRepository.speechModels` and writes prefs; [`OnboardingScreen`](../../app/src/main/java/com/nekospeak/tts/ui/screens/OnboardingScreen.kt#L41) repeats default-model/voice choices; [`ModelManagerScreen`](../../app/src/main/java/com/nekospeak/tts/ui/screens/ModelManagerScreen.kt#L42) creates `VoiceRepository` and calls `ModelRepository.downloadModel`. `VoicesScreen` owns a system `TextToSpeech` for preview. A `VoiceCloning` route is declared but not wired. Accessibility fixes (radio/checkbox semantics, 48 dp targets) are recorded in `TASKLIST.md` P1.3.

### 1.8 Build, native and assets

- **One Gradle module** (`include(":app")`, [`settings.gradle.kts`](../../settings.gradle.kts#L17)); no version catalog, no convention plugins, no CI workflow, no ktlint/detekt configuration in the build.
- Toolchain: Gradle 9.2.0, AGP 8.13.2, Kotlin/Compose plugin 2.3.21, Java 17 bytecode, compileSdk 35, minSdk 26. `org.gradle.java.home=/opt/android-studio/jbr` ([`gradle.properties`](../../gradle.properties#L6)) does not exist on this host; builds need `-Dorg.gradle.java.home=/usr/lib/jvm/java-21-openjdk` (recorded in [`docs/refactor/implementation/android-build-after-nanoedge.md`](implementation/android-build-after-nanoedge.md)).
- Native: two JNI wrappers (`espeak_wrapper.c`, `openjtalk_wrapper.c`) built by CMake; prebuilt `libttsespeak.so` / `libopenjtalk.so` in `jniLibs/`; OpenJTalk only for arm64-v8a and x86_64; the wrapper output is renamed `openjtalkjni` to avoid the AGP merge bug.
- Assets: **358 MB in the working tree**; 499 tracked files totalling **373.5 MB**. Build-only duplication is shipped: `assets/open_jtalk-1.11/mecab-naist-jdic` (113.4 MB raw / 24.9 MB compressed) duplicates `cpp/open_jtalk/src/mecab-naist-jdic`, and `assets/open_jtalk-1.11.tar.gz` (19.5 MB) is packaged too. The compiled dictionary `assets/open_jtalk_dic` (107.1 MB raw / 27.1 MB compressed) is the one actually extracted at runtime.
- APK size today: universal debug **288.6 MB**, arm64 debug **218.5 MB**; tracked repo content 514 MB, pack file 228 MB, build tree 2.1 GB. Release v1.5.0 is 138 MB universal per README.
- Testing: **43 unit-test files / 255 JVM test methods** (JUnit only, run against `android.jar` stubs with `returnDefaultValues`), **32 instrumented test files / 116 methods** under `androidTest/` that mostly need model weights and a device/emulator. No mocks framework. JaCoCo is wired to `connectedDebugAndroidTest` ([`app/build.gradle.kts`](../../app/build.gradle.kts#L207)), so coverage only runs after device tests. Signing credentials are hard-coded in [`app/build.gradle.kts`](../../app/build.gradle.kts#L46-L56).

### 1.9 Upstream and working-tree state

This matters because a refactor that moves 100+ files cannot land safely on top of an uncommitted, mid-flight tree.

| Fact | Value |
|---|---|
| Remote | `origin` = https://github.com/siva-sub/NekoSpeak.git |
| `origin/main` | `8248728` - v1.5.0 release line |
| `origin/fix/all-github-issues` | `73673cd` - merge of main into the fix branch |
| Local `fix/all-github-issues` | `7da75c4` - **149 commits ahead of main**, 132 ahead of the remote fix branch |
| Working tree | 135 changed paths: 30 modified, 4 added, 1 deleted, 100 untracked (new engines `litert/`, `matcha/`, `nanoedge/`, `paradee/`, `docs/refactor/`, `tools/models/`, WIP identity files) |
| Other local state | stash `tmp-readaloud-fix` on `main`; 7 `pi-subagents/*` worktrees for G2P ports (already merged into the branch) |
| Remote movement | none when checked (`git ls-remote` heads match the local remote refs) |

Prior work already in the tree and relevant here: the host-verified routing/pipeline harness in [`docs/refactor/implementation/before.md`](implementation/before.md), the 17-case routing golden `androidTest/assets/engine_vectors/legacy.json` validated on an API 36 emulator (`legacy-device-after.md`), and the identity-consolidation plan in [`docs/refactor/plan.md`](plan.md). This plan absorbs that identity work as Phase 1 rather than restarting it.

---

## 2. Where the modularity actually is today

The project was built additively: each new backend, language, screen and download source was appended to an app-wide package with no enforced seam. The result is not one big problem but a consistent pattern: **the same facts are re-encoded in several layers, and the modules that change most have the heaviest platform coupling.**

### 2.1 Scorecard (1 = absent, 5 = enforced by the build)

| Dimension | Now | Target | Main evidence |
|---|---|---|---|
| Enforced module boundaries | 1 | 4 | one Gradle module; import cycles prevented only by convention |
| Model identity has one owner | 2 | 5 | 196 non-comment source lines contain model/voice-id literals across 22 files; 4 different default-voice decisions |
| Engines isolated behind their interface | 2 | 4 | 7 of 9 engine implementations import `android.content.Context`; engines import prefs, hard-code `filesDir` paths, share static state |
| G2P testable on the JVM | 2 | 5 | 11.3k LOC, 15 files import `android.*`; parity tests run device-side or through an ad-hoc `kotlinc` harness |
| Android service separated from domain logic | 1 | 4 | 1,094-line service owns selection, fallback, voice mapping, notification, readiness and callbacks |
| UI separated from data/engine implementations | 2 | 4 | screens construct `PrefsManager`/repositories; only one ViewModel; defaults repeated in three screens |
| Build reproducibility and CI | 1 | 4 | host-specific JDK pin, hard-coded signing secrets, no CI, no lint config, no version catalog |
| Packaging / asset modularity | 1 | 4 | 288 MB debug APK; 113 MB build-only dictionary and 19.5 MB tar.gz packaged; duplicate path truths |
| Automated behavior guards | 2 | 4 | excellent manual evidence culture, but no CI and almost no host-run behavior tests |

### 2.2 Finding A - model identity is ambient knowledge

A raw model-id string is interpreted in at least these places, each with its own rules and failure mode:

| Decision | Locations |
|---|---|
| Which implementation to create | [`EngineFactory`](../../service/src/main/java/com/nekospeak/tts/engine/EngineFactory.kt#L20-L79); explicit-request allowlist + Paradee debug branch in [`NekoTtsService`](../../service/src/main/java/com/nekospeak/tts/NekoTtsService.kt#L533-L637); inline Piper fallback in the service |
| Which voice is the default | [`SpeechModelDefaults.voice`](../../data/src/main/java/com/nekospeak/tts/data/SpeechModelDefaults.kt#L5-L15), service request fallback L704-L720, `VoicesViewModel.loadVoices` L198-L430, Onboarding initial state L41-L44, engine-internal fallbacks (`KokoroEngine` writes prefs) |
| Which voices are accepted | [`SpeechModelDefaults.acceptsVoice`](../../data/src/main/java/com/nekospeak/tts/data/SpeechModelDefaults.kt#L17-L51), service available-voice check L697-L720, per-engine `getVoices`, `VoiceDefinitions.getVoicesForModel` L133, `KokoroVoiceCatalog.isKokoroVoiceId` L151 |
| Which artifacts are required | [`ModelRepository.models`](../../data/src/main/java/com/nekospeak/tts/data/ModelRepository.kt#L65-L381); each engine's private path constants (`PocketTtsEngine` L44, `SupertonicEngine` L53, `MossNanoEngine` L55, `KokoroEngine` L39-L46) |
| Which languages/locales are supported | `CheckVoiceData` hard-coded 45-locale list; service `supportedLanguages` L110-L165; `KokoroVoiceCatalog.familyMeta`; `KokoroLanguageResolver`; service `voiceIdToLocale`/`voiceIdToLanguageTag`/`normalizeLanguage` L908-L1094 |
| Legacy-id migration | [`PrefsManager.speechEngineId`](../../data/src/main/java/com/nekospeak/tts/data/PrefsManager.kt#L35-L39); factory rewrite of OmniVoice; docs/refactor/mobile-contract.md expectations |

A scan for the literal IDs (`kokoro_v1.0`, `kitten_nano`, `pocket_v1`, `supertonic`, `moss_nano`, `piper_*`, `af_heart`, etc.) found **196 non-comment lines across 22 files** in `app/src/main/java`; some are display-only, but the behavioural branches are spread over at least a dozen files. The untracked `SpeechModelIdentity`/`SpeechModelDefaults` pair is a good first step, yet it is still a third truth beside the factory, prefs and UI rather than the source they all read.

This is the single highest-leverage refactor in the project. A new backend currently requires edits in the model catalog, engine factory, service allowlist/fallback/voice rules, defaults/acceptance, view model defaults, onboarding, settings, and possibly `CheckVoiceData`. A data-driven catalog + engine provider reduces that to **one spec + one provider registration**.

### 2.3 Finding B - god classes bury their own seams

| File | LOC | Responsibilities mixed inside | Natural seams |
|---|---|---|---|
| [`PocketTtsEngine`](../../engines/src/main/java/com/nekospeak/tts/engine/pocket/PocketTtsEngine.kt) | 1,830 | ONNX orchestration, text conditioning, flow matching, state tensors, WAV I/O, resampling, high-pass/silence trim/peak normalize, voice embedding cache, celebrity/cloned voice management, adaptive performance tuning | audio DSP (`resample`, filters, trim), voice-embedding store, generation loop, streaming scheduler |
| [`NekoTtsService`](../../service/src/main/java/com/nekospeak/tts/NekoTtsService.kt) | 1,094 | Android contract, engine lifecycle/readiness, selection/fallback, voice/locale mapping, request params, PCM callbacks, foreground notification, memory-pressure cache eviction | `EngineSession`/`SynthesisCoordinator`, `VoiceResolver`, `PlaybackNotifier` adapter, `LocaleCatalog` |
| [`Phonemizer`](../../engines/src/main/java/com/nekospeak/tts/engine/Phonemizer.kt) | 1,024 | language routing, text normalization, tokenization, stress, fallback ordering, per-language engines, pitch data | `G2pRouter` + per-language `G2p` adapters + shared normalization helpers |
| [`VoicesViewModel`](../../app/src/main/java/com/nekospeak/tts/ui/viewmodel/VoicesViewModel.kt) | 762 | voice assembly per model, download/status orchestration, filters/search, cloning, preview text, persistence defaults | voice catalog query service + download state + screen state holder |
| [`ModelRepository`](../../data/src/main/java/com/nekospeak/tts/data/ModelRepository.kt) | 662 | catalog metadata, install detection, HTTP/Range/resume download, error mapping, deletion | `ModelCatalog` (pure), `ArtifactInstaller` (transport), `ArtifactStore` (paths) |
| [`SettingsScreen`](../../app/src/main/java/com/nekospeak/tts/ui/screens/SettingsScreen.kt) / [`OnboardingScreen`](../../app/src/main/java/com/nekospeak/tts/ui/screens/OnboardingScreen.kt) | 731 / 678 | layout plus direct prefs writes, model installation checks, voice choice logic | state holders + reusable settings sections |

These are not merely long files. In each case a testable core is entangled with an untestable adapter, so every behavior change is validated manually on a device. Splitting along the listed seams is mechanical and behavior-neutral.

### 2.4 Finding C - engines are not isolated modules

- **Platform coupling:** 7 of 9 engine classes take an Android `Context`; most import `android.util.Log`. Engines read [`PrefsManager`](../../data/src/main/java/com/nekospeak/tts/data/PrefsManager.kt) directly from `initialize()` (e.g. [`KokoroEngine`](../../engines/src/main/java/com/nekospeak/tts/engine/KokoroEngine.kt#L384-L408) reads model name, thread count and voice, and **writes** `currentVoice`), and hard-code artifact paths under `filesDir` (`SupertonicEngine` L133, `MossNanoEngine` L104, `KokoroEngine` L416, `PocketTtsEngine` L197/L294/L895, ...).
- **Cross-engine shared state:** `KokoroEngine` owns a static `sharedPhonemizer`; `OnnxRuntimeManager` is a global object with string session keys and manual release; `DevicePerformanceProfile` is a singleton; the service owns the only `G2pCache`.
- **Duplicated capabilities:** adaptive buffering/performance tracking exists three times (`PocketTtsEngine.PerformanceTracker` L104, `KokoroEngine.ChunkPerformanceTracker` L610, `DevicePerformanceProfile`); resampling/peak normalization/trim exist in both Pocket and the callback pipeline; audio chunking conventions differ implicitly.
- **No dependency rule:** an engine may import any package; adding a backend can quietly change another engine or the service. ADR-006 explicitly wants backends that are independent and evidence-gated, which only a real module boundary enforces.

### 2.5 Finding D - G2P is trapped inside the Android app module

The most actively changed subsystem (recent history is dominated by G2P ports and fidelity fixes) has **11,291 LOC / 37 files** but is compiled only as part of the Android app. Its pure logic is testable, yet 15 files import `android.content.Context` or `android.util.Log`; dictionaries are loaded through `context.assets`; the only fast way to run parity tests today is the ad-hoc Kotlin compiler invocation documented in [`docs/refactor/behavior.md`](behavior.md), which is not wired into Gradle or CI. This is the opposite of the desired locality: pronunciation rules change often and should be pinned by fast, host-run oracle tests.

### 2.6 Finding E - the service mixes framework adapter and domain policy

`NekoTtsService` is an Android adapter *and* the application's synthesis use case. It decides engine policy, voice policy, fallback policy, error mapping and lifecycle; it calls `runBlocking` on binder threads; it constructs engines directly (including the bundled-Piper fallback and Paradee); it knows the explicit-id allowlist and the Pocket voice special case. None of that can be exercised without an Android service and real engines. A deep `SynthesisCoordinator` module (small interface: handle one utterance, expose readiness) with injected ports would make the hard cases - missing model, fallback, mid-synthesis stop, model switch race, blank text - unit-testable with fakes.

### 2.7 Finding F - UI reaches straight into data and engines

Screens and the one ViewModel construct `PrefsManager` and repository objects directly, read model lists, write preferences, start downloads, scan `filesDir` for cloned voices and instantiate `KokoroEngine` for display metadata. Default-model/voice logic is repeated in `VoicesViewModel` L198-L430, `OnboardingScreen`, `SettingsScreen` and `SpeechModelDefaults`. This makes Compose previews and UI tests impossible without the real app graph, and it guarantees that a model-catalog change ripples into UI code.

### 2.8 Finding G - build, packaging and verification debt multiplies every refactor

Single module means no compile isolation and no enforced dependency direction. 288 MB debug APK / 134 MB packaged assets with a 113 MB build-only dictionary duplicated in `assets/` and `cpp/`, plus a 19.5 MB tar.gz; 514 MB of tracked content and a 228 MB pack. No CI, no lint gate, no version catalog, hard-coded keystore passwords, a non-existent JDK path on this host, and coverage tied to device tests. Every one of these makes a large refactor slower and riskier, and several are cheap to fix in Phase 0.

### 2.9 What is already good and must be preserved

Do not throw these away while restructuring:

- `TtsEngine` / `SynthesisRequest` / `TtsAudioSink` is a small, sensible seam; keep it and its suspend boundary ([ADR-006](../adr/ADR-006-additive-model-backends.md) ownership rules).
- [`SynthesisCallbackPipeline`](../../service/src/main/java/com/nekospeak/tts/engine/SynthesisCallbackPipeline.kt) has a careful callback state machine, PCM-16 contract and range-reporting math - its logic is right, its Android coupling is not.
- `OnnxRuntimeManager`/`OrtModelLoader` (FN-056) centralize session creation and the ARMv7 SIGBUS mitigation; keep them as the ONNX adapter.
- `SentenceBuffer`, `DurationEstimator`, `G2pCache`, `DevicePerformanceProfile` are already extracted helpers; reuse them rather than reimplementing.
- The evidence culture is a real asset: ADRs, `TASKLIST.md` verification rows, host harnesses, 17-case routing golden, device parity evidence. The refactor should *use* this as its safety net, not replace it.

### 2.10 Constraint check against the existing decisions

[ADR-006](../adr/ADR-006-additive-model-backends.md) already decided most of the target semantics: keep existing ONNX engines, IDs, voice IDs and preferences unchanged; model metadata owns identity, artifacts and capability limits; downloading owns transport only; share only demonstrated duplication; **no universal inference framework**; per-backend release gates. This plan keeps all of that and only revisits one line - ADR-006's *"no broad package shuffle"* - because the maintainer is now explicitly asking for a modularity refactor. Phase 0 should add a short **ADR-007: modularization and dependency direction** that records the target module graph, the behavior-neutral rule, and the per-phase gates. ADR-006 remains the governing decision for backend scope.

---

## 3. Target architecture

### 3.1 Principles

1. **Deep modules at stable seams.** Each module presents a small interface and hides a large implementation. The engine interface is already good; the goal is to move policy, identity and platform access *behind* similarly small seams.
2. **One owner per fact.** Model identity, voice policy, artifact layout, language mapping and legacy migration each get exactly one module. Nobody re-derives them.
3. **Depend in one direction.** Contracts -> policy/catalog -> engines/data -> service -> UI -> app. A Gradle module boundary plus a source-scan test makes violations fail the build.
4. **Behavior-neutral refactor.** Every phase is a pure refactor: no ID, pref key, default voice, callback order, sample rate or model algorithm changes. New backends stay separate work under ADR-006.
5. **Only seams with a second adapter.** Interfaces are justified by a production adapter plus a test fake (or a real second implementation). No speculative frameworks, no DI container, no dynamic discovery.
6. **Move pure code to the JVM.** Anything that is arithmetic, text, catalogues or policy should be testable in seconds without Android. Platform access enters through small ports.

### 3.2 Target module graph

```mermaid
flowchart TD
  app[:app<br/>manifest + composition root + MainActivity]
  ui[:ui<br/>Compose screens + state holders]
  service[:service<br/>TextToSpeechService adapter + coordinator]
  engines[:engines<br/>backend implementations + providers]
  data[:data<br/>settings, artifact store, downloads, voice repos]
  core[:core<br/>contracts + model catalog + policy + ports]
  g2p[:g2p<br/>misaki ports, phoneme mapping, router]
  audio[:audio<br/>DSP, sentence buffer, duration/perf math]
  native[:native<br/>JNI espeak/OpenJTalk + Android adapters]
  ort[:runtime-onnx<br/>ORT sessions + safe model loading]

  app --> ui
  app --> service
  app --> data
  app --> engines
  service --> data
  service --> core
  service --> audio
  ui --> data
  ui --> core
  engines --> core
  engines --> g2p
  engines --> audio
  engines --> native
  engines --> ort
  data --> core
  g2p --> core
  audio --> core
  native --> core
  native --> g2p
  ort --> core
```

| Module | Type | Interface it presents | Hides | Depends on |
|---|---|---|---|---|
| `:core` | JVM | `TtsEngine`, `SynthesisRequest`, `TtsAudioSink`, `ModelSpec`/`ModelCatalog`, `VoicePolicy`, `Settings`, `ModelArtifacts`, `EngineProvider`, `Logger`, `Language` | all identity/migration rules, capability flags, artifact manifests, policy decisions | nothing (Kotlin + coroutines only) |
| `:g2p` | JVM | `G2p.phonemize(text, language)` + `G2pResources` | tokenizers, dictionaries, number/date normalization, fallback ordering, per-language ports, phone mappings | `:core` |
| `:audio` | JVM | `Pcm16Encoder`, `PeakNormalizer`, `PcmChunker`, `SentenceBuffer`, `DurationEstimator`, `PerformanceMath` | float/PCM contracts, chunking, normalization, sentence rules, latency math | `:core` |
| `:native` | Android lib | `EspeakG2p`, `OpenJtalkReader`, `AssetResources`, `AndroidTransliterator` | JNI symbols, library loading, dictionary extraction, ABI limits, asset access | `:core`, `:g2p` |
| `:runtime-onnx` | Android lib | `OnnxSessions` (env, get-or-create, release), `OrtModelLoader` | session options, ARMv7 SIGBUS mitigation, thread counts, release semantics | `:core` |
| `:engines` | Android lib | `EngineProvider` per backend (registry assembled in `:app`) | every model-specific graph, tensor layout, text conditioning, voice encoding, chunk strategy, cancellation point | `:core`, `:g2p`, `:audio`, `:native`, `:runtime-onnx` |
| `:data` | Android lib | `PrefsSettings`, `ArtifactStore`, `ArtifactInstaller`, `VoiceCatalog` (Piper/Pocket/Kokoro packs), `VoiceDownloader` | `SharedPreferences` keys/migration, `filesDir` layout, HTTP/Range resume, integrity checks, asset extraction | `:core` |
| `:service` | Android lib | `SynthesisCoordinator` + Android TTS contract methods | readiness/selection/fallback policy, request-parameter mapping, error mapping, voice/locale materialization, foreground notification, audio diagnostics; engine registry arrives from `:app` so the service never sees concrete engines | `:core`, `:data`, `:audio` |
| `:ui` | Android lib | Compose screens + small state holders | screen composition, navigation, filter/search, download UI state, clipboard/share | `:core`, `:data` |
| `:app` | Android app | `Application`, `MainActivity`, `AppGraph` | the only place where concrete implementations are constructed and wired; manifest and BuildConfig | all of the above |

This is deliberately **10 modules, not 30**. Engine implementations stay in one module until there is evidence they need separate ones (see [3.6](#36-optional-graduation-per-engine-modules)); feature screens stay in one `:ui` module until they are large enough to split. The dependency direction, not the module count, is the point.

### 3.3 Dependency rules (enforced by a test)

| Rule | Forbidden |
|---|---|
| R1 | `:core`, `:g2p`, `:audio` must not import `android.*`, `androidx.*`, or any other NekoSpeak module except `:core` |
| R2 | Engine implementations must not import `:data`, `:ui`, `:service`, or `PrefsManager`/`ModelRepository`/Compose types |
| R3 | Engines must not import another engine's internal classes; shared logic goes to `:g2p`/`:audio`/`:runtime-onnx` |
| R4 | `:data` must not import `:engines`, `:service` or `:ui` |
| R5 | `:ui` must not import `:engines` or `:service`; it talks to `:core`/`:data` interfaces (preview goes through the system `TextToSpeech`, not engine classes) |
| R6 | `:service` must not import `:ui` or `:engines`; the engine registry is supplied by `:app` through an interface in `:core`. `:app` is the only module allowed to import everything |
| R7 | No engine reads preferences or writes prefs; configuration arrives as an `EngineConfig` snapshot |

A single JVM test in `:app` (or a Gradle task) can walk `src/main` imports and fail on violations. That is cheaper than any lint plugin and works in CI.

### 3.4 Seam catalogue (what gets built where)

**S1. Model catalog - the single source of truth**

```kotlin
data class ModelSpec(
    val id: ModelId,                 // stable external string, never renamed
    val displayName: String,
    val kind: ModelKind,             // SPEECH_ENGINE, LANGUAGE_COMPONENT, EXPERIMENTAL
    val artifacts: List<ArtifactSpec>,   // relative path, URL, size/hash, bundled?
    val voice: VoicePolicy,          // default id + accepted ids + language per id
    val capabilities: EngineCapabilities, // cloning, on-demand voices, explicit requests
    val frontend: FrontendKind,      // MISAKI_EN, MISAKI_JA, RAW_ESPEAK, BUILT_IN, ...
)

interface ModelCatalog {
    fun all(): List<ModelSpec>
    fun find(rawId: String): ModelSpec?      // null means unknown; no silent fallback here
    fun normalizeStoredId(raw: String?): ModelId  // legacy aliases + removed engines
}
```

Callers: service selection, engine registry, prefs migration, onboarding/settings/voices UI, model manager, `CheckVoiceData` locale claims. Unknown ids are an explicit enum outcome, not a silent Kokoro fallback - the *service* decides the fallback, the catalog only reports the fact.

**S2. Engine provider registry - additive backends**

```kotlin
fun interface EngineProvider {
    fun supports(spec: ModelSpec): Boolean
    fun create(spec: ModelSpec, env: EngineEnvironment): TtsEngine
}

class EngineEnvironment(
    val artifacts: ModelArtifacts,   // paths for this spec only
    val config: EngineConfig,        // voice, speed, threads, per-model settings
    val g2p: G2p,
    val onnx: OnnxSessions,
    val log: Logger,
)
```

The registry is a plain list assembled in `AppGraph`. Adding a backend = one new provider file + one line in the list; no service, factory, UI or prefs edits. The service no longer has a Paradee branch, an explicit-id allowlist or an inline Piper fallback - those become catalog capabilities and coordinator policy.

**S3. G2P router**

```kotlin
interface G2p {
    suspend fun phonemize(text: String, language: Language): Phonemes
    fun pitch(text: String, language: Language): FloatArray? = null
}

interface G2pResources {           // assets adapter in :native, fixture adapter in tests
    fun open(path: String): InputStream
    fun readText(path: String): String?
}
```

`G2pRouter` owns language normalization and fallback order; per-language adapters (English, Japanese, Chinese, Korean, Vietnamese, Hebrew, eSpeak, OpenJTalk) are internal to `:g2p`. The `Phonemizer` facade remains as a thin deprecated shim during migration, then is deleted. Tests call `phonemize()` exactly as the shipping entry point does today, keeping the executed-upstream parity fixtures meaningful.

#### Kokoro v1.0: which frontend to keep

**Decision: retain the current per-language route as the shipping baseline; do not promise that Misaki is universally best, and do not add a global G2P picker.** The [upstream pipeline](https://github.com/hexgrad/kokoro/blob/main/kokoro/pipeline.py) uses US/GB Misaki with optional locale-specific eSpeak fallback, separate Japanese and Mandarin paths, and a mapped eSpeak path for Spanish, French, Hindi, Italian and Brazilian Portuguese. The [voice list](https://huggingface.co/hexgrad/Kokoro-82M/blob/main/VOICES.md) is narrower than NekoSpeak’s service language list. Changing pronunciation software does not train a voice for an additional language. Mandarin needs the mapping for the installed model version, not simply the newest one.

NekoSpeak is not a literal copy of the upstream English default: its [US/GB fallback chains](../../engines/src/main/java/com/nekospeak/tts/engine/Phonemizer.kt#L89-L118) try optional BART and then mapped eSpeak after lexical processing. Before adopting a new package, compare that route with **the same local frontend using mapped eSpeak first for unknown words**. It isolates the fallback decision without changing the tokenizer, installed voice, or app dependencies. Conformance is a separate metric: the [v1.0 vocab](https://huggingface.co/hexgrad/Kokoro-82M/blob/main/config.json) and [local mapper](../../engines/src/main/java/com/nekospeak/tts/engine/kokoro/KokoroVocab.kt#L12-L27) constrain the symbol stream; a plausible IPA transcription can still drop sounds at model input.

| Candidate | What the primary evidence supports | What it does not establish |
|---|---|---|
| [Leokani G2P](https://huggingface.co/milliwattlabs/leokani-g2p) | American-English-only ONNX frontend; documented Kokoro integration. Author reports 99.43% sentence agreement for v1.3 on one 1,940-sentence set, but only 87.5% for mini on another 600 unseen-name sentences. Approx. 10–11 MB of files, with attribution obligations. | Sentence reference is mapped eSpeak, with deliberate normalization differences excluded from the headline set. Neither listening quality nor superiority to local Misaki; not a GB or multilingual replacement. An Android port needs its tokenizer, normalization, dictionaries and decoders, not just an ONNX file. |
| [LiteRT-community Kokoro](https://huggingface.co/litert-community/Kokoro-82M#quality) | Strong mobile comparison point: authors report an 800-sentence, eight-language ASR intelligibility evaluation on a phone, plus reference phoneme comparisons. | Full pipeline/package, not a G2P-only swap. ASR returning the same word cannot distinguish several wrong homograph readings. Compare separately if considering changing runtime as well. |
| [kokoro-onnx](https://github.com/thewh1teagle/kokoro-onnx/blob/main/src/kokoro_onnx/tokenizer.py) / [sherpa-onnx Kokoro](https://k2-fsa.github.io/sherpa/onnx/tts/pretrained_models/kokoro.html) | kokoro-onnx provides an eSpeak-based Python reference. [sherpa 2.x](https://k2-fsa.github.io/sherpa/onnx/faqs/update-v1.x-to-v2.x-espeak-ng.html) removed built-in eSpeak; it takes a lexicon or externally supplied phonemes. Its documented multilingual Kokoro v1.0 package foregrounds English/Chinese. | Successful synthesis is evidence of compatibility for that package, not a controlled improvement in pronunciation across languages. |
| [KokoroG2P](https://github.com/buchwandler/kokorog2p) | Multilingual Python alternative with explicit target-model vocabulary and selectable lexicons/backends; useful for comparing phoneme outputs before porting. | Needs provisioning (including external lexicons for dictionary paths). No demonstrated end-to-end NekoSpeak/Android quality win in the sources inspected. |
| [FluidAudio’s dictionary vs BART diagnostic](https://github.com/FluidInference/FluidAudio/blob/main/Documentation/TTS/KokoroEnglishG2P.md) | Forced BART returns outputs for misses, but introduces errors on some known irregulars. Useful examples for testing fallback policy. | Selected 40 words, not blinded listening, not complete frontend vs complete frontend. |

**Adoption test:** freeze Kokoro graph, vocab, voice, speed, chunker and Android device; first compare frontend outputs, then pass *both* through the same synthesis path. Use held-out reader excerpts split by locale: contextual pairs (“I read it yesterday” vs “I read every day”), names, numbers, abbreviations, code-switching and long sentences. Track dropped symbols/words, independent human-scored target pronunciation and blind paired listening; report warm/cold time to first audio, peak memory, offline asset size and license obligations. Use the [existing reference fixtures](../misaki-reference-fixtures.md) for drift checks, not as human ground truth. Promote only the locale and case where the candidate wins reproducibly without a material regression elsewhere. Start with the [local US/GB BART vs eSpeak fixture generator](../../scripts/g2p/gen_english_routing_fixtures.py#L1-L25), which already covers “read” and “wind”; these known cases are smoke tests, not the held-out set. No candidate or audio comparison was run for this plan.

**S4. Settings and artifacts**

```kotlin
interface Settings {
    val currentModel: StateFlow<ModelId>
    val currentVoice: StateFlow<String?>
    fun setModel(id: ModelId)
    fun setVoice(id: String)
    fun snapshot(): SettingsSnapshot   // model, voice, threads, speed, per-model values
}

interface ModelArtifacts {            // scoped to one spec
    fun file(relativePath: String): File
    fun open(relativePath: String): InputStream?
    fun isInstalled(): Boolean
}
```

`PrefsSettings` keeps every existing key and default; migration is a pure function tested against the table in [`docs/refactor/mobile-contract.md`](mobile-contract.md). `ArtifactStore` resolves the existing `filesDir` layout, so engines lose their path constants and `Context`; `ArtifactInstaller` owns download/transport and stays out of the synthesis path.

**S5. Synthesis coordinator and audio pipeline**

```kotlin
interface SynthesisCoordinator {
    suspend fun awaitReady(timeoutMs: Long): Boolean
    suspend fun synthesize(request: UtteranceRequest, sink: AudioSink): UtteranceResult
    fun stop()
    fun onMemoryPressure(level: Int)
}

sealed interface UtteranceResult {
    data object Done : UtteranceResult
    data object Cancelled : UtteranceResult
    data class Failed(val code: TtsError, val cause: Throwable?) : UtteranceResult
}
```

`SynthesisCallbackPipeline` keeps its state machine but delegates the pure parts to `:audio`; the coordinator handles readiness, selection, fallback, voice resolution and stop semantics; the Android service only maps framework params in and results/errors out, plus notification/route diagnostics. This makes the dangerous cases - model not installed, init timeout, fallback, stop race, model switch mid-utterance - host-testable with a fake engine.

### 3.5 Designing it twice: three shapes for the engine seam

| Design | Shape | Leverage | Locality | Verdict |
|---|---|---|---|---|
| **A. Improved switch** | Keep `EngineFactory.create(context, modelId)` but read a `ModelSpec` instead of raw strings and remove prefs side effects | Smallest diff, one place to edit per engine | Factory and service still grow together; engines still get Context | Good as an interim step only |
| **B. Provider registry (recommended)** | Each backend ships an `EngineProvider`; a list in `AppGraph` forms a registry; service asks the registry for a spec | Adding a backend is additive; each provider encapsulates its own construction and capabilities | Change concentrates in one provider file; the service/catalog stay closed | **Recommended** |
| **C. Self-describing backend plugin** | A backend object also owns its catalog metadata, voice list, download URLs and UI labels; registry collects them at startup | Maximum cohesion; one file per backend | Couples inference code to UI/download metadata and invites a mini-framework (ADR-006 rejects); harder to gate unreleased backends | Reject for now |

Design B is the strongest fit: it gives additive backends, testability with a fake provider, and keeps identity/download/UI data in `:core`/`:data` where they belong. Design C can be revisited only if engine count and contributor count grow substantially.

### 3.6 Optional graduation: per-engine modules

If a later phase shows real pressure (heavy experimental runtimes, independent release gates, contributors owning backends), graduate specific backends to `:engines:matcha`, `:engines:nanoedge`, `:engines:paradee`, and keep shipping ONNX engines together. Do **not** start there: ten modules already enforce the boundaries that matter, and per-engine modules multiply build files and wiring for no current benefit.

### 3.7 Non-goals (explicitly rejected)

| Idea | Why not |
|---|---|
| Runtime plugin loading / downloadable engine code | Security, Play policy, ABI/version skew, and ADR-006 requires per-artifact verification; a static provider registry is enough |
| KMP or a separate JVM service layer | No second platform exists; Android-only JNI/Compose dominate. Pure JVM modules do not require KMP |
| DI framework (Hilt/Koin) | One app, one graph, manual wiring is smaller and clearer; a framework would be an unneeded abstraction |
| Feature module per screen | Feature count is small and shared UI primitives dominate; split only when a feature has its own change cadence |
| Renaming model ids, pref keys, defaults or engine families | Breaks reader apps and user upgrades; explicitly forbidden by the existing contract docs |
| Rewriting algorithm code during the move | Refactor commits must be move-only; fidelity work continues separately |
| A universal inference parent class | ADR-006 rejects it; engines keep their own graph orchestration |

---

## 4. Migration plan

Every phase is a **behavior-neutral refactor**: it must be possible to run the same behavior gates before and after and get the same observable results. Phases are independently shippable - stop after any of them and the app remains releasable. Estimates are coarse and assume one focused developer; device-gated verification is the usual bottleneck, not code volume.

### Phase 0 - Baseline, guardrails and cheap wins (≈2-3 days)

Goal: make it safe to move files and impossible to hide a behavior regression.

| # | Task | Concrete work | Acceptance |
|---|---|---|---|
| P0.1 | Checkpoint the tree | Commit the current WIP (including untracked engines and `docs/refactor/`) to a `refactor/baseline` branch; tag `pre-modularization-7da75c4`; push the branch to `origin`; freeze other worktrees while Phase 1 moves files; record `HEAD`, `git status --porcelain -uall` and key-file hashes in `docs/refactor/implementation/phase-0-baseline.md` | A clean commit exists that reproduces the analyzed tree; work is backed up on origin; the hash note matches the commit |
| P0.2 | Reproducible build on this host | Remove the non-existent `org.gradle.java.home` pin or document the override; run unit tests, `assembleDebug`, `assembleDebugAndroidTest`, `assembleRelease` (R8) with JDK 21; record wall times and APK sizes | All four commands succeed and are recorded with exact commands and versions |
| P0.3 | Golden behavior suites + CI | Promote the host harnesses into the repo (`tools/verify` or a JVM test source set): 17 routing cases from `androidTest/assets/engine_vectors/legacy.json`, the callback-pipeline byte/state cases from `before.md`, prefs alias migration, catalog invariants. Add a GitHub Actions workflow: JDK 21, Gradle cache, `testDebugUnitTest` + `assembleDebug` | CI green on the baseline commit; the golden suites fail when a known-good expectation is deliberately broken |
| P0.4 | Packaging quick win | Remove the build-only dictionary copy `assets/open_jtalk-1.11/mecab-naist-jdic` (113.4 MB raw / 24.9 MB compressed) and `assets/open_jtalk-1.11.tar.gz` (19.5 MB) from packaged assets; update the dictionary compile script to use `app/src/main/cpp/open_jtalk/src/mecab-naist-jdic` or a `tools/` copy; keep the compiled `assets/open_jtalk_dic` | Japanese synthesis still loads OpenJTalk on an arm64 emulator; APK shrinks by ~40 MB; script references updated |
| P0.5 | Security and hygiene | Move signing passwords out of `app/build.gradle.kts` into environment/local properties; ensure no keystore or credentials are tracked; confirm large logs are ignored, not deleted from user setups; decide *later* whether to rewrite git history (do not rewrite while PRs are open) | `git grep` finds no credentials; release build still signs locally with env vars |
| P0.6 | Build skeleton | Add `gradle/libs.versions.toml` and `build-logic` convention plugins (`neko.android.app`, `neko.android.library`, `neko.jvm.library`, `neko.test`), initially applied only by `:app`; add a ktlint/detekt check as a non-blocking first step | `:app` builds through the convention plugin; versions come from the catalog; no source changes |
| P0.7 | Metrics script | Script that records: APK sizes, asset sizes, top-20 file LOC, unit/instrumented test counts, model-id literal count, full-build time, CI time | Numbers stored in `phase-0-baseline.md`; later phases diff against it |

**Gate:** CI green on the baseline, behavior goldens pass, APK smaller with no behavior change, branch pushed. **Rollback:** every P0 change is a separate commit; no code moves yet.

### Phase 1 - Seams in place, still one Gradle module (≈1.5-2 weeks)

Goal: build every interface and single source of truth **in place** so the later module split is a mechanical move, not a redesign. The identity consolidation already described in [`docs/refactor/plan.md`](plan.md) and started in `SpeechModelIdentity`/`SpeechModelDefaults` is completed here.

| # | Task | Concrete work | Acceptance |
|---|---|---|---|
| P1.1 | Catalog and identity (S1) | Add a `domain/catalog` package with `ModelId`, `ModelSpec`, `ArtifactSpec`, `VoicePolicy`, `ModelCatalog`, `ModelSelection`, `normalizeStoredId`. Port the WIP identity files into it. Replace model-id literals/branches in the factory, service, prefs migration, UI model lists, onboarding/settings defaults, `VoiceDefinitions`, `KokoroVoiceCatalog` language mapping and `CheckVoiceData` locale claims. Unknown ids return an explicit outcome; the service - not the catalog - chooses fallback | Table-driven tests cover: 17 legacy routing cases, default/acceptance per model, unknown/removed ids, explicit over saved, Piper prefix carrying the voice, Pocket on-demand voice passthrough, no pref rewrite for unknown ids |
| P1.2 | Engine providers + environment (S2) | Add `EngineProvider`, `EngineEnvironment`, `EngineConfig`, `ModelArtifacts` and a registry list. Convert each backend to a provider; move construction out of the service (including the Paradee branch and bundled-Piper fallback). Remove prefs writes from the factory; make the OmniVoice reset a one-time migration. Remove the service allowlist and let capabilities in the spec express explicit-request rules | `:app` routing golden still constructs the same engine class for every input; deleting a provider from the registry makes only that model unavailable; service no longer references concrete engine classes |
| P1.3 | Voice and locale policy | One `VoicePolicy`/`LanguageCatalog` owns: default voice, accepted voice, language tag per voice, `Locale` materialization, the Android `Voice` list, the 45-locale claim list and the legacy language normalization. Service, UI and engines read it | One table-driven test reproduces every existing mapping in `voiceIdToLocale`, `voiceIdToLanguageTag`, `normalizeLanguage`, `KokoroLanguageResolver`, `KokoroVoiceCatalog.familyMeta` and `VoiceDefinitions`; `onGetVoices` output is byte-identical for installed voices |
| P1.4 | Settings port (S4) | Introduce `Settings`/`SettingsSnapshot`; implement `PrefsSettings` over the existing keys and defaults; inject a snapshot into `EngineConfig`. Engines stop constructing `PrefsManager`; screens receive the port via the app graph | The prefs keys and default values are unchanged (test asserts each key/default); a fake settings implementation drives service/coordinator tests; no `PrefsManager(context)` in engines |
| P1.5 | G2P facade (S3) | Introduce `G2p` + `G2pRouter` + `G2pResources`/`Logger` ports in place. Keep `Phonemizer.phonemize()` as the compatibility entry point and make it delegate. Split normalization/routing from language adapters without changing outputs; inject a fake `G2p` into the coordinator tests | All existing unit tests and executed-upstream oracle parity tests pass unchanged; the shipping entry point returns identical strings; no new `android.*` imports added |
| P1.6 | Pure audio extraction (S5, partial) | Extract float→PCM16, peak normalization, chunk iteration and range-offset math out of the pipeline into pure functions; verify against the byte-level cases in `before.md` (including `01800000`, `ff7f`, one `done`, cancellation yields `error`) | Host tests assert the exact byte sequences and callback order; the Android pipeline class only delegates |
| P1.7 | Composition root | Add `AppGraph` created in `Application`; provide settings, catalog, artifact store, engine registry, coordinator and repositories; remove direct `PrefsManager(context)` constructions from screens and singletons in favor of injected ports | One place constructs concrete types; a debug build with a fake engine/settings can run service logic; no behavior change |
| P1.8 | Architecture guard | Add the import-rule test from [3.3](#33-dependency-rules-enforced-by-a-test) over `src/main` with an explicit allowlist, and a move-only-PR checklist to `docs/refactor/` | Adding a forbidden import fails a JVM test in CI |

**Gate:** all P0 goldens + existing unit tests; on emulator: 17 routing cases, Piper end-to-end audio bytes, Kokoro preview, stop/cancel, blank text, legacy prefs migration; release R8 build; APK size unchanged from Phase 0. **Stop point:** this phase delivers most of the logical modularity; the tree is still one module but every seam exists and is tested.

### Phase 2 - Extract pure JVM modules (≈1-2 weeks)

Goal: give the fastest-changing, most testable code its own fast builds. This is mostly move-only plus import fixes.

| # | Task | Concrete work | Acceptance |
|---|---|---|---|
| P2.1 | `:core` JVM module | Move contracts (`TtsEngine`, `SynthesisRequest`, `TtsAudioSink`, capabilities), the catalog/policy, settings/artifacts interfaces and the logger facade. Use `api` vs `implementation` deliberately | `:core` has no Android dependency and its tests run on the JVM; catalog tests cover the identity table |
| P2.2 | `:g2p` JVM module | Move `engine/misaki` + espeak phone mapping + router. Replace `Context`/`assets` with `G2pResources`, `android.util.Log` with the logger port. Keep one Android-only adapter (the `android.icu` transliterator) behind an interface implemented in `:native` | `:g2p` is Android-free; the executed-upstream oracle/parity fixtures run as ordinary JVM tests in seconds; the old ad-hoc `kotlinc` harness is deleted |
| P2.3 | `:audio` JVM module | Move DSP helpers, `SentenceBuffer`, `DurationEstimator`, performance math. Keep them pure | JVM tests for chunking, normalization, sentence rules and duration; the pipeline adapter in `:app` consumes them |
| P2.4 | Test and documentation cleanup | Move fixtures to `src/test/resources`, delete superseded host instructions, update `docs/refactor/behavior.md`, keep device-only tests where they belong | A new contributor can run `./gradlew :core:test :g2p:test :audio:test` without a device; docs match reality |

**Gate:** the three JVM test tasks pass fast and in CI; app still builds for all ABIs; all Phase 1 device gates pass unchanged; build-time and test-time deltas are recorded. **Rollback:** move commits are revertible independently.

### Phase 3 - Android modules and a thin service (≈2-3 weeks)

Goal: separate platform adapters from policy and make the service a mapping layer.

| # | Task | Concrete work | Acceptance |
|---|---|---|---|
| P3.1 | `:runtime-onnx` | Move `OnnxRuntimeManager`/`OrtModelLoader` behind `OnnxSessions`; keep session keys and release semantics | Existing ONNX managers tests pass; engines receive sessions through the environment |
| P3.2 | `:native` | Move JNI wrappers and CMake out of `:app`; implement `EspeakG2p`, `OpenJtalkReader`, `AssetResources`, transliteration adapter; keep the arm64/x86_64 ABI gate | All ABIs build; eSpeak/OpenJTalk load on device; v7a build has no OpenJTalk symbols and still works |
| P3.3 | `:data` | Move prefs implementation, artifact store/installer/downloader, Piper/Pocket/Kokoro voice repositories and asset extraction; remove network and filesystem concerns from engines and UI | Download/resume/delete tests pass; install state matches on device; UI uses repositories only |
| P3.4 | `:engines` | Move all backends into `engines/<family>/`; each exposes a provider; remove `Context`, prefs and hard-coded paths; inject `ModelArtifacts`/`EngineConfig`/`G2p`/`OnnxSessions` | Each engine compiles only against `:core`/`:g2p`/`:audio`/`:native`/`:runtime-onnx`; the provider list is the only registration point; per-model behavior unchanged |
| P3.5 | `:service` | Move `NekoTtsService`, `CheckVoiceData`, `GetSampleText`, `InstallVoiceData`, `SynthesisCoordinator`, preview speaker, notification and diagnostics. Service methods map framework params/results only | Coordinator tests cover readiness, fallback, stop, blank text and model-switch race with fakes; the service class drops below ~300 LOC |
| P3.6 | `:app` | Manifest, `Application`, `MainActivity`, `AppGraph`; only module allowed to import everything | The module graph is enforced by Gradle; app assembles; R8 release installs and speaks |

**Gate:** the full device matrix from [5.2](#52-device-and-emulator-gates) passes on the refactored build; release R8 build; ARMv7 APK; memory-pressure path; per-engine release gates untouched. Record before/after APK size, cold start and first-audio latency for one baseline engine (Piper Amy Low) to prove no regression.

### Phase 4 - UI flows and feature boundaries

Use the [screen-by-screen UI plan](UI_FLOWS.md) for the navigation graph, current side effects, proposed ownership, and acceptance checks for **all six destinations**. These changes can start inside `:app`; a new module or ViewModel per screen is not a prerequisite.

- **First behavior-neutral slice:** extract the Downloads list around the existing cards; preserve cancellation, retry and removal behavior. Then share observed installation state with onboarding and Settings, without merging their save behavior.
- **First correctness slice:** characterize the [Pocket cloning handoff](UI_FLOWS.md#voice-cloning-from-the-tap-to-a-usable-voice). A confirmed recording currently crosses navigation as a path that Recorder disposal can delete. Transfer ownership before navigation; handle file uploads through the same clone operation.
- **Gates:** shell launch/Back/tab restore, selection and write timing, support intents, accessible card actions, device preview routing, and record/upload → clone → select → preview → delete. Keep real platform checks; a screenshot is not a lifecycle test.

### Phase 5 - Optional graduation (decision gate only)

After Phase 3/4, use the recorded metrics to decide whether any of these are worth it: per-engine modules for experimental LiteRT backends, Play App Bundle + asset packs (only if Play distribution is intended), moving large bundled dictionaries to first-run downloads, a `:catalog` module split from `:core`, or KMP (expected: no). Each decision gets one paragraph in the metrics doc; default is to do nothing.

### Suggested stacked-PR sequence

```text
refactor/baseline                 P0.1 checkout + tag; no behavior change
  -> pr/refactor-p0-guards        P0.2-P0.7 CI, assets, build skeleton
  -> pr/refactor-p1-catalog       catalog + identity + tests
  -> pr/refactor-p1-engines       providers + environment + coordinator
  -> pr/refactor-p1-ports         settings, G2P facade, audio, graph
  -> pr/refactor-p2-jvm-modules   :core, :g2p, :audio
  -> pr/refactor-p3-android       :native, :data, :engines, :service, :app
  -> pr/refactor-p4-ui            state holders + UI tests
```

Each PR should be independently green and reviewable; the Phase 1 catalog PR is the largest logical change but touches mostly declarative code.

---

## 5. Verification: freezing behavior while moving code

The repository already has the right instincts - evidence before claims, per-task verification, ADRs for decisions. The refactor should reuse that evidence as its regression suite rather than invent a new process.

### 5.1 The behavior contract to freeze

From [`docs/refactor/mobile-contract.md`](mobile-contract.md), [`docs/refactor/engine-dependencies.md`](engine-dependencies.md) and [`docs/adr/ADR-006-additive-model-backends.md`](../adr/ADR-006-additive-model-backends.md):

| Area | Must stay identical |
|---|---|
| Preferences | private prefs name, keys (`current_model`, `current_voice`, `cpu_threads`, `speech_speed`, ...), defaults (`kokoro_v1.0`, `af_heart`), legacy alias handling (`misaki`, `espeak`, `libtashkeel`, ...), no rewrite for unknown ids |
| Model selection | explicit request id beats saved pref; `piper_` prefix carries the voice; removed OmniVoice resets to Kokoro; unknown saved id falls back to Kokoro; Paradee stays unreachable unless its debug gate is on |
| Voice selection | requested preview voice, then request voice, then saved voice, with Pocket's on-demand loading rule; default voice per model |
| Callback contract | `start(sampleRate, ENCODING_PCM_16BIT, 1)`, mono PCM-16 little-endian, chunks <= `maxBufferSize`, exactly one `done` on success, `error` (no `done`) on cancellation/failure, blank text = `start` + `done` |
| Fallback | bundled Piper Amy Low when the selected engine is not initialized; explicit request failures use the same fallback; no persistent settings change |
| Languages | the 45-locale claim list, `onGetVoices` names, `onIsLanguageAvailable` behavior for ISO2/ISO3 inputs |
| Engine behavior | same engine class per model id; same sample rates, voice ids, graph order and text processing |
| Preview | namespaced `previewVoice` parameter, selected audio stream and speaker routing |

### 5.2 Device and emulator gates

These already exist and should be run unchanged after every phase that touches service, engines or routing. They require the model weights and an emulator/device; the baseline evidence paths are in the docs.

| Gate | Artifact | What it proves |
|---|---|---|
| 17-case legacy routing | [`LegacyRoutingDeviceTest`](../../app/src/androidTest/java/com/nekospeak/tts/engine/LegacyRoutingDeviceTest.kt), [`legacy.json`](../../app/src/androidTest/assets/engine_vectors/legacy.json) | selection/legacy/unknown/Piper-prefix behavior with the real factory |
| Pipeline callback bytes | [`EndToEndSynthesisTest`](../../app/src/androidTest/java/com/nekospeak/tts/engine/EndToEndSynthesisTest.kt) | exact PCM bytes, state machine, cancellation |
| Piper end-to-end | `EndToEndSynthesisTest#testPiperEngineProducesAudio` | real model -> non-empty audio bytes |
| Kokoro preview | `KokoroPreviewDeviceTest` | system-preview path, sample rate/voice wiring |
| Session lifetime | `OnnxSessionLifetimeTest` | no use-after-release in `OnnxRuntimeManager` |
| Download/install | `ModelDownloadDeviceTest` | catalog, resume, size validation |
| Service failure | `ParadeeServiceFailureTest`, `RegisteredEngineDeviceTest` | error paths and engine registration |
| Memory pressure | `MemoryTest`, `MemoryStressTest` | cache eviction and trim behavior |
| Language frontends | `PhonemizerEntryPointTest`, `*InstrumentedTest` | on-device entry-point behavior after moves |

### 5.3 Per-phase gate matrix

| Phase | Host/JVM | Build | Device/emulator | Stop condition if red |
|---|---|---|---|---|
| P0 | existing unit tests + new goldens | debug + androidTest + release R8 | routing + pipeline + Piper + Kokoro preview | revert the offending P0 commit; no source moves yet |
| P1 | catalog/identity/voice/settings/pipeline tests; coordinator tests with fakes | all of the above | full 17-case routing, Piper, Kokoro preview, stop, blank, legacy prefs update | revert the seam; keep the tests |
| P2 | `:core`, `:g2p`, `:audio` tests in CI | all ABIs + release | same device gate as P1 (moves must not change behavior) | revert the module extraction PR |
| P3 | coordinator + data + port tests | all ABIs + release + ABI matrix | full 5.2 matrix on a fresh install and on an upgrade install | revert the module PR; keep the tests |
| P4 | screen/state-holder tests | debug + release | TalkBack/a11y checklist, UI screenshots, preview | revert the UI PR |

### 5.4 Metrics to track (baseline recorded in Phase 0)

| Metric | Baseline today | Target |
|---|---|---|
| Gradle modules | 1 | 4 after Phase 2 (`:app`, `:core`, `:g2p`, `:audio`), 10 after Phase 3 |
| Main Kotlin files / LOC / functions | 114 / 31,701 / 859 | split, no net growth from moves |
| Top file LOC (non-table) | 1,830 (`PocketTtsEngine`) | <= 600 after Phase 3 splits (`CutletTables`, `HeG2pTables`, `KoG2PData` remain deliberate data tables) |
| Model/voice-id literal lines | 196 lines / 22 files | one catalog module + tests; call sites use typed ids |
| Unit test files / methods | 43 / 255 (JUnit, Android stubs) | pure-JVM suites for core/g2p/audio + coordinator, all in CI |
| Instrumented test files / methods | 32 / 116 (device/weights required) | reduced to integration gates only |
| CI workflows | 0 | at least 1 (unit tests + assembleDebug); optional emulator job |
| Universal debug APK | 288.6 MB | -40 MB after P0; asset strategy decided in P5 |
| arm64 debug APK | 218.5 MB | -40 MB after P0 |
| APK packaged assets | 134.7 MB raw (see appendix) | no build-only dictionaries; large runtime assets considered for first-run download in P5 |
| Tracked asset content | 499 files / 373.5 MB | no growth; move model weights to release artifacts/LFS when practical |
| Host test time | ad-hoc `kotlinc`, not in CI | `./gradlew :core:test :g2p:test :audio:test` in seconds |
| Full debug build time | record in P0 | not slower after Phase 2; record per phase |

### 5.5 Evidence convention

Follow the existing pattern: each phase lands a `docs/refactor/implementation/phase-N-*.md` with the exact commit, commands, exit codes, APK/test artifact hashes, screenshots/logcat paths and a clear table of what was and was not proven. Do not mark a gate green from a host test when the contract calls for a device observation; state `not measured` explicitly, as the existing docs do.

---

## 6. Risks and mitigations

| # | Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|---|
| R1 | Uncommitted/mid-flight work is lost or conflicts during moves | High | High | P0.1 checkpoint + push + tag before any move; freeze other worktrees; move-only commits; no rebases across the refactor |
| R2 | G2P fidelity regression during extraction | Medium | High | Move-only changes; oracle/parity fixtures run before and after; no logic edits in move commits; device entry-point test |
| R3 | Hidden behavior changes in selection/voice/prefs | Medium | High | Table tests derived from `mobile-contract.md`; 17-case routing golden; no ID/key renames; explicit-unknown outcomes |
| R4 | Release/R8/ABI breakage | Medium | High | `assembleRelease` + ABI splits every phase; keep `jniLibs` and CMake untouched until P3; ARMv7 gate |
| R5 | Only an emulator is available | High | Medium | Host fakes for policy; emulator for routing/callbacks; mark audio-quality claims unverified; do not substitute emulator success for device sound |
| R6 | Refactor makes iteration slower (more modules) | Medium | Medium | 10-module cap; convention plugins; measure build time per phase; stop after Phase 2 if the split does not pay off |
| R7 | Scope creep into new backends/features | High | Medium | Behavior-neutral rule; separate branches for model work; ADR-006 gates stay in force |
| R8 | Asset relocation breaks OpenJTalk/extraction | Low | High | Only remove the build-only CSV copy + tar.gz; verify fresh-install extraction on arm64; keep the compiled dictionary and its revision logic |
| R9 | ADR-006 conflict | Low | Low | Add ADR-007 for the refactor decision; keep ADR-006 for backend scope |
| R10 | Upstream/PR divergence | Medium | Medium | Land on the local branch first as stacked PRs; merge upstream separately; do not rewrite history while PRs are open |

---

## 7. Open decisions for the maintainer

| # | Question | Recommendation | Effect if deferred |
|---|---|---|---|
| D1 | Land on top of the current dirty branch (checkpoint) or start from a clean upstream? | **Checkpoint `fix/all-github-issues` and branch from it.** Starting from `main` would discard 149 commits of G2P/engine work | Blocks Phase 0 |
| D2 | Push the checkpoint branch to `origin`? | **Yes**, so the refactor is backed up and reviewable | Local-only risk |
| D3 | Is Play Store distribution planned, or GitHub releases only? | Not needed for the plan, but it decides App Bundle/asset-pack work in P5 | Only affects P5 |
| D4 | Is a physical device available for gates? | **Prefer a real device for the audio/Piper gates**; emulator is enough for routing/callback/migration | Quality claims stay unverified |
| D5 | Appetite: Phase 1 only, through Phase 2, or full Phases 1-4? | **Do Phase 0 + 1, then re-evaluate with metrics.** Phase 1 removes the largest coupling with the least structural risk; Phase 2 is a fast-follow because G2P velocity matters | No blocker; phases are independent |
| D6 | Accept first-run download of large dictionaries/high-quality voices to shrink the APK? | Defer to P5; no need to decide now | Keeps P0 scope small |
| D7 | Split per-engine Gradle modules now? | **No.** Revisit only if engine count/contributors grow or a backend needs an independent release gate | Avoids build-file churn |
| D8 | Who owns G2P fidelity verification during P2 moves? | Name an owner (human or agent) and require oracle evidence before accepting the move | Could silently regress pronunciation |

---

## 8. Appendix

### A. Current hotspots (main Kotlin)

*LOC counts below are content-line counts; `wc -l` reports one fewer per file.*

| File | LOC | Category |
|---|---|---|
| `engine/pocket/PocketTtsEngine.kt` | 1,830 | engine + DSP + voice store |
| `NekoTtsService.kt` | 1,094 | Android adapter + domain policy |
| `engine/Phonemizer.kt` | 1,024 | G2P router/normalizers |
| `engine/misaki/HeG2P.kt` | 919 | language rules (deliberate) |
| `engine/misaki/Lexicon.kt` | 836 | dictionary logic |
| `engine/moss/MossNanoEngine.kt` | 765 | engine |
| `engine/KokoroEngine.kt` | 763 | engine |
| `ui/viewmodel/VoicesViewModel.kt` | 762 | UI + data orchestration |
| `ui/screens/SettingsScreen.kt` | 731 | UI + prefs |
| `ui/screens/OnboardingScreen.kt` | 678 | UI + catalog |
| `data/ModelRepository.kt` | 662 | catalog + transport |
| `engine/misaki/KoG2P.kt` | 688 | language rules (deliberate) |
| `engine/misaki/G2P.kt` | 653 | English frontend |
| `engine/misaki/KoG2PData.kt` | 657 | data tables (exempt) |
| `engine/misaki/CutletTables.kt` | 630 | data tables (exempt) |
| `engine/misaki/HeG2pTables.kt` | 625 | data tables (exempt) |
| `ui/screens/VoicesScreen.kt` | 638 | UI + preview |
| `ui/screens/VoiceRecorderScreen.kt` | 559 | UI |
| `engine/supertonic/SupertonicEngine.kt` | 565 | engine |

### B. Build and packaging facts measured on the analyzed tree

| Fact | Value |
|---|---|
| Universal debug APK | 288.6 MB; arm64 debug 218.5 MB; README release v1.5.0 universal 138 MB |
| APK assets (universal debug) | 134.7 MB raw: `open_jtalk-1.11` 113.4 MB (24.9 MB compressed), `open_jtalk_dic` 107.1 MB (27.1 MB compressed), `piper` 63.3 MB (58.5 MB compressed), `misaki` 34.5 MB, `espeak-ng-data` 18.6 MB, top-level JSON/tar files 134.7 MB total (30.4 MB compressed) |
| Duplicate build inputs | CSV dictionary in both `assets/open_jtalk-1.11/mecab-naist-jdic` and `cpp/open_jtalk/src/mecab-naist-jdic`; `assets/open_jtalk-1.11.tar.gz` also packaged |
| Tracked content | 1,136 files, 514 MB total blob bytes; `.git` pack 228 MB; build tree 2.1 GB |
| Toolchain | Gradle 9.2.0, AGP 8.13.2, Kotlin/Compose 2.3.21, JDK 17 bytecode, compileSdk 35, minSdk 26 |
| ABI | splits for armeabi-v7a + arm64-v8a + universal; OpenJTalk native only on arm64-v8a/x86_64 |
| Tests | 43 JVM unit files; 32 instrumented files; no CI; JaCoCo tied to connected tests |
| Signing | keystore file gitignored, but passwords hard-coded in `app/build.gradle.kts` |

### C. Prior evidence this plan builds on

| Document | Use in this plan |
|---|---|
| [`docs/refactor/plan.md`](plan.md) | identity-consolidation intent and the additive-backend stance -> Phase 1.1 |
| [`docs/refactor/behavior.md`](behavior.md) | host harness + Kokoro/Matcha baseline -> Phase 0.3 goldens |
| [`docs/refactor/engine-dependencies.md`](engine-dependencies.md) | shared vs model-specific responsibilities -> seam catalogue |
| [`docs/refactor/mobile-contract.md`](mobile-contract.md) | behavior contract -> 5.1 freeze list |
| [`docs/refactor/implementation/before.md`](implementation/before.md) | 10-assertion factory/pipeline harness -> Phase 0.3 |
| [`docs/refactor/implementation/legacy-device-after.md`](implementation/legacy-device-after.md) | 17 routing cases passing on API 36 emulator -> P1/P3 gate |
| [`docs/adr/ADR-006-additive-model-backends.md`](../adr/ADR-006-additive-model-backends.md) | backend scope, IDs preserved, metadata ownership -> constraints |
| [`TASKLIST.md`](../../TASKLIST.md) | red-build history and verification discipline -> Phase 0 gates |

### D. Vocabulary (from the codebase-design skill)

| Term | Meaning here |
|---|---|
| **Module** | Anything with an interface and an implementation: a Gradle module, package or class |
| **Interface** | Everything a caller must know: signatures plus invariants, ordering, errors, configuration and performance expectations |
| **Seam** | The place where a module's interface lives and behavior can change without editing callers |
| **Adapter** | A concrete implementation of an interface at a seam (production or fake) |
| **Deep** | A small interface hiding a large implementation; the caller/test learns little and gets a lot |
| **Leverage / locality** | What callers gain / where change and verification concentrate |

### E. How this analysis was produced

Read-only: full source tree (`app/src/main/java`, `cpp`, tests and fixtures), Gradle files, assets inventory, APK content listing, git history/status/remotes/worktrees, ADRs and `docs/refactor/*`. Quantitative counts came from scripts over the tracked/working tree at the analyzed state; no build, device or model run was performed for this document. Where a claim depends on a device observation, the existing evidence doc is cited and the gap is marked.

---

**Next action:** approve Phase 0 (D1/D2 first) and, in parallel, decide D5 (how far to go). No code has been moved by this plan.

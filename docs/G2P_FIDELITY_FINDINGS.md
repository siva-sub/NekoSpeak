# G2P fidelity findings

Records defects found while making the misaki/Kokoro G2P ports byte-exact, and the
method lessons that found them. Written so the same failures are not re-learned.

Every entry below was reproduced from evidence, not inferred from reading code.

## 1. Defects found

### 1.1 The OpenJTalk JNI layer was silently dead

`System.loadLibrary("openjtalk")` loaded a library with **no JNI entry points**, so
`initialize()` threw `UnsatisfiedLinkError`, `isReady()` was permanently `false`, and
every call site quietly fell through to eSpeak.

Cause: a filename collision.

```cmake
add_library(libopenjtalk SHARED IMPORTED)   # the prebuilt pure open_jtalk
set_target_properties(libopenjtalk PROPERTIES IMPORTED_LOCATION .../jniLibs/${ANDROID_ABI}/libopenjtalk.so)

add_library(openjtalk SHARED openjtalk_wrapper.c)   # JNI wrapper, default output libopenjtalk.so
```

Both produce `libopenjtalk.so`. AGP's native-lib merge keeps one and discards the
other; the prebuilt won and the 37 KB wrapper was dropped.

Evidence: the packaged `lib/arm64-v8a/libopenjtalk.so` exported **zero**
`Java_com_nekospeak_tts_engine_OpenJtalkWrapper_*` symbols (only `__cxa_*` C++
runtime), and no build output anywhere contained a wrapper `.so` with JNI symbols.

Fix: give the wrapper a unique output name and load that.

```cmake
set_target_properties(openjtalk PROPERTIES OUTPUT_NAME "openjtalkjni")
```

```kotlin
System.loadLibrary("openjtalkjni")
```

Do NOT patch the prebuilt's `DT_SONAME` instead; that is fragile surgery on a
vendored binary.

**Consequence that had been misreported:** Japanese was believed to route
"cutlet for kana, OpenJTalk for kanji". Because this layer never loaded, the real
behaviour was **cutlet for kana, eSpeak for kanji**. Any code comment claiming
OpenJTalk "handles Kanji and kana" was false.

### 1.2 The bundled OpenJTalk dictionary could not read kanji

`assets/open_jtalk_dic/sys.dic` was compiled **without OpenJTalk's accent and chain
columns**. Its raw MeCab feature for `世界` ended `セカイ,セカイ,,` instead of the
`...,セカイ,セカイ,1/3,C1` that NJD requires. With those columns absent, NJD corrupted
every kanji node: `read`/`pron` both became `、` and POS became `記号`.

Observed on device: `textToKana("世界") == "、"`, `textToKana("東京") == "、"`. Kana-only
input happened to survive; kanji never did.

It was a plain mecab-naist-jdic output rather than an OpenJTalk dictionary.
Diagnosed by size too: bundled `sys.dic` 84,213,287 and `matrix.bin` 3,897,636
(1377x1377) versus the canonical build's 103,073,776 and 3,792,262 (1396x1396).

Fix: recompile from the source CSV already committed in the repo
(`assets/open_jtalk-1.11/mecab-naist-jdic/naist-jdic.csv`, whose first line
`——,5,5,109,記号,一般,*,*,*,*,——,——,——,*/*,*` shows the accent columns are present):

```bash
mecab-dict-index -d . -o . -f UTF-8 -t UTF-8 naist-jdic.csv
```

`matrix.bin`, `char.bin` and `unk.dic` then match pyopenjtalk 0.4.1's canonical
`open_jtalk_dic_utf_8-1.11` byte-for-byte (sha256); `sys.dic` is content-verified by
probe. Verified readings after the fix: `世界 -> セカイ`, `東京 -> トウキョウ`,
`新聞 -> シンブン`, `こんにちは世界 -> [コンニチハ/コンニチワ][セカイ]`.

### 1.3 The `androidTest` source set did not compile, then could not dex

Two independent breakages, both pre-existing:

- Compile: two files used `@RunWith(AndroidJUnit4::class)` without importing
  `org.junit.runner.RunWith`; `EndToEndSynthesisTest` extended the long-removed
  `android.test.InstrumentationTestCase`; `JaG2pNativeInstrumentedTest` referenced a
  class that did not exist.
- Dex: `OpenJtalkLoadTest.kt` had 9 method names containing spaces
  (`` fun `some name`() ``). D8 fails **module-wide**: `Space characters in SimpleName
  ... not allowed prior to DEX version 040`.

Effect: no instrumented test could run at all. This is what made 1.1 and 1.2
invisible — there was no working test that could have observed either.

### 1.4 Tests that could not fail

Removed, because they passed with the code deleted:

- `ZhG2pNativeUnitTest` built a local `mapOf(...)` and asserted it against itself,
  asserted `2 != 4`, and asserted `isNotEmpty()` on results that even the
  character-by-character fallback satisfies.
- `JaG2pNativeUnitTest` tested a class that did not exist and asserted only that its
  own hardcoded kana table was non-empty and that a string literal contained kana.
- `KoG2pNativeUnitTest` / `HeG2pNativeUnitTest` asserted local arithmetic or the
  output of the shortcut implementation being replaced.

The unit-test count **fell** from 213 to 205 when these were removed. That is the
honest direction: real parity coverage lives in the oracle-backed parity tests.

### 1.5 Orphaned ports

Whole ports existed with **zero callers** while the app ran on hand-rolled shims.
`ZhG2P`, `KoG2P`, `ViG2P`, `HeG2P` and `JaG2P` were each unreachable, and
`Phonemizer` used `ZhG2pNative` (ICU `Transliterator("Han-Latin")` plus a 16-word
phrase list), `KoG2pNative`, `ViG2pNative` and `HeG2pNative` instead. `MisakiToPiperIPA`
was orphaned *and* wrong-direction: Piper correctly feeds raw eSpeak to its
`phonemeIdMap`, so applying a misaki→Piper conversion would have corrupted it.

Lesson: a port with no caller is not a port. After wiring each faithful
implementation, grep for the shim it replaced and delete it, along with its tests.

### 1.6 Missing eSpeak data terminated the instrumentation process

On the OnePlus CPH2663 (Android 16), the entry-point test died with a JIT-thread
SIGSEGV and an empty JUnit failure. That did **not** establish that Hindi conversion
crashed: the test constructed `Phonemizer` without calling its suspend `load()`.
The fresh test sandbox therefore had no `espeak-ng-data`. Production
`KokoroEngine.initialize()` calls `load()` before phonemization.

`espeak_wrapper.c` passed `options=0` to `espeak_Initialize`. The bundled header
explicitly provides `espeakINITIALIZE_DONT_EXIT` to prevent exit on missing data.
Disassembly of the shipped arm64 `libttsespeak.so` confirms a call to `exit(1)`
on initialization error unless bit 15 is set. The device also recorded the app
process exiting with status 1.

Controlled reproduction: with the original APK and `coverage=false`, the targeted
entry-point test reported `Process crashed`. Changing **only** the native option
to `espeakINITIALIZE_DONT_EXIT` made the same test finish normally with an assertion:
`NO PHONEMES ... [hi in='नमस्ते' out='']`. Coverage settings and clearing unrelated
apps were not the fix. The exact cause of the accompanying ART/JIT-thread signal
was not independently identified; the native process-exit path was.

The bundled eSpeak returned sample rate **0** on that failure. `initializeSafe()`
previously treated `>= 0` as success and logged it as initialized. Success now
requires a positive sample rate; failure remains retryable and returns `-1`.
The entry-point tests now follow production's `load()` sequence and compare
strings against executed upstream fixtures, rather than only checking non-empty
or unequal results. `EspeakInitializationTest` separately exercises the missing-data
JNI boundary even when the Kotlin wrapper's initialization cache is warm.

### 1.7 Japanese first-call readiness and label parsing

Running `PhonemizerEntryPointTest#japaneseHanMatchesUpstreamOnFirstCall` alone in
a fresh instrumentation process produced `世界 -> xxxxsilseka`, not `sekai`.
The global readiness check ran **before** accessing the lazy OpenJTalk wrapper,
so initialization happened only when falling back to full-context labels.
Both label parsers then selected `prevprev` rather than `current` from
`prevprev^prev-current+next=nextnext/A:...`.

The Japanese route now accesses the lazy wrapper directly; its `textToKana`
method already guards failed initialization. The label fallback delegates to
that wrapper's single parser, which selects `current`, removes `sil`/`xx`,
and represents `pau` as a space. The standalone cold-process test and the
public label-conversion regression both pass on device.

### 1.8 Language-marker cleanup deleted real Russian phonemes

The executed oracle produced `привет -> prʲivʲˈet`; the shipping entry point
returned `prʲivʲ`. `EspeakWrapper.cleanPhonemes` removed a stress mark followed
by any two ASCII letters, incorrectly treating `ˈet` as language metadata.
The upstream phonemizer identifies language flags by parentheses, not stress.
Removing the stress-based alternative preserves the Russian ending and retains
explicit marker removal. The old unit test asserting that `ˈru`/`ˈen` must be
removed encoded the wrong contract; it now checks preservation, alongside an
exact Russian regression.

#### Focused verification (2026-09-23, CPH2663 / Android 16, `<device-serial>`)

- `EspeakInitializationTest` alone: **1/1 passed**, missing-data JNI returns and
  valid data can subsequently initialize and phonemize.
- `PhonemizerEntryPointTest#japaneseHanMatchesUpstreamOnFirstCall` alone:
  **1/1 passed**, including five existing upstream bridge fixtures.
- `EspeakInitializationTest,PhonemizerEntryPointTest`: **9/9 passed**, both with
  default runner options and explicitly with `-e coverage true`.
- Full JVM suite: **236 tests, zero failures/errors/skips** (39 XML suites).
  Builds used JDK 21, in-process Kotlin and disabled incremental compilation
  after the existing daemon/cache failure recurred. These changes were command
  flags, not a repository-wide build-policy change.

Representative asserted device outputs: Hindi `नमस्ते -> nəmˈʌsteː`, Japanese
`世界 -> sekai`, Chinese `世界 -> ʂɨ↘ʨje↘`, Russian `привет -> prʲivʲˈet`.
The new fixture generator is `scripts/g2p/gen_entry_point_fixtures.py`, run with
`$HOME/oracle312/bin/python`; Japanese reuses the existing bridge fixture file.

Re-run each device selection above with:

```sh
adb -s <device-serial> shell am instrument -w -r -e class \
  'com.nekospeak.tts.engine.PhonemizerEntryPointTest#japaneseHanMatchesUpstreamOnFirstCall' \
  com.nekospeak.tts.dev.test/androidx.test.runner.AndroidJUnitRunner
```

These are frontend/initialization checks, not a claim that the full instrumented
suite, audio synthesis, or the remaining G2P review backlog is complete.

### 1.9 English tokenizer failed on Android while JVM parity tests passed

The 2026-09-23 pronunciation regression reproduced `NekoSpeak -> ekoSpeak` and
ordinary English sentences returned almost unchanged. `EnPerfIsolationTest`'s
bare G2P call finally exposed `PatternSyntaxException` at `SpacyTokenizer.kt`:
the generated URL pattern starts with Java's `(?U)` flag. Android's ICU rejects
that syntax. It also rejects `Pattern.UNICODE_CHARACTER_CLASS` as an integer
flag (confirmed by the first attempted repair); Unicode classes are already its
default. The portable constructor probes flag support and compiles the same
pattern without the flag on ICU. Do not delete Unicode behavior on the host JVM.

The outer catch filtered ordinary spelling through the phoneme vocabulary, which
made a broken frontend produce plausible but wrong sound. The lazy G2P initializer
never completed, so every call repeated setup. Previous non-empty-output latency
measurements were therefore not proof of successful G2P inference. The catch now
throws a contextual failure rather than inventing phonemes from spelling.

English sentences also now reach the POS tagger together rather than one word at
a time. The engine, not the frontend, owns long-phoneme chunking. Runtime tests
compare exact outputs from executed upstream; see `KokoroPronunciationTest` and
`english_routing.json`. Device acceptance remains recorded in `TASKLIST.md`, not
implied by these implementation notes.

### 1.10 BART file presence was mistaken for inference compatibility

Inspected the actual downloaded ONNX graphs: encoder needs `input_ids` AND
`attention_mask`; decoder needs `input_ids`, `encoder_hidden_states`, and
`encoder_attention_mask`. The old wrapper supplied different names and no masks.
Its vocabulary mapping also added four to strings that already included the four
reserved slots. Its loop used the 64-position capacity instead of upstream's
20-token generation default. A shadowed tensor handle escaped final cleanup.

The repaired wrapper follows the inspected graph contract, preserves reserved
indices and uses scoped tensor/result lifetimes. Executing the downloaded US
ONNX bundle on the host gives `NekoSpeak -> nˌɛkəspˈik`, matching the original
PeterReid checkpoint. On-device entry-point parity is a separate gate.

### 1.11 eSpeak tie markers are model-specific

Misaki asks eSpeak for `tie='^'`; the old JNI always used plain IPA, so mapping
keys such as `a^ɪ` never matched. The JNI now accepts an opt-in tie argument.
Device test: `time` contains `a^ɪ` with ties and no caret by default, with identical
remaining IPA. Piper/Kitten retain the default raw inventory. The nine existing
multilingual entry-point tests still passed after this JNI change.

## 2. Method lessons

These caught every defect above. Each one is a rule, stated as the failure it prevents.

1. **Execute upstream; never transcribe it.** Every table and every expected value
   must come from running the original. This session lost time to visually identical
   characters twice: `ɳ`/`ɱ` vs `ɻ`/`ɹ`, and `U+0319` vs `U+0329` (correct is
   `U+0329`). Emit non-ASCII as `\uXXXX` escapes.

2. **"It builds" is not "it works".** Two of the three defects in §1 survived because
   a green build was taken as evidence. Compiling proves syntax; it does not prove a
   library loaded, a dictionary was valid, or a test executed.

3. **A test that cannot fail is worse than no test,** because it licenses confidence.
   Before trusting a test, ask what implementation would make it fail.

4. **Verify a fix with the same check that found the bug.** `nm -D` found the missing
   JNI symbols; `nm -D` proves they are now present. A different, weaker check is not
   confirmation.

5. **Silent degradation hides dead code.** OpenJTalk failing over to eSpeak produced
   plausible audio, so nobody looked. Failures must be loud: log at ERROR with the
   reason, and log when a call site degrades.

6. **Suspect corrupt build caches before believing compiler errors.** A failed build
   reported `Unresolved reference` for a function that was correctly declared; the
   real error was `Could not close incremental caches`. Fix: `rm -rf app/build/kotlin`
   and rebuild. The harmless-looking
   `Falling back to non-incremental compilation (IC_FAILED_TO_CLOSE_CACHES)` warning
   was this same corruption degrading under concurrent builds.

7. **Give each isolation lane its own files.** Five parallel writers to one tree cost
   more than it saved. Parallel lanes need disjoint ownership, and the shared
   integration point (here `Phonemizer.kt`) should stay with the integrator.

8. **Budget concurrency for the machine, not the task list.** Five concurrent Gradle
   builds on a 15 GB box drove load average to 20 with active swap (43 MB/s in),
   stretching builds from ~90 s to >4 min. Two lanes plus `--max-workers=1` was stable.

## 3. Environment gotchas

- **`/tmp` is a 7.5 GB tmpfs on this machine.** The ~6.4 GB oracle venv
  (`torch` + `transformers` arrive via `misaki[en]`) filled it to 97% and stalled a
  lane on a hung download. The venv now lives at `$HOME/oracle312`, with
  `/tmp/oracle312` symlinked to it so existing commands keep working.
- **`scripts/` is in `.gitignore` (line 57).** Anything generated there is therefore
  invisible inside git worktrees, which is where parallel lanes run. The oracle
  harness is force-added (`git add -f scripts/g2p/...`); do the same for any new
  generator that must be reproducible.
- **Python 3.14 cannot run the ja/ko oracle.** No wheels for `pyopenjtalk`/`mojimoji`,
  and `blis`/`thinc` fail to compile. Use the Python 3.12 venv.
- **`unzip` is not installed.** Use `python3 -c "import zipfile; ..."` to inspect APKs.

## 4. Provenance of generated assets

Generated tables are derived from upstream projects and carry their licences. Each
generated asset records its source and regeneration command next to its generator in
`scripts/g2p/`.

| Asset | Derived from | Licence |
| --- | --- | --- |
| `assets/misaki/zh/*` (readings, phrases, jieba, finalseg, syllables) | pypinyin, jieba | MIT |
| `assets/misaki/vi/*` (G2P tables, charsets, currency, ...) | underthesea + misaki `vi_cleaner` | see upstream |
| `assets/misaki/g2pkc/cmudict.tsv` | NLTK cmudict | see upstream |
| `assets/misaki/pos/en_pos_tagger.bin` | spaCy `en_core_web_sm` | MIT |
| `assets/open_jtalk_dic/*` | mecab-naist-jdic via OpenJTalk | BSD-style |
| `CutletTables.kt`, `KoG2PData.kt`, `HeG2pTables.kt`, `EspeakG2pMapping.kt` | misaki | Apache-2.0 |

Upstream pins: misaki `fba1236595f2d2bf21d414ba6e57d25256afada3`,
kokoro `dfb907a02bba8152ca444717ca5d78747ccb4bec`. Rebuild via `scripts/g2p/oracle_env.sh`.

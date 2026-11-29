# Misaki: expanded shipping audit and query cost

## What was compared

3,173 fixture rows went through the Android Kokoro frontend (`load → phonemize → tokenize`), with an unmodified installed app as the control. Independent expected phone strings are projections of the checked-in upstream-generated corpora, not a fresh execution of upstream HEAD. Misaki pin: `fba1236595f2d2bf21d414ba6e57d25256afada3`; Kokoro v1 vocabulary reference: the 114-entry test table pinned against the model config. The survey uses synthetic/public test text only. Multiple fixtures can contain the same text; these are rows, not 3,173 independent speakers or accuracy samples.

| Corpus / comparison | Rows | Before exact | After exact |
|---|---:|---:|---:|
| US English POS + currency | 32 | 32 | 32 |
| US English tokenizer sentences (upstream null fallback) | 235 | 189 | 189 |
| Vietnamese, northern (upstream embedded English disabled) | 1,955 | 1,945 | 1,945 |
| Hebrew, mixed pointing and numeric coverage | 511 | 468 | 498 |
| Japanese, written-form derivable | 201 | 187 | 192 |
| Japanese, lexical/dictionary challenges | 12 | 6 | 6 |
| Chinese | 6 | 6 | 6 |
| Korean **adapted** reference jamo, not upstream IPA | 212 | 141 | 204 |
| ES / FR / HI / IT / PT-BR, mapped eSpeak | 9 | 0 | 8 |
| **Diagnostic count, not linguistic accuracy** | **3,173** | **2,974** | **3,080** |

106 previously mismatching rows now match; no previously exact row lost exactness. **2,695 policy-matched cases are hard assertions**; all other rows are still reported, including unexpected differences. Older gates independently cover real US/GB OOV routes, Japanese kanji and the original 69 sentences. The Python report validates every emitted token ID against the independent vocabulary with the 510-character limit; no corpus row hit that limit. Long-string behavior is not established by these short cases.

## Fixes with concrete evidence

- **Korean counters and context:** the router split `3개`, producing `sam kɛ` rather than `sekɛ`. Keeping Korean script, digits, spaces and punctuation together lets the native frontend resolve both counters and cross-word sound changes. Mixed Latin still follows the existing English routing policy.
- **Pointed Hebrew:** splitting at ASCII punctuation changed loanword consonants: `זָ'קֵ֫ט` produced `zˈa kˈet` instead of `ʒakˈet`. A pointed Hebrew utterance now stays together when all Hebrew words have points. Bare or mixed-pointing text is not force-routed through a pointed-text oracle.
- **eSpeak:** `veinte años` was split into fragments around `ñ`; European Portuguese routing also changed Brazilian pronunciations. Locale-compatible sentences now go to the right voice intact. At strong punctuation boundaries the wrapper keeps marks rather than allowing JNI to discard them; decimal and time separators stay inside one native query. `Hola, ¿cómo estás?` now yields `ˈola, ¿kˈomo estˈas?`. Italian `grazie mille` still returns `ɡɾˈaʦje mˈille` rather than reference `ɡrˈaʦje mˈille`; no blanket rhotic substitution was added.
- **Japanese:** punctuation belongs to Cutlet; OpenJTalk still supplies changed lexical readings. A katakana interpunct in `テスト・テスト` previously had an English-like letter name inserted; the fixed string is `tesɨto tesɨto`.
- **Live Vietnamese setting:** changing north → south left the existing frontend stuck on northern `tiəm1` for `tiêm`. A failing device test reproduced it. The frontend now reuses the shipped immutable data but resolves the selected dialect on each request; the test requires north → south → north to work without rebuilding the frontend or touching user preferences. This is a configuration test, not a three-dialect linguistic oracle.

## Model-token losses: correct phones need not mean correct audio

For the **actual shipping output**, Vietnamese lost 3,377 of 10,522 phone characters (32.1%); 1,950 of 1,955 rows lost at least one character. There were **116** groups of distinct phone strings collapsing to identical token sequences. For example `hoa`, `hoá`, `hoà`, `hoả` differ in tone, but the model has no tokens for those tone digits. Six forms of `ă` produced no model token at all. Korean lost 233/2,932 characters (tense and unreleased markers) across 123/212 rows. The Japanese quotation marks `«»` and Spanish opening `¿` are also absent. This is a limitation of the **Kokoro v1 target vocabulary**; adding invented IDs or mapping tones to arbitrary trained embeddings would not fix it. No claim of faithful spoken Vietnamese or Korean from English Kokoro voices. Use a compatible acoustic model and compare native-speaker listening before proposing a remapping.

## Where query work went

- Chinese tables used to be eagerly parsed for every frontend, including English-only readers. Load them once on first Chinese access; stream the generated tables and reuse the whitespace regex in the 349k-word Jieba dictionary instead of compiling it per line. On fresh storage, read the bundled dictionary directly; existing installed overrides still take precedence. Publish the small shared syllable map only after it is fully parsed.
- US and GB keep different pronunciation dictionaries but share one immutable POS model per frontend. When both dialects are used, this avoids a second set of 6,282,056 bytes of model weights (file size, **not** measured RSS). With four width-one CNN layers, after each layer the outermost pad rows cannot influence any returned token; omit those 20 row computations per sentence while preserving padding and the original arithmetic for contributing rows. Previous POS/tag and phoneme fixtures still pass.
- **No text-result cache or thread/default change:** a per-word cache can return the wrong `read`, `wind` or `record`; a whole-utterance cache would retain reader text and would need invalidation when dialect, models or fallback availability change. The new configuration saves work on previously unseen queries too, without keeping a history of what you read.

### Measured cost, milliseconds

API 36 emulator, ARM64 translation, two fresh debug processes per configuration (not randomized), no concurrent build or second runner; extracted assets already installed. First/load rows are medians of two; warm rows are medians of ten calls per locale/configuration (five per process). English US then GB, then Chinese. “New” means five different sentences not already passed to this frontend; some words overlap. [Raw per-call microseconds](misaki-query-measurements.json).

| Stage | Before | Final |
|---|---:|---:|
| Frontend setup | 6116.34 | 18.26 |
| Setup + first US English query | 7631.09 | 913.55 |
| Warm US, repeated | 7.99 | 6.53 |
| Warm US, new | 7.33 | 5.35 |
| Warm GB, repeated | 7.72 | 5.47 |
| Warm GB, new | 7.63 | 5.48 |
| First Chinese query after English (not including earlier setup) | 96.24 | 2505.72 |

Chinese initialization moved, not vanished. These are frontend measurements only. With two process starts, noise, order, OS file caches and JIT can affect observed ratios. There is no claim about physical-device latency, battery, release throughput or end-to-end time to first audio. Prefer on-demand loading for the measured workload; consider opt-in warming only for a known Chinese-first session and only after a matched-device memory/latency measurement.

## Reproduction and scope

1. `python3 tools/project_misaki_survey.py` builds the 29,928-byte gzip in **test** assets only. AAPT packages the decompressed asset as `misaki_fixtures/corpus-survey.json`. Do not use the app as an oracle to regenerate goldens.
2. Build/install matching ARM64 debug and test APKs, run `com.nekospeak.tts.engine.MisakiCorpusSurveyTest#compareEveryReferenceRow` with AndroidJUnitRunner. Pull `misaki-survey.jsonl` from the debug package’s external files directory. The full row captures input, expected, actual and **every** emitted ID.
3. `python3 tools/report_misaki_survey.py after.jsonl --before before.jsonl` checks model token IDs and prints before/after, regression and token-loss counts. Do not subtract a Korean jamo string directly from an IPA string: the survey explicitly adapts reference jamo using the app adapter. Its correctness is separately covered by the host jamo and nine hand-checked adapter cases, not by an independent Korean IPA oracle.
4. For timings, run `MisakiCorpusSurveyTest#measureFrontendQueries` in its own fresh instrumentation process per repetition. Pull `misaki-query-times.json`. Arrays for US/GB are first sentence, five repeats, then five distinct sentences; Chinese is first use and two new phrases. Timings include phonemization and token lookup, **not** ONNX synthesis, audio playback, or a physical-device benchmark. Data already present in app storage, BART not installed; no system-default change.

Remaining gaps: 46 US tokenizer rows use a different OOV policy; ten Vietnamese fixtures disable embedded English; 13 Hebrew examples are unpointed, purely numeric/symbol or mixed-script; eight Korean rows contain English; Japanese dictionary/Latin and a kana-reading difference remain. For example upstream `つかう` ends in `aɯ`, the Android lexical bridge gives `a ː`. Six Mandarin reference sentences do not establish broad Mandarin accuracy. Optional BART, central/southern independently generated full corpora, Chinese-first hardware latency, acoustic quality, actual microphone input and physical ARM performance were not measured.

## Final verification

218 host tests (103 G2P, 115 engines), no failures, skips or errors. Final installed ARM64 debug: strict 3,173-row survey, all 18 earlier frontend/kanji/OOV methods (including the original 69-case test), live dialect switch, and three real Kokoro service previews passed. Named minified release Piper reader produced non-silent PCM. Release ARM64 APK SHA-256 `754667bd3728ad1af083c609ecbfdd824632f19e88a284ac7f3ab6b74ddedce5`. No model download, default-engine change, commit or publication.

Managed Gradle wrapper verification questions (functional results came from the separate real-device-runner calls above):

- “Does the expanded on-device pronunciation and query harness build?” Build passed; Android execution then exposed AAPT stripping the `.gz` suffix and decompressing the file. Corrected the test asset reader and replayed.
- “Does the corrected asset reader package and resolve the expanded survey?” Build passed; actual baseline survey completed.
- “Do the revised sentence routes and smaller POS kernel pass host parity and build on Android?” Initial compile caught a nested suspending Jieba loader; the corrected synchronous blocking-data boundary passed both host suites and assembled.
- “Does the dialect-change regression compile against production engine settings?” Build passed; installed test then reproduced the stale dialect before the fix.
- “Do punctuation preservation and live dialect selection pass host contracts and package for the device?” Host tests and packaging passed after fixing the dialect and clause boundary.
- “Do strict expanded survey gates and Japanese lexical punctuation support build with host parity intact?” Host suites and debug packaging passed.
- “Does the final northern-dialect-pinned acceptance suite package alongside a minified release?” Minified release and the test harness assembled.
- “Do clean-install dictionary streaming, host phonemization parity, debug instrumentation and minified packaging pass together?” The final clean-storage/override test, both host suites, debug/test packages and minified release passed.

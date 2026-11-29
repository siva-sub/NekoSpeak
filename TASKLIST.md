# NekoSpeak — Task List

Living document. Checkboxes track state; each task states its **verification** step
(evidence before claims — no task is "done" without it).

## Lessons learned (from `docs/adr/` — do not repeat)

| ADR | Mistake / decision | Rule for every task below |
|-----|--------------------|---------------------------|
| ADR-001 | NNAPI EP failed session creation/compilation on OnePlus CPH2663 | No hardware-accel defaults without correctness and end-to-end numbers from **this** device |
| ADR-002 | QNN EP — blocked on custom ORT builds + fixed shapes | Don't pursue vendor runtimes; ONNX Runtime CPU is the baseline |
| ADR-003 | eBook reader + M4B export — feature bloat, 30-min chapters, OOM | Scope discipline: TTS engine only. No new subsystems without a plan doc |
| ADR-004 | Pocket ExecuTorch Vulkan reverted (47s vs 5s CPU); LiteRT was not implemented | Preserve that baseline; new upstream exports are a scoped additive experiment under ADR-006 |
| ADR-005 | SIGBUS ARMv7: naive `readBytes()` fix insufficient | All ONNX model loading goes through `OrtModelLoader`; new runtimes need their own ABI proof |
| ADR-006 | Additive six-bundle rollout approved; no replacement of working engines | Preserve IDs/API; family-owned pipelines, cancellation, integrity and device gates before UI |
| OmniVoice | Advertised engine that never existed; downloads stalled at 80% (#12–15) | Never advertise a model in README/UI before it synthesizes end-to-end on device |

---

## P0 — Make the tree compile again (red build)

The uncommitted v2-contract refactor (`TtsEngine.synthesize(request, sink)`) left
several engines half-migrated.

- [x] **P0.1** Fix `PiperEngine.kt` structure: close `synthesize()`, delegate to
      `synthesizeSentences()`, fix `SentenceBuffer(...)` ctor call (needs `onSentence`)
- [x] **P0.2** Fix `SupertonicEngine.kt` config field names (snake_case JSON fields:
      `cfg.ae.sample_rate`, `cfg.ae.base_chunk_size`)
- [x] **P0.3** Fix `Phonemizer.kt` G2P fallback lambdas (elvis chain instead of
      `return@G2P` inside `let`)
- [x] **P0.4** `BartFallback`/`MossNanoEngine` catch-block `return null`; `MossTokenizer`
      single-assignment `maxPieceLen`; `loadOptionalSession` helper; `intArrayOf` casing
- [x] **P0.5** Gradle JDK pinned to Android Studio JBR (system JDK 26 `jlink` breaks
      AGP's `JdkImageTransform`) — `gradle.properties: org.gradle.java.home`
- [x] **P0.6** `./gradlew assembleDebug` green — **verified: BUILD SUCCESSFUL**
- Verification: `./gradlew assembleDebug` exits 0

## P1 — Test-driven validation

- [x] **P1.1** Run existing unit suite — **1 failure found: `ArabicDiacritizerPreprocessingTest`
      (annotate dropped existing diacritics) → fixed in `ArabicDiacritizer.kt`**
- [x] **P1.2** `EspeakG2pMapping` ported from misaki `espeak.py` **test-first**
      (`EspeakG2pMappingTest` written before the implementation): e2m tables,
      tie/syllabic cleanup, dialect fixes, v2.0 nasals — closes the inventory
      mismatch where raw eSpeak phones flowed into misaki-inventory models
- [x] **P1.3** WCAG/TalkBack pass on `AudioOutputScreen` + `VoicesScreen` test bar:
      `selectable(role=RadioButton)` rows, `toggleable(role=Checkbox)`, merged
      semantics, ≥48dp touch targets, all icon buttons labelled
- Verification: suite green + `lintDebug` has no new a11y errors

## P2 — On-device QA (OnePlus CPH2663, Android 16 — `<device-serial>`)

- [x] **P2.1** Install debug build, cold-launch, walk onboarding → Voices → Settings → Audio
- [x] **P2.2** Test Speech bar: preview speaks through selected stream (Media + Call + speaker toggle)
- [x] **P2.3** Screenshots of every screen saved under `qa/shots/`; logcat capture for
      synthesis path saved under `qa/logs/`
- Verification: screenshots attached, logcat shows `SynthesisCallbackPipeline` audio flow

## P3 — Phonemizer research (is there anything better than misaki+espeak?)

- [x] **P3.1** HF Hub survey (`huggingface-cli`/`HfApi`): model-based G2P candidates
      (multilingual, ONNX-exportable) — record findings in `docs/G2P_RESEARCH.md`
- [ ] **P3.2** Measure Android latency/quality for alternative G2P candidates. The
      earlier survey was qualitative, not a device benchmark; corrected in the
      research doc. Misaki's shipping path is covered separately under P9.
- [x] **P3.3** Decision + follow-ups written into `docs/G2P_RESEARCH.md`
- Verification: doc cites actual HF model IDs + sizes, decision recorded

## P4 — Misaki port faithfulness audit (ja/zh/ko/vi/he)

- [x] **P4.1** Diff our `JaG2P`/`ZhG2P`/`ToneSandhi`/`JiebaSegmenter` against upstream
      `hexgrad/misaki` (`ja.py`, `zh_frontend.py`, `tone_sandhi.py`) — function-by-function map
- [x] **P4.2** **GAP FOUND & fixed:** `EspeakFallback`/`EspeakG2P` e2m mapping was missing
      (our eSpeak fallback emitted raw eSpeak inventory into misaki models) —
      ported as `misaki/EspeakG2pMapping.kt` (P1.2), incl. Otosaku/KokoroTTS-iOS
      cross-check; their `G2PJa` is unimplemented — our ja port is ahead
- [x] **P4.3** `JaG2P.phonemize` ordering deviation documented (eSpeak-first vs
      upstream cutlet/pyopenjtalk-first) — noted in audit section
- Verification: every upstream function marked Ported / Deviated / Missing

## P4b — KittenTTS v0.8 update (new — upstream is 2 minor versions ahead)

Sources: `KittenML/KittenTTS` (15.5k★, Apache 2.0) `kittentts/{onnx_model,preprocess}.py`
+ `KittenML/kitten-tts-*-0.8` HF repos + `config.json` contract.

- [x] **P4b.1** Port `TextCleaner` char table **verbatim** (pad/punct/ASCII/IPA inventory)
      + `basic_english_tokenize` + token wrap `0…10,0` + style ref selection
      `min(len(text), N-1)` — `engine/kitten/KittenSupport.kt`, **tests first**
- [x] **P4b.2** Parse `voices.npz` (ZIP of .npy) + `config.json` (speed_priors,
      voice_aliases Bella/Jasper/Luna/Bruno/Rosie/Hugo/Kiki/Leo)
- [x] **P4b.3** `ModelRepository`: `kitten_nano` → `KittenML/kitten-tts-nano-0.8-int8`
      (`kitten_tts_nano_v0_8.onnx` 24MB int8 + `voices.npz` 3.3MB + `config.json`);
      keep v0.1 path as fallback candidate
- [x] **P4b.4** Fix phonemizer routing: kitten uses **raw eSpeak** (en-us,
      preserve_punctuation+with_stress, NO misaki mapping) — current routing sends
      misaki IPA into kitten's char table = wrong tokens. Route via KittenSupport
- [x] **P4b.5** VoiceDefinitions: 8 aliased voices with speed priors (0.8–0.9)
- Verification: unit tests for TextCleaner/tokens/NPZ; device smoke test speaks

## P5 — Repo hygiene & docs (sane folder structure)

- [x] **P5.1** Move presentation assets → `docs/presentation/`; diagrams → `docs/diagrams/`;
      dev logs (`app_startup.log`, `crash.log`, `build_log*`) → `dev-logs/` + gitignore
- [x] **P5.2** Update all README/docs references to moved files
- [x] **P5.3** ADR index (`docs/adr/README.md`) so future work hits the lessons table above
- [x] **P5.4** `docs/G2P_RESEARCH.md` — HF survey (charsiu ByT5-multilingual, PeterReid
      BART, SoundChoice) + decision record; phoonnx/Otosaku field notes folded in
- Verification: `git status` clean-ish, README renders with working image links

## P6 — UX / interaction polish

- [x] **P6.1** Audio screen: selection persists + immediate feedback; error states use
      `colorScheme.error`; helper text explains scope (preview vs system TTS) — PR #10's
      auto-hide test bar idea reviewed against Material motion guidance
- [x] **P6.2** Keyboard/switch navigation order matches visual order on all screens
- Verification: TalkBack traversal of Audio screen produces sensible utterances

## P7 — External repos field notes (new)

- [x] **P7.1** `Otosaku/KokoroTTS-iOS`: `SwiftPOSTagger` (quantized BERT POS) replaces
      spaCy — candidate to replace our `guessTag` heuristics; `G2PSimple` confirms our
      e2m port; their `G2PJa` unimplemented
- [x] **P7.2** `TigreGotico/phoonnx`: 40+ phonemizer backends incl. `misaki_*`, `byt5`,
      `charsiu`; PocketTTS engine with manifest-driven `state_*` tensors + per-language
      bundles at `OpenVoiceOS/phoonnx-pocket-tts` (live mirror for broken Pocket URLs!);
      `scriptconv` IPA↔ARPA conversion graph
- Verification: notes recorded in `docs/G2P_RESEARCH.md`

---

## P8 — Additive LiteRT / Arm model backends (active)

Authoritative tasks, source pins and acceptance gates:
[`docs/MODEL_INTEGRATION_PLAN.md`](docs/MODEL_INTEGRATION_PLAN.md).
All seven requested bundles (including Inflect Nano v2) stay in scope; unchecked rows are not shipped support.

- [x] **P8.0** Read all existing ADRs; user approved additive backends. ADR-006 and
      ADR-004 scoped follow-up recorded; native header warning independently rechecked.
- [ ] **P8.1 / M0–M1** Pinned artifact integrity, Kotlin ownership/lifetime boundaries,
      LiteRT dependency/ABI verification and pure host tests.
- [ ] **P8.2 / M2** Matcha full release gate. Seeded CPU synthesis/cancellation/backpressure
      passed on `<device-serial>`; 70,656 samples match the independent host reference
      (correlation 0.9999999567, relative RMSE 0.0003343). Broader audio/performance
      coverage and release exposure remain pending.
- [ ] **P8.2b / M2b** Inflect Nano v2 FP32 pipeline and device gate (new requested bundle).
- [ ] **P8.3 / M3** Qwen3-TTS Base LiteRT full pipeline and device gate.
- [ ] **P8.4 / M4** Kokoro LiteRT three-graph free-text pipeline and device gate.
- [ ] **P8.5 / M5** VibeVoice LiteRT single-speaker pipeline and device gate.
- [ ] **P8.6 / M6** Arm CustomVoice GGUF compatibility, Android build, full mixed-runtime
      pipeline and device gate.
- [ ] **P8.7 / M6** Arm Base reference-audio/speaker/codec pipeline and device gate.
- [ ] **P8.8 / M7** Regressions, release/ABI/license checks and measured defaults.

## P9 — Unresolved follow-ups retained

- [x] Fix the actual all-model download failure on `<device-serial>`: relative HF redirects,
      atomic `.part` promotion, bounded 416 retry, validated resume and small JSON
      acceptance. Production JVM regression: 3 failing tests before, 8 passing after.
      Device: all 7 current catalog models install; all 53 file sizes match upstream.
      Real errors now replace the generic connection message. Evidence:
      `.cache/model-integration/evidence/catalog-download-device.txt` and
      `catalog-device-sizes.json` (synthesis is a separate gate).
- [ ] Resolve remaining G2P review findings and English steady-state latency.
      Device root cause found: spaCy URL regex `(?U)` crashes Android ICU; the catch
      block passed spelling as phonemes and retried lazy construction every call.
      Fixes awaiting new device gate: portable Unicode regex flags, no raw-text
      fallback, sentence-level English POS context, opt-in eSpeak tie markers,
      and BART's actual ONNX inputs/masks/reserved vocab IDs/generation limit.
      New 28-case executed-upstream fixture covers BART and eSpeak, US and GB.
      Latest device: all 7 US/BART cases match; cold 1654ms, warm 17–41ms.
      GB OOV is still RED: language tag `en-gb` is not a voice identifier (`en`).
      Language-property selection fix awaits native rebuild/device check.
- [x] Verify Piper card redesign (vector icons, wrapping full-width metadata) at
      320dp width / fontScale 1.5 on `<device-serial>`: both Compose tests pass, selection
      and download callbacks remain separate, progress suppresses duplicate action.
      Screenshot inspected: `.cache/model-integration/evidence/voice-card-large-font.png`;
      run `voice-card-unlocked.txt`. Aligning BOM2025.08.00 also removes the observed
      teardown crash. Screen must be unlocked, or there are no visible test roots.
      Preview now targets the running package rather than the release-only ID.
- [ ] Reconcile Pocket download/BOS/KV-window changes from PRs #18/#26/#27 against
      the current tree and prove working synthesis (URL fixes alone are insufficient).
- [ ] Re-audit historical P0–P7 checked rows against retained evidence: they describe
      earlier work, not a fresh full validation of the current dirty working tree.

*Status key: `[x]` done+verified · `[~]` in progress · `[ ]` pending*

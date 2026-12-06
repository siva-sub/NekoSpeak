# Misaki English G2P — Faithful Port Plan

## What "fully faithful to upstream" means on Android

Upstream `hexgrad/misaki` (v0.9.4, Apache 2.0) `misaki/en.py` has three layers. On
Android, **two of them are portable and one is architecturally impossible**.

| Component | Upstream | Android status | Action |
|-----------|----------|----------------|--------|
| **Lexicon + morphology + stress** (`Lexicon` class: `grow_dictionary`, `get_special_case`, `lookup`, `stem_s/ed/ing`, `get_number`, `apply_stress`/`restress`, `resolve_tokens`, `retokenize`) | Pure Python logic | **Portable & already ~90% ported** in `Lexicon.kt` (618 LOC) + `G2P.kt` (532 LOC) | Verify the edge cases below; these are real correctness gaps. |
| **spaCy tokenizer + POS tagger** (`en_core_web_sm`) | Python-only, loads a 12MB neural model | **NOT portable** — no spaCy on Android. Heuristic tokenizer (`simpleTokenize` + `guessTag`) is the only viable substitute. | Accept the heuristic; document it as the one unavoidable deviation. |
| **BART fallback network** (`FallbackNetwork`, PeterReid `graphemes_to_phonemes_en_us/gb`, ~3MB) | PyTorch `BartForConditionalGeneration` | **Portable via ONNX** (the models are character-level seq2seq, trivially ONNX-exportable). Currently replaced by eSpeak fallback. | **This is the real faithfulness gap.** Port the ONNX fallback. |

## The BART fallback is the key gap

Upstream now defaults to a tiny BART transformer (PR #74, merged 2025-04-14) for
out-of-dictionary English words — e.g. "Jubjub" → `ʤˈʌbʤʌb`, "frumious" →
`fɹˈuːmɪəs`. NekoSpeak currently routes OOV words to **eSpeak**, which:

- produces a *different phoneme inventory* (eSpeak IPA ≠ Misaki IPA — requires the
  `from_espeak` mapping in `EN_PHONES.md`),
- is lower quality on proper nouns and novel words,
- doesn't apply Misaki stress conventions.

So "not faithful" is largely "OOV words go to eSpeak instead of the BART model."

## Faithful-port work items

### 1. BART ONNX fallback (highest value)

- **Source models**: `PeterReid/graphemes_to_phonemes_en_us` and `_en_gb` on HuggingFace (PyTorch checkpoints, MIT). The `config` carries `grapheme_chars` + `phoneme_chars` strings for the char-level tokenizer.
- **Export**: `torch.onnx.export` the `BartForConditionalGeneration.generate` graph (encoder + decoder loop). Because it's char-level with `max_position_embeddings=64`, the export is small (~3MB) and fast.
- **Kotlin port**: `BartFallback.kt` — load ONNX via `OnnxRuntimeManager`, implement char→token + token→phoneme using the config vocab strings, greedy decode (upstream uses `.generate()` with default greedy). Returns `(phonemes, rating=1)`.
- **Wire into `G2P.kt`**: replace the `fallback = { espeak... }` closure with `BartFallback(british)`, keep eSpeak as a secondary fallback if the BART model isn't downloaded.

### 2. Verify these already-ported pieces match upstream byte-for-byte

- `apply_stress` + `restress` (Lexicon.kt) — the stress-reordering logic is subtle (the `enumerate`/`ips` shuffle). Cross-check against `en.py` lines 70-95.
- `resolve_tokens` (G2P.kt) — the 2-token / majority-stress rebalancing. Cross-check against `en.py` `resolve_tokens`.
- `retokenize` currency handling + the `2` → `to` alias (G2P.kt). Cross-check `en.py` `retokenize`.
- `get_special_case` — `a/an/the/to/in/by/I/used` context-sensitive forms (Lexicon.kt). These depend on `TokenContext(future_vowel, future_to)`.

### 3. Accept the documented deviation

- spaCy is impossible on Android. The heuristic tokenizer + `guessTag` is the
  pragmatic substitute. This means POS-tag-sensitive homograph resolution
  (`axes`, `bass`, `bow`, `lead`, `tear`, `wind`) is weaker than upstream — but
  upstream's homograph escalation is itself a TODO in misaki (uses BERT CWEs,
  not yet shipped).

## Other languages (already faithful)

- **Japanese** (`JaG2P.kt` + `OpenJtalkWrapper`): uses pyopenjtalk-equivalent
  (MeCab + unidic via JNI) — faithful to upstream 2nd-gen. ✓
- **Korean** (`KoG2P.kt`/`KoG2pNative.kt`): ported from g2pkc — faithful. ✓
- **Chinese** (`ZhG2pNative.kt` + `JiebaSegmenter` + `ToneSandhi`): jieba cut +
  paddlespeech-adapted logic — faithful. ✓
- **Vietnamese** (`ViG2pNative.kt` + dialect tables): ported from viphoneme — faithful. ✓
- **Hebrew** (`HeG2P.kt`): ported from mishkal-hebrew — faithful. ✓

## Deferred to next turn

Full `BartFallback.kt` build + ONNX export of the PeterReid checkpoints. The
export step needs a Python environment with torch+transformers (not available in
this dev environment). The Kotlin inference class is straightforward once the
ONNX file + config JSON exist. Plan documented above is sufficient to execute.

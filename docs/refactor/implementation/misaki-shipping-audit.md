# Misaki: what the shipping frontend actually says

Reference: [hexgrad/misaki at fba12365](https://github.com/hexgrad/misaki/tree/fba1236595f2d2bf21d414ba6e57d25256afada3), the gitlink recorded in this checkout. The reference checkout is not populated on this machine. The deterministic test corpus reuses the checked-in results of executing upstream (the generators live under `scripts/g2p`); it does **not** regenerate expected phones from Kotlin. Distinguish replaying these pinned oracles from a fresh execution against upstream HEAD.

The Android audit calls production `Phonemizer.load()`, `phonemize(text, language)`, then `tokenize` on each result. It checks exact Unicode phones and that at least one token survives; the latter is deliberately **not** a claim that every character is present in a model vocabulary. It covers whole heteronym sentences, punctuation/currency, Chinese polyphonic words and numbers, Vietnamese names and tones, pointed Hebrew, and Japanese kana. Existing independent routes cover US/GB proper names and OOV, kanji via OpenJTalk, and eSpeak-language paths.

### Findings from the initial Android differential

**48/66 exact; 18 mismatched.** All 32 English sentences and all eight pointed Hebrew cases matched. Chinese had 3 punctuation-spacing mismatches, Vietnamese had 11 syllable/name mismatches, and Japanese had 4 unwanted segmentation/devoicing-marker mismatches. The fixtures remain unchanged while fixing routing.

| Input | Pinned expected | Before fix | Diagnosis |
|---|---|---|---|
| `xin chào` (vi) | `sin1 caw2` | `sin1 koŋ͡m6 hwʷa2 a2 o1` | ASCII segmentation split a Vietnamese word; pass a Latin-script Vietnamese sentence intact to ViG2P and let its cleaner own normalization. |
| `我去银行取钱。` (zh) | `wo↓ ʨʰy↘ i↗nxa↗ŋ ʨʰy↓ ʨʰjɛ↗n.` | extra space before `.` | Punctuation was being treated as a second segment and rejoined with a space. |
| `ごめんなさい` (ja) | `ɡomennasai` | `ɡomeɴ nasa i` | OpenJTalk supplied word boundaries even though the kana reading had not changed. Use the written form for Cutlet when the readings match; preserve the bridge when it actually supplies a different reading. |

### First corrected run

All **66/66** original cases then matched their unchanged expected phones and yielded model token IDs; the same Android invocation passed **18/18 test methods**, including existing Japanese kanji, US/GB routing and OOV fallback gates. Three additional lexical-reading controls (`こんにちは`, `ありがとう`, `がっこう`) were added separately to challenge the new kana decision, not substituted for failures. The fixture can be reproduced with `python3 tools/project_shipping_oracle.py`.

### Final result

**69/69 exact phone sequences** including all three additional Japanese lexical controls. The complete 18-method Android invocation passed with the unchanged upstream reference strings; the named minified Piper reader also produced non-silent PCM. This demonstrates that fixing the plain kana path did not simply turn off lexical readings or the kanji bridge.

See the [expanded corpus and query-efficiency audit](misaki-corpus-and-efficiency.md) for 3,173 comparisons, stronger model-ID checks, and cold/warm measurements.

### Boundaries

- Language selection is the voice/request locale; there is no universal user-facing phonemizer override. US and GB English dictionaries and OOV routes are distinct. Test results for mapped eSpeak are not proof of an optional BART backend that was not installed.
- Korean upstream emits decomposed jamo. The app intentionally adapts jamo to phones accepted by its model, so comparing that final string to upstream jamo would be an invalid oracle. Unpointed Hebrew uses eSpeak rather than pretending to infer all vowels.
- The Japanese compiled dictionary/reading bridge and Android ICU traditional-to-simplified transliteration are tested on Android; host-only green tests do not prove these routes.
- The English challenger or another eSpeak mapping is not enabled by this audit. Matching pinned phones does not prove proper-name intent, accuracy for all dialects, or human-listened voice quality.

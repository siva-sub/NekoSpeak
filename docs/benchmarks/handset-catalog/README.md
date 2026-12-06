# Speech bank benchmark — OnePlus CPH2663, Android 16

[1.5.7 follow-up: ARM64 vs. universal on the same OnePlus](../oneplus-157-starters/README.md) — three bundled models, 36 fresh requests. The historical catalog figures below are unchanged.

24 banks, 31 bank/language combinations, two runs in reverse order, three requests per combination per run (186 requests). Isolated QA package on physical ARM64 hardware. All cases required finite, non-silent PCM directly from the registered engine; there was no automatic fallback. Codec, text and voice affect results. This is not a battery or fleet-wide ranking.

**Method.** Engine initialized once per bank/pass. Warm values exclude the first request for each language; intervals are min–max over the four remaining requests. TTFA is time to the first non-silent model buffer, not Android speaker latency. RTF = synthesis wall time / generated audio duration; lower is faster. Initialization is separate and may reuse OS file caches. English uses the same sentence; other languages use native-language fixtures. USB power connected; thermal and battery readings before each bank are in the CSV. No cooling or CPU pinning was imposed.

| Model | Language | Voice | Init median (ms) | Warm TTFA median (ms) | Warm RTF median [min–max] |
|---|---|---|---:|---:|---:|
| `paradee_v1.3_en` | en | `af_heart` | 810 | 204 | 0.07 [0.06–0.08] |
| `piper_en_US-amy-low` | en | `en_US-amy-low` | 3050 | 230 | 0.08 [0.06–0.08] |
| `phonon_40m_en` | en | `phonon:en:default` | 200 | 113 | 0.23 [0.19–0.30] |
| `kitten2_nano_en` | en | `kitten2:en:eleanor` | 1697 | 593 | 0.17 [0.15–0.19] |
| `kitten2_mini_en` | en | `kitten2:en:eleanor` | 1441 | 2767 | 0.88 [0.80–0.96] |
| `pocket_v1` | en | `alba` | 3801 | 2661 | 2.16 [1.86–2.58] |
| `supertonic` | en | `supertonic_M1` | 2117 | 3550 | 1.07 [0.76–1.51] |
| `reverb_q8` | en | `reverb:en_female_narrator` | 41 | 16952 | 6.18 [5.65–6.63] |
| `mithi_tiny` | en | `mithi:en:satvik` | 955 | 815 | 0.32 [0.31–0.37] |
| `mithi_edge` | en | `mithi:en:satvik` | 4040 | 1371 | 0.57 [0.50–0.61] |
| `mithi_flash` | en | `mithi:en:satvik` | 1417 | 3141 | 1.26 [1.20–1.26] |
| `indic_tiny_en` | en | `indic:en:female` | 443 | 391 | 0.12 [0.12–0.14] |
| `indic_tiny_ta` | ta | `indic:ta:female` | 488 | 344 | 0.11 [0.10–0.12] |
| `indic_tiny_hi` | hi | `indic:hi:female` | 468 | 285 | 0.12 [0.11–0.12] |
| `indic_tiny_bn` | bn | `indic:bn:female` | 487 | 282 | 0.13 [0.12–0.13] |
| `indic_tiny_te` | te | `indic:te:female` | 470 | 304 | 0.12 [0.12–0.13] |
| `indic_tiny_ml` | ml | `indic:ml:female` | 440 | 283 | 0.13 [0.12–0.13] |
| `indic_tiny_gu` | gu | `indic:gu:female` | 434 | 293 | 0.12 [0.11–0.12] |
| `indic_tiny_pa` | pa | `indic:pa:female` | 480 | 263 | 0.12 [0.12–0.13] |
| `indic_tiny_kn` | kn | `indic:kn:female` | 483 | 366 | 0.11 [0.10–0.12] |
| `indic_tiny_mr` | mr | `indic:mr:female` | 456 | 295 | 0.12 [0.11–0.12] |
| `indic_tiny_as` | as | `indic:as:female` | 437 | 383 | 0.11 [0.10–0.12] |
| `indic_tiny_or` | or | `indic:or:female` | 450 | 317 | 0.12 [0.11–0.13] |
| `kokoro_v1.0` | en | `af_alloy` | 1631 | 3727 | 1.16 [1.08–1.21] |
| `kokoro_v1.0` | es | `ef_dora` | 1631 | 3219 | 1.16 [1.15–1.19] |
| `kokoro_v1.0` | fr | `ff_siwis` | 1631 | 3334 | 1.24 [1.23–1.25] |
| `kokoro_v1.0` | hi | `hf_alpha` | 1631 | 5456 | 1.13 [1.09–1.16] |
| `kokoro_v1.0` | it | `if_sara` | 1631 | 3555 | 1.30 [1.26–1.40] |
| `kokoro_v1.0` | ja | `jf_alpha` | 1631 | 4448 | 1.37 [1.35–1.39] |
| `kokoro_v1.0` | pt | `pf_dora` | 1631 | 3620 | 1.20 [1.18–1.25] |
| `kokoro_v1.0` | zh | `zf_xiaobei` | 1631 | 4915 | 1.49 [1.46–1.50] |

**Pocket caveat:** the baseline Pocket measurements above were from a build missing the voice-start embedding, and the spoken words were wrong. Do not use that row for engine selection. The corrected Pocket retest is recorded separately below. All other rows are timing observations, not automatic pronunciation ratings.

[Individual requests, including first-request times](requests.csv) · [Device and benchmark APK identities](conditions.txt)

**Corrected Pocket (Alba):** six additional requests; warm median first audio 4751 ms; warm RTF 2.22. Independent recognition recovered the input sentence after restoring the pinned BOS conditioning token. [Retest data](pocket-corrected.json).

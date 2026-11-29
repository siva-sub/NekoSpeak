# NekoSpeak 1.5.7 starter models on the OnePlus

On 29 November 2026, the ARM64 and universal QA packages each synthesized the same English sentence with the three bundled models. All **36 of 36** requests produced finite, non-silent audio. All three models generated it faster than playback on this phone.

| Model | APK variant | Warm first audio, ms [min–max] | Warm RTF [min–max] |
|---|---|---:|---:|
| piper_en_US-amy-low | arm64-v8a | 233 [212–286] | 0.077 [0.070–0.095] |
| piper_en_US-amy-low | universal | 180 [168–203] | 0.060 [0.056–0.069] |
| paradee_v1.3_en | arm64-v8a | 254 [227–270] | 0.088 [0.079–0.094] |
| paradee_v1.3_en | universal | 196 [137–261] | 0.068 [0.048–0.091] |
| mithi_tiny | arm64-v8a | 700 [669–722] | 0.277 [0.265–0.286] |
| mithi_tiny | universal | 706 [684–734] | 0.280 [0.271–0.291] |

**Which installer?** Both packages used ARM64 on this OnePlus, and all 13 packaged ARM64 native libraries matched byte for byte. Piper and Paradee started sooner in the universal runs; Mithi’s median was similar. Two passes per package, normal OS scheduling and changing thermal state do not establish a packaging speed advantage. Choose ARM64 on this phone for the smaller download. This was not an ARMv7 test.

## How to interpret or repeat this run

- Device: physical OnePlus CPH2663, Snapdragon SM7675, Android 16. Isolated 1.5.7 (24) debug/instrumentation build from the [release engine source](https://github.com/siva-sub/NekoSpeak/tree/v1.5.7). No production app, personal voice, or default reader setting was needed. The QA APKs are not the signed release binaries.
- Pass order: ARM64, universal, universal, ARM64. Each pass started a fresh app process; the model order alternated Piper → Paradee → Mithi and its reverse. Each model initialized once per pass and synthesized “The children read a book together after school.” three times at rate 1. No model downloads were needed.
- First audio is time from the synthesis call to the first non-silent model buffer, not audible speaker or Android reader latency. Real-time factor (RTF) is synthesis time divided by generated audio duration; lower is faster. The table pools four warm requests per model and installer (requests 2 and 3 from each pass). First requests and initialization times are retained in the raw data.
- USB power, battery saver off, battery 83%, battery temperature 34.2–34.4 °C. Android reported no thermal throttling at the start and light thermal status after the final pass. CPU placement and background activity were not controlled. This is not a power, speech quality, or voice-cloning benchmark.

[All 36 measurements, per-pass conditions and QA APK hashes](measurements.json) · [Instrumentation and fixtures](https://github.com/siva-sub/NekoSpeak/blob/v1.5.7/app/src/androidTest/java/com/nekospeak/tts/engine/CatalogBenchmarkTest.kt) · [Earlier 24-bank comparison](../handset-catalog/README.md).

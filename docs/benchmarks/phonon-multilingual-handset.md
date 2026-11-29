# Multilingual Phonon ONNX · OnePlus CPH2663

Android 16 / SM7675, CPU, QA app 1.5.5. Model initialization: 949 ms. Direct engine calls, three repeats per language (15 total); each uses that language’s installed starter voice. [Raw measurements](phonon-multilingual-requests.csv). These are medians on one handset, not general speed guarantees. Output is 24 kHz PCM. RTF below 1 means synthesis completed faster than playback. The renderer returns a complete short chunk, not streaming frame by frame.

| Language | Speaker | PCM samples | Median synthesis | Median RTF |
|---|---|---:|---:|---:|
| en | Zoey | 67200 | 949 ms | 0.34 |
| es | Iker | 71040 | 863 ms | 0.29 |
| fr | Noémie | 59520 | 729 ms | 0.29 |
| de | Nele | 59520 | 828 ms | 0.33 |
| pt | Manuela-Lu | 71040 | 843 ms | 0.28 |

The Android platform reader also selected Iker by its exact `phmulti:es-es:t-_TS1e-0GzDAX02` voice ID, synthesized a 24 kHz WAV using the ordinary TextToSpeech client, and local Whisper recovered “Los niños leen un libro después de la escuela.” A fresh QA acknowledgement test verified initialization was refused before acceptance.

Local Whisper transcribed the requested sentence in English, French, German and Spanish. Portuguese had *livre* in place of *livro*. Host reference generation on the same ONNX graphs had the same lengths and transcripts. This measures speech content rather than speaker similarity.

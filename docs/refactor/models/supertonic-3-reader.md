# Supertonic 3 in the Android reader

The model picker offers one **Supertonic 3** download, not separate 1/2/3 entries. It retains Android model ID `supertonic` and preset IDs `supertonic_F1`…`F5`, `M1`…`M5` to preserve user selections. A locale alias changes language, not speaker style.

The bank is 401,276,744 bytes. All four FP32 graphs, config, Unicode indexer and ten presets come from the [official pinned Supertone v3 release](https://huggingface.co/Supertone/supertonic-3/tree/3cadd1ee6394adea1bd021217a0e650ede09a323). The previously used third-party mobile INT8 conversion is not loaded. A 64-bit Android process is required. The model license is BigScience Open RAIL-M.

Each file has a pinned size and SHA-256. The downloader verifies before accepting files, and engine startup rejects mismatches before creating native sessions. Byte-identical files at the official v3 location are reused. The old mobile bank is not treated as this upgrade. Older graph names, binary indexers and binary voice banks never shadow the new package; after installation the four obsolete mobile graphs are removed only when their hashes match the old managed download; unknown or manually installed legacy files are left untouched rather than deleting user assets. The app never auto-downloads an upgrade while speaking.

The publisher lists 31 languages including Arabic, English, and Spanish, but not Chinese or Tamil. Use an installed Mandarin-capable voice (e.g. Kokoro) for Chinese or a Tamil-capable voice (e.g. Mithi) for Tamil. Manual per-language overrides always beat same-speaker recommendations.

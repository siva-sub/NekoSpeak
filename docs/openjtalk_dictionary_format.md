# MeCab Binary Dictionary Format for NekoSpeak

## Overview

Open JTalk uses MeCab dictionary for morphological analysis. The dictionary is compiled from mecab-naist-jdic CSV to binary format for efficient Android runtime.

## Binary Files

### sys.dic (System Dictionary)

| Property | Value |
|----------|-------|
| **Format** | MeCab binary dictionary |
| **Size** | 10-15 MB (compressed from ~54MB CSV) |
| **Contains** | Word entries with surface form, left/right context IDs, cost, and features |
| **Access** | Memory-mapped for O(1) address space footprint |

The system dictionary contains all vocabulary entries with:
- **Surface form**: The written form (e.g., "日本語")
- **Left context ID**: ID for left-side connection costs
- **Right context ID**: ID for right-side connection costs
- **Cost**: Probability cost (lower = more likely)
- **Features**: Part-of-speech, conjugation, reading, pronunciation

### matrix.bin (Connection Cost Matrix)

| Property | Value |
|----------|-------|
| **Format** | Binary matrix |
| **Size** | 2-5 MB |
| **Contains** | Transition costs between context IDs |
| **Access** | Memory-mapped |

This matrix defines the cost of transitioning from one part-of-speech to another, enabling MeCab to find the most likely parse of ambiguous Japanese text.

### char.bin (Character Categories)

| Property | Value |
|----------|-------|
| **Format** | Binary definitions |
| **Size** | ~100 KB |
| **Contains** | Character class definitions (hiragana, katakana, kanji, etc.) |

Defines how to categorize characters for unknown word handling. Used when text contains characters not in the dictionary.

### unk.dic (Unknown Word Dictionary)

| Property | Value |
|----------|-------|
| **Format** | MeCab binary |
| **Size** | ~500 KB |
| **Contains** | Rules for handling unknown/compound words |

Provides fallback rules for:
- Unknown kanji compounds
- Out-of-vocabulary words
- Novel compound formations

## Loading Process

Open JTalk's Mecab_analysis() expects:

```
1. Directory path containing all four files
2. UTF-8 encoding for all text
3. Memory mapping handled by MeCab internally
```

### Android Integration

In NekoSpeak:

```kotlin
// OpenJtalkWrapper.kt
private fun extractDictionary(context: Context, targetDir: File) {
    AssetUtils.extractAssets(context, "open_jtalk_dic", targetDir.parentFile!!)
}

// Native initialization expects:
// initialize(dictionaryPath) -> Int
// where dictionaryPath contains sys.dic, matrix.bin, char.bin, unk.dic
```

### Memory Efficiency

| Approach | Memory | Load Time |
|----------|--------|-----------|
| CSV parsing | ~54 MB | ~2-3 seconds |
| Binary (mmap) | O(1) pages | ~50-100ms |

Binary format with memory mapping is essential for Android because:
- Only pages actually accessed are loaded (on-demand page faults)
- Dictionary can exceed heap size without OOM
- Fast initial load (no CSV parsing overhead)

## Generation Command

```bash
mecab-dict-index \
  -d /path/to/mecab-naist-jdic \
  -o /path/to/output \
  -f utf-8 \
  -t utf-8
```

This produces the four required files in the output directory.

## Alternative: Custom Binary Format

For potential future optimization, a custom format could use:

| Feature | Benefit |
|---------|---------|
| Custom header with magic number | Fast file format validation |
| Version field | Backward compatibility |
| Memory-mapped ByteBuffer access | Direct NIO mapping |
| O(1) lookup via binary search | Faster than hash for static data |

Current MeCab native format is already optimized for speed and memory. The custom format would only be beneficial if:
1. MeCab licensing becomes an issue
2. Need to integrate with other phonemization systems
3. Want to reduce dictionary size further

## File Verification

After compilation:

```bash
ls -l open_jtalk_dic/
# Should show:
# -rw-r--r-- sys.dic     (~10-15 MB)
# -rw-r--r-- matrix.bin  (~2-5 MB)
# -rw-r--r-- char.bin    (~100 KB)
# -rw-r--r-- unk.dic     (~500 KB)
```

Total: ~13-21 MB (down from ~54 MB CSV)

## License

The mecab-naist-jdic dictionary is distributed under modified BSD license.
See: `open_jtalk-1.11/mecab-naist-jdic/COPYING`

---

*Document created: 2026-03-09*
*NekoSpeak Japanese Kanji Support - Phase 02-02*
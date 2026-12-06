# Kokoro v1.0 — physical acoustic checks

Installed inventory: 54 voice IDs, eight languages. One distinct speaker per language synthesized short native-language fixtures. These are **offline recognizer transcripts**, not a human listening score; punctuation alone is not a word error. No personal text or real clone recordings were used.

| Language | Speaker | What the independent recognizer heard |
|---|---|---|
| en | `af_alloy` | The children read a book together after school. |
| es | `ef_dora` | Los niños leen un libro después de la escuela. |
| fr | `ff_siwis` | Les enfants listent un livre après la classe. |
| hi | `hf_alpha` | आज सुबह बच्छे स्कूल गई बगीचे में लाल पूल खिले है. |
| it | `if_sara` | I bambini leggono un libro dopo la scuola. |
| ja | `jf_alpha` | 子どもたちは学校の後で本を読みみます。 |
| pt | `pf_dora` | As crianças liem um livro depois da escola. |
| zh | `zf_xiaobei` | 今天早上孩子们去学校上课 |

The English, Spanish, Italian and Mandarin samples reproduced the expected words. French, Japanese, Portuguese and Hindi had differences, so the clips are evidence of language-specific output, not perfect pronunciation. Audio was collected directly from the requested bank; a separate Android reader test verified English↔Mandarin range routing. Neither test certifies all 54 embeddings.

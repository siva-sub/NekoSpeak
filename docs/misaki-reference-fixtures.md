# Misaki Reference Fixture Generation

This project keeps Android instrumentation golden fixtures aligned with upstream
Misaki Python outputs.

## What is generated

- `app/src/androidTest/assets/misaki_fixtures/zh_normalization_reference_generated.json`
- `app/src/androidTest/assets/misaki_fixtures/vi_cleaner_reference_generated.json`
- `app/src/androidTest/assets/misaki_fixtures/en_lexicon_reference_generated.json`

## Prerequisites

- Python environment with lightweight Misaki deps installed.
- `reference/misaki` present in this repository.

Example (same environment used during current parity work):

```bash
/tmp/misaki-venv/bin/pip install num2words regex numpy jieba pypinyin cn2an vietnam-number addict
```

## Regenerate fixtures

From repository root:

```bash
/tmp/misaki-venv/bin/python tools/generate_misaki_reference_fixtures.py
```

The script stubs heavy `misaki.en` imports (`spacy`, `torch`, `transformers`) so
lexicon-level EN fixtures can be generated without full NLP model installs.

# Choose a Phonon voice

NekoSpeak offers two Phonon models. The English model has 37 English presets and can import a compatible Gradium voice file. The separate multilingual model has **102 presets**: 37 English, 15 French, 13 German, 25 Spanish and 12 Portuguese. Five starters are included; download additional voices individually.

## Use a preset

1. Open **Voices → Create or import a voice**. Choose **Create or import with Phonon** for English or **Create or browse multilingual voices** for the five-language model. If prompted, install the selected model first.
2. Choose **Browse 37 Gradium voices** or **Browse 102 Gradium voices**. Search by name or region, then choose **Use** for an installed voice or **Get & use** to download one.
3. Preview a sentence in the speaker’s language. If numbers or abbreviations sound wrong, try spelling them out.

[Complete voice index](phonon-voices-index.md) · [Gradium’s audio previews](https://huggingface.co/gradium/phonon-voices#phonon-voices).

## Use a recording instead

Choose **Create from a recording** in either bank. NekoSpeak’s optional encoder creates the voice on your phone; it is not Gradium’s hosted enrollment service. [Recording instructions, WAV requirements and quality limits](phonon-on-phone.md).

## Downloads, credits and verification

The model and preset downloads come from a [pinned public mirror](https://huggingface.co/sivasub987/nekospeak-phonon-offline/tree/a1340bcc7c2b4fa7cd5c59f5f6dfe5c89630299b); no account is required. The [Gradium presets](https://huggingface.co/gradium/phonon-voices/tree/0ee17205f254b5abc43b266c8a0f215565c352f7) are Apache-2.0. The Phonon speech models, including the [multilingual ONNX conversion](https://huggingface.co/melser/phonon-40m-multilingual-onnx/tree/9375004a11378f4631b8df4b0f2f6dad79b2981b), are CC BY-NC 4.0. Accept the model terms before downloading.

[Five-language Android playback results](benchmarks/phonon-multilingual-handset.md) · [Experimental encoder evaluation](benchmarks/phonon-trained-adapter.md).

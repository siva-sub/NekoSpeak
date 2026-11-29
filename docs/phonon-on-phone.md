# Create a Phonon voice on an Android phone

1. In **Voices → Create or import a voice**, choose **Create or import with Phonon** (English) or **Create or browse multilingual voices**. Install the chosen speech model if prompted.
2. Choose **Create from a recording**. Review the encoder credits, noncommercial terms and limitations; download the **66.8 MB** optional encoder once. The download is from a [public, pinned model revision](https://huggingface.co/sivasub987/nekospeak-phonon-offline/tree/b2f6b084f7c04c44769c05821d2b4afa73c19da7/enrollment); no login or server enrollment is required.
3. For the multilingual model, choose a reader language. Tap **Record a sample** or **Choose a WAV file**. Try about a minute of clear speech from one speaker; stop early or continue up to two minutes. The reading passage is optional. No transcript is needed.
4. Name the voice, confirm you have permission, and tap **Create and use**. The phone runs the encoder locally, saves a private voice file, and selects it for playback. The recorder draft is temporary; an original WAV chosen through Android’s picker is not deleted. Internet is not needed for enrollment or playback once the selected model and encoder are installed.

**WAV import:** Use 1–120 seconds of uncompressed 16-bit PCM, mono or stereo, at 8–96 kHz. The phone uses speech throughout the clip, not just its opening.

**Quality:** This is NekoSpeak’s experimental Pocket-to-Phonon adapter, not Gradium’s hosted speaker encoder. The [desktop adapter evaluation](benchmarks/phonon-trained-adapter.md) matched the source speaker for only 6/16 utterances from non-Phonon synthetic voices. The selected language is reader metadata, not a guarantee of accent or identity preservation. Existing Gradium preset and manual English voice import workflows remain available.

## On-device verification

On a OnePlus CPH2663 (Android 16 / SM7675), the app downloaded and hash-verified the encoder. With network operations forbidden on the enrollment thread, it enrolled a 3.04 s synthetic reference WAV into each bank: **1.056 s** English and **0.873 s** multilingual, including model open and persistence. In each case all 64,000 speaker values were compared with a desktop reference; maximum absolute difference was 0.00000191. The ordinary Android TextToSpeech client selected the newly created private voice by ID and rendered 24 kHz audio. Local ASR recovered “The red kite is above the garden.” (English) and “Los niños leen un libro después de la escuela.” (Spanish). This tests real phone-side encoding, saving and reader playback—not microphone speaker fidelity. No private microphone audio was taken for this test.

The OnePlus tester also confirmed that cloning worked and asked for longer recordings. The handset timings above apply only to the short reference; they do not measure the two-minute workflow or its effect on speaker similarity.

**1.5.7:** Phonon now allows up to two minutes for the microphone and WAV import. A regression checks that a 120-second WAV with speech only in its last 20 seconds reaches the encoder windows, and that a 121-second WAV is rejected. This revision was not tested on a connected phone.

# Why a quiet ending became a loud whistle

The Android service previously peak-normalized each callback independently to 0.95 if its peak fell below 0.3. A quiet codec block following the last word could therefore get **more** gain than the word itself. Resampling was not involved in either affected 24 kHz engine.

| OnePlus output | Before service conversion | Old conversion | Corrected conversion |
|---|---|---|---|
| Reverb, “after school.” | A faint broadband burst around 7 kHz after the final `/l/`, about −51 dBFS RMS | Replaying its 4,096-sample callbacks brought the burst to about −17 dBFS RMS, nearly full-scale on peaks | No positive gain; the burst stays at its original level |
| Phonon, same sentence | Speech decays by about 2.16 s; the last frames contain residue near −80 dBFS, not a loud tone | Amount of amplification depended on how many 80 ms codec frames arrived together | No positive gain at any callback size |

The corrected converter attenuates only over-range blocks; legal PCM is unchanged, including quiet speech. A regression test feeds the same quiet 7.1 kHz ending in 480-, 1,920-, 4,096- and 30,720-sample chunks and requires byte-identical output. No global high-cut filter or end trim is used: either could remove real final consonants. A separate Android `TextToSpeech` client then selected each bank on the OnePlus and wrote the actual framework result (not the direct-engine WAV). Both passed and logged the intended engine. Last 80 ms, RMS/peak dBFS: phonon_40m_en 24000 67200 ending RMS dBFS -80.7 ending peak dBFS -78.3; reverb_q8 24000 67920 ending RMS dBFS -61.3 ending peak dBFS -53.4. This fixes artificial amplification; it does not claim that every model generates perfectly silent raw tails.

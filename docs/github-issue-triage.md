# GitHub issue triage — 29 November 2026

Reviewed the 23 issues returned by the GitHub CLI, including the history of the five previously closed issues. Replied to all 18 that were open. Closed only three duplicate reports, not the public-release bugs they referenced. No PR or release was changed.

[Related issues and PRs in the three model upstreams](upstream-engine-trackers.md).

## Source publication: 1.5.7

Reviewed all 23 issue threads again before publishing the development branch. A source push is not a GitHub APK release. No issue is closed on the strength of a host test or a different device.

| Report | What can now be checked in the branch | What remains open |
|---|---|---|
| [Cloning #14](https://github.com/siva-sub/NekoSpeak/issues/14) | [Physical English/Spanish Phonon enrollment and reader playback](phonon-on-phone.md); [corrected Pocket speech](benchmarks/handset-catalog/README.md). The OnePlus tester independently confirmed cloning and requested longer references. | The two-minute Phonon cap is covered by automation, not a measured improvement in speaker similarity or a repeat on the reporter’s device. |
| [Pocket download #24](https://github.com/siva-sub/NekoSpeak/issues/24), [combined report #13](https://github.com/siva-sub/NekoSpeak/issues/13) | [Corrected Pocket results](benchmarks/handset-catalog/README.md) link the tested bundle to intelligible output, not just a successful HTTP request. | Does not establish that a published APK, every network, or the original long reading session works. |
| [Kokoro inventory #5](https://github.com/siva-sub/NekoSpeak/issues/5) | [54 enumerated voices, eight language samples and their actual transcripts](benchmarks/handset-catalog/kokoro-audio.md). | Not a human evaluation of every speaker or accent. |
| [System reader #11](https://github.com/siva-sub/NekoSpeak/issues/11) | [Android framework reproduction and OnePlus reader tests](refactor/models/physical-reader-validation.md). | No conclusion about idle battery usage or scrolling on the reporter’s phone. |

Reports about OmniVoice, general model import, distribution and feature requests retain the individual dispositions below. A supported bank-specific import is not general-purpose sideloading.

**Public evidence replies:** [#14](https://github.com/siva-sub/NekoSpeak/issues/14#issuecomment-7254861536) · [#24](https://github.com/siva-sub/NekoSpeak/issues/24#issuecomment-7254861959) · [#13](https://github.com/siva-sub/NekoSpeak/issues/13#issuecomment-7254862343) · [#5](https://github.com/siva-sub/NekoSpeak/issues/5#issuecomment-7254862687) · [#11](https://github.com/siva-sub/NekoSpeak/issues/11#issuecomment-7254863010). All five stayed open. Other threads had no new test result; their earlier replies are preserved below.

**Clean-source verification:** The committed project files were exported to an empty directory. Android debug packaging succeeded; the core (22), audio (6), data (22) and engines (123) JVM test cases passed with no skips or failures. This did not run Android instrumentation or install anything on a handset.

## Incoming pull requests

Both open PRs target `main`. GitHub reports them mergeable against that branch; that is not a test of the modular Android branch.

| PR | What the patch does | Recommendation |
|---|---|---|
| [#27: Pocket bundle and initialization timeout](https://github.com/siva-sub/NekoSpeak/pull/27) | Corrects the dead model URL and INT8 bundle paths, downloads the voice BOS tensor, and increases the startup wait to 30 seconds. Its engine diff does **not** apply that tensor to the reference frames. | Credit the diagnosis; do not merge verbatim into the candidate. The candidate already applies the learned tensor and verifies the spoken words, not just nonzero audio. Keep [#24](https://github.com/siva-sub/NekoSpeak/issues/24) open until there is a public fixed build. |
| [#26: Pocket sideload fallback](https://github.com/siva-sub/NekoSpeak/pull/26) | Changes the repository URL, tries app-specific external storage and alternate filenames, and adds a debug APK workflow. | Review sideloading separately under [#21](https://github.com/siva-sub/NekoSpeak/issues/21). A filename alias alone is not evidence that a complete compatible bundle was supplied; keep CI changes separate. |

The two older PRs were closed without merging: [#18](https://github.com/siva-sub/NekoSpeak/pull/18) explicitly proposed applying the Pocket BOS tensor, and [#10](https://github.com/siva-sub/NekoSpeak/pull/10) proposed hiding the preview while scrolling. Neither open Pocket PR fixes the separate [OmniVoice 80% report](https://github.com/siva-sub/NekoSpeak/issues/15). At recheck, all 15 open issues still had the maintainer’s earlier reply as their latest comment.

The [Pocket ONNX converter’s voice-state discussion](https://huggingface.co/KevinAHM/pocket-tts-onnx/discussions/3) is also relevant to cloning: the maintainer did not plan a new state-file format simply to reduce load time once encoding is skipped. In a [separate bundle discussion](https://huggingface.co/KevinAHM/pocket-tts-onnx/discussions/4), the maintainer notes that a newer English checkpoint is not covered by that export. Do not treat the latest upstream checkpoint and the installed Android bundle as interchangeable.

## Issue log

| Issue | State / reason | Maintainer reply |
|---|---|---|
| [#29 Bug: can't download model](https://github.com/siva-sub/NekoSpeak/issues/29) | open | [Reply](https://github.com/siva-sub/NekoSpeak/issues/29#issuecomment-7252582079) |
| [#28 Omnivoice doesn't work at all and I wasted a lot of time trying to get it working](https://github.com/siva-sub/NekoSpeak/issues/28) | open | [Reply](https://github.com/siva-sub/NekoSpeak/issues/28#issuecomment-7252730686) |
| [#25 Bug: It is not possible to download the full version of OmniVoice and Pocket -TTS. OmniVoice downloads up to 80 percent and then stops the download.](https://github.com/siva-sub/NekoSpeak/issues/25) | closed · duplicate | [Reply](https://github.com/siva-sub/NekoSpeak/issues/25#issuecomment-7252735918) |
| [#24 Bug: Pocket-TTS download url is wrong. 404](https://github.com/siva-sub/NekoSpeak/issues/24) | open | [Reply](https://github.com/siva-sub/NekoSpeak/issues/24#issuecomment-7252730175) |
| [#23 Add the app to F-Droid](https://github.com/siva-sub/NekoSpeak/issues/23) | open | [Reply](https://github.com/siva-sub/NekoSpeak/issues/23#issuecomment-7252581302) |
| [#22 Adding silence time (pause) in ms at end of sentence?](https://github.com/siva-sub/NekoSpeak/issues/22) | open | [Reply](https://github.com/siva-sub/NekoSpeak/issues/22#issuecomment-7252729732) |
| [#21 add a model import feature](https://github.com/siva-sub/NekoSpeak/issues/21) | open | [Reply](https://github.com/siva-sub/NekoSpeak/issues/21#issuecomment-7252729324) |
| [#20 Download bug](https://github.com/siva-sub/NekoSpeak/issues/20) | closed · duplicate | [Reply](https://github.com/siva-sub/NekoSpeak/issues/20#issuecomment-7252735060) |
| [#19 Bug: used call audio stream](https://github.com/siva-sub/NekoSpeak/issues/19) | closed · completed | Previously closed |
| [#15 OmniVoice download always fails at 80%](https://github.com/siva-sub/NekoSpeak/issues/15) | open | [Reply](https://github.com/siva-sub/NekoSpeak/issues/15#issuecomment-7252728905) |
| [#14 The voice cloning feature is not functioning.](https://github.com/siva-sub/NekoSpeak/issues/14) | open | [Reply](https://github.com/siva-sub/NekoSpeak/issues/14#issuecomment-7252810255) |
| [#13 Bug: Is it just me, or connection problem? Cannot download PocketTTS nor OmniVoice, plus some lag and missing sentences](https://github.com/siva-sub/NekoSpeak/issues/13) | open | [Reply](https://github.com/siva-sub/NekoSpeak/issues/13#issuecomment-7252728370) |
| [#12 Bug: ominiVoice download stuck at 80%](https://github.com/siva-sub/NekoSpeak/issues/12) | closed · duplicate | [Reply](https://github.com/siva-sub/NekoSpeak/issues/12#issuecomment-7252734035) |
| [#11 Piper lags and system-wide TTS issue](https://github.com/siva-sub/NekoSpeak/issues/11) | open | [Reply](https://github.com/siva-sub/NekoSpeak/issues/11#issuecomment-7252581659) |
| [#9 你需要构建赞助商去训练更多的语音种类模型](https://github.com/siva-sub/NekoSpeak/issues/9) | closed · not_planned | Previously closed |
| [#8 Integrate Libtashkeel for arabic voices](https://github.com/siva-sub/NekoSpeak/issues/8) | open | [Reply](https://github.com/siva-sub/NekoSpeak/issues/8#issuecomment-7252727777) |
| [#7 Request for the implementation of Piper optimizations](https://github.com/siva-sub/NekoSpeak/issues/7) | open | [Reply](https://github.com/siva-sub/NekoSpeak/issues/7#issuecomment-7252725890) |
| [#6 Piper voices announce Espeak's phoneme language changes](https://github.com/siva-sub/NekoSpeak/issues/6) | open | [Reply](https://github.com/siva-sub/NekoSpeak/issues/6#issuecomment-7252725445) |
| [#5 Support for other voices/languages in kokoro engine](https://github.com/siva-sub/NekoSpeak/issues/5) | open | [Reply](https://github.com/siva-sub/NekoSpeak/issues/5#issuecomment-7252809696) |
| [#4 app (v8a) closing after a few seconds now that I tried to clone a voice](https://github.com/siva-sub/NekoSpeak/issues/4) | closed · completed | Previously closed |
| [#3 SIGBUS (BUS_ADRALN) crash when loading INT8 ONNX model on ARMv7 (32-bit) Android](https://github.com/siva-sub/NekoSpeak/issues/3) | open | [Reply](https://github.com/siva-sub/NekoSpeak/issues/3#issuecomment-7252724636) |
| [#2 GPU/NPU support ](https://github.com/siva-sub/NekoSpeak/issues/2) | closed · completed | Previously closed |
| [#1 App crashes after initial configuration](https://github.com/siva-sub/NekoSpeak/issues/1) | closed · completed | Previously closed |

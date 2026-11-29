# Audio Routing & Stream Type (Issue #19)

## Summary

**NekoSpeak does not select the audio stream, category, or output route.** It
returns synthesized PCM-16 audio through the standard Android
[`SynthesisCallback`](https://developer.android.com/reference/android/speech/tts/SynthesisCallback)
API. The Android Text-to-Speech **framework** (and the calling app) decides the
stream, `AudioAttributes`, and physical output device.

Issue: <https://github.com/siva-sub/NekoSpeak/issues/19>

## How the audio path actually works

```
Caller app                Android TTS framework            NekoSpeak
──────────                ────────────────────            ──────────
TextToSpeech.speak() ──►  bindService(TTS_SERVICE) ──►   onSynthesizeText()
                          framework creates AudioTrack    │
                          with its own AudioAttributes     ▼
                          ◄────────────────────────────   callback.audioAvailable(PCM16)
                          plays PCM on chosen stream       │
                                                          done()
```

NekoSpeak's `NekoTtsService.onSynthesizeText()` calls:

1. `callback.start(sampleRate, ENCODING_PCM_16BIT, 1)`
2. `callback.audioAvailable(bytes, offset, len)` — repeatedly
3. `callback.done()`

The framework owns the `AudioTrack`, picks the stream (`STREAM_MUSIC` on AOSP,
but OEM-modified), applies the calling app's `AudioAttributes`, and routes to
the active output device. NekoSpeak never touches `AudioTrack`, `MediaPlayer`,
`AudioManager.setStreamVolume()`, or `STREAM_VOICE_CALL`.

Confirmed by code search: the only `MediaPlayer`/`AudioTrack` use in the app is
in `VoiceRecorderScreen.kt` (recording *preview* playback inside the app's own
UI), never inside the TTS service.

## Why "call audio stream" symptoms happen anyway

When users perceive speech going to the earpiece / call stream, the cause is
almost always **framework- or caller-side**, not NekoSpeak:

| Cause | Who controls it |
|-------|-----------------|
| Calling app built its `AudioTrack` with `USAGE_VOICE_COMMUNICATION` | The other app |
| Device is in `MODE_IN_COMMUNICATION` / `MODE_IN_CALL` (another app holds audio focus for a call) | Android / calling app |
| Bluetooth SCO (call profile) is active and hijacks routing | Android + BT device |
| OEM-specific TTS routing (some Vivo/iQOO/Samsung builds route TTS differently) | Device firmware |
| Accessibility / screen-reader audio attributes | Caller (TalkBack etc.) |

NekoSpeak cannot override these from inside a `TextToSpeechService`, because the
service does not own the playback `AudioTrack`.

## What NekoSpeak now does to help (#19)

Even though NekoSpeak cannot force a route, users asked for diagnostics so they
can capture *what the framework chose*. As of this change:

1. **`AudioDiagnostics.snapshot()`** — captures the framework-side audio state
   (audio mode, active output device types, Bluetooth SCO state, speaker state).
2. **Logged at every synthesis start** into the support log, so it is included
   in **Generate Support Report** (Settings → About).
3. The snapshot line looks like:
   `audioMode=NORMAL activeOutput=speaker,bt_a2dp btSco=false speakerOn=false`

When a user reports a routing problem, ask them to:

1. Reproduce the issue while NekoSpeak is the system TTS engine.
2. Open Settings → About → **Generate Support Report**.
3. Share the report and look for the `Audio route:` line(s) in `events.log`.

If `audioMode=IN_COMMUNICATION` or `activeOutput=earpiece`/`bt_sco` shows up,
the root cause is on the framework/caller side, and the user should:

- Check whether a VoIP/call app is holding communication audio focus.
- Toggle Bluetooth off/on to release SCO routing.
- Test from the Android TTS settings preview vs. the third-party app to
  isolate whether the *caller's* AudioAttributes are the problem.

## What NekoSpeak deliberately does NOT do

- It does **not** create its own `AudioTrack` to "force" a route. Doing so would
  break the standard TTS contract, cause double-audio, and fight the framework.
- It does **not** add a "force media stream" setting, because the service has no
  playback object to configure. (A separate in-app *preview* player could do
  this, but that is a different feature and would not affect system-wide TTS.)

## Related

- Android `SynthesisCallback` docs: the framework consumes the PCM.
- This is consistent with how Piper, RHVoice, and eSpeak TTS engines behave on
  Android — none of them select the output stream either.

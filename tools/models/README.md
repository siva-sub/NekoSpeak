# Experimental model artifacts

These tools prepare **test bundles**, not entries in the app's production model
catalog. See [the implementation plan](../../docs/MODEL_INTEGRATION_PLAN.md) and
[ADR-006](../../docs/adr/ADR-006-additive-model-backends.md). Pinning a bundle does
not mean its engine is implemented or device-verified.

- `models.lock.json`: selected files for all seven requested bundles, exact source
  revisions, sizes and SHA-256 digests. Alternative/demo graphs are excluded.
- `lock_models.py`: maintenance tool to regenerate the lock from its explicit
  source pins. Review the resulting diff; normal downloads use the existing lock.
- `fetch_models.py`: verify/download/resume individual files into the ignored
  `.cache/model-integration/weights/<model>/` directory. Promote `.part` only after
  exact size and hash match. The CLI fails on any unverified file; a partially
  populated directory is **not** a verified bundle.
- `test_fetch_models.py`: offline tests for small files, truncation/resume, ignored
  and invalid ranges, HTTP 416/404, corruption, oversize responses and interruption.

Run from the repository root:

```bash
python3 -m unittest discover -s tools/models -p 'test_*.py' -v
python3 tools/models/fetch_models.py matcha_litert
python3 tools/models/fetch_models.py matcha_litert --verify-only
```

No production download behavior is changed by these scripts. The separate
`ModelRepository` repair is device-verified for all current catalog downloads;
Pocket URL/BOS/KV synthesis integration remains open. Inflect's FP32 bundle is
pinned here, not yet an implemented engine.

## Matcha device check

1. Discover the connected device (`simvyn device list --json`). Do not assume the
   SoC from its product name: `adb -s <serial> shell getprop ro.soc.model`.
2. Build fresh debug + androidTest APKs via the repository's **gradle-run** skill.
   LiteRT 2.2.0 needs the coordinated toolchain recorded in ADR-006. Inspect the
   wrapper result and test XML before using any APK; a failed build can leave old
   APKs on disk.
3. Install the fresh ARM64 debug APK and test APK using `simvyn app install`.
   Preserve app data; no uninstall/clear is needed.
4. Stage the verified bundle outside production model directories:

   ```bash
   adb -s <serial> shell mkdir -p /sdcard/Android/data/com.nekospeak.tts.dev/files/experimental
   adb -s <serial> push .cache/model-integration/weights/matcha_litert /sdcard/Android/data/com.nekospeak.tts.dev/files/experimental/
   ```

   Verify all eight files on the device with `sha256sum` against the lock before
   testing. Do not rely on the instrumentation assumption check: it only skips
   the test when weights were not staged.
5. Run the actual engine through the instrumentation entry point:

   ```bash
   adb -s <serial> shell am instrument -w -r -e class com.nekospeak.tts.engine.MatchaDeviceTest com.nekospeak.tts.dev.test/androidx.test.runner.AndroidJUnitRunner
   ```

6. Require an executed test, not a skip. Inspect `MatchaDeviceTest` logcat for load
   time, synthesis time, PCM count and RMS. Pull the generated
   `/sdcard/Android/data/com.nekospeak.tts.dev/files/matcha-device.wav` for listening.

The first test covers seeded repeatability, PCM range/non-silence, request
cancellation, sink rejection and reinitialization. It does **not** establish
reference parity, GPU correctness, intelligibility, peak-memory behavior, or all
coroutine/stop races. Those remain separate release gates. Decoder placement stays
CPU. No speed or release claim follows merely from finite PCM.

## Independent Matcha CPU oracle

After the device test, compare its WAV against the separately implemented host
reference (Python 3.12, `ai-edge-litert==2.2.0`, NumPy, and a JDK):

```sh
adb -s <serial> pull /sdcard/Android/data/com.nekospeak.tts.dev/files/matcha-device.wav .cache/model-integration/evidence/matcha-device.wav
.cache/model-integration/venv/bin/python tools/models/verify_matcha.py --device-wav .cache/model-integration/evidence/matcha-device.wav
```

Verified on a OnePlus CPH2663 (SM7675): 70,656 samples, correlation 0.9999999567,
relative RMSE 0.0003343. The seeded fixture passes; broader audio, hardware
acceleration, memory and shipping gates remain unchecked in the plan.

## Source / licensing

Source repositories and exact revisions are in the plan and lock. Matcha host
algorithms derive from Google AI Edge's Apache-2.0 `MatchaSynthesizer.kt` and
`MatchaG2P.kt`. Their model files have their own upstream license/provenance;
download tooling does not grant redistribution rights. Preserve license notices
when packaging or exposing any new bundle.

"""Check required native/dictionary payloads and excluded assets in the F-Droid APK."""
import sys
from pathlib import Path
from zipfile import ZipFile

with ZipFile(sys.argv[1]) as apk:
    names = apk.namelist()
    binaries = {name for name in names if name.startswith("lib/") and name.endswith(".so")}
    abis = {name.split("/")[1] for name in binaries}
    if abis != {"arm64-v8a"}:
        sys.exit(f"Expected only ARM64; got {sorted(abis)}")
    required = {"ttsespeak", "openjtalk", "nekospeak", "openjtalkjni"}
    missing = {f"lib/arm64-v8a/lib{name}.so" for name in required} - binaries
    if missing:
        sys.exit(f"Missing native libraries: {sorted(missing)}")
    forbidden = {"libptts_ffi.so", "libphonon_jni.so", "libreverb_render.so"}
    extra = {Path(path).name for path in binaries} & forbidden
    if extra:
        sys.exit(f"Unexpected disabled native libraries: {sorted(extra)}")
    dictionaries = [f"assets/espeak-ng-data/{lang}_dict" for lang in ("en", "es", "fr", "hi")]
    for dictionary in [*dictionaries, "assets/espeak-ng-data/phondata", "assets/open_jtalk_dic/sys.dic"]:
        if dictionary not in names or apk.getinfo(dictionary).file_size == 0:
            sys.exit(f"Missing generated dictionary: {dictionary}")
    if any(name.startswith("assets/mlkit-") for name in names):
        sys.exit("Unexpected ML Kit model assets")
    for starter in ("assets/paradee/config.json", "assets/paradee/onnx/paradee_int8.onnx"):
        if starter not in names or apk.getinfo(starter).file_size == 0:
            sys.exit(f"Missing Paradee starter: {starter}")
    for name in names:
        if name.startswith(("assets/misaki/pos/", "assets/mithi_tiny/", "assets/piper/", "assets/pocket/", "assets/gradium_voices/")):
            sys.exit(f"Unexpected excluded model asset: {name}")
    print(f"{Path(sys.argv[1]).name}: ARM64, native and dictionary payloads and starter assets checked")

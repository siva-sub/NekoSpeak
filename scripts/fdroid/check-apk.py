"""Validate the architecture and external native payloads of the unsigned candidate."""
import sys
from pathlib import Path
from zipfile import ZipFile

with ZipFile(sys.argv[1]) as apk:
    names = apk.namelist()
    binaries = {name for name in names if name.startswith("lib/") and name.endswith(".so")}
    abis = {name.split("/")[1] for name in binaries}
    if abis != {"arm64-v8a"}:
        sys.exit(f"Expected only ARM64; got {sorted(abis)}")
    required = {"ttsespeak", "openjtalk", "ptts_ffi", "phonon_jni", "reverb_render", "nekospeak", "openjtalkjni"}
    missing = {f"lib/arm64-v8a/lib{name}.so" for name in required} - binaries
    if missing:
        sys.exit(f"Missing native libraries: {sorted(missing)}")
    for dictionary in ("assets/espeak-ng-data/en_dict", "assets/espeak-ng-data/phondata", "assets/open_jtalk_dic/sys.dic"):
        if dictionary not in names or apk.getinfo(dictionary).file_size == 0:
            sys.exit(f"Missing generated dictionary: {dictionary}")
    if any(name.startswith("assets/mlkit-") for name in names):
        sys.exit("Unexpected ML Kit model assets")
    print(f"{Path(sys.argv[1]).name}: ARM64, all seven project libraries present")

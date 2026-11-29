#!/usr/bin/env python3
"""Run only on a physical, explicitly selected device with a preprovisioned NekoSpeak QA catalog."""
import argparse, subprocess
from pathlib import Path
from catalog_benchmark_report import MODELS,summarize
p=argparse.ArgumentParser();p.add_argument("--serial",required=True);p.add_argument("--raw",required=True,type=Path);p.add_argument("--report",required=True,type=Path);a=p.parse_args()
if a.raw.exists(): p.error("use a new raw output directory")
a.raw.mkdir(parents=True);adb=["adb","-s",a.serial,"shell"]
def shell(*args): return subprocess.run(adb+list(args),check=True,text=True,capture_output=True).stdout
assert shell("getprop","ro.kernel.qemu").strip()!="1", "use a physical handset"
pkg="com.nekospeak.tts.handsetqa";assert shell("pm","path",pkg).startswith("package:")
for order,models in enumerate([MODELS,list(reversed(MODELS))]):
    for model in models:
        base=f"measure-{order}-{model}"
        for name in ("battery","thermalservice"): (a.raw/(base+"-"+("thermal" if name=="thermalservice" else name)+".txt")).write_text(shell("dumpsys",name))
        text=shell("am","instrument","-w","-e","class","com.nekospeak.tts.engine.CatalogBenchmarkTest","-e","catalogModels",model,pkg+".test/androidx.test.runner.AndroidJUnitRunner");(a.raw/(base+".txt")).write_text(text)
        if "OK (1 test)" not in text: raise SystemExit(f"failed: {base}; see its log")
summarize(a.raw,a.report)

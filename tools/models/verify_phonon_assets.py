#!/usr/bin/env python3
"""Verify pinned official Phonon assets for QA. No credentials, no recording uploads."""
import hashlib, pathlib, urllib.request, sys, concurrent.futures
base=pathlib.Path(__file__).resolve().parents[2]
voices=base/"data/src/main/assets/gradium_voices"
cache=base/".cache/phonon-multi-check"
pin="0ee17205f254b5abc43b266c8a0f215565c352f7"
model="https://huggingface.co/melser/phonon-40m-multilingual-onnx/resolve/9375004a11378f4631b8df4b0f2f6dad79b2981b/"
starts=set(["NbpkqMVS3CJeq2j8","t-_TS1e-0GzDAX02","FXxJ9mANRq6BCTX5","2A2fFf8SkDEJ8nzx","KgC2Nqnjj48NUiyV"])
def get(item):
    url,dest,sha=item; dest.parent.mkdir(parents=True,exist_ok=True)
    if dest.is_file() and hashlib.sha256(dest.read_bytes()).hexdigest()==sha:return
    import tempfile,os,shutil
    with tempfile.NamedTemporaryFile(dir=dest.parent,delete=False) as tmp:
        path=pathlib.Path(tmp.name)
        try:
            with urllib.request.urlopen(url,timeout=180) as res:shutil.copyfileobj(res,tmp)
            tmp.flush(); assert hashlib.sha256(path.read_bytes()).hexdigest()==sha, dest
            os.replace(path,dest)
        finally:path.unlink(missing_ok=True)
items=[]
for line in (voices/"catalog.tsv").read_text().splitlines():
    id,name,locale,gender,sha=line.split("\t"); file=id+".safetensors"
    items.append(("https://huggingface.co/gradium/phonon-voices/resolve/"+pin+"/voices/"+file,(voices if id in starts else cache/"voices")/file,sha))
for line in urllib.request.urlopen(model+"SHA256SUMS").read().decode().splitlines():
    sha,path=line.split();
    if path.startswith(("models/", "assets/")):items.append((model+path,cache/"phonon_multi"/path,sha))
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:list(pool.map(get,items))
print("Verified",len(items),"files against upstream digests.")

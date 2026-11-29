import sys
from pathlib import Path
sys.path.insert(0,str(Path("tools/models").resolve()))
import probe_pocket_phonon as m
import numpy as np
from safetensors.numpy import load_file
target="The green suitcase is waiting beside the window."
skip=set(["NbpkqMVS3CJeq2j8","LMDIYE0Oa377Qh6Z","NIWIOv5vTi5eRMj8"])
bank=np.stack([load_file(str(p))["speaker_wavs"][0].T for p in sorted((m.root/"voices").glob("*.safetensors")) if p.stem not in skip]);prior=bank.mean(axis=(0,1));sig=bank.std(axis=(0,1)); template=bank.mean(axis=0)
print("unrelated calibration voices",len(bank),flush=True)
m.wav("mean-control",m.render(template,target))
for name in ["easton","zoey","juniper"]:
 for method in ["projected","hidden"]:
  v=load_file(str(m.outdir/(name+"-"+method+".safetensors")))["speaker_wavs"][0].T
  norm=(v-v.mean(axis=0))/np.maximum(v.std(axis=0),1e-6)
  audio=m.render((norm*sig+prior).astype(np.float32),target);m.wav(name+"-"+method+"-cal",audio);print(name,method,len(audio)/24000,flush=True)

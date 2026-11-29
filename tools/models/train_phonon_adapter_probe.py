"""Research only. Offline speaker-held-out Pocket → Phonon ridge regression. Run from project root."""
import os
os.environ["HF_HUB_OFFLINE"] = "1"
import csv, json
from pathlib import Path
import numpy as np
import soundfile as sf
import torch
from huggingface_hub import hf_hub_download
from safetensors.torch import load_file
from transformers import PocketTTSAudioTokenizerConfig, PocketTTSAudioTokenizerModel
from probe_pocket_phonon import render, preset, root
from score_phonon_probe import embedding

out = root / "trained-adapter-v1"
out.mkdir(exist_ok=True)
held = ("Zoey", "Juniper", "Easton", "Micah", "Maeve", "Freya", "Alfie", "Hugh")
reference = "When the morning train arrived, the children walked across the square and opened the garden gate."
tests = ["The old red bicycle is leaning against a wall.", "At noon the baker brought fresh bread to the station."]

from experimental_phonon_enroll import fit, load_codec, features

def synth(path, v, text):
    if not path.exists():
        sf.write(path, render(np.ascontiguousarray(v,dtype=np.float32), text), 24000)
    clip, rate = sf.read(path,dtype="float32")
    assert rate == 24000 and np.isfinite(clip).all() and len(clip)>1920
    return clip

def run():
    with open("data/src/main/assets/gradium_voices/catalog.tsv") as f:
        catalog = list(csv.reader(f,delimiter="\t"))
    codec = load_codec(); records = {}
    for i,(uid,name,locale,gender,digest) in enumerate(catalog):
        assert uid not in records
        clip=synth(out/(uid+"-ref.wav"),preset(uid),reference)
        fpath=out/(uid+"-pocket.npy")
        if not fpath.exists(): np.save(fpath,features(codec,clip))
        records[uid]=(name,np.load(fpath))
        if i%20==0: print("reference",i+1,"of",len(catalog),flush=True)
    train=[uid for uid,(name,_) in records.items() if name not in held]
    test=[next(uid for uid,(name,_) in records.items() if name==wanted) for wanted in held]
    assert len(train)==94 and len(test)==8 and set(train).isdisjoint(test)
    x=np.stack([records[u][1] for u in train]).astype(np.float64); xc=x.mean(0); xs=np.maximum(x.std(0),1e-5); x=(x-xc)/xs
    x/=np.maximum(np.linalg.norm(x,axis=1,keepdims=True),1e-8)
    # Fixed regularizer; no tuning or scaling parameters estimated on the held-out speakers.
    k=x@x.T+0.10*np.eye(len(train));prior=np.stack([preset(u) for u in train]);mu=prior.mean(0);mean=prior.mean(1);logstd=np.log(np.maximum(prior.std(1),1e-5))
    state=fit(np.stack([records[u][1] for u in train]),prior); np.savez_compressed(out/"ridge-full.npz",**state)
    template=(mu-mu.mean(0))/np.maximum(mu.std(0),1e-5)
    refs=np.stack([embedding(out/(uid+"-ref.wav")) for uid in test]); rows=[]
    for i,uid in enumerate(test):
        q=(records[uid][1]-xc)/xs;q/=max(np.linalg.norm(q),1e-8);sim=x@q;w=np.linalg.solve(k,sim)
        def predict(values):
            avg=values.mean(0); return avg+np.tensordot(w,values-avg,axes=1)
        candidates={"ridge-full":predict(prior),"ridge-moments":template*np.exp(predict(logstd))+predict(mean),"nearest-training-preset":prior[int(sim.argmax())],"mean-no-reference":mu,"official-positive":preset(uid)}
        for mode,v in candidates.items():
            for j,text in enumerate(tests):
                fn=out/(uid+"-"+mode+"-"+str(j)+".wav");synth(fn,v,text);scores=refs@embedding(fn);winner=int(scores.argmax())
                rows.append(dict(source=held[i],mode=mode,sentence=j,winner=held[winner],cosine=float(scores[i]),margin=float(scores[i]-np.delete(scores,i).max()),file=fn.name))
        print("held-out",held[i],flush=True)
    (out/"results.json").write_text(json.dumps(rows,indent=2))
    for mode in candidates:
        r=[s for s in rows if s["mode"]==mode];print(mode,sum(a["source"]==a["winner"] for a in r),"/",len(r),"median target cosine",round(float(np.median([a["cosine"] for a in r])),3),flush=True)

if __name__ == "__main__":
    run()

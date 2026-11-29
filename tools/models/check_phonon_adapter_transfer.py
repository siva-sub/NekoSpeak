"""Cross-engine, same-language test. None of these synthetic benchmark voices trained the adapter."""
import json
import numpy as np
from pathlib import Path
import soundfile as sf
from probe_pocket_phonon import render
from score_phonon_probe import embedding
from experimental_phonon_enroll import audio, prompt, features, load_codec
from train_phonon_adapter_probe import out,tests

def main():
    speakers={"piper_en_US-amy-low":"Amy","kitten2_nano_en":"Eleanor","pocket_v1":"Alba","supertonic":"M1","reverb_q8":"Narrator","mithi_tiny":"Satvik","indic_tiny_en":"Indic-female","kokoro_v1.0":"Alloy"}
    dest=out/"transfer";dest.mkdir(exist_ok=True);inputs=[]; names=list(speakers.values())
    for bank,name in speakers.items():
        folder="bos-audio" if bank=="pocket_v1" else "audio"; wav=audio(Path(".cache/catalog-bench")/folder/(bank+"-en.wav"));inputs.append(wav);sf.write(dest/(name+"-reference.wav"),wav,24000)
    refs=np.stack([embedding(dest/(n+"-reference.wav")) for n in names]);codec=load_codec();rows=[]
    with np.load(out/"ridge-full.npz",allow_pickle=False) as state:
        for i,(name,x) in enumerate(zip(names,inputs)):
            p=prompt(state,features(codec,x));
            for j,t in enumerate(tests):
                f=dest/(name+"-"+str(j)+".wav");sf.write(f,render(p[0].T,t),24000);s=refs@embedding(f);rows.append(dict(source=name,sentence=j,winner=names[int(s.argmax())],cosine=float(s[i]),margin=float(s[i]-np.delete(s,i).max()),file=f.name));
    (dest/"results.json").write_text(json.dumps(rows,indent=2));print("External top1",sum(r["source"]==r["winner"] for r in rows),"/",len(rows),flush=True)
if __name__=="__main__": main()

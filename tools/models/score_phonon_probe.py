"""Offline three-way speaker identification; requires the pinned WeSpeaker graph and generated clips."""
from pathlib import Path
import json
import kaldi_native_fbank as knf
import numpy as np
import onnxruntime as ort
import soundfile as sf
from scipy.signal import resample_poly
root=Path(".cache/phonon-multi-check");folder=root/"pocket-bridge"
opts=ort.SessionOptions();opts.intra_op_num_threads=3
v=ort.InferenceSession(str(root/"verifier.onnx"),opts,providers=["CPUExecutionProvider"])
def embedding(p):
 x,sr=sf.read(p,dtype="float32");assert sr==24000;x=resample_poly(x,2,3)*32768
 opt=knf.FbankOptions();opt.frame_opts.dither=0.;opt.frame_opts.window_type="hamming";opt.mel_opts.num_bins=80;opt.energy_floor=1.;fb=knf.OnlineFbank(opt);fb.accept_waveform(16000,x.tolist());n=fb.num_frames_ready;fs=np.stack([fb.get_frame(i) for i in range(n)]);fs-=fs.mean(axis=0);e=v.run(["embs"],{"feats":fs[None]})[0].ravel();return e/np.linalg.norm(e)
if __name__ == "__main__":
    names=["zoey","easton","juniper"];refs=np.stack([embedding(folder/(n+"-reference.wav")) for n in names])
    for method in ["control","pocket-roundtrip","projected","hidden","projected-cal","hidden-cal"]:
     for i,name in enumerate(names):
      e=embedding(folder/(name+"-"+method+".wav"));s=refs@e;print(json.dumps(dict(method=method,source=name,winner=names[int(s.argmax())],target=round(float(s[i]),3),margin=round(float(s[i]-max(s[j] for j in range(3) if j!=i)),3))),flush=True)

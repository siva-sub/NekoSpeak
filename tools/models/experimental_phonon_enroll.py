"""Historical fixture evaluation helpers, not a supported voice-enrollment tool."""
import os
os.environ["HF_HUB_OFFLINE"] = "1"
import  math
from pathlib import Path
import numpy as np
import soundfile as sf
import torch
from scipy.signal import resample_poly
from huggingface_hub import hf_hub_download
from safetensors.torch import load_file
from transformers import PocketTTSAudioTokenizerConfig, PocketTTSAudioTokenizerModel

def load_codec():
    torch.set_num_threads(2)
    p = Path(hf_hub_download("eustlb/pocket-tts-mimi", "model.safetensors", revision="a1328015d7e62fe9fcbed4d96d760b744b46cbb1", local_files_only=True))
    codec = PocketTTSAudioTokenizerModel(PocketTTSAudioTokenizerConfig.from_pretrained(p.parent, local_files_only=True)).eval()
    codec.load_state_dict(load_file(p), strict=True)
    return codec

@torch.inference_mode()
def features(codec, clip):
    captured = []
    hook = codec.encoder.downsample.register_forward_pre_hook(lambda module, args: captured.append(args[0]))
    try:
        raw = codec.encode(torch.from_numpy(clip.copy())[None,None,:]).latents.transpose(1,2)
    finally:
        hook.remove()
    return torch.cat([stat for layer in (raw, captured[0]) for stat in (layer.mean(-1),layer.std(-1))],1)[0].numpy()

def fit(x, prompts):
    x=np.asarray(x,np.float64); xc=x.mean(0); xs=np.maximum(x.std(0),1e-5);x=(x-xc)/xs
    x/=np.maximum(np.linalg.norm(x,axis=1,keepdims=True),1e-8)
    mu=prompts.mean(0); k=x@x.T+0.10*np.eye(len(x))
    # Store ridge coefficients, not individual training voice files.
    coefficients=np.linalg.solve(k,(prompts-mu).reshape(len(x),-1)).astype("float32")
    return dict(x=x,xc=xc,xs=xs,mu=mu,coefficients=coefficients)

def prompt(state, features):
    q=(features-state["xc"])/state["xs"]; q/=max(np.linalg.norm(q),1e-8)
    predicted=state["mu"]+((state["x"]@q)@state["coefficients"]).reshape(125,512)
    assert np.isfinite(predicted).all()
    return np.ascontiguousarray(predicted.T[None],dtype=np.float32)

def audio(path):
    info=sf.info(path)
    if info.format not in ("WAV","WAVEX") or info.channels not in (1,2) or not (8000<=info.samplerate<=96000 and 1<=info.duration<=15):
        raise ValueError("Use 1–15 seconds of clear mono or stereo WAV, 8–96 kHz.")
    x,rate=sf.read(path,dtype="float32",always_2d=True); x=x.mean(1); d=math.gcd(rate,24000)
    if not np.isfinite(x).all() or np.sqrt(np.mean(x*x))<1e-4: raise ValueError("Silent or invalid reference")
    return resample_poly(x,24000//d,rate//d) if rate!=24000 else x

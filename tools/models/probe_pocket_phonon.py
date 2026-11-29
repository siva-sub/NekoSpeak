"""Offline-only test of Pocket-derived Phonon speaker_wavs. Synthetic public reference voices, no microphone."""
import json
from pathlib import Path
import numpy as np, torch, soundfile as sf
from torch.nn.functional import adaptive_avg_pool1d
from safetensors.numpy import load_file, save_file
from huggingface_hub import hf_hub_download
from transformers import PocketTTSAudioTokenizerModel, PocketTTSAudioTokenizerConfig
import onnxruntime as ort
from tokenizers import Tokenizer
root=Path(".cache/phonon-multi-check"); pack=root/"phonon_multi"; assets=pack/"assets"; graphs=pack/"models/fp32"
outdir=root/"pocket-bridge";outdir.mkdir(exist_ok=True)
opts=ort.SessionOptions();opts.intra_op_num_threads=3
core,flow,decoder=[ort.InferenceSession(str(graphs/(n+".onnx")),opts,providers=["CPUExecutionProvider"]) for n in ("core","flow","codec_decoder")]
cfg=json.loads((assets/"config.json").read_text());tok=Tokenizer.from_file(str(assets/"tokenizer.json"));f=np.float32;i=np.int64
def render(v,text):
 ids=np.array([[cfg["audio_prompt_token_id"]]*len(v)+tok.encode(text,add_special_tokens=False).ids+[cfg["audio_bos_token_id"]]],i); s=ids.size;p=np.zeros((1,s,512),f);p[0,:len(v)]=v;z=np.zeros((9,1,8,0,64),f)
 def run(ids,p,a,m,pos,k,v):return core.run(None,dict(input_ids=ids,prompt_latents=p,audio_latents=a,attention_mask=m,position_ids=pos,past_keys=k,past_values=v))
 h,e,k,v=run(ids,p,np.zeros((1,s,32),f),np.ones((1,s),i),np.arange(s,dtype=i)[None],z,z);frames=[];remaining=None
 for step in range(150):
  vel,latent=flow.run(None,dict(latents=np.zeros((1,32),f),condition=h[:,-1],start_time=np.zeros((1,1),f),end_time=np.ones((1,1),f)));frames.append(latent[0]);
  if e[0,-1]>4 and remaining is None:remaining=1
  if remaining is not None:
   remaining-=1
   if remaining<0:break
  h,e,k,v=run(np.array([[cfg["audio_latent_token_id"]]],i),np.zeros((1,1,512),f),vel[:,None,:],np.ones((1,s+step+1),i),np.array([[s+step]],i),k,v)
 return decoder.run(None,{"latents":np.stack(frames)[None]})[0][0,0]

def wav(name,x):
 sf.write(outdir/(name+".wav"),x,24000)
def preset(uid):
 name=uid+".safetensors";paths=[Path("data/src/main/assets/gradium_voices")/name,root/"voices"/name];return load_file(str(next(p for p in paths if p.is_file())))["speaker_wavs"][0].T
def main():
 torch.set_num_threads(3)
 modeldir=Path(hf_hub_download("eustlb/pocket-tts-mimi","model.safetensors",revision="a1328015d7e62fe9fcbed4d96d760b744b46cbb1",local_files_only=True)).parent
 codec=PocketTTSAudioTokenizerModel(PocketTTSAudioTokenizerConfig.from_pretrained(modeldir,local_files_only=True)).eval()
 # Strict load: missing or unexpected parameters invalidate this experiment.
 from safetensors.torch import load_file as weights
 codec.load_state_dict(weights(modeldir/"model.safetensors"),strict=True)
 reftexts=["Yesterday the baker opened the blue door and greeted the children in the garden.","At lunchtime the train rolled slowly past the village and across the old stone bridge.","We waited for the evening bell and watched the little boats sail home."]
 target="The green suitcase is waiting beside the window."
 for name,uid in [["zoey","NbpkqMVS3CJeq2j8"],["easton","LMDIYE0Oa377Qh6Z"],["juniper","NIWIOv5vTi5eRMj8"]]:
  truth=preset(uid); clip=np.concatenate([render(truth,t) for t in reftexts]);clip=np.pad(clip,(0,max(0,240000-len(clip))))[:240000];wav(name+"-reference",clip);wav(name+"-control",render(truth,target))
  x=torch.from_numpy(clip.copy()).view(1,1,-1);hidden=[];hook=codec.encoder.downsample.register_forward_pre_hook(lambda m,args: hidden.append(args[0].detach()))
  with torch.inference_mode():
   latent=codec.encode(x).latents; projected=codec.latent_proj(latent.transpose(1,2)); averaged=adaptive_avg_pool1d(hidden[0],125); rec=codec.decode(latent).audio_values.squeeze().numpy();wav(name+"-pocket-roundtrip",rec)
  hook.remove();print(name,"raw",tuple(latent.shape),"projected",tuple(projected.shape),"hidden",tuple(hidden[0].shape),flush=True)
  try: render(latent[0].numpy(),target);raise AssertionError("unexpected raw success")
  except ValueError as err: print("direct:",err,flush=True)
  for mode,tensor in [("projected",projected),("hidden",averaged)]:
   path=outdir/(name+"-"+mode+".safetensors");save_file({"speaker_wavs":tensor.detach().numpy().copy()},str(path));response=render(load_file(str(path))["speaker_wavs"][0].T,target);assert np.isfinite(response).all();wav(name+"-"+mode,response);print(name,mode,len(response)/24000,flush=True)
 wav("zero-control",render(np.zeros((125,512),np.float32),target))
if __name__=="__main__": main()

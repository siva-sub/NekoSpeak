"""Export fixed 4-second PCM -> Phonon speaker conditioning. No synthesis graph or voice recording is included."""
import argparse,hashlib
from pathlib import Path
import numpy as np
import onnxruntime as ort
import torch
from safetensors.torch import load_file
from transformers import PocketTTSAudioTokenizerModel, PocketTTSAudioTokenizerConfig
from experimental_phonon_enroll import features, prompt, audio

class MobileEncoder(torch.nn.Module):
    def __init__(self,codec,state):
        super().__init__();self.encoder=codec.encoder
        e=self.encoder; tr=e.encoder_transformer; tr.config._attn_implementation="eager"
        h=e.encoder_seanet(torch.zeros(1,1,96000)).transpose(1,2); pos=torch.arange(h.shape[1])[None]
        dist=pos.view(-1,1)-pos; self.register_buffer("mask",torch.where((dist>=0)&(dist<tr.config.sliding_window),0.,torch.finfo(torch.float32).min)[None,None])
        c,s=tr.rotary_emb(h,pos);self.register_buffer("cosine",c);self.register_buffer("sine",s)
        for k in state.files:self.register_buffer(k,torch.tensor(state[k],dtype=torch.float32))
    def forward(self,pcm):
        e=self.encoder;h=e.encoder_seanet(pcm).transpose(1,2)
        for layer in e.encoder_transformer.layers: h=layer(h,attention_mask=self.mask,position_embeddings=(self.cosine,self.sine))
        h=h.transpose(1,2);raw=e.downsample(h)
        z=torch.cat([a for t in (raw,h) for a in (t.mean(-1),t.std(-1))],dim=1)
        q=(z-self.xc)/self.xs;q=q/torch.sqrt((q*q).sum(dim=-1,keepdim=True)).clamp(min=1e-8)
        return (self.mu+((q@self.x.T)@self.coefficients).reshape(125,512)).T.unsqueeze(0)

def main():
    ap=argparse.ArgumentParser();ap.add_argument("codec",type=Path);ap.add_argument("adapter",type=Path);ap.add_argument("output",type=Path);ap.add_argument("wav",nargs="+",type=Path);args=ap.parse_args();torch.set_num_threads(2)
    assert hashlib.sha256((args.codec/"model.safetensors").read_bytes()).hexdigest()=="2f37e54530de84f76e3583e764bebe90c8e9973cb34f5348134e04ff1588a18a"
    codec=PocketTTSAudioTokenizerModel(PocketTTSAudioTokenizerConfig.from_pretrained(args.codec,local_files_only=True)).eval();codec.load_state_dict(load_file(args.codec/"model.safetensors"),strict=True)
    with np.load(args.adapter,allow_pickle=False) as state,torch.no_grad():
        clips=[np.resize(audio(w),96000).astype(np.float32) for w in args.wav];refs=[prompt(state,features(codec,x)) for x in clips];module=MobileEncoder(codec,state).eval()
        sample=torch.from_numpy(clips[0])[None,None];torch.testing.assert_close(module(sample),torch.tensor(refs[0]),atol=0.0002,rtol=0.0002)
        torch.onnx.export(module,(sample,),str(args.output),input_names=["pcm"],output_names=["speaker_wavs"],opset_version=17,dynamo=False,external_data=False)
        opts=ort.SessionOptions();opts.intra_op_num_threads=2;session=ort.InferenceSession(str(args.output),opts,providers=["CPUExecutionProvider"])
        for w,x,r in zip(args.wav,clips,refs):
            y=session.run(["speaker_wavs"],{"pcm":x[None,None]})[0];assert y.shape==(1,512,125);np.testing.assert_allclose(y,r,atol=0.00025,rtol=0.00025);print(w.name,"max abs error",np.max(np.abs(y-r)),flush=True)
    print(args.output.stat().st_size,hashlib.sha256(args.output.read_bytes()).hexdigest())
if __name__=="__main__":main()

"""Run pinned duration prefix -> guarded host alignment -> ONNX acoustic tail. No decoder."""
import argparse,hashlib,importlib.util,os,subprocess,sys
from pathlib import Path
from contextlib import ExitStack
from unittest.mock import patch
import numpy as np
import torch
p=argparse.ArgumentParser(description=__doc__)
for name in ('release','prefix','ort','work'):p.add_argument(name,type=Path)
p.add_argument('--decode-tail',type=Path,help='use an already verified acoustic graph, then decode and compare actual PCM')
p.add_argument('--port-decoder',action='store_true',help='probe ORT bridge and attempt neural waveform generator export')
a=p.parse_args(); assert hashlib.file_digest(a.prefix.open('rb'),'sha256').hexdigest()=='fbff7a2acf5cf107c228e179184262dff3d548f6f69efff57d6e5876a7e63d30'
if a.work.resolve().is_relative_to(a.release.resolve()):p.error('fresh output outside release required')
a.work.mkdir(); spec=importlib.util.spec_from_file_location('cli',a.release/'core/synthesize.py');cli=importlib.util.module_from_spec(spec);spec.loader.exec_module(cli);cli.verify(a.release/'core')
_,(core,frontend,delivery,_,_),_=cli.load_selected('mini','cpu','base','canonical',a.release/'core');base=delivery.base
from inflect_kokoro_student27 import _speaker_ids,duration_alignment
class Tail(torch.nn.Module):
    def __init__(self): super().__init__();self.m=base.text
    def forward(self,t,l,s,aln):
        m=self.m;mask=torch.arange(t.shape[1])[None]>=l[:,None];style=m.speaker_embedding(s)
        enc=m.bert_encoder(m.bert(t,attention_mask=(~mask).int())).transpose(-1,-2)
        features=m.predictor.text_encoder(enc,style,l,mask)
        asr=m.asr_proj(m.text_encoder(t,l,mask).transpose(1,2)).transpose(1,2).masked_fill(mask[:,None],0)@aln
        f0,n=m.predictor.F0Ntrain(features.transpose(1,2)@aln,style)
        return asr,f0,n
worker="""import numpy as np,sys,onnxruntime as ort
assert ort.__version__=='1.18.0'; session=ort.InferenceSession(sys.argv[1],providers=['CPUExecutionProvider']); np.savez(sys.argv[3],*session.run(None,dict(np.load(sys.argv[2]))))"""
def run(graph,inputs):
    np.savez(a.work/'input.npz',**{k:v.numpy() for k,v in inputs.items()});subprocess.run([sys.executable,'-c',worker,str(graph),str(a.work/'input.npz'),str(a.work/'output.npz')],env={**os.environ,'PYTHONPATH':str(a.ort.resolve())},check=True)
    with np.load(a.work/'output.npz') as z:return [torch.from_numpy(z[k]) for k in z.files]
tail=Tail().eval(); graph=a.decode_tail or a.work/'tail.onnx'
if a.decode_tail:
    assert hashlib.file_digest(graph.open('rb'),'sha256').hexdigest()=='82b7484a9d4abc007f36e53ac9c4508fb83806f6e8744ae57ca95d2587528286'

def decode(out,ids,sid,s,frames):
    from native_mini_inference import VOICES,DONORS
    import soundfile as sf
    asr,f0,noise=out
    assert all(torch.isfinite(x).all() for x in out)
    style=(base.styles['banks'][DONORS[sid]][len(ids)-3]+base.styles['offsets'][sid]*base.styles['strengths'][sid])[None]
    if a.port_decoder:
        from decoder_port import port
        return port(base,run,a.work,out,style,s,VOICES[sid],frames,len(ids))
    hidden=base.bridge.forward_hidden(asr,f0,noise,s)
    with torch.random.fork_rng(devices=[]),base._affines(VOICES[sid]):
        torch.random.default_generator.manual_seed(42)
        generated=base.generator(hidden,style,f0).reshape(-1)
    ref=delivery.synthesize_ids(ids,voice=VOICES[sid],seed=42)
    expected=ref['audio'].reshape(-1);rate=ref['sample_rate']; assert rate==24000 and generated.shape==expected.shape==(600*frames,)
    assert all(torch.isfinite(x).all() and 0<x.abs().max()<1 for x in (generated,expected))
    delta=(generated-expected).double(); rmse=delta.square().mean().sqrt(); peak=delta.abs().max(); snr=20*torch.log10(expected.double().square().mean().sqrt()/rmse)
    pcms=[]
    for label,x in [('hybrid',generated),('native',expected)]:
        path=a.work/f'{len(ids)}-{VOICES[sid]}-{label}.wav';sf.write(path,x.numpy(),rate,subtype='PCM_16');pcm,sr=sf.read(path,dtype='int16'); assert sr==24000 and len(pcm)==600*frames and np.any(pcm);pcms.append(pcm.astype(np.int32))
    print('decoded',len(ids),VOICES[sid],rate,generated.numel(),'peak_err',peak.item(),'rmse',rmse.item(),'snr_db',snr.item(),'pcm_peak_lsb',np.abs(pcms[0]-pcms[1]).max(),flush=True)
with torch.no_grad():
    for text in ('The right window is closed.','The left door is open.'):
        ids=base.phoneme_ids(core.prepare_phonemes(text,base.vocab,g2p=frontend)['ps']);t=torch.tensor([ids]);l=torch.tensor([len(ids)])
        assert 3<=len(ids)<=512 and ids[0]==ids[-1]==0 and all(0<x<178 for x in ids[1:-1]);assert t.size(0)==1 and l.item()==t.size(1)
        for sid in (0,2):
            s=_speaker_ids(torch.tensor([sid]),1,t.device,base.text.config['speaker_count']); inputs={'t':t,'l':l,'s':s};dur,=run(a.prefix,inputs)
            if dur.shape!=t.shape or not torch.isfinite(dur).all():raise ValueError('Invalid predicted duration')
            if not (dur.abs()<1e7).all():raise ValueError('Duration overflow')
            frames=int(dur.round().clamp(min=1).sum());assert 2<=frames<=base.max_frames
            aln,fl=duration_alignment(dur,l,1.);assert fl.item()==frames
            if not graph.exists():
                with ExitStack() as stack:
                    stack.enter_context(patch.object(torch.nn.utils.rnn,'pack_padded_sequence',lambda x,*args,**kw:x));stack.enter_context(patch.object(torch.nn.utils.rnn,'pad_packed_sequence',lambda x,**kw:(x,None)))
                    torch.onnx.export(tail,(t,l,s,aln),str(graph),dynamo=False,opset_version=18,input_names=['t','l','s','aln'],output_names=['asr','f0','n'],dynamic_axes={'t':{1:'tokens'},'aln':{1:'tokens',2:'frames'},'asr':{2:'frames'},'f0':{1:'pitch_frames'},'n':{1:'pitch_frames'}})
            out=run(graph,dict(inputs,aln=aln))
            if a.decode_tail:decode(out,ids,sid,s,frames)
            ref=delivery.single.predict_once(base,t,l,s,1.) # comparison only, after both sessions
            assert torch.equal(ref['aln'],aln);assert [tuple(x.shape) for x in out]==[(1,512,frames),(1,2*frames),(1,2*frames)]
            for k,v in zip(('asr','F0','N'),out):
                print(len(ids),sid,frames,k,'absmax',float((ref[k]-v).abs().max()),flush=True);torch.testing.assert_close(v,ref[k],rtol=1e-4,atol=1e-5)

if a.port_decoder and ((a.work/'generator-failed.txt').exists() or any(a.work.glob('bridge-mismatch-*.txt'))):
    raise SystemExit(4)

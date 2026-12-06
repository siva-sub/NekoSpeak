"""Probe only. Never substitute a native waveform for a failed generator export."""
import torch

class Bridge(torch.nn.Module):
    def __init__(self,b): super().__init__();self.b=b
    def forward(self,asr,f0,noise,s):return self.b.forward_hidden(asr,f0,noise,s)

def port(base,run,work,out,style,s,voice,frames,num_ids):
    asr,f0,noise=out;b=base.bridge
    b._features(asr,f0,noise)
    assert s.dtype==torch.long and s.shape==(1,) and s.device==asr.device and s.item() in b.active_speaker_ids and 0<=s.item()<6
    path=work/'bridge.onnx'
    if not path.exists():
        torch.onnx.export(Bridge(b).eval(),(*out,s),str(path),input_names=['asr','f0','noise','s'],output_names=['hidden'],opset_version=18,dynamo=False,dynamic_axes={'asr':{2:'frames'},'f0':{1:'double_frames'},'noise':{1:'double_frames'},'hidden':{2:'double_frames'}})
    hidden,=run(path,dict(asr=asr,f0=f0,noise=noise,s=s));expected=b.forward_hidden(*out,s)
    assert hidden.shape==(1,512,2*frames) and torch.isfinite(hidden).all()
    print('bridge',num_ids,voice,frames,'maxdiff',float((hidden-expected).abs().max()),flush=True)
    try: torch.testing.assert_close(hidden,expected,rtol=1e-4,atol=1e-5)
    except AssertionError as exc:
        (work/f'bridge-mismatch-{num_ids}-{voice}.txt').write_text(str(exc));print('bridge tolerance NOT met',num_ids,voice,flush=True)
    # Attempt only once. Capture failure retained; other shapes still exercise bridge.
    fail=work/'generator-failed.txt';g=work/f'generator-{voice}.onnx'
    if fail.exists():return
    if not g.exists():
        try:
            with torch.random.fork_rng(devices=[]),base._affines(voice):
                torch.manual_seed(42)
                torch.onnx.export(base.generator,(hidden,style,f0),str(g),input_names=['hidden','style','f0'],output_names=['wave'],opset_version=18,dynamo=False,dynamic_axes={'hidden':{2:'double_frames'},'f0':{1:'double_frames'},'wave':{2:'samples'}})
        except Exception as exc:
            import traceback
            fail.write_text(traceback.format_exc()); print('generator capture FAILED',type(exc).__name__,str(exc)[:400],flush=True);return
    wave,=run(g,dict(hidden=hidden,style=style,f0=f0));print('generator ORT returned',wave.shape,flush=True)

"""Local experiment: native encoder -> ONNX duration head -> original host guards -> native remainder."""
import argparse
import ast
import hashlib
import importlib.util
import inspect
import os
from pathlib import Path
import subprocess
import sys
from unittest.mock import patch
import torch

p=argparse.ArgumentParser(description=__doc__)
p.add_argument('release',type=Path); p.add_argument('work',type=Path); p.add_argument('ort',type=Path)
p.add_argument('--try-prefix',action='store_true',help='also try the full native tokens-to-durations prefix')
p.add_argument('--dynamic-prefix',action='store_true',help='export just the prefix using native ONNX LSTM operators')
a=p.parse_args(); a.work=a.work.resolve()
if a.work.is_relative_to(a.release.resolve()) or a.work.exists(): p.error('choose a fresh directory outside release')
a.work.mkdir()
spec=importlib.util.spec_from_file_location('inflect_cli',a.release/'core/synthesize.py'); cli=importlib.util.module_from_spec(spec); spec.loader.exec_module(cli)
cli.verify(a.release/'core'); _,(core,frontend,delivery,_,_),_=cli.load_selected('mini','cpu','base','canonical',a.release/'core')
base=delivery.base
src=Path(inspect.getfile(delivery.single.predict_once)); raw=src.read_bytes()
assert hashlib.sha256(raw).hexdigest()=='4c579132a2fdf9176cca267b4f090e02df722c8947c20cf80643be2c73dd36dd'
fn=next(n for n in ast.parse(raw).body if getattr(n,'name',None)=='predict_once')
# The ONNX module executes the exact upstream duration expression at line 44.
statement=next(n for n in fn.body if n.lineno==44); assert ast.unparse(statement.value)=='torch.sigmoid(model.predictor.duration_proj(hidden)).sum(-1).masked_fill(mask, 0)'
class Head(torch.nn.Module):
    def __init__(self):
        super().__init__(); self.proj=base.text.predictor.duration_proj
    def forward(self,hidden,mask):
        return torch.sigmoid(self.proj(hidden)).sum(-1).masked_fill(mask,0)
head=Head().eval(); graph=a.work/'duration.onnx'; fault=None
# Separate interpreter avoids loading the reference front end against a different numpy ABI.
worker="""import sys,numpy as np,onnxruntime as ort
assert ort.__version__=='1.18.0'
s=ort.InferenceSession(sys.argv[1],providers=['CPUExecutionProvider']); x=np.load(sys.argv[2]); np.save(sys.argv[3],s.run(None,dict(x))[0])"""
def projected(hidden,mask):
    import numpy as np
    if not graph.exists():
        torch.onnx.export(head,(hidden,mask),str(graph),opset_version=18,dynamo=False,input_names=['hidden','mask'],output_names=['durations'],dynamic_axes={n:{1:'tokens'} for n in ('hidden','mask','durations')})
    data=a.work/'inputs.npz'; out=a.work/'durations.npy'; np.savez(data,hidden=hidden.numpy(),mask=mask.numpy())
    subprocess.run([sys.executable,'-c',worker,str(graph),str(data),str(out)],check=True,env={**os.environ,'PYTHONPATH':str(a.ort.resolve())})
    value=torch.from_numpy(np.load(out)); torch.testing.assert_close(value,head(hidden,mask),rtol=1e-5,atol=1e-5)
    if fault is not None: value[0,0]=fault
    return value
statement.value=ast.copy_location(ast.parse('projected(hidden,mask)',mode='eval').body,statement.value)
fn.name='hybrid'; ns=dict(delivery.single.predict_once.__globals__,projected=projected);exec(compile(ast.fix_missing_locations(ast.Module(body=[fn],type_ignores=[])),str(src),'exec'),ns)
from native_mini_inference import VOICES
import inflect_kokoro_student27 as upstream
if not a.dynamic_prefix:
    with torch.no_grad():
        for text in ('The left door is open.','The right window is closed.'):
            phones=core.prepare_phonemes(text,base.vocab,g2p=frontend)['ps']; ids=base.phoneme_ids(phones)
            for sid in (0,1):
                args=(base,torch.tensor([ids]),torch.tensor([len(ids)]),torch.tensor([sid]),1.)
                ref=delivery.single.predict_once(*args); actual=ns['hybrid'](*args)
                for key in ('dur','asr','F0','N'):
                    torch.testing.assert_close(actual[key],ref[key],rtol=1e-5,atol=1e-5)
                assert torch.equal(actual['frame_lengths'],ref['frame_lengths'])
                print('hybrid matches',len(ids),VOICES[sid],actual['frame_lengths'].item(), 'max duration error',(actual['dur']-ref['dur']).abs().max().item(),flush=True)
        for fault in (float('nan'),float('inf')):
            with patch.object(upstream,'duration_alignment',side_effect=AssertionError('unexpected downstream call')) as downstream:
                try: ns['hybrid'](*args)
                except ValueError as exc: assert str(exc)=='Invalid predicted duration',exc
                else: raise AssertionError('invalid duration accepted')
                downstream.assert_not_called(); print('rejected before alignment',fault)

if a.try_prefix or a.dynamic_prefix:
    # Same verified dense, single-unpadded boundary as #27, but return at line 44.
    from contextlib import ExitStack
    original=next(n for n in ast.parse(raw).body if getattr(n,'name',None)=='predict_once')
    original.body=[n for n in original.body if n.lineno<=44 and n.lineno not in (27,31,33,36)] + [ast.Return(ast.Name('durations',ast.Load()))]
    exec(compile(ast.fix_missing_locations(ast.Module(body=[original],type_ignores=[])),str(src),'exec'),ns)
    class Prefix(torch.nn.Module):
        def __init__(self): super().__init__(); self.base=base
        def forward(self,t,l,s): return ns['predict_once'](self.base,t,l,s,1.)
    # Only legal prevalidated inputs: one sequence, exact length, legal speaker.
    ids=base.phoneme_ids(core.prepare_phonemes('The right window is closed.',base.vocab,g2p=frontend)['ps'])
    torch_args=(torch.tensor([ids]),torch.tensor([len(ids)]),torch.tensor([1])); prefix=Prefix().eval()
    with torch.no_grad(): ref=delivery.single.predict_once(base,*torch_args,1.)
    with torch.no_grad(), ExitStack() as stack:
        stack.enter_context(patch.object(torch.nn.utils.rnn,'pack_padded_sequence',lambda x,*args,**kw:x))
        stack.enter_context(patch.object(torch.nn.utils.rnn,'pad_packed_sequence',lambda x,**kw:(x,None)))
        torch.testing.assert_close(prefix(*torch_args),ref['dur'],rtol=1e-5,atol=1e-5)
        if a.dynamic_prefix:
            torch.onnx.export(prefix,torch_args,str(a.work/'prefix.onnx'),opset_version=18,dynamo=False,input_names=['t','l','s'],output_names=['dur'],dynamic_axes={'t':{1:'tokens'},'dur':{1:'tokens'}})
        else: torch.onnx.export(prefix,torch_args,str(a.work/'prefix.onnx'),opset_version=18,dynamo=True,dynamic_shapes=({1:torch.export.Dim('tokens',min=3,max=512)},None,None))

    graph_path=a.work/'prefix.onnx'
    fingerprint=hashlib.sha256(graph_path.read_bytes()).hexdigest()
    for text in (('The right window is closed.','The left door is open.','Rain fell.') if a.dynamic_prefix else ('The right window is closed.','The left door is open.')):
        phones=core.prepare_phonemes(text,base.vocab,g2p=frontend)['ps']; ids=base.phoneme_ids(phones)
        for sid in (0,1):
            import numpy as np
            values={'t':np.array([ids],dtype=np.int64),'l':np.array([len(ids)],dtype=np.int64),'s':np.array([sid],dtype=np.int64)}
            reference=delivery.single.predict_once(base,*[torch.from_numpy(v) for v in values.values()],1.)['dur']
            np.savez(a.work/'prefix-inputs.npz',**values)
            r=subprocess.run([sys.executable,'-c',worker,str(a.work/'prefix.onnx'),str(a.work/'prefix-inputs.npz'),str(a.work/'prefix-result.npy')],env={**os.environ,'PYTHONPATH':str(a.ort.resolve())},capture_output=True,text=True)
            if r.returncode:
                print('prefix ORT rejected',len(ids),sid,r.stderr,flush=True)
                raise SystemExit(4)
            torch.testing.assert_close(torch.from_numpy(np.load(a.work/'prefix-result.npy')),reference,rtol=1e-5,atol=1e-5)
            assert hashlib.sha256(graph_path.read_bytes()).hexdigest()==fingerprint
            print('prefix ORT matched',len(ids),sid,'sha256',fingerprint,'max_abs',float((torch.from_numpy(np.load(a.work/'prefix-result.npy'))-reference).abs().max()),flush=True)

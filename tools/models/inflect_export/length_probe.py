"""Split the exact upstream length guards into a mandatory host preflight (experiment only)."""
import argparse
import ast
import hashlib
import importlib.util
import inspect
from pathlib import Path
import torch

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('release', type=Path)
p.add_argument('output', type=Path)
p.add_argument('--speaker-preflight', action='store_true', help='also run the original speaker normalizer before capture')
p.add_argument('--dense', action='store_true', help='try dense LSTM on a single unpadded sequence')
a = p.parse_args()
if a.dense:
    a.speaker_preflight = True
if a.output.exists() or a.output.resolve().is_relative_to(a.release.resolve()):
    p.error('use a new output outside the release')
spec = importlib.util.spec_from_file_location('inflect_cli', a.release/'core/synthesize.py')
cli = importlib.util.module_from_spec(spec)
spec.loader.exec_module(cli)
cli.verify(a.release/'core')
_, (core, frontend, delivery, _, _), _ = cli.load_selected('mini','cpu','base','canonical',a.release/'core')
from native_mini_inference import VOICES

source = Path(inspect.getfile(delivery.single.predict_once))
raw = source.read_bytes()
if hashlib.sha256(raw).hexdigest() != '4c579132a2fdf9176cca267b4f090e02df722c8947c20cf80643be2c73dd36dd':
    raise ValueError('unreviewed source')
fn = next(n for n in ast.parse(raw).body if getattr(n,'name',None)=='predict_once')
body = fn.body
assert [n.lineno for n in body if isinstance(n, ast.If)][:3] == [27,31,33]
ns = dict(delivery.single.predict_once.__globals__)
# Copy guards verbatim; only the in-memory copy changes. No inputs become constants.
for name, statements in [('preflight',[n for n in body if n.lineno in (21,27,29,30,31,33)]),
                         ('tensor_body',[n for n in body if n.lineno not in ((27,31,33,36) if a.speaker_preflight else (27,31,33))])]:
    fn.name, fn.body = name, statements
    exec(compile(ast.Module(body=[fn],type_ignores=[]),str(source),'exec'), ns)

class Inner(torch.nn.Module):
    def __init__(self):
        super().__init__()
        self.base = delivery.base

    def forward(self,tokens,lengths,speakers):
        r = ns['tensor_body'](self.base,tokens,lengths,speakers,1.)
        return r['asr'],r['F0'],r['N']

model = Inner().eval()
def prepare(args):
    ns['preflight'](model.base,*args,1.)
    if a.speaker_preflight:
        from inflect_kokoro_student27 import _speaker_ids
        tokens,lengths,speakers = args
        speakers = _speaker_ids(speakers,tokens.shape[0],tokens.device,model.base.text.config['speaker_count'])
        return tokens,lengths,speakers
    return args

from contextlib import contextmanager, ExitStack
from unittest.mock import patch

@contextmanager
def sequence_mode():
    # Process-local substitution only during the candidate call; original calls stay packed.
    with ExitStack() as stack:
        if a.dense:
            def pack(x, lengths, *, batch_first, enforce_sorted):
                assert batch_first
                return x
            def unpack(x, *, batch_first, total_length=None):
                assert batch_first
                # Each upstream caller discards the returned lengths.
                return x, None
            stack.enter_context(patch.object(torch.nn.utils.rnn,'pack_padded_sequence',pack))
            stack.enter_context(patch.object(torch.nn.utils.rnn,'pad_packed_sequence',unpack))
        yield

def checked(args):
    args = prepare(args)
    with sequence_mode():
        return model(*args)

# Exact frame counts and element shapes; finite values with predeclared FP32 tolerances.
errors = []
def compare(value, expected, key, n, sid):
    if not a.dense:
        return torch.testing.assert_close(value, expected, rtol=0, atol=0)
    print('dense',n,sid,key,'shapes',tuple(value.shape),tuple(expected.shape),'max_abs',
          (value-expected).abs().max().item() if value.shape==expected.shape else None,flush=True)
    try:
        torch.testing.assert_close(value,expected,rtol=1e-5,atol=1e-5)
    except AssertionError as exc:
        errors.append((n,sid,key,str(exc)))

with torch.no_grad():
    for text in ('The left door is open.','The right window is closed.'):
        phones = core.prepare_phonemes(text, model.base.vocab, g2p=frontend)['ps']
        ids = model.base.phoneme_ids(phones)
        inputs = (torch.tensor([ids]),torch.tensor([len(ids)]),torch.tensor([VOICES.index('hope')]))
        ref = delivery.single.predict_once(model.base,*inputs,1.)
        actual = checked(inputs)
        for value,key in zip(actual,('asr','F0','N'),strict=True):
            compare(value,ref[key],key,len(ids),'hope')
        print('dense eager comparison' if a.dense else 'exact eager comparison',len(ids),[tuple(t.shape) for t in actual],flush=True)
        if a.speaker_preflight:
            count = model.base.text.config['speaker_count']
            for sid in [None, *range(count)]:
                args = (*inputs[:2],None if sid is None else torch.tensor([sid]))
                native = delivery.single.predict_once(model.base,*args,1.)
                adapted = checked(args)
                for value,key in zip(adapted,('asr','F0','N'),strict=True):
                    compare(value,native[key],key,len(ids),sid)
            print('dense speaker comparisons' if a.dense else 'exact speaker comparisons',len(ids),'default and',list(range(count)),flush=True)
    if a.speaker_preflight:
        for speaker in (-1,count,'wrong type',torch.tensor([0.]),torch.tensor([0,1])):
            s = torch.tensor([speaker]) if isinstance(speaker,int) else speaker
            args = (*inputs[:2],s); messages=[]
            for call in (lambda: delivery.single.predict_once(model.base,*args,1.),lambda: checked(args)):
                try: call()
                except ValueError as exc: messages.append(str(exc))
            assert len(messages)==2 and messages[0]==messages[1],messages
            print('rejected speaker',speaker,messages[0],flush=True)
    for n in (0,len(ids)+1,len(ids)-1):
        bad=(inputs[0],torch.tensor([n]),inputs[2]); messages=[]
        for call in (lambda: delivery.single.predict_once(model.base,*bad,1.),lambda: checked(bad)):
            try: call()
            except ValueError as exc: messages.append(str(exc))
        assert len(messages)==2 and messages[0]==messages[1],messages
        print('rejected both',n,messages[0],flush=True)
    if a.dense:
        mixed = (inputs[0].repeat(2,1),torch.tensor([len(ids),len(ids)-1]),inputs[2].repeat(2))
        for f in (lambda: delivery.single.predict_once(model.base,*mixed,1.),lambda: checked(mixed)):
            try: f()
            except ValueError as exc: assert str(exc)=='Expected one LongTensor token sequence'
            else: raise AssertionError('batch accepted')
        print('batch of two rejected by both',flush=True)
    # The exported artifact, if produced, must be invoked only through host preflight.
    inputs = prepare(inputs)
    if errors:
        print('first mismatch', errors[0], 'failed comparisons',len(errors),flush=True)
        raise SystemExit(3)
    with sequence_mode():
        torch.onnx.export(model,inputs,str(a.output),opset_version=18,dynamo=True,
                      dynamic_shapes=({1:torch.export.Dim('token_count',min=3,max=512)},None,None),
                      input_names=['tokens','lengths','speakers'],output_names=['asr','f0','noise'])

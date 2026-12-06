"""Try the mandatory acoustic feature predictor, not a text-to-waveform export."""
import argparse
import importlib.util
from pathlib import Path
import torch

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('release', type=Path)
p.add_argument('output', type=Path)
a = p.parse_args()
if a.output.exists():
    p.error('use a new output path outside the release')
if a.output.resolve().is_relative_to(a.release.resolve()):
    p.error('do not write into the reference release')
spec = importlib.util.spec_from_file_location('inflect_cli', a.release/'core/synthesize.py')
cli = importlib.util.module_from_spec(spec)
spec.loader.exec_module(cli)
cli.verify(a.release/'core')
_, (core, frontend, delivery, _, _), _ = cli.load_selected('mini','cpu','base','canonical',a.release/'core')
from native_mini_inference import VOICES

class Predictor(torch.nn.Module):
    def __init__(self):
        super().__init__()
        self.base = delivery.base

    def forward(self, tokens, lengths, speakers):
        result = delivery.single.predict_once(self.base, tokens, lengths, speakers, 1.)
        return result['asr'], result['F0'], result['N']

model = Predictor().eval()
text = 'The left door is open.'
phones = core.prepare_phonemes(text, model.base.vocab, g2p=frontend)['ps']
ids = model.base.phoneme_ids(phones)
inputs = (torch.tensor([ids]), torch.tensor([len(ids)]), torch.tensor([VOICES.index('hope')]))
with torch.no_grad():
    print('eager input', ids, 'output shapes', [tuple(t.shape) for t in model(*inputs)], flush=True)
    torch.onnx.export(model, inputs, str(a.output), opset_version=18, dynamo=True,
                      input_names=['tokens','lengths','speakers'], output_names=['asr','f0','noise'])

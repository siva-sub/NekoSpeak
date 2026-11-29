"""Paired native CPU generator replays; only the raw source phase changes."""
import argparse
import ctypes as ct
import importlib.util
from pathlib import Path
from unittest.mock import patch

import torch
import torch.nn.functional as F

p = argparse.ArgumentParser()
p.add_argument('release', type=Path)
p.add_argument('kiss', type=Path)
a = p.parse_args()
root = a.release / 'core'
spec = importlib.util.spec_from_file_location('cli', root / 'synthesize.py')
cli = importlib.util.module_from_spec(spec)
spec.loader.exec_module(cli)
cli.verify(root)
_, (core, frontend, delivery, _, _), _ = cli.load_selected('mini', 'cpu', 'base', 'canonical', root)
g = delivery.base.generator
st = g.stft
native = g.forward
old = st.transform
lib = ct.CDLL(str(a.kiss.resolve()))
lib.spectrum.argtypes = [ct.c_void_p, ct.c_int, ct.c_void_p, ct.c_void_p, ct.c_void_p]


def paired(*inputs):
    rng = torch.get_rng_state()
    records = []

    def transform(x):
        mag, phase = old(x)
        if not records:
            records.append((x.clone(), mag.clone(), phase.clone()))
            return mag, phase
        assert len(records) == 1 and all(torch.equal(i, j) for i, j in zip(records[0], (x, mag, phase), strict=True))
        assert x.shape[0] == 1 and (st.filter_length, st.win_length, st.hop_length) == (20, 20, 5)
        assert all(t.dtype == torch.float32 for t in (x, phase, st.window)) and st.window.is_contiguous()
        padded = F.pad(x[:, None], (10, 10), mode='reflect').contiguous()
        m, ph = torch.empty(phase.shape), torch.empty(phase.shape)
        assert lib.spectrum(padded.data_ptr(), phase.shape[-1], st.window.data_ptr(), m.data_ptr(), ph.data_ptr()) == 0
        records.append(int((~torch.isclose(ph, phase, atol=1e-5, rtol=1e-4)).sum()))
        return mag, ph  # Discard candidate magnitude. Native inverse and all other layers unchanged.

    with patch.object(st, 'transform', transform):
        ref = native(*inputs)
        assert len(records) == 1
        torch.set_rng_state(rng)
        alt = native(*inputs)
    assert len(records) == 2 and records[1] == expected and ref.shape == alt.shape
    assert torch.isfinite(ref).all() and torch.isfinite(alt).all()
    err = alt.double() - ref.double()
    snr = 10 * torch.log10(ref.double().square().sum() / err.square().sum())
    print(len(ids), voice, records[1], ref.numel(), alt.numel(), 'both finite', err.abs().max().item(), snr.item(), flush=True)
    return ref


with torch.inference_mode(), patch.object(g, 'forward', paired):
    for text, counts in [('The right window is closed.', (30, 37)), ('The left door is open.', (24, 24))]:
        ids = delivery.base.phoneme_ids(core.prepare_phonemes(text, delivery.base.vocab, g2p=frontend)['ps'])
        for voice, expected in zip(('hope', 'cassidy'), counts, strict=True):
            delivery.synthesize_ids(ids, voice=voice, seed=42)

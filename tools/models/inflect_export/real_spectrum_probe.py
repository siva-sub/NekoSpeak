"""Gate a real DFT replacement on actual native vocoder inputs, including raw phase."""
import argparse,importlib.util
from pathlib import Path
from unittest.mock import patch
import torch
import torch.nn.functional as F
p=argparse.ArgumentParser();p.add_argument('release',type=Path);p.add_argument('--kiss',type=Path);a=p.parse_args()
spec=importlib.util.spec_from_file_location('cli',a.release/'core/synthesize.py');cli=importlib.util.module_from_spec(spec);spec.loader.exec_module(cli);cli.verify(a.release/'core')
_,(core,frontend,delivery,_,_),_=cli.load_selected('mini','cpu','base','canonical',a.release/'core');b=delivery.base; st=b.generator.stft
n,h=st.filter_length,st.hop_length;assert n==st.win_length and n%2==0
# DFT matrices derived analytically in double precision; exact zeros at DC and Nyquist.
theta=torch.arange(n//2+1,dtype=torch.float64)[:,None]*torch.arange(n,dtype=torch.float64)[None,:]*(2*torch.pi/n)
c=theta.cos();s=theta.sin();s[0]=0;s[-1]=0;w=st.window.double();weights=torch.cat([c,-s])[:,None,:]*w
factor=torch.full((n//2+1,1),2/n,dtype=torch.float64);factor[[0,-1]]=1/n
inv=torch.cat([factor*c,-factor*s])[:,None,:]*w
old=st.transform;old_inv=st.inverse;bad=[]
def check(name,y,ref):
    err=(y-ref).abs();m=~torch.isclose(y,ref,rtol=1e-4,atol=1e-5);print(tag,name,tuple(ref.shape),m.sum().item(),'/',m.numel(),'max',err.max().item(),flush=True)
    if m.any():
        at=tuple(m.nonzero()[0].tolist()); print('counterexample',tag,name,at,ref[at].item(),y[at].item(),flush=True);bad.append(name)
def transform(x):
    mag,phase=old(x);xx=F.pad(x.double()[:,None],(n//2,n//2),mode='reflect');re,im=F.conv1d(xx,weights,stride=h).chunk(2,dim=1)
    # Normalize signed zero of the imaginary DC / Nyquist bins.
    im=im+0.;check('magnitude',torch.hypot(re,im).float(),mag);check('raw_phase',torch.atan2(im,re).float(),phase)
    return mag,phase # isolation only: do not contaminate inverse reference inputs

def inverse(mag,phase):
    ref=old_inv(mag,phase); z=torch.cat([mag.double()*phase.double().cos(),mag.double()*phase.double().sin()],1)
    total=F.conv_transpose1d(z,inv,stride=h);den=F.conv_transpose1d(torch.ones_like(z[:,:1]),w.square()[None,None],stride=h)
    y=(total[:,:,n//2:-n//2]/den[:,:,n//2:-n//2]).float();check('inverse',y,ref);return ref
if a.kiss:
    import ctypes as ct
    lib=ct.CDLL(str(a.kiss.resolve()));lib.spectrum.argtypes=[ct.c_void_p,ct.c_int,ct.c_void_p,ct.c_void_p,ct.c_void_p]
    conv_transform=transform
    def transform(x):
        mag,phase=old(x); padded=F.pad(x[:,None],(10,10),mode='reflect').contiguous();m=torch.empty(phase.shape);ph=torch.empty_like(m)
        assert x.dtype==torch.float32 and x.shape[0]==1 and (n,h)==(20,5)
        assert lib.spectrum(padded.data_ptr(),phase.shape[-1],st.window.data_ptr(),m.data_ptr(),ph.data_ptr())==0
        check('kiss_magnitude',m,mag);check('kiss_raw_phase',ph,phase)
        if tag==(27,'hope'):
            # Replay the earlier candidate to locate its maximum (wrap) and known non-wrap bin.
            xx=padded.double();re,im=F.conv1d(xx,weights,stride=h).chunk(2,1);prev=torch.atan2(im+0.,re).float(); idx=torch.unravel_index((prev-phase).abs().argmax(),phase.shape)
            for at in (tuple(int(v) for v in idx),(0,3,632)):
                print('old counterexample',at,'native/convolution/kiss',phase[at].item(),prev[at].item(),ph[at].item(),flush=True)
        return mag,phase
    inverse=old_inv # do not test downstream on rejected phase
with torch.no_grad(),patch.object(st,'transform',transform),patch.object(st,'inverse',inverse):
    for text in ('The right window is closed.','The left door is open.'):
        ids=b.phoneme_ids(core.prepare_phonemes(text,b.vocab,g2p=frontend)['ps'])
        for voice in ('hope','cassidy'):
            tag=(len(ids),voice);delivery.synthesize_ids(ids,voice=voice,seed=42)
print('n/h',n,h,'failed comparisons',bad);raise SystemExit(4 if bad else 0)

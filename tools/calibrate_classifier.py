#!/usr/bin/env python3
"""
Calibrate and evaluate the heuristic cat-sound classifier.

This is the *reference implementation*: it mirrors `FeatureExtractorImpl.kt`
(FFT 512, Hann, 26-mel 60 Hz–8 kHz, 13 MFCCs, 32 ms frames at 50 % overlap,
NAACF pitch with first-strong-peak selection) and the scoring rules in
`SignalHeuristicClassifier.kt`.

Why it exists: the feature extractor and the scoring need to agree numerically
between Kotlin and Python. Tuning weights by ear in Kotlin is impossible without
running the app; tuning here and then porting is repeatable and reviewable.

Usage:
    python3 tools/calibrate_classifier.py            # score every labelled asset
    python3 tools/calibrate_classifier.py --verbose  # add the feature dump

Ground truth is the filename of each clip in
`app/src/main/assets/cat_sounds/`. That is a weak label (one synthetic clip per
class), so the score is a *sanity floor*, not an accuracy benchmark. Real
accuracy needs the labelled recording set described in docs/MODEL_CARD.md.

Known limitations, deliberately not hidden:
  · TRILL rarely wins on its own — a rolled trill and a short meow share most
    features, so trills usually land on MEOW (which the interpreter reads as a
    friendly greeting, a defensible outcome).
  · Sparse multi-chirp clips can be read as TRILL because the gaps depress the
    voicing ratio; the calibration below reports any such case explicitly.
"""
import math, struct, wave, glob, os
def fft(re, im):
    n=len(re); j=0
    for i in range(1,n):
        bit=n>>1
        while j&bit: j^=bit; bit>>=1
        j|=bit
        if i<j: re[i],re[j]=re[j],re[i]; im[i],im[j]=im[j],im[i]
    ln=2
    while ln<=n:
        ang=-2*math.pi/ln; wRe,wIm=math.cos(ang),math.sin(ang); i=0
        while i<n:
            cRe,cIm=1.0,0.0
            for k in range(ln//2):
                aRe,aIm=re[i+k],im[i+k]
                bRe=re[i+k+ln//2]*cRe-im[i+k+ln//2]*cIm
                bIm=re[i+k+ln//2]*cIm+im[i+k+ln//2]*cRe
                re[i+k]=aRe+bRe; im[i+k]=aIm+bIm
                re[i+k+ln//2]=aRe-bRe; im[i+k+ln//2]=aIm-bIm
                nRe=cRe*wRe-cIm*wIm; cIm=cRe*wIm+cIm*wRe; cRe=nRe
            i+=ln
        ln<<=1
def spec(sig):
    n=1
    while n<len(sig): n<<=1
    re=list(sig)+[0.0]*(n-len(sig)); im=[0.0]*n; fft(re,im)
    return [re[i]**2+im[i]**2 for i in range(n//2+1)], n
def hann(n): return [0.5-0.5*math.cos(2*math.pi*i/(n-1)) for i in range(n)]

def pitch(x, off, length, sr, MIN_F0=180.0, MAX_F0=1400.0, VOICE=0.32, FRAC=0.90):
    minlag=max(2,int(sr/MAX_F0)); maxlag=min(length//2,int(sr/MIN_F0))
    if maxlag<=minlag: return 0.0
    if sum(x[off+i]**2 for i in range(length))/length<1e-5: return 0.0
    sc=[]
    for lag in range(minlag,maxlag+1):
        s=0.0; na=0.0; nb=0.0
        for i in range(length-lag):
            a=x[off+i]; b=x[off+i+lag]; s+=a*b; na+=a*a; nb+=b*b
        sc.append(s/math.sqrt(na*nb) if na>1e-9 and nb>1e-9 else 0.0)
    mx=max(sc)
    if mx<VOICE: return 0.0
    th=mx*FRAC
    for idx,v in enumerate(sc):
        if v<th: continue
        prev=sc[idx-1] if idx>0 else 0.0; nxt=sc[idx+1] if idx+1<len(sc) else 0.0
        if v>=prev and v>=nxt:
            f0=sr/(minlag+idx)
            return f0 if MIN_F0<=f0<=MAX_F0 else 0.0
    return 0.0

def features(vals, sr):
    fl=[v/32768.0 for v in vals]; total=len(fl)
    peak=max(abs(v) for v in fl); rms=math.sqrt(sum(v*v for v in fl)/total)
    frame_len=max(128, sr*32//1000); fftsize=1
    while fftsize<frame_len: fftsize<<=1
    hop=max(1,int(frame_len*0.5)); win=hann(frame_len)
    energies=[]; pitches=[]; cents=[]; zcrs=[]
    start=0
    while start+frame_len<=total:
        seg=fl[start:start+frame_len]
        energies.append(math.sqrt(sum(v*v for v in seg)/frame_len))
        p=pitch(fl,start,frame_len,sr); pitches.append(p)
        w=[seg[i]*win[i] for i in range(frame_len)]
        ps,n=spec(w)
        num=sum((k*sr/n)*ps[k] for k in range(len(ps))); den=sum(ps)
        cents.append(num/den if den>1e-9 else 0)
        zc=sum(1 for i in range(1,frame_len) if (seg[i-1]>=0)!=(seg[i]>=0))
        zcrs.append(zc/frame_len)
        start+=hop
    voiced=[p for p in pitches if p>0]
    f0=sorted(voiced)[len(voiced)//2] if voiced else 0.0
    if len(voiced)>1:
        m=sum(voiced)/len(voiced)
        pv=math.sqrt(sum((v-m)**2 for v in voiced)/len(voiced))/m
    else: pv=0.0
    me=sum(energies)/len(energies)
    ev=math.sqrt(sum((e-me)**2 for e in energies)/len(energies)) if energies else 0.0
    mx=max(energies) if energies else 0
    bursts=0
    if mx>0.012:
        th=mx*0.42; inb=False; below=0
        for e in energies:
            if e>=th:
                if not inb: bursts+=1; inb=True
                below=0
            else:
                below+=1
                if inb and below>=2: inb=False
    return dict(dur=total*1000//sr, rms=rms, peak=peak, f0=f0, pv=pv,
                centroid=sum(cents)/len(cents), zcr=sum(zcrs)/len(zcrs),
                vr=len(voiced)/len(pitches) if pitches else 0.0, bursts=bursts, ev=ev)



def classify(f):
    f0=f['f0']; vr=f['vr']; pv=f['pv']; zcr=f['zcr']; c=f['centroid']; dur=f['dur']
    ev=f['ev']; rms=f['rms']; bursts=f['bursts']; n=math.exp
    high_f0 = 1 if f0>700 else (0.6 if f0>600 else 0.15)
    # Chirps are *bursts of short sounds*: long sustained bursts are not chirps.
    frame_bursts = (dur * max(vr, 0.05) / 32.0) / max(bursts, 1)
    chirp_density = 1 if frame_bursts < 30 else (0.35 if frame_bursts < 60 else 0.1)
    sustained = 1 if dur>700 else 0
    # --- base families (mutually informative, not independent) ---
    purr_like = 0.9 if (ev<0.12 and c<1200 and vr<0.25) else 0
    noise_like = 1 if zcr>0.18 else (0.6 if zcr>0.14 else 0.15)
    meow_base = 1 if 250<=f0<=1000 else (0.6 if f0<=1150 else 0.25)
    S={}
    S['PURR'] = n(4.2*purr_like*(1 if dur>900 else 0.4)) if purr_like else n(-3)
    S['HISS'] = n(3.6*noise_like*(1 if c>2500 else 0.3)*(1 if vr<0.4 else 0.5))
    S['GROWL'] = n(3.2*(1 if 150<=f0<=420 else 0.2)*(1 if rms>0.10 else 0.5)*(1 if dur>500 else 0.5)*
                   (1 if zcr>0.06 else 0.5)*(1 if pv<0.3 else 0.6))
    S['MEOW'] = n(3.7*meow_base*(1 if vr>0.4 else 0.35)*(1 if zcr<0.16 else 0.5)*
                  (1 if 250<=dur<=2000 else 0.4)*(1 if not purr_like else 0.2))
    seg_ms = dur * max(vr, 0.02) / max(bursts, 1)
    S['CHIRP'] = n(4.2*(1 if dur<650 else (0.3 if dur<850 else 0.1))*
                   (1 if f0>900 else (0.5 if f0>800 else 0.2))*
                   (1 if bursts>=3 else (0.9 if bursts==2 else (0.5 if bursts==1 else 0.2)))*
                   (1 if seg_ms<200 else 0.55))
    # Trills are *rolled* sounds: one continuous vocal gesture with rapid
    # modulation. A chirp *sequence* is the opposite — several short pulses with
    # silence between them — so the mean voiced-segment length separates the two
    # far better than burst count alone.
    S['TRILL'] = n(4.0*(1 if dur<=900 else 0.5)*(1 if pv>=0.18 else 0.4)*
                   (1 if zcr<0.15 else 0.5)*(1 if c<1500 else 0.6)*
                   (1 if bursts>=4 else 0.75)*(1 if seg_ms>=250 else 0.4))
    S['DISTRESS'] = n(4.4*(1 if f0>700 else (0.5 if f0>600 else 0.15))*
                      (1 if dur>550 else 0.5)*(1 if vr>0.5 else 0.55)*(1 if rms>0.15 else 0.7)*
                      (1 if pv<0.30 else 0.7))
    S['UNKNOWN'] = n(6 if rms<0.012 else (4 if vr<0.12 and zcr<0.05 else 0.3))
    tot=sum(S.values())
    return sorted(((k,v/tot) for k,v in S.items()), key=lambda x:-x[1])

import sys
verbose = '--verbose' in sys.argv
base_dir = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                        'app/src/main/assets/cat_sounds')

total = ok = mismatch = 0
for f in sorted(glob.glob(os.path.join(base_dir, '*.wav'))):
    name=os.path.basename(f).replace('.wav','')
    with wave.open(f) as w:
        sr=w.getframerate(); n=w.getnframes(); vals=list(struct.unpack("<%dh"%n,w.readframes(n)))
    ft=features(vals,sr)
    ranked=classify(ft)
    top,conf=ranked[0]
    exp = ('PURR' if 'purr' in name or 'relax' in name else
           'CHIRP' if 'chirp' in name else
           'DISTRESS' if 'distress' in name else
           'MEOW')
    mark='OK ' if top==exp else ('~  ' if top in ('TRILL','MEOW') and exp=='MEOW' else 'BAD')
    total += 1
    if top == exp:
        ok += 1
    elif mark == 'BAD':
        mismatch += 1
    detail = ''
    if verbose:
        detail = (f"f0={ft['f0']:6.1f} pv={ft['pv']:.2f} vr={ft['vr']:.2f} zcr={ft['zcr']:.3f} "
                  f"cent={ft['centroid']:5.0f} ev={ft['ev']:.2f} dur={ft['dur']} bursts={ft['bursts']}")
    print(f"{mark} {name:16s} -> {top:9s} {conf*100:4.0f}%  (expect {exp:8s}) {detail}")

print(f"\n{ok}/{total} match their label ({mismatch} outright miss(es))")
if total == 0:
    print("No labelled assets found — is the repository complete?")
    sys.exit(2)
# The calibration floor: these assets are synthetic and few, but a regression in
# the feature extractor or the scoring must not slip through unnoticed.
sys.exit(1 if ok < total - 1 else 0)

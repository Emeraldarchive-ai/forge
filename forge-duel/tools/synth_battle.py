# Emerald's Forge: synthesizes the Arena-style battle sounds (original, made in code).
# usage: python3 synth_battle.py <emerald assets dir> <forge res/sound dir>
import numpy as np, subprocess, sys
from scipy.signal import butter, lfilter
SR = 44100
emerald, forge = sys.argv[1], sys.argv[2]
rng = np.random.default_rng(11)
def t(d): return np.arange(int(SR*d))/SR
def env(n, a, r, curve=3.0):
    e = np.ones(n); na = max(1,int(SR*a)); nr = max(1,int(SR*r))
    e[:na] = np.linspace(0,1,na); e[-nr:] *= np.linspace(1,0,nr)**curve
    return e
def bp(x, lo, hi, order=2):
    b,a = butter(order, [lo/(SR/2), hi/(SR/2)], btype='band'); return lfilter(b,a,x)
def lp(x, f, order=2):
    b,a = butter(order, f/(SR/2)); return lfilter(b,a,x)
def hp(x, f, order=2):
    b,a = butter(order, f/(SR/2), btype='high'); return lfilter(b,a,x)
def bell(f, d, decay=3.0):
    tt=t(d); return (np.sin(2*np.pi*f*tt)+0.5*np.sin(2*np.pi*f*2.76*tt)*np.exp(-tt*decay*2)+0.25*np.sin(2*np.pi*f*5.4*tt)*np.exp(-tt*decay*3))*np.exp(-tt*decay)
def sweep_noise(d, f0, f1):
    n=int(SR*d); x=rng.standard_normal(n+1024); y=np.zeros(n); chunk=512
    for i in range(0,n,chunk):
        f=f0+(f1-f0)*(i/n); seg=bp(x[i:i+chunk+256], max(60,f*0.7), min(SR/2-100,f*1.3))[:len(y[i:i+chunk])]; y[i:i+chunk]=seg
    return y
def sparkle(d, count, lo=3000, hi=9000):
    n=int(SR*d); y=np.zeros(n)
    for _ in range(count):
        s=rng.integers(0,max(1,n-2600)); f=rng.uniform(lo,hi); L=int(rng.integers(800,2500)); tt=np.arange(L)/SR
        y[s:s+L]+=np.sin(2*np.pi*f*tt)*np.exp(-tt*40)*rng.uniform(0.2,0.6)
    return y
def save(path, x, gain=0.9):
    x = x/(np.max(np.abs(x))+1e-9)*gain
    pcm=(x*32767).astype(np.int16).tobytes()
    subprocess.run(['ffmpeg','-v','error','-y','-f','s16le','-ar',str(SR),'-ac','1','-i','-','-c:a','libmp3lame','-b:a','128k',path],input=pcm,check=True)

# --- Forge's own event sounds that had no file ---
# damage: a punchy hit, low thump and crack
d=0.42; tt=t(d); n=len(tt)
thump=np.sin(2*np.pi*(120*tt-60*tt**2))*np.exp(-tt*14)*1.3
crack=hp(rng.standard_normal(n),1800)*np.exp(-tt*45)*0.9
body=bp(rng.standard_normal(n),300,1500)*np.exp(-tt*18)*0.6
save(f'{forge}/damage.mp3',(thump+crack+body)*env(n,0.001,0.15),0.85)
# life gain: soft rising chime
d=1.0; n=int(SR*d); x=np.zeros(n)
for i,f in enumerate([523.25,659.25,783.99]):
    s=int(SR*0.07*i); b=bell(f,d-0.07*i,3.2)*0.5; x[s:s+len(b)]+=b
x+=sparkle(d,14,4000,8000)*0.25
save(f'{forge}/life_gain.mp3',x*env(n,0.005,0.4),0.6)
# exile: a cold shimmer swept away
d=0.9; tt=t(d); n=len(tt)
x=sweep_noise(d,7000,2500)*np.exp(-tt*3)*0.6+np.sin(2*np.pi*(1400*tt-500*tt**2))*np.exp(-tt*4)*0.3+sparkle(d,25,5000,10000)*0.4
save(f'{forge}/exile.mp3',x*env(n,0.01,0.4),0.6)
# sacrifice: dark falling tone with a breath
d=0.8; tt=t(d); n=len(tt)
x=np.sin(2*np.pi*(220*tt-120*tt**2))*np.exp(-tt*3.5)*0.7+lp(rng.standard_normal(n),900)*np.exp(-tt*5)*0.5
save(f'{forge}/sacrifice.mp3',x*env(n,0.01,0.3),0.6)

# --- Emerald's Arena moments ---
# attack: a rushing whoosh with a low swell
d=0.7; tt=t(d); n=len(tt)
x=sweep_noise(d,700,3800)*np.sin(np.pi*tt/d)**1.5*1.0+np.sin(2*np.pi*(70*tt+60*tt**2))*np.sin(np.pi*tt/d)*0.5
save(f'{emerald}/arena_attack.mp3',x*env(n,0.02,0.15),0.8)
# impact: heavy hit, for strikes landing
d=0.55; tt=t(d); n=len(tt)
x=np.sin(2*np.pi*(80*tt-30*tt**2))*np.exp(-tt*9)*1.4+hp(rng.standard_normal(n),2500)*np.exp(-tt*40)*0.8+bp(rng.standard_normal(n),200,900)*np.exp(-tt*12)*0.6
save(f'{emerald}/arena_impact.mp3',x*env(n,0.001,0.2),0.9)
# card play: a short magical swell as the card grows in the middle
d=0.75; tt=t(d); n=len(tt)
x=sweep_noise(d,900,6000)*np.sin(np.pi*tt/d)**2*0.6+sum(np.sin(2*np.pi*f*tt) for f in [392,587.33,784])*np.sin(np.pi*tt/d)**3*0.15+sparkle(d,18,5000,9000)*0.35
save(f'{emerald}/arena_play.mp3',x*env(n,0.01,0.2),0.6)
# land: earthy thud
d=0.35; tt=t(d); n=len(tt)
x=np.sin(2*np.pi*(95*tt-40*tt**2))*np.exp(-tt*11)+lp(rng.standard_normal(n),700)*np.exp(-tt*16)*0.7
save(f'{emerald}/arena_land.mp3',x*env(n,0.001,0.1),0.75)
# shatter: glass breaking for a creature that dies
d=0.9; tt=t(d); n=len(tt)
x=hp(rng.standard_normal(n),2500)*np.exp(-tt*9)*0.8+sparkle(d,70,3500,11000)*0.9+np.sin(2*np.pi*(160*tt-90*tt**2))*np.exp(-tt*10)*0.5
save(f'{emerald}/arena_shatter.mp3',x*env(n,0.001,0.3),0.8)
# your turn: warm two-note horn
d=1.1; tt=t(d); n=len(tt)
def horn(f,d):
    tt=t(d); return sum(np.sin(2*np.pi*f*k*tt)/k**1.3 for k in range(1,7))*np.minimum(1,tt/0.06)*np.exp(-tt*2.2)
x=np.zeros(n); a=horn(392,0.5); b=horn(587.33,d-0.18); x[:len(a)]+=a*0.6; x[int(SR*0.18):int(SR*0.18)+len(b)]+=b*0.7
save(f'{emerald}/arena_your_turn.mp3',lp(x,3500)*env(n,0.005,0.35),0.55)
# saga: paper unrolling
d=1.0; tt=t(d); n=len(tt)
x=bp(rng.standard_normal(n)*(rng.random(n)<0.12),1200,6000)*np.sin(np.pi*tt/d)*0.9+lp(rng.standard_normal(n),500)*0.25*np.sin(np.pi*tt/d)
save(f'{emerald}/arena_saga.mp3',x*env(n,0.02,0.2),0.6)
print('ok')

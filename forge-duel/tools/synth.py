# Emerald's Forge: synthesizes the pack-opening sound effects (original, made in code).
import numpy as np, subprocess, sys
from scipy.signal import butter, lfilter
SR = 44100
out = sys.argv[1]
rng = np.random.default_rng(7)
def t(d): return np.arange(int(SR*d))/SR
def env(n, a, r, curve=3.0):
    e = np.ones(n); na = max(1,int(SR*a)); nr = max(1,int(SR*r))
    e[:na] = np.linspace(0,1,na)
    e[-nr:] *= np.linspace(1,0,nr)**curve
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
    n=int(SR*d); x=rng.standard_normal(n); y=np.zeros(n); chunk=512
    for i in range(0,n,chunk):
        f=f0+(f1-f0)*(i/n); y[i:i+chunk]=bp(x[i:i+chunk+0], max(60,f*0.7), min(SR/2-100,f*1.3))[:len(y[i:i+chunk])]
    return y
def sparkle(d, count, lo=3000, hi=9000):
    n=int(SR*d); y=np.zeros(n)
    for _ in range(count):
        s=rng.integers(0,n-2000); f=rng.uniform(lo,hi); L=rng.integers(800,2500); tt=np.arange(L)/SR
        y[s:s+L]+=np.sin(2*np.pi*f*tt)*np.exp(-tt*40)*rng.uniform(0.2,0.6)
    return y
def save(name, x, gain=0.9):
    x = x/ (np.max(np.abs(x))+1e-9) * gain
    pcm=(x*32767).astype(np.int16).tobytes()
    subprocess.run(['ffmpeg','-v','error','-y','-f','s16le','-ar',str(SR),'-ac','1','-i','-','-c:a','libmp3lame','-b:a','128k',f'{out}/{name}.mp3'],input=pcm,check=True)
# pack rustle: crinkly foil
d=0.45; n=int(SR*d); x=rng.standard_normal(n)*(rng.random(n)<0.08)
x=bp(x,2500,9000)*env(n,0.02,0.25); x+=bp(rng.standard_normal(n),1500,5000)*0.15*env(n,0.05,0.3)
save('pack_rustle',x,0.6)
# pack charge: rising shimmer and crackle
d=0.6; tt=t(d); n=len(tt)
rise=np.sin(2*np.pi*(300*tt+900*tt**2))*0.35*(tt/d)
crk=bp(rng.standard_normal(n)*(rng.random(n)<0.03*(1+3*tt/d)),3000,10000)
x=(rise+crk+sweep_noise(d,800,5000)*0.4)*env(n,0.05,0.05)
save('pack_charge',x,0.7)
# pack burst: whoosh + low boom + shimmer tail
d=1.4; tt=t(d); n=len(tt)
boom=np.sin(2*np.pi*(90*tt-25*tt**2))*np.exp(-tt*5)*1.2
whoosh=sweep_noise(d,6000,600)*np.exp(-tt*3)*0.9
tear=hp(rng.standard_normal(n),3000)*np.exp(-tt*25)*0.8
chord=sum(bell(f,d,2.2) for f in [523.25,659.25,783.99,1046.5])*0.18
x=boom+whoosh+tear+chord+sparkle(d,40)*0.5
x*=env(n,0.003,0.5)
save('pack_burst',x,0.95)
# card deal: quick swish
d=0.16; n=int(SR*d); x=sweep_noise(d,5000,1800)*env(n,0.01,0.12,2)
save('card_deal',x,0.5)
# rare reveal: bright rising arpeggio and shimmer
d=1.5; n=int(SR*d); x=np.zeros(n)
for i,f in enumerate([659.25,783.99,987.77,1318.5]):
    s=int(SR*0.07*i); b=bell(f,d-0.07*i,2.5); x[s:s+len(b)]+=b*0.4
x+=sparkle(d,35,4000,11000)*0.5+sweep_noise(d,2000,8000)*np.exp(-t(d)*4)*0.15
x*=env(n,0.003,0.6)
save('rare_reveal',x,0.85)
# mythic reveal: deep boom, fiery whoosh, bigger chord
d=2.0; tt=t(d); n=len(tt)
boom=np.sin(2*np.pi*(70*tt-15*tt**2))*np.exp(-tt*3.5)*1.1
fire=bp(rng.standard_normal(n),300,2500)*np.exp(-tt*2.2)*0.5*(0.6+0.4*np.sin(2*np.pi*7*tt))
x=np.zeros(n)
for i,f in enumerate([440,554.37,659.25,880,1108.7]):
    s=int(SR*0.06*i); b=bell(f,d-0.06*i,1.8); x[s:s+len(b)]+=b*0.35
x+=boom+fire+sparkle(d,50,3500,11000)*0.5
x*=env(n,0.003,0.8)
save('mythic_reveal',x,0.95)
print('ok')

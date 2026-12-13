"""Original mono impact for the Ea terminal sphere. Requires NumPy, SciPy and ffmpeg.
All layers, including the diffuse reflections, are generated here without samples.
"""
from pathlib import Path
import shutil
import subprocess
import numpy as np
from scipy.signal import butter, sosfilt, fftconvolve

RATE=48000
DURATION=6
out=Path(__file__).resolve().parents[2]/"src/main/resources/assets/starcrowndoll/sounds/ea_detonation.ogg"
t=np.arange(RATE*DURATION)/RATE
rng=np.random.default_rng(47152075)


def unit(x):
    return x/(1.e-8+np.std(x))


def band(lo,hi,n=t.size):
    f=butter(3,[lo,hi],fs=RATE,btype='bandpass',output='sos')
    return unit(sosfilt(f,rng.normal(size=n)))


def tail(start,attack,decay):
    x=np.maximum(t-start,0)
    return -np.expm1(-x/attack)*np.exp(-x/decay)


def slide(start,low,high,tau):
    x=np.maximum(t-start,0)
    phase=low*x+(high-low)*tau*(-np.expm1(-x/tau))
    return np.sin(2*np.pi*phase)


def shift(track,seconds):
    n=round(seconds*RATE)
    return np.concatenate((np.zeros(n),track[:-n]))


# The opening crack is separated from the weight of the impact by a few milliseconds.
crack=band(760,9700)*.56*tail(.005,.0008,.049)+band(240,5100)*.66*tail(.038,.001,.115)
crack+=band(190,1400)*.29*tail(.113,.0018,.20)
thump=slide(.006,42,148,.048)*tail(.006,.005,.48)*1.38
thump+=slide(.045,30,76,.22)*tail(.045,.019,1.04)*.76
thump+=slide(.023,88,207,.109)*tail(.023,.006,.23)*.61
thump+=band(43,139)*tail(.022,.007,.69)*.95
# Uneven rolls of low thunder, with upper harmonics for laptop speakers.
roll=.77*band(29,83)+.52*band(64,184)+.35*band(134,405)
envelope=tail(.051,.11,1.99)+.61*tail(.61,.047,.81)+.39*tail(1.37,.084,1.12)+.23*tail(2.44,.14,1.34)
rolling=roll*envelope*np.clip(.78+.19*band(1.2,4.6)+.05*band(7,14),.32,1.6)
air=(band(200,1400)*.29+band(940,5600)*.105)*tail(.064,.038,1.03)
air+=.1*band(280,1250)*tail(.68,.22,1.31)
rubble=np.zeros_like(t)
for i in range(68):
    start=.089+4.31*rng.random()**1.25
    decay=rng.uniform(.019,.078)
    freq=rng.uniform(130,570)
    rubble+=rng.uniform(.04,.29)*np.exp(-start*.62)*slide(start,freq*.65,freq,.024)*tail(start,.0009,decay)
dry=crack+thump+rolling+air+rubble
# Early discrete returns, then a low-passed diffuse tail.
returns=np.zeros_like(t)
for lag,level in [(.17,.35),(.315,.28),(.489,.22),(.814,.21),(1.19,.14),(1.86,.081),(2.58,.055)]:
    returns+=level*shift(crack+thump*.66+air,lag)
it=np.arange(RATE*3)/RATE
ir=band(38,1250,len(it))*np.exp(-it*2.46)*(-np.expm1(-it*17))
ir/=np.sqrt((ir*ir).sum())
wet=fftconvolve(dry,ir,mode='full')[:len(t)]
signal=dry+returns+.24*unit(wet)
signal=sosfilt(butter(3,24,'highpass',fs=RATE,output='sos'),signal)
signal=np.tanh(signal*.63)
signal*=np.clip((DURATION-t)/1.25,0,1)**1.7
signal*=.78/max(abs(signal))
assert np.isfinite(signal).all() and len(signal)==RATE*DURATION
subprocess.run([shutil.which("ffmpeg") or "ffmpeg","-hide_banner","-loglevel","error","-y",
                "-f","f32le","-ar",str(RATE),"-ac","1","-i","pipe:0","-c:a","libvorbis","-q:a","6",
                "-metadata","title=Ea - Terminal detonation",str(out)],input=signal.astype('<f4').tobytes(),check=True)
print(out.name,out.stat().st_size,"bytes",20*np.log10(max(abs(signal))),"dBFS")

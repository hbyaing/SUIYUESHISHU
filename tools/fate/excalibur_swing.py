"""Build two CC0 Excalibur sweeps. See docs/EXCALIBUR_ASSETS.md for source links.
Run from the repository root with a folder containing the three original archives.
Requires Python 3, NumPy, SciPy, ffmpeg and bsdtar (tar.exe on Windows).
"""
from pathlib import Path
import hashlib
import shutil
import sys
import zipfile
import numpy as np
from scipy import signal
import subprocess as sp

RATE = 48000
SOURCE = Path(sys.argv[1])
OUTPUT = Path("src/main/resources/assets/starcrowndoll/sounds/excalibur")
PACKS = {
    "swishes.zip": "7980215241b739a787dcf26f660ce510bb237900968789395a86911619795693",
    "rpg_sound_pack.zip": "f80754a9c04854e30c9da89d0186540ad097309d98b41387b6e83029e2601421",
    "swoshes.7z": "2d55b26f918a4d8042e2c97a4db81392757195f5aaac9039f5ec2c557b6f11f2",
}


def source(archive, member, rate, lo, hi):
    path = SOURCE / archive
    if archive.endswith(".zip"):
        with zipfile.ZipFile(path) as files:
            data = files.read(member)
    else:
        data = sp.check_output([shutil.which("bsdtar") or "tar", "-xOf", str(path), member])
    raw = sp.check_output(["ffmpeg", "-v", "error", "-i", "pipe:0", "-ar", str(RATE),
                           "-ac", "1", "-f", "f32le", "pipe:1"], input=data)
    samples = signal.resample_poly(np.frombuffer(raw, "<f4").astype(float), 100, rate)
    return band(samples, lo, hi)


def band(samples, lo, hi):
    sos = signal.butter(3, (lo, hi), "bandpass", fs=RATE, output="sos")
    return signal.sosfiltfilt(sos, samples)


def envelope(x):
    # Short RMS window, independent of the phase of each recording.
    return np.sqrt(np.maximum(0, signal.fftconvolve(x*x, np.ones(864)/864, mode="same")))


def render(back):
    t = np.arange(round(RATE*(.51 if back else .56))) / RATE
    rng = np.random.default_rng(315 if back else 217)
    mix = np.zeros_like(t)
    center = .109 if back else .126

    def layer(x, at, level, attack, release, anchor=None):
        env = envelope(x)
        if anchor is None:
            anchor = env.argmax() / RATE
        u = t - at
        clip = np.interp((u+anchor)*RATE, np.arange(len(x)), x, left=0, right=0)
        mix[:] += level * clip / env.max() * np.exp(-.5*(u/np.where(u < 0, attack, release))**2)

    # Pressure and moving air. The return has a shorter, higher centre.
    weight = source("swishes.zip", "swishes/swish-9.wav" if back else "swishes/swish-8.wav",
                    69 if back else 60, 62, 1850)
    air = source("swoshes.7z", "swosh-19.flac" if back else "swosh-37.flac",
                 97 if back else 86, 155, 6800)
    edge = source("rpg_sound_pack.zip", "RPG Sound Pack/battle/sword-unsheathe2.wav" if back
                  else "RPG Sound Pack/battle/sword-unsheathe4.wav", 58 if back else 48, 1450, 9400)
    layer(weight, center, .63, .041, .063)
    layer(air, center-.012, .40, .061, .074)
    layer(edge, center+.023, .138, .031, .093, .103)

    # Shape the wide rushing layer around the narrow recorded air tones.
    noise = rng.standard_normal(t.size)
    u = t-center
    for lo, hi, gain, offset, rise, decay in [
            (58, 205, .34, .014, .057, .081),
            (230, 1540, .28, -.010, .044, .062),
            (1050, 6400, .22, .006, .026, .051),
            (480, 3410, .065, .057, .044, .095)]:
        layer(band(noise, lo, hi), center+offset, gain, rise, decay, center+offset)
    # A brief metallic harmonic tail, no hard impact on a miss.
    for hz, gain in [(1130, .038), (1761, .027), (2938, .013)]:
        phase = 2*np.pi*hz*(1.08 if back else 1.)*(u+.0015*np.tanh(u/.043))
        mix += gain*np.sin(phase)*np.exp(-np.maximum(u, 0)/.112)*np.clip((u+.012)/.049, 0, 1)
    mix *= np.sin(np.pi/2*np.clip(t/.026, 0, 1))**2 * np.clip((t[-1]-t)/.076, 0, 1)**2
    mix = band(np.tanh(mix*.83), 52, 14400)
    mix *= .735 / np.max(np.abs(mix))
    dest = OUTPUT / ("return.ogg" if back else "swing.ogg")
    sp.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(RATE), "-ac", "1",
            "-i", "pipe:0", "-c:a", "libvorbis", "-q:a", "7", "-fflags", "+bitexact",
            "-flags:a", "+bitexact", str(dest)], input=mix.astype("<f4").tobytes(), check=True)
    print(dest, "peak RMS at", round(envelope(mix).argmax()*1000/RATE), "ms")


if __name__ == "__main__":
    for name, digest in PACKS.items():
        if hashlib.sha256((SOURCE/name).read_bytes()).hexdigest() != digest:
            raise ValueError("Different source archive: " + name)
    render(False)
    render(True)

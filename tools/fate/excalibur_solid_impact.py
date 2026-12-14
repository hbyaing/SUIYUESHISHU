"""Synthesize the single mono detonation at Excalibur's first flash in air or on a surface."""

import argparse
from array import array
import hashlib
import math
from pathlib import Path
import random
import subprocess
import sys


RATE = 44_100
FRAMES = 123_480  # 2.80 seconds
OUTPUT = (Path(__file__).resolve().parents[2] / "src/main/resources/assets/starcrowndoll"
          / "sounds/excalibur/solid_impact.ogg")


def band_noise(rng, frequency, q):
    """Unit-RMS noise through a constant-peak, two-pole band-pass."""
    omega = math.tau * frequency / RATE
    alpha = math.sin(omega) / (2 * q)
    b = alpha / (1 + alpha)
    a1 = -2 * math.cos(omega) / (1 + alpha)
    a2 = (1 - alpha) / (1 + alpha)
    x1 = x2 = y1 = y2 = 0.
    data = array("d")
    for _ in range(FRAMES):
        x = rng.uniform(-1., 1.)
        y = b * (x - x2) - a1 * y1 - a2 * y2
        data.append(y)
        x2, x1 = x1, x
        y2, y1 = y1, y
    rms = math.sqrt(sum(y * y for y in data) / FRAMES)
    return array("d", (y / rms for y in data))


def envelope(t, attack, decay):
    return -math.expm1(-t / attack) * math.exp(-t / decay)


def synthesize():
    rng = random.Random(0xECA116)
    crack = band_noise(rng, 3100, .82)
    crunch = band_noise(rng, 1150, .72)
    roar = band_noise(rng, 410, .85)
    body = band_noise(rng, 142, .83)
    rubble = band_noise(rng, 63, 1.10)
    dry = array("d")
    for i in range(FRAMES):
        t = i / RATE
        # The shock front falls from 120 Hz to 43 Hz. A short second harmonic
        # keeps the hit audible on speakers that roll off below 80 Hz.
        phase = math.tau * (43 * t + 77 * .083 * -math.expm1(-t / .083))
        front = (1.16 * math.sin(phase) + .31 * math.sin(2 * phase + .3)
                 + .12 * math.sin(3 * phase)) * envelope(t, .004, .41)
        fracture = (.39 * crack[i] * envelope(t, .0006, .045)
                    + .45 * crunch[i] * envelope(t, .0016, .15))
        # Individual reflections lose treble quickly. A diffuse low-mid bed
        # carries the decay without a second onset during the pillar's rise.
        rolling = (1. + .17 * math.sin(25 * t) + .11 * math.sin(41 * t + .6))
        air = (.33 * roar[i] * envelope(t, .008, .46)
               + .51 * body[i] * envelope(t, .018, .57)
               + .35 * rubble[i] * envelope(t, .053, .71)) * rolling
        dry.append(front + fracture + air)

    mix = array("d", dry)
    for lag, gain in ((.079, .18), (.142, -.14), (.221, .11), (.337, .08), (.498, -.045)):
        offset = round(RATE * lag)
        low = 0.
        for i in range(FRAMES - offset):
            low += .11 * (dry[i] - low)
            mix[i + offset] += gain * low

    for i, sample in enumerate(mix):
        fade = min(1., (FRAMES - 1 - i) / (RATE * .25))
        mix[i] = math.tanh(sample * 1.55) * (.5 - .5 * math.cos(math.pi * fade))
    gain = .82 * 32767 / max(map(abs, mix))
    pcm = array("h", (round(sample * gain) for sample in mix))
    if sys.byteorder != "little":
        pcm.byteswap()
    return pcm.tobytes()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, default=OUTPUT)
    parser.add_argument("--ffmpeg", default="ffmpeg")
    args = parser.parse_args()
    subprocess.run([args.ffmpeg, "-v", "error", "-y", "-nostdin", "-f", "s16le",
                    "-ar", str(RATE), "-ac", "1", "-i", "pipe:0", "-map_metadata", "-1",
                    "-c:a", "libvorbis", "-q:a", "7", "-fflags", "+bitexact", str(args.output)],
                   input=synthesize(), check=True)
    print(f"{args.output}  SHA-256 {hashlib.sha256(args.output.read_bytes()).hexdigest()}")


if __name__ == "__main__":
    main()

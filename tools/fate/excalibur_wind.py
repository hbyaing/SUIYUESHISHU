"""Generate the eight directional masks used by Invisible Air and Strike Air.
No extracted images or reference frames are needed. Requires NumPy and Pillow.
"""
from pathlib import Path
import numpy as np
from PIL import Image

OUT = Path(__file__).resolve().parents[2] / "src/main/resources/assets/starcrowndoll/textures/effect/excalibur_wind.png"
N = 256
P = np.pi
Y, X = np.mgrid[0:N, 0:N] / (N - 1)
y = Y * 2 - 1
x = X * 2 - 1


def smooth(t):
    t = np.clip(t, 0, 1)
    return t * t * (3 - 2 * t)


def g(t, k):
    return np.exp(-(t / k) ** 2)


def noise(u, v, seed):
    rng = np.random.default_rng(seed)
    values = rng.random((128, 128))
    i, j = np.floor(u).astype(int), np.floor(v).astype(int)
    a, b = smooth(u - i), smooth(v - j)
    return ((1 - b) * ((1 - a) * values[j % 128, i % 128] + a * values[j % 128, (i + 1) % 128])
            + b * ((1 - a) * values[(j + 1) % 128, i % 128] + a * values[(j + 1) % 128, (i + 1) % 128]))


def generate():
    # The short dimension is across the ribbon, the long dimension follows the curved mesh.
    edge = 1 - smooth((np.abs(y) - .81) / .14)
    span = smooth(X / .07) * smooth((1 - X) / .07)
    fold = .16 * np.sin(6 * X) - .1 * np.sin(9 * X + 1)
    z = y - fold
    v = Y * 12 + 1.2 * np.sin(X * 6 + y * 2)
    n = .5 * noise(X * 5, v, 20) + .3 * noise(X * 12, v * 2, 56) + .2 * noise(X * 21, v * 4, 11)
    thin = (.88 * g(y, .245) + .28 * g(y, .56)) * edge
    split = sum((.8 - .08 * i) * g(z - c - X * (.23 - i * .06), .059 + .023 * (i == 1))
                * smooth((np.cos(X * (9 + i) + i * 3) + .73) * 1.6) for i, c in enumerate([-.45, -.22, .18, .33]))
    brush = (1.0 * g(z, .142) + .8 * split + .44 * g(z, .57) * n) * edge * span
    sail = (.83 * g(z + .25, .11) + .52 * g(z + .24, .19) + .64 * g(z - .05, .45)
            * (.18 + 1.24 * n) + .26 * split) * span * edge
    wisp = g(z, .52) * (.08 + .78 * smooth((n - .23) * 1.7)) * span * edge
    # Wisps shear along a distorted radial field. The seed is fixed across builds.
    r = np.hypot(x, y)
    q = np.arctan2(y, x) + 1.85 * r
    u, v = np.sin(q) * r, np.cos(q) * r
    grain = sum(noise(u * a, v * a, 34 + i) * k for i, (a, k) in enumerate(
        [(3.6, .47), (8, .29), (18, .16), (34, .08)]))
    puff = (1 - smooth((r - .1 + .45 * (.52 - grain)) / .77)) * smooth((grain - .21) / .46)
    dash = (g(y, .12 + .17 * X) + .26 * g(y, .52)) * smooth(X / .75) * smooth((1 - X) / .14) * edge
    mist = g(r, .48) * (1 - smooth((r - .62) / .34))
    flake = smooth((1 - np.abs(x) - np.abs(y - .19 * x) * 1.25) * 10) * (.5 + .5 * g(y, .29))
    data = np.zeros((2 * N, 4 * N, 4), dtype=np.uint8)
    data[:, :, :3] = 255
    for index, plane in enumerate((thin, brush, sail, wisp, puff, dash, mist, flake)):
        row, col = divmod(index, 4)
        data[row * N:(row + 1) * N, col * N:(col + 1) * N, 3] = np.rint(np.clip(plane, 0, 1) * 255)
    return Image.fromarray(data)


if __name__ == "__main__":
    generate().save(OUT, compress_level=9)
    print(OUT.name)

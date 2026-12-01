"""Bake the Invisible Air mesh and its sprite from Kenney Particle Pack's PNG directory."""

import argparse
import json
import math
from pathlib import Path

import numpy as np
from PIL import Image


ASSETS = Path(__file__).resolve().parents[2] / "src/main/resources/assets/starcrowndoll"
NAME = "excalibur_wind_pressure"
SIZE = 128
FRAMES = 36
WAKE_ROWS = 16
INNER_ROWS = 34


def sample(image, x, y):
    """Bilinear sample of one grayscale brush."""
    h, w = image.shape
    x = np.clip(x, 0, 1) * (w - 1)
    y = np.clip(y, 0, 1) * (h - 1)
    ix, iy = x.astype(int), y.astype(int)
    jx, jy = np.minimum(ix + 1, w - 1), np.minimum(iy + 1, h - 1)
    fx, fy = x - ix, y - iy
    return ((image[iy, ix] * (1 - fx) + image[iy, jx] * fx) * (1 - fy)
            + (image[jy, ix] * (1 - fx) + image[jy, jx] * fx) * fy)


def bake_sprite(particle_dir):
    images = {}
    for name in ("slash_03", "trace_02", "trace_06", "flame_03"):
        bitmap = np.asarray(Image.open(particle_dir / (name + ".png")).convert("RGBA"), dtype=float) / 255
        images[name] = np.max(bitmap[:, :, :3], axis=2) * bitmap[:, :, 3]
    strip = Image.new("RGBA", (SIZE, SIZE * FRAMES))
    v, u = (np.indices((SIZE, SIZE)) + 0.5) / SIZE
    # Independent rows keep the faint inner filaments from duplicating the outer white fold.
    uv_y = SIZE * (1 - v)
    outer_bottom = WAKE_ROWS + INNER_ROWS
    outer_h = np.clip((uv_y - outer_bottom - 1) / (SIZE - outer_bottom - 2), 0, 1)
    inner_h = np.clip((uv_y - WAKE_ROWS - 1) / (INNER_ROWS - 2), 0, 1)
    for i in range(FRAMES):
        phase = i / FRAMES

        def fold(h, offset, turns, stretch, width, opacity, brush):
            # The long crest and trailing shoulder share one edge and vanish together at each packet end.
            pulse = (h * stretch - phase + offset) % 1
            envelope = np.maximum(0, np.sin(math.pi * pulse)) ** 1.45
            center = offset + turns * h - phase + .065 * np.sin(math.tau * (pulse + offset))
            delta = (u - center + .5) % 1 - .5
            w = width * (.24 + .76 * envelope)
            stroke = sample(images[brush], np.clip(.5 + delta / (2 * w), 0, 1), pulse)
            crest = np.exp(-((delta / (.17 * w + .0025)) ** 2))
            membrane = np.exp(-(((delta + .43 * w) / (.51 * w)) ** 2))
            fork = np.exp(-(((delta + .92 * w) / (.09 * w + .002)) ** 2))
            opacity_profile = .81 * crest + (.14 + .22 * stroke) * membrane + .27 * fork * envelope
            ends = np.clip(np.minimum(h / .075, (1 - h) / .05), 0, 1)
            return opacity * envelope * ends * np.minimum(opacity_profile, 1)

        white = fold(outer_h, .07, .72, 1.35, .14, .89, "slash_03")
        curl = fold(outer_h, .59, .56, 1.66, .10, .72, "trace_06")
        inner = fold(inner_h, .35, .90, 1.55, .069, .52, "trace_02")
        alpha = np.where(uv_y > outer_bottom, 1 - (1 - white) * (1 - curl), inner)
        cool = np.where(uv_y > outer_bottom, curl / np.maximum(.001, white + curl), .13)
        # A curved, one-sided wake cross section picks up a small moving break from the flame brush.
        across = np.clip((v - (1 - WAKE_ROWS / SIZE)) * SIZE / WAKE_ROWS, 0, 1)
        peak = np.exp(-((across - .34) / .115) ** 2)
        shoulder = np.exp(-((across - .54) / .25) ** 2)
        brush = sample(images["flame_03"], across, (u - phase) % 1)
        wake = (.65 * peak + (.12 + .18 * brush) * shoulder) * np.sin(math.pi * u) ** .62
        alpha = np.where(uv_y < WAKE_ROWS, wake, alpha)
        cool = np.where(uv_y < WAKE_ROWS, .30 * shoulder, cool)
        pixels = np.empty((SIZE, SIZE, 4), dtype="uint8")
        pixels[:, :, 0] = 241 - 53 * cool + 11 * alpha
        pixels[:, :, 1] = 244 - 12 * cool + 10 * alpha
        pixels[:, :, 2] = 245 - 5 * cool + 9 * alpha
        pixels[:, :, 3] = np.rint(255 * alpha)
        strip.paste(Image.fromarray(pixels), (0, i * SIZE))
    texture = ASSETS / "textures/item" / (NAME + ".png")
    strip.save(texture, optimize=True)
    texture.with_suffix(".png.mcmeta").write_text(json.dumps({
        "animation": {"frametime": 1, "interpolate": False}
    }, indent=2) + "\n", encoding="utf-8")


def bake_mesh():
    model_dir = ASSETS / "models/item"
    obj = ["# Wind shells follow the same item-space axis as excalibur.obj.", "mtllib " + NAME + ".mtl"]
    vertex_base = 1
    # y/radius in item units. The unwrapped silver blade runs from y=.667 to 1.710.
    rings = [(.64, .018), (.69, .040), (.80, .069), (.93, .104),
             (1.09, .088), (1.28, .098), (1.47, .074), (1.61, .049),
             (1.70, .022), (1.742, .004)]
    for name, sides, scale, twist, bottom, top in (
        ("outer_wake", 16, 1, 0, WAKE_ROWS + INNER_ROWS, SIZE),
        ("inner_current", 10, .59, 1.7, WAKE_ROWS, WAKE_ROWS + INNER_ROWS),
    ):
        obj.extend(["o " + name, "usemtl pressure"])
        for y, radius in rings:
            t = (y - rings[0][0]) / (rings[-1][0] - rings[0][0])
            for j in range(sides + 1):
                a = math.tau * j / sides + twist
                bend = .018 * math.sin(math.tau * t) * math.sin(math.pi * t)
                x = 0.5 + scale * (radius * math.cos(a) + bend)
                z = 0.5 + scale * radius * .80 * math.sin(a)
                obj.append(f"v {x:.6f} {y:.6f} {z:.6f}")
                v = (bottom + 1 + t * (top - bottom - 2)) / SIZE
                obj.append(f"vt {j / sides:.6f} {v:.6f}")
        for ring in range(len(rings) - 1):
            for side in range(sides):
                a = vertex_base + ring * (sides + 1) + side
                face = [a, a + sides + 1, a + sides + 2, a + 1]
                obj.append("f " + " ".join(f"{v}/{v}" for v in face))
        vertex_base += len(rings) * (sides + 1)
    # Stagger the broad mid-blade wake, shorter tip streak and a fine lower filament along the swing.
    # Three-sided cross sections stay visible from either hand and from an observer's back.
    obj.extend(["o swing_wakes", "usemtl pressure"])
    for height, sweep, angle, thickness in (
        (1.48, .49, -.46, .033), (1.66, .33, -.29, .020), (1.20, .25, -.53, .014)
    ):
        for i in range(7):
            t = i / 6
            turn = 1.10 * t
            x = .52 + sweep * math.sin(turn) / math.sin(1.10)
            y = height - sweep * (1 - math.cos(turn)) / math.sin(1.10)
            z = .51 + sweep * t * angle + .022 * math.sin(math.pi * t)
            radius = .0005 + thickness * math.sin(math.pi * t) ** .62
            for k in range(4):
                a = math.tau * k / 3
                obj.append(f"v {x:.6f} {y + radius * math.cos(a):.6f} {z + radius * .57 * math.sin(a):.6f}")
                obj.append(f"vt {(.5 + t * (SIZE - 1)) / SIZE:.6f} {(2 + 12 * k / 3) / SIZE:.6f}")
        for i in range(6):
            for k in range(3):
                a = vertex_base + 4 * i + k
                face = (a, a + 1, a + 5, a + 4)
                obj.append("f " + " ".join(f"{v}/{v}" for v in face))
        vertex_base += 7 * 4
    (model_dir / (NAME + ".obj")).write_text("\n".join(obj) + "\n", encoding="utf-8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("particle_png_dir", type=Path)
    args = parser.parse_args()
    bake_sprite(args.particle_png_dir)
    bake_mesh()

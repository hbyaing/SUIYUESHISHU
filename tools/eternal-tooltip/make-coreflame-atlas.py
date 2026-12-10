"""Offline bake of the original inner halo for Minecraft's static 0–12 HUD.

Read the original mesh, normals, texture coordinates and packed color texture.
Do not enlarge a screenshot or the previous HUD.  Only Pillow and NumPy are
needed for regeneration; no Python, mesh baking or per-pixel work in-game.
"""
from pathlib import Path
import struct

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/starcrowndoll"
MESH = ASSETS / "models/accessory/eternal_halo.mesh"
TEXTURE = ASSETS / "textures/accessory/eternal_halo.png"
OUT = ASSETS / "textures/gui/eternal_return/coreflames.png"
TILES = (384, 192, 128, 64)
COLS = 4
INNER_TRIANGLES = 920
SIZE = TILES[0] * 3

# Native landmarks in a 96-unit reference square, measured on the original
# mesh after correcting Y. Each entry describes a real star rather than an
# equal slice of a hypothetical 12-gon. The long ray is at the bottom.
# x, y, outward ray reach, inward reach, transverse reach — clockwise from 7.
NODES = (
    (30, 67, 10, 9, 7), (19, 57, 8, 6, 6), (15, 45, 11, 10, 7),
    (20, 31, 9, 7, 6), (32, 20, 11, 7, 6.5), (48, 18, 13, 8, 7),
    (65, 20, 11, 7, 6.5), (76, 31, 9, 7, 6), (81, 45, 11, 10, 7),
    (77, 57, 8, 6, 6), (66, 67, 10, 9, 7), (48, 69.5, 23, 9, 7),
)


def rasterize():
    mesh = MESH.read_bytes()
    magic, vertex_count = struct.unpack_from(">4sI", mesh)
    if magic != b"ERH1" or vertex_count < INNER_TRIANGLES * 3:
        raise ValueError("Unexpected Eternal Return mesh format")
    inner = np.frombuffer(mesh, dtype=">f4", count=INNER_TRIANGLES * 24, offset=8)
    inner = inner.astype(np.float64).reshape(INNER_TRIANGLES, 3, 8)
    extent = np.max(np.abs(inner[:, :, :2]), axis=(0, 1))
    tex = np.asarray(Image.open(TEXTURE).convert("RGB"))
    height, width = tex.shape[:2]
    alpha = np.zeros((SIZE, SIZE), dtype=np.uint8)
    metal = np.zeros((SIZE, SIZE), dtype=np.float32)
    depth = np.full((SIZE, SIZE), -np.inf)
    # Slightly exaggerate the normal relief for frontal HUD viewing: the
    # original metal is very thin. No triangulation or silhouette is altered.
    light = np.array((-.53, -.68, .51))
    light /= np.linalg.norm(light)
    half = light + np.array((0., 0., 1.))
    half /= np.linalg.norm(half)
    for tri in inner:
        px = SIZE * (.5 + .45 * tri[:, 0] / extent[0])
        py = SIZE * (.5 + .45 * tri[:, 1] / extent[1])
        x0, x1 = max(0, int(np.floor(px.min()))), min(SIZE, int(np.ceil(px.max())))
        y0, y1 = max(0, int(np.floor(py.min()))), min(SIZE, int(np.ceil(py.max())))
        if x0 == x1 or y0 == y1:
            continue
        xx, yy = np.meshgrid(np.arange(x0, x1) + .5, np.arange(y0, y1) + .5)
        den = (py[1] - py[2]) * (px[0] - px[2]) + (px[2] - px[1]) * (py[0] - py[2])
        if abs(den) < 1e-8:
            continue
        a = ((py[1] - py[2]) * (xx - px[2]) + (px[2] - px[1]) * (yy - py[2])) / den
        b = ((py[2] - py[0]) * (xx - px[2]) + (px[0] - px[2]) * (yy - py[2])) / den
        c = 1 - a - b
        z = a * tri[0, 2] + b * tri[1, 2] + c * tri[2, 2]
        part_depth = depth[y0:y1, x0:x1]
        mask = (a >= -1e-6) & (b >= -1e-6) & (c >= -1e-6) & (z > part_depth)
        if not mask.any():
            continue
        w = np.stack((a[mask], b[mask], c[mask]), axis=-1)
        uv = w @ tri[:, 6:8]
        # Bilinear sampling retains the surface's texture at large GUI scales.
        uv = np.clip(uv * (width, height) - .5, 0, (width-1.001, height-1.001))
        ix, iy = uv.astype(np.int32).T
        tx, ty = (uv - np.floor(uv)).T[:, :, None]
        color = ((1-ty) * ((1-tx)*tex[iy, ix] + tx*tex[iy, ix+1]) +
                 ty * ((1-tx)*tex[iy+1, ix] + tx*tex[iy+1, ix+1]))
        luma = np.clip((color @ (.2126, .7152, .0722) - 186.) / 47., 0., 1.)
        normal = w @ tri[:, 3:6]
        normal[:, :2] *= 6
        normal /= np.maximum(np.linalg.norm(normal, axis=1, keepdims=True), 1e-10)
        diffuse = np.clip(normal @ light, 0, 1)
        spec = np.clip(normal @ half, 0, 1) ** 11
        part_depth[mask] = z[mask]
        alpha[y0:y1, x0:x1][mask] = 255
        metal[y0:y1, x0:x1][mask] = np.clip(.04 + .25*luma + .54*diffuse + .31*spec, 0, 1)
    return alpha, metal


def masks():
    yy, xx = (np.mgrid[:SIZE, :SIZE] + .5) * (96. / SIZE)
    sector = np.full((SIZE, SIZE), -1, dtype=np.int8)
    best = np.ones((SIZE, SIZE), dtype=np.float32)
    for i, (cx, cy, outer, inner, width) in enumerate(NODES):
        rad = np.array([cx-48, cy-45], dtype=float)
        rad /= np.linalg.norm(rad)
        dx, dy = xx - cx, yy - cy
        outward = dx * rad[0] + dy * rad[1]
        side = dy * rad[0] - dx * rad[1]
        distance = (outward / np.where(outward >= 0, outer, inner))**2 + (side / width)**2
        take = distance < best
        sector[take] = i
        best[take] = distance[take]
    sector[(xx-48)**2 + (yy-45)**2 < 18**2] = -1  # Never ignite the central crest.
    return sector


def atlas_path(tile):
    return OUT if tile == TILES[0] else OUT.with_name(f"coreflames_{tile}.png")


def palette(shade, colors):
    knots = (0, .30, .53, .77, 1)
    return np.stack([np.interp(shade, knots, v) for v in zip(*colors)], axis=-1).astype(np.uint8)


def bake():
    alpha, relief = rasterize()
    grey = palette(relief, [(40, 43, 47), (83, 86, 90), (140, 144, 150), (184, 188, 194), (227, 230, 234)])
    gold = palette(relief, [(116, 57, 5), (202, 108, 15), (251, 169, 51), (255, 214, 120), (255, 247, 200)])
    sector = masks()
    # SimpleTexture has no native mip chain. Pre-filter all tiers from the
    # supersampled master, not from each other. The game lazily loads only the
    # atlas for the active GUI scale and uses bilinear sampling on it.
    atlases = {t: Image.new("RGBA", (COLS*t, COLS*t)) for t in TILES}
    frame = np.dstack((grey, alpha))
    for stage in range(13):
        if stage:
            entered = sector == stage-1
            frame[entered, :3] = gold[entered]
        master = Image.fromarray(frame)
        for t, atlas in atlases.items():
            tile = master.resize((t, t), Image.Resampling.LANCZOS)
            atlas.paste(tile, ((stage % COLS)*t, (stage // COLS)*t))
    OUT.parent.mkdir(parents=True, exist_ok=True)
    for t, atlas in atlases.items():
        path = atlas_path(t)
        atlas.save(path, optimize=True)
        path.with_suffix(".png.mcmeta").write_text('{"texture":{"blur":true,"clamp":true}}\n', encoding="utf-8")


if __name__ == "__main__":
    bake()

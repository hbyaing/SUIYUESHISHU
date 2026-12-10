"""Make a neutral relief texture for resonating 3-D stars (not an overlay).

Only the UV crop used by the stars is re-rendered. The original texture is
not changed; gold thorns, unpaired star colors and wings keep their material.
"""
from pathlib import Path
import struct
import numpy as np
from PIL import Image

ASSETS = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/starcrowndoll'
SOURCE = ASSETS / 'textures/accessory/eternal_halo.png'
MARKS = ASSETS / 'models/accessory/eternal_halo_marks.mesh'
OUT = SOURCE.with_name('eternal_halo_pearl.png')
LEFT, TOP, WIDTH, HEIGHT = 16, 512, 512, 912
ORIGINAL_SIZE = (4096, 2048)


def make():
    with Image.open(SOURCE) as source:
        assert source.size == ORIGINAL_SIZE
        crop = source.convert('RGB').crop((LEFT, TOP, LEFT+WIDTH, TOP+HEIGHT))
    data = MARKS.read_bytes()
    magic,count=struct.unpack_from('>4sI',data)
    assert magic==b'ERH1' and len(data)==8+32*count
    uv=np.frombuffer(data,dtype='>f4',offset=8).reshape(-1,8)[:,6:8]*ORIGINAL_SIZE
    assert (uv.min(axis=0)>[LEFT+4,TOP+4]).all() and (uv.max(axis=0)<[LEFT+WIDTH-4,TOP+HEIGHT-4]).all()
    # Diffuse brightness from the original packed RGB material, not its alpha
    # material channel. Keep the source's high-frequency etched details.
    lum = np.asarray(crop) @ (.2126,.7152,.0722)
    shade = np.rint(np.interp(lum, [0,160,190,205,224,240,255],
                                  [37,116,159,182,223,248,255])).astype(np.uint8)
    return Image.fromarray(shade).convert('RGB')


if __name__=='__main__':
    make().save(OUT,optimize=True)

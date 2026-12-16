"""Pack the Crescent-134 source sheets for Photon. Usage: python tools/fate/excalibur_mana.py Crescent-134-Textures.zip

Requires Pillow. Uses per-frame filtering with premultiplied alpha internally,
then stores straight RGBA for Photon's default blend. No black background.
"""
import argparse
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile
from PIL import Image

OUT = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/starcrowndoll/textures/effect'


def pack(art, color, sweep):
    if sweep:
        name = f'01-Sweep/{color}/Crescent-{color}-18.png'
        cols, rows, width, height = 6, 3, 384, 384
        original = (6144, 3072)
        prefix = 'excalibur_sweep_'
    else:
        name = f'02-Vertical/{color}/Crescent-{color}-Vertical-24.png'
        cols, rows, width, height = 4, 6, 320, 512
        original = (1280, 3072)
        prefix = 'excalibur_mana_'

    with Image.open(BytesIO(art.read(name))) as sheet:
        if sheet.mode != 'RGBA' or sheet.size != original:
            raise ValueError(f'Expected RGBA {original} for {name}')
        frame_w, frame_h = sheet.width // cols, sheet.height // rows
        result = Image.new('RGBA', (cols*width, rows*height))
        for k in range(cols * rows):
            i, j = k % cols, k // cols
            tile = sheet.crop((i*frame_w, j*frame_h, (i+1)*frame_w, (j+1)*frame_h))
            tile = tile.resize((width, height), Image.Resampling.LANCZOS)
            box = tile.getchannel('A').getbbox()
            if box is None or min(box[0], box[1], width-box[2], height-box[3]) < 1:
                raise ValueError(f'Empty or touching adjacent tile: {name}, frame {k}')
            result.paste(tile, (i*width, j*height))
        path = OUT / (prefix + color.lower() + '.png')
        result.save(path, compress_level=7)
        print(path.name, result.size)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('source', type=Path)
    args = parser.parse_args()
    with ZipFile(args.source) as art:
        for skin in ('Air', 'Gold'):
            pack(art, skin, True)
            pack(art, skin, False)

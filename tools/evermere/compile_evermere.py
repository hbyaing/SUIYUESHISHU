"""Compile the supplied 1.20.1 structure into chunk-addressable columns for Shore."""
from pathlib import Path
from array import array
import gzip
import io
import struct
import sys

import nbtlib

HERE = Path(__file__).resolve().parent
SIZE = (125, 49, 125)
GLYPHS = {
    (62, 14, 62): ('minecraft:gold_block', 'heart'),
    (42, 10, 67): ('minecraft:sea_lantern', 'tide'),
    (80, 15, 35): ('minecraft:sea_lantern', 'spring'),
}


def state_name(entry):
    name = str(entry['Name'])
    props = entry.get('Properties', {})
    if props:
        name += '[' + ','.join(f'{k}={v}' for k, v in sorted(props.items())) + ']'
    return name


def compile_site(source, target):
    template = nbtlib.load(source)
    if tuple(template['size']) != SIZE or template['entities'] or 'palettes' in template:
        raise ValueError('Expected the single-palette 125 x 49 x 125 Evermere template without entities')
    states = [state_name(entry) for entry in template['palette']]
    if len(states) >= 32765 or len(set(states)) != len(states) or states[0] != 'minecraft:air':
        raise ValueError('Invalid Evermere palette')
    width, height, depth = SIZE
    columns = [array('h', [-1]) * height for _ in range(width * depth)]
    for block in template['blocks']:
        x, y, z = map(int, block['pos'])
        idx = int(block['state'])
        if 'nbt' in block or not (0 <= idx < len(states) and 0 <= x < width and 0 <= y < height and 0 <= z < depth):
            raise ValueError(f'Unsupported block at {(x, y, z)}')
        column = columns[x * depth + z]
        if column[y] != -1:
            raise ValueError(f'Duplicate block at {(x, y, z)}')
        column[y] = idx
    # The hanging azalea at the waterfall arch reached all the way down to
    # the paving. Leave the canopy intact and open the two blocks at foot/head height.
    arch = columns[76 * depth + 51]
    for y in (15, 16):
        if states[arch[y]].startswith('minecraft:azalea_leaves['):
            arch[y] = 0
    for (x, y, z), (expected, glyph) in GLYPHS.items():
        column = columns[x * depth + z]
        if column[y] < 0 or states[column[y]] != expected:
            raise ValueError(f'Expected {expected} at {(x, y, z)}')
        column[y] = len(states)
        states.append(f'starcrowndoll:evermere_{glyph}[facing=north,phase=0]')
    output = bytearray(struct.pack('>IIH', 0x4C4B3031, width, len(states)))
    for key in states:
        raw = key.encode('ascii')
        output.extend(struct.pack('>H', len(raw)) + raw)
    # One byte per column for the artist-authored shoreline fade and a signed
    # ground height for each included column. The outer rim follows real terrain.
    bank = io.BytesIO(gzip.decompress((HERE / 'bank.bin.gz').read_bytes()))
    for i, column in enumerate(columns):
        fade = bank.read(1)[0]
        output.append(fade)
        if fade == 255:
            if any(v >= 0 for v in column):
                raise ValueError(f'Unexpected column outside the footprint at {divmod(i, depth)}')
            continue
        if -1 in column:
            raise ValueError(f'Incomplete column at {divmod(i, depth)}')
        output.extend(bank.read(1))
        while column and column[-1] == 0:
            column.pop()
        output.extend(struct.pack(f'>B{len(column)}H', len(column), *column))
    if bank.read(1):
        raise ValueError('Extra bank columns')
    target.write_bytes(gzip.compress(output, compresslevel=9, mtime=0))
    print(f'{len(template["blocks"])} input cells, {len(states)} states, {len(GLYPHS)} glyphs -> {target}')


if __name__ == '__main__':
    compile_site(HERE / 'evermere.nbt', Path(sys.argv[1]) if len(sys.argv) > 1 else HERE.parents[1] / 'src/main/resources/data/starcrowndoll/evermere/shore.lake')

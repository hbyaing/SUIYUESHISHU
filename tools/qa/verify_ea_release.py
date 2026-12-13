"""Check the actual single-player capture made with -Dea.qa.rock=true. No third party packages."""
import cmath
import math
from pathlib import Path
import re
import sys


def verify(game):
    report = (game/'console.log').read_text(encoding='utf8', errors='replace')
    assert 'EA RELEASE complete clean=true glErrors=0' in report
    assert 'EA RELEASE ROCK pass=true' in report
    assert 'sources=0 remaining=0 leaks=0 fungus=0 protected=true' in report
    assert 'BLAST count=1 distanceError=0.0000000 tick=170' in report
    sound = re.search(r'AUDIO plays=1 channels=1 tick=(\d+)', report)
    assert sound and 170<=int(sound[1])<=174, 'detonation audio not aligned'
    shake = re.search(r'SHAKE kick=([\d.]+) sustain=([\d.]+) impact=([\d.]+) rest=([\d.]+)',report)
    assert shake and float(shake[4])==0
    levels = [float(shake[i]) for i in (1,2,3)]
    assert all(x>0 for x in levels) or not any(levels)
    assert re.search(r'EA RELEASE EVENT ticks=1 gameTime=\d+ contact=3 ', report)
    match = re.search(r'ROUND lipErrors=0 centre=([^,\n]+),([^\n]+)', report)
    assert match, 'missing circular aperture check'
    cx, cy = map(float, match.groups())
    grid = (game/'saves/EaReleaseQA/ea-rock.txt').read_text(encoding='ascii').splitlines()
    assert len(grid) == 72*27 and all(len(row) == 27 for row in grid)
    flat = ''.join(grid)
    assert flat.count('L')==0 and flat.count('M')>100
    flows = re.search(r'flows=(\d+) seen=(\d+)',report)
    assert flows and int(flows[1])>0 and flows[1]==flows[2]
    print(f"PASS | magma {flat.count('M')}, flowing lava {flows[1]}, no sources, leaks or fungi")

    # +Z test shot. For each cross-section, measure the phase of the third angular
    # harmonic in the wall, independently of the renderer or the carve implementation.
    angles = []
    area = []
    for k in range(48):
        winding = 0j
        count = 0
        for j,row in enumerate(grid[27*k:27*k+27]):
            for i,cell in enumerate(row):
                x, y = i-13+.5-cx, j+89+.5-cy
                radius=math.hypot(x,y)
                if k==0:
                    assert (cell=='.') == (radius<=9.5), (i,j,cell,radius)
                if cell in 'GB':
                    assert k==15
                    continue
                if radius<=7.25:
                    assert cell=='.', (i,j,k,'solid in core')
                if cell=='.':
                    assert radius<=9.5, (i,j,k,'outside')
                    count+=1
                    if radius>7.25:
                        winding+=cmath.exp(3j*math.atan2(y,-x))
        area.append(count)
        if k>0:
            assert abs(winding)>16, (k,'incomplete groove signal',abs(winding))
            theta=cmath.phase(winding)
            if angles:
                theta+=round((angles[-1]-theta)/math.tau)*math.tau
            angles.append(theta)

    n=len(angles)
    mean=(n-1)*.5
    slope=sum((i-mean)*a for i,a in enumerate(angles))/sum((i-mean)**2 for i in range(n))
    pitch=3*math.tau/slope
    assert 44<pitch<52, pitch
    print(f'PASS | mouth {area[0]} blocks, 0 mismatches | inner area {min(area[1:])}..{max(area[1:])}')
    print(f'PASS | three helical grooves, measured pitch {pitch:.2f} blocks | impact +3, 1 tick')


if __name__=='__main__':
    verify(Path(sys.argv[1]))

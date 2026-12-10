"""Visual data checks (no Minecraft client required)."""
import json
from pathlib import Path
import runpy
import struct
import numpy as np
from PIL import Image

here = Path(__file__).resolve().parent
hud=runpy.run_path(str(here/'make-coreflame-atlas.py'))
geo=runpy.run_path(str(here/'make-halo-markers.py'))


def check_atlas(tile):
    path=hud['atlas_path'](tile)
    im=Image.open(path).convert('RGBA')
    assert im.size==(4*tile,4*tile)
    assert json.loads(path.with_suffix('.png.mcmeta').read_text())['texture']=={'blur':True,'clamp':True}
    stages=[]
    for n in range(13):
        x=tile*(n%4);y=tile*(n//4)
        stages.append(np.asarray(im.crop((x,y,x+tile,y+tile))).astype(int))
    opaque=stages[0][:,:,3]>100
    yy,xx=(np.mgrid[:tile,:tile]+.5)/tile*96
    center=(xx-48)**2+(yy-45)**2<14**2
    # The long finial must point below the lowest star — independent of the ring's symmetric bbox.
    # A thin band just up from the bottom tip must be narrower than its flipped counterpart.
    test_band=(yy>12)&(yy<18)&(abs(xx-48)<8)
    alpha=stages[0][:,:,3]
    upper=alpha[test_band].sum()
    lower=alpha[::-1][test_band].sum()
    assert lower<upper,(tile,'long ray upside-down',lower,upper)
    previous=np.zeros_like(opaque);angles=[]
    for n,frame in enumerate(stages):
        assert np.array_equal(frame[:,:,3],stages[0][:,:,3])
        hot=opaque&(frame[:,:,0]-frame[:,:,2]>35)
        assert not (center&hot).any() and not (previous&~hot).any()
        if n==0:
            assert not hot.any()
        else:
            new=hot&~previous;assert new.any()
            cx,cy=xx[new].mean(),yy[new].mean()
            expected=hud['NODES'][n-1][:2]
            assert np.linalg.norm(np.array((cx,cy))-expected)<6.5,(n,cx,cy,expected)
            angles.append(np.degrees(np.arctan2(cx-48,45-cy))%360)
        previous=hot
    assert 196<angles[0]<229 and all(15<(b-a)%360<43 for a,b in zip(angles,angles[1:])),angles
    print(f'PASS {tile:3}px: long ray down, neutral 0, central crest unchanged, 12 distinct clockwise lights, first bearing {angles[0]:.1f}°')


def check_geometry():
    data=geo['OUT'].read_bytes()
    magic,vcount=struct.unpack_from('>4sI',data)
    assert magic==b'ERH1' and len(data)==8+vcount*32
    marks=np.frombuffer(data,dtype='>f4',offset=8).reshape(-1,3,8)
    assert geo['extract']().tobytes()==marks.tobytes()
    src=np.frombuffer(geo['SOURCE'].read_bytes(),dtype='>f4',offset=8,count=920*24).reshape(-1,3,8)
    crest,arc=geo['split_originals'](src.astype(float))
    assert marks[:len(crest)].tobytes()==crest.astype('>f4').tobytes()
    # Exact center retained, while the gold arc now has several genuinely empty angular sectors.
    ext=np.abs(src[:,:,:2]).max(axis=(0,1))
    xy=(.5+.45*marks[len(crest):,:,:2]/ext)*96 - geo['CENTER']
    angles=(np.degrees(np.arctan2(xy[:,:,1],xy[:,:,0]))+360)%360
    star_angles=np.unwrap(np.arctan2(*(np.array(geo['STARS'])-geo['CENTER']).T[::-1]))
    for a,b in zip(star_angles,np.r_[star_angles[1:],star_angles[0]+2*np.pi]):
        gap=np.degrees((a+b)/2)%360
        assert np.abs(((angles-gap+180)%360)-180).min()>2.
    print(f'PASS original {len(crest)}-triangle central crest/finial exact, eleven peripheral stars, no connecting ring; {len(marks)} total triangles')


if __name__=='__main__':
    for t in hud['TILES']: check_atlas(t)
    check_geometry()

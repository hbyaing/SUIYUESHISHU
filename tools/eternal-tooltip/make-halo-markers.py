"""Cut the worn halo's static star inserts from the original 3-D asset.

The inner mesh has exactly two welded pieces: the central four-point crest
and its long lower finial (kept byte-for-byte), and the arc carrying the other
eleven stars. Keep the original star reliefs only, without the connecting arc,
by clipping the latter in narrow angular windows. Interpolate original XYZ,
normal and UV at cuts; no replacement geometry, animation or new texture.
"""
from pathlib import Path
import struct
import math
import numpy as np

ROOT = Path(__file__).resolve().parents[2]
DIR = ROOT / "src/main/resources/assets/starcrowndoll/models/accessory"
SOURCE = DIR / "eternal_halo.mesh"
OUT = DIR / "eternal_halo_marks.mesh"
INNER = 920
# Clockwise centers in the normalized 96-unit front projection of the HUD.
STARS = ((30,67), (19,57), (15,45), (20,31), (32,20), (48,18),
         (65,20), (76,31), (81,45), (77,57), (66,67), (48,69.5))
CENTER = np.array((48,45))
GEOM_TOL = 1e-8


def split_originals(tris):
    parents = list(range(len(tris)))
    def root(i):
        while parents[i] != i:
            parents[i] = parents[parents[i]]
            i = parents[i]
        return i
    vertices = {}
    for i,t in enumerate(tris):
        for xyz in t[:,:3].round(6):
            key = tuple(xyz)
            parents[root(i)] = root(vertices.setdefault(key,i))
    groups = {}
    for i in range(len(tris)):
        groups.setdefault(root(i), []).append(i)
    groups = sorted(groups.values(),key=len)
    if tuple(map(len,groups)) != (176,744):
        raise ValueError("Unexpected submesh layout; refusing to silently extract wrong geometry")
    return tris[groups[0]], tris[groups[1]]


def wedge_edge(vertices, basis):
    # Inputs carry vertex attributes followed by their source-space projection.
    if not len(vertices):
        return vertices
    result = []
    last = vertices[-1]
    d0 = last[-2:] @ basis
    for v in vertices:
        d1 = v[-2:] @ basis
        if (d0 >= 0) != (d1 >= 0):
            result.append(last + (v-last)*(d0/(d0-d1)))
        if d1 >= 0:
            result.append(v)
        last,d0 = v,d1
    return result


def extract():
    data = SOURCE.read_bytes()
    magic,verts=struct.unpack_from('>4sI',data)
    if magic != b'ERH1' or verts < 3*INNER or len(data)!=8+32*verts:
        raise ValueError('Unexpected original halo')
    src=np.frombuffer(data,dtype='>f4',offset=8,count=INNER*24).astype(np.float64).reshape(INNER,3,8)
    crest,arc=split_originals(src)
    proj=(.5+.45*arc[:,:,:2]/np.max(np.abs(src[:,:,:2]),axis=(0,1)))*96-CENTER
    tris=np.concatenate((arc,proj),axis=-1)
    ang=np.unwrap(np.arctan2(*(np.asarray(STARS)-CENTER).T[::-1]))
    delta=np.diff(np.r_[ang,ang[0]+2*math.pi])
    if min(delta)<=0: raise ValueError('Marker indexing is not clockwise')
    result=list(crest)
    for i,a in enumerate(ang[:-1]): # the 12th, longer bottom finial is already in the crest
        lo=a-delta[(i-1)%12]*.32
        hi=a+delta[i]*.32
        left=np.array((-math.sin(lo),math.cos(lo)))
        right=np.array((math.sin(hi),-math.cos(hi)))
        for tri in tris:
            if max(tri[:,-2:] @ left)<0 or max(tri[:,-2:] @ right)<0:
                continue
            poly=wedge_edge(wedge_edge(tri,left),right)
            for j in range(1,len(poly)-1):
                piece=np.array((poly[0][:8],poly[j][:8],poly[j+1][:8]))
                if np.linalg.norm(np.cross(piece[1,:3]-piece[0,:3],piece[2,:3]-piece[0,:3]))<1e-13:
                    continue
                result.append(piece)
    return np.array(result,dtype='>f4')


if __name__=='__main__':
    marks=extract()
    OUT.write_bytes(struct.pack('>4sI',b'ERH1',3*len(marks))+marks.tobytes())
    print(f'{len(marks)} triangles; full original central crest and cut-out static marks')

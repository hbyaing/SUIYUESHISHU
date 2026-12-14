"""Tileable wind erosion and star atlas. No downloaded images or frame samples."""
from pathlib import Path
import math
import numpy as np
from PIL import Image

size=1024
dest=Path(__file__).resolve().parents[2]/'src/main/resources/assets/starcrown_ea/textures/effect'
rng=np.random.default_rng(170678)
def smoothnoise(w,h):
    # A padded seamless domain, resampled bicubically and cropped to the central tile.
    a=rng.random((h,w)).astype('f')
    return np.array(Image.fromarray(np.tile(a,(3,3))).resize((size*3,size*3), Image.Resampling.BICUBIC)
                    .crop((size,size,2*size,2*size)))
def fractal(w,h,octaves):
    r=sum(.55**i*smoothnoise(w<<i,h<<i) for i in range(octaves))
    return np.clip(.5+.18*(r-r.mean())/r.std(),0,1)
cloud=fractal(6,7,7)
brush=fractal(5,42,5)
granule=fractal(38,47,5)
stars=np.zeros((size,size))
for i in range(8900):
    x,y=rng.integers(size,size=2)
    strength=rng.uniform(.23,1.)**1.55
    radius=.34+.31*rng.random()+.56*(i<180)
    for v in range(-2,3):
        for u in range(-2,3):
            stars[(y+v)%size,(x+u)%size]+=strength*np.exp(-(u*u+v*v)/radius**2)
data=np.stack((cloud,brush,granule,np.minimum(stars,1)),axis=-1)
Image.fromarray(np.rint(data*255).astype('uint8')).save(dest/'ea_tempest.png',compress_level=7)
print('R cloud G shear B erosion A starfield', (dest/'ea_tempest.png').stat().st_size)

# Mirrors the line and cross profiles on the stock entity path for shader packs.
p,q=np.meshgrid((np.arange(512)+.5)/256-1,(np.arange(128)+.5)/64-1)
def profile(a,b,t):
    z=np.clip((t-a)/(b-a),0,1)
    return z*z*(3-2*z)
hot=1-profile(.05,.4,abs(q))
line=hot+.34*np.exp(-4.7*q*q)
star=np.maximum(np.exp(-abs(q)*(38+115*abs(p))-2.65*abs(p)),np.exp(-abs(p)*(63+115*abs(q))-4.8*abs(q)))
flare=(star*1.65+.68*np.exp(-6.2*np.hypot(p,q*.63)))*(1-profile(.76,1,np.maximum(abs(p),abs(q))))
pixels=np.concatenate((line,flare))
atlas=Image.new('RGBA',(512,256),'white')
atlas.putalpha(Image.fromarray(np.rint(np.clip(pixels,0,1)*255).astype('uint8')))
atlas.save(dest.parents[2]/'starcrowndoll/textures/weapon_pack/analysis_rays.png')

# Eight materials in the same order used on both rendering paths.
X=size
u,v=np.meshgrid((np.arange(X)+.5)/X,(np.arange(192)+.5)/96-1)
x=2*u-1
rows=[]
def sheet(alpha,r=1,g=1,b=1):
    ar=np.stack(np.broadcast_arrays(r,g,b,alpha),axis=-1)
    rows.append(np.rint(np.clip(ar,0,1)*255).astype(np.uint8))
def wave(x):return np.sin(math.tau*x)
def gauss(x):return np.exp(-x*x)
edge=abs(v)
sheet(gauss(v/.34)*.78+.33*gauss(v/.61))
sheet(1-profile(.10,.32,edge))
sheet(gauss(v/.63)*(1-profile(.72,.993,edge)))
idx=np.arange(192)[:,None]
c=cloud[idx,np.arange(X)[None,:]]
k=brush[idx+210,np.arange(X)[None,:]]
g=granule[idx+430,np.arange(X)[None,:]]
off=.17*wave(u)+.083*wave(3*u+.1)+.24*(c-.5)+.094*(g-.5)
f=v+off
z=np.abs(f+.21*(k-.5))
filament=gauss((f-.66+.09*g)/.035)+gauss((f+.49-.14*k)/.014)
stain=(1-profile(.36,.57,z+.28*(g-.44)))*(.83+.17*k)
rips=profile(.16,.86,k+.3*wave(u*2))*(1-profile(.011,.083,abs(f-.19-.13*k)))
al=(.89*stain*(1-.94*rips)+.48*filament)*profile(.985,.78,edge)
value=.36+.45*k+.16*g+.23*filament+.38*gauss((f+.3+.07*g)/.08)
sheet(al,value,value,value)
sheet((gauss(v/.12)*.84+gauss(v/.33)*.23)*profile(1,.12,abs(x)))
r=np.hypot(x,v)
axis=np.maximum(np.exp(-abs(v)*(46+143*abs(x))-2.47*abs(x)),np.exp(-abs(x)*(69+117*abs(v))-4*abs(v)))
sheet((axis*2.27+1.16*gauss(r/.115)+.33*gauss(r/.41))*profile(1,.78,np.maximum(abs(x),edge)))
a=gauss((f+.21*g)/.52)*(.41+.53*k+.29*g)*profile(.98,.72,edge)
sheet(a,.5+.53*k,.53+.52*k,.67+.47*k)
sheet(np.ones_like(v))
Image.fromarray(np.concatenate(rows)).save(dest/'ea_gale.png',compress_level=8)

"""Original, seamless spherical plasma texture for the Ea detonation. Only NumPy and Pillow."""
import math
import numpy as np
from pathlib import Path
from PIL import Image

out = Path(__file__).resolve().parents[2]/"src/main/resources/assets/starcrown_ea/textures/effect/ea_nova.png"
w,h = 1024,512
lon,lat=np.meshgrid((np.arange(w)+.5)*math.tau/w,(np.arange(h)+.5)*math.pi/h-math.pi/2)
rng=np.random.default_rng(3871462)
table=rng.random((64,64,64))


def ease(a,b,x):
    q=np.clip((x-a)/(b-a),0,1)
    return q*q*(3-2*q)


def mix(a,b,x):
    return np.asarray(a)+(np.asarray(b)-np.asarray(a))*x[...,None]


def noise(x,y,z,freq):
    xx,yy,zz=x*freq,y*freq,z*freq
    i,j,k=(np.floor(t).astype(np.int32) for t in (xx,yy,zz))
    a,b,c=(ease(0,1,t-base) for t,base in [(xx,i),(yy,j),(zz,k)])
    r=np.zeros_like(x)
    for dz in (0,1):
        for dy in (0,1):
            for dx in (0,1):
                r+=table[(k+dz)&63,(j+dy)&63,(i+dx)&63]*(a if dx else 1-a)*(b if dy else 1-b)*(c if dz else 1-c)
    return r


x,y,z=np.cos(lon)*np.cos(lat),np.sin(lat),np.sin(lon)*np.cos(lat)
# Sample a 3D field on a sphere so even its poles share one continuous flow.
warp=noise(x,y,z,4)+.26*noise(x,y,z,10)
a=lon+.76*y+.60*warp
p=np.cos(a)*np.cos(lat)
q=np.sin(a)*np.cos(lat)
cloud=sum(amp*noise(p,y,q,hz) for hz,amp in [(4,.41),(9,.29),(19,.17),(41,.079),(86,.037),(155,.014)])
ridge=abs(noise(p+.23*cloud,y-.21*cloud,q,7)-.5)
mask=np.clip(1.4*cloud-.28+.19*np.cos(4*y-3*warp)+.22*np.exp(-np.square(ridge/.047)),0,1)
color=mix((.075,.001,.036),(.88,.005,.044),ease(.05,.41,mask))
color=mix(color,(1,.28,.03),ease(.37,.65,mask))
color=mix(color,(1,.985,.72),ease(.62,.87,mask))
data=np.dstack((color,.52+.48*mask))
Image.fromarray(np.rint(data*255).astype('uint8')).save(out,compress_level=8)
print(out.name, out.stat().st_size)

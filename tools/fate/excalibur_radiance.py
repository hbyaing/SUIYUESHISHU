"""Generate original linear-light profiles for the Excalibur sweep, helix and glints."""
from pathlib import Path
import numpy as np
from PIL import Image
from scipy.ndimage import gaussian_filter

root=Path(__file__).resolve().parents[2]/'src/main/resources/assets/starcrowndoll/textures/effect'
rng=np.random.default_rng(776253)
s=1024
u,v=np.meshgrid((np.arange(s)+.5)/s,(np.arange(192)+.5)/96-1)
x=u*2-1
def g(x):return np.exp(-x*x)
def sm(a,b,x):
    q=np.clip((x-a)/(b-a),0,1)
    return q*q*(3-2*q)
def noise(y,x):
    n=gaussian_filter(rng.standard_normal(u.shape),(y,x),mode='wrap')
    return n/n.std()
def sin(t):return np.sin(2*np.pi*t)
out=[]
def add(a,r=1,g=1,b=1):
    a=a*(1-sm(.92,.995,abs(v)))
    rgba=np.stack(np.broadcast_arrays(r,g,b,a),axis=-1)
    out.append(np.rint(np.clip(rgba,0,1)*255).astype('uint8'))
# Soft line, bright hairline, soot-free radial glow and a two-axis diffraction star.
add(.84*g(v/.29)+.3*g(v/.62))
add(.95*g(v/.073)+.34*g(v/.24)+.095*g(v/.6))
r=np.hypot(x,v)
add((.65*g(r/.46)+.35*g(r/.19))*(1-sm(.77,1,r)))
add((2.1*g(r/.076)+.42*g(r/.29)+1.5*g(v*(18+abs(x)*75))*np.exp(-abs(x)*3.2)
    +1.3*g(x*(38+abs(v)*98))*np.exp(-abs(v)*4.4))*(1-sm(.75,.99,np.maximum(abs(x),abs(v)))))
# Torn silk. The horizontal coordinate is periodic, so speed and path length are independent.
a=noise(7,85);b=noise(1.1,42);c=noise(.58,10)
p=v+.08*sin(2*u)+.05*sin(4*u+.22)+.047*a
blade=.67*g((p-.14)/.32)+.28*g((p+.19)/.075)
edge=g((p-.34-.012*b)/.037)+g((p+.38)/.026)
body=blade*(.71+.16*b+.05*c)+edge*.55
add(body,1,.86+.17*b+.24*edge,.74+.2*b+.49*edge)
# Speed streak, floating leaf and a ragged plume.
add((.89*g(v/.082)+.25*g(v/.29))*(1-sm(.01,1,abs(x)))**.74)
p=v+.18*sin(u*.5)
w=np.maximum(.02,np.sin(u*np.pi)**1.2)
add((1-sm(.23*w,.58*w,abs(p)))*sm(0,.08,u)*sm(1,.95,u),1,.96+.09*b-.23*(p>.0),.78+.19*b-.3*(p>.0))
p=v+.08*a+.09*sin(u)
f=.49*g(p/.52)+.31*g(p/.26)+.18*g((p+.31)/.098)
add(f*sm(.07,.78,.55+.16*a+.24*b+.08*c),1,.97+.14*b,.76+.34*b)
# Narrow, periodic white core, with a deep cyan fringe and a honey-coloured sheath.
q=v+.018*a+.012*b
edge=g((abs(q)-.48)/.026)
glint=sm(-.37,1.84,b+.29*c)
add(.94*g(q/.24)+.31*g(q/.58)+.38*edge+.17*glint*g(q/.55),
    1,.97-.27*abs(q)+.26*edge,.99-.95*sm(.07,.51,abs(q))+.13*glint+.81*edge)
# Parallel auroral curtains. Two octaves of shear carry bright threads up the fringe.
flow=v+.16*sin(u)+.045*sin(3*u+.21)+.049*a
thread=(.7+.3*sin(16*flow-.47*sin(u))) * sm(-1.3,1.53,b+.15*c)
spine=g((flow+.22)/.022)+.83*g((flow-.35)/.028)
add((.17+.6*thread)*g(flow/.49)+.54*spine,1,.86+.24*spine+.19*thread,.45+.42*spine+.32*thread)
# A single long, curved, tapered lance for the outwards spray. Transparent at both ends.
life=sm(0,.13,u)*(1-sm(.78,1,u))
w=.015+.77*np.sin(np.pi*(u**.68))**1.05
q=(v+.12*sin(.5*u)-.08*a*w)/w
lip=g((q+.66)/.046)+.84*g((q-.58)/.087)
grain=sm(-1.6,1.64,b+.28*c+.19*a)
add((.72*g(q/.45)+lip*.65+.29*grain*g(q/.73))*life,1,.71+.32*grain+.39*lip,.16+.36*grain+.6*lip)
# Broken, densely folded fronts and a dim lit cloud for the impact's outer edge.
q=v+.086*a+.047*b
add((.77*g(q/.14)+.36*g((q+.32)/.51)+.59*g((q-.18)/.023))*(.79+.12*b+.12*c),
    1,.9+.15*b,.66+.23*b)
cloud=noise(8,21)+.41*noise(3,8)+.15*noise(1,3)
density=sm(-1.52,1.78,cloud)*g(r/.64)*(1-sm(.63,.98,r))
add(density,1,.91+.16*density,.72+.25*density)
# Slender diffraction rays for the moment of contact and a pointed flake.
add((g(r/.144)+.57*g(r/.33)+1.33*g(v*(20+abs(x)*82))*g(x/.52)+
     .96*g(x*(47+abs(v)*104))*g(v/.57))*(1-sm(.78,.98,r)))
w=.012+np.where(u<.35,u/.35,(1-u)/.65)*.86
add((1-sm(.61*w,.96*w,abs(v)))*sm(0,.18,u)*(1-sm(.82,1,u)),1,.97,.8-.53*(v>0))
# One-sided curtain for the three-dimensional pressure shell. Zero coverage on the polar axis.
q=v+.079*a+.02*b
add((.91*g((q-.73)/.035)+.62*g((q-.58)/.142)+.24*g(q/.52))*(.7+.24*grain),
    1,.92+.15*grain,.66+.37*grain)
assert len(out)==16
Image.fromarray(np.concatenate(out)).save(root/'excalibur_radiance.png',compress_level=8)

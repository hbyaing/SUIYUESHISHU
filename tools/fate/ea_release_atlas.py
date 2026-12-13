"""Bake Ea's eight original, alpha-cut brush materials. Python 3, NumPy, Pillow.
U repeats by world distance for strips; V always stays within one 256-pixel row.
No input bitmaps, extracted textures or third-party game data are required.
"""
from pathlib import Path
import numpy as np
from PIL import Image

OUT = Path(__file__).resolve().parents[2] / "src/main/resources/assets/starcrown_ea/textures/effect/ea_release.png"
W, H = 1024, 256
u, y = np.meshgrid((np.arange(W)+.5)/W, (np.arange(H)+.5)*2/H-1)
x = 2*u-1
tau = np.pi*2
rows = []


def sat(t):
    return np.clip(t, 0, 1)


def smooth(lo, hi, x):
    t = sat((x-lo)/(hi-lo))
    return t*t*(3-2*t)


def mix(a, b, t):
    a, b = np.asarray(a), np.asarray(b)
    return a + (b-a)*t[..., None]


def glow(d, width):
    return np.exp(-np.square(d/width))


def noise(xx, yy, nx, ny, seed):
    # Continuous, periodic value noise. Fine octaves stretch with the flow.
    grid = np.random.default_rng(seed).uniform(-1, 1, (ny, nx))
    a, b = xx*nx, yy*ny
    i, j = np.floor(a).astype(int), np.floor(b).astype(int)
    tx, ty = smooth(0,1,a-i), smooth(0,1,b-j)
    h0 = grid[j % ny,i % nx]*(1-tx) + grid[j % ny,(i+1) % nx]*tx
    h1 = grid[(j+1) % ny,i % nx]*(1-tx) + grid[(j+1) % ny,(i+1) % nx]*tx
    return h0*(1-ty)+h1*ty


def add(rgb, a):
    alpha = sat(a)*smooth(.998,.87,abs(y))
    rgba = np.dstack((np.broadcast_to(rgb, (*y.shape,3)),alpha))
    rows.append(np.uint8(np.rint(sat(rgba)*255)))


swirl = .095*np.sin(tau*u+.43) + .044*np.sin(3*tau*u-.21)
flow = y + swirl + .055*noise(u,y,6,3,16)
n = noise(u,flow,7,6,124)*.54 + noise(u,flow,13,17,12)*.3 + noise(u,flow,23,54,88)*.16

# 0: molten threads, with an irregular white incision and small, separated rivulets.
f = flow + n*.12
d = abs(f)
heat = sat(1-d*1.47+n*.58)
c = mix((.48,.002,.06),(1,.045,.018),smooth(.08,.39,heat))
c = mix(c,(1,.57,.075),smooth(.4,.76,heat))
c = mix(c,(1,1,.87),smooth(.73,.90,heat))
vein = glow(d-.44-.09*n,.018)*smooth(-.35,.16,n)
add(mix(c,(1,.87,.54),vein),.94*smooth(.08,.40,heat)+.32*glow(d,.65)+vein)

# 1 and 2: rough edged tapered brush strokes. Leave clear air between the strokes.
for index in range(2):
    cold = index==1
    z = flow + .15*np.sin(u*tau*2 + index) + n*.15
    spine = z + .095*noise(u,z,7,8,19+index)
    t = noise(u,spine,6,14,17+index)*.47 + noise(u,spine,16,52,45+index)*.26 + n*.37
    distance = abs(spine) + .38*t
    paint = smooth(.49,.38,distance) * smooth(.51,.26,t)
    edge = glow(spine+.29+.09*t,.035+.015*np.sin(tau*u*2))*smooth(-.48,.09,n)
    vein = glow(spine-.55+.07*t,.012)*smooth(-.55,.24,t)
    hot = sat(.53-.67*spine-.96*t)
    color = mix((.032,.004,.069) if cold else (.068,.001,.024),
                (.35,.039,.84) if cold else (.96,.006,.055), smooth(.09,.69,hot))
    color = mix(color,(.94,.28,1) if cold else (1,.26,.085),smooth(.65,1,hot))
    color = mix(color,(1,.9,.94) if cold else (1,.91,.58),sat(edge+vein))
    add(color, paint*.90+glow(spine,.52)*.13+vein*.81+edge)

# 3: tapered by the strip geometry, so adjacent lightning segments join seamlessly.
add(mix((1,.015,.035),(1,.93,.81),glow(y,.154)),glow(y,.126)+.6*glow(y,.31)+.28*glow(y,.59))

# 4: narrow, fast ejected sparks. Warm core fading to a hairline tip.
p = ((x-.22)/.77)**2+(y/(.15+.106*x))**2
a = glow(y,.22)*smooth(-1,.39,x)*smooth(1,.58,x)
add(mix((1,.05,.006),(1,.98,.64),np.exp(-p*1.05)),a*1.54+.38*glow(y,.56)*smooth(1,.12,abs(x)))

# 5: local star flash. Transparent outside the four cusps. No screen-space overlay.
r = np.hypot(x,y)
rays = glow(y,.011+.034*glow(x,.13))*smooth(1,0,abs(x)) + glow(x,.007+.021*glow(y,.14))*smooth(.84,0,abs(y))
disk = glow(r,.065) + .62*glow(r,.125) + .33*glow(r,.34)
flares = .15*glow(r-.255,.014)*smooth(.04,.29,abs(x))
add(mix((1,.04,.009),(1,1,.81),sat(glow(r,.136)+rays)),sat(disk+flares+rays*1.48))

# 6: a faceted, charred sliver with a single incandescent cut.
z = y+.11-.15*x
cut = np.maximum.reduce([z-.39*(1-x), -z-.86*(1-x), z-.84*(x+.84), -z-1.85*(x+.82)])
edge = 1-smooth(.017,.043,-cut)
color = mix((.022,.003,.052),(.235,.006,.06),smooth(.0,.042,z+.21*x))
add(mix(color,(1,.29,.042),edge*smooth(-.38,.34,z)),smooth(.016,-.004,cut))

# 7: feathered smoke and the warm diffuse underskirt of each wave.
add(mix((.095,.005,.053),(.77,.01,.03),glow(f,.414)),glow(f,.58)*(.66+.45*n))

out = Image.fromarray(np.concatenate(rows,axis=0))
assert out.size==(1024,2048) and len(rows)==8
out.save(OUT, compress_level=9)
print(OUT.name, OUT.stat().st_size)

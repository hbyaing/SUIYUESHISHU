"""Original dark-gold instrument case for the Eternal Return tooltip. Artwork only, no text.
Run with Python 3 + Pillow. All coordinates use the same 512px atlas space as the UI renderer.
"""
from pathlib import Path
from PIL import Image, ImageDraw
import math, random

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "src/main/resources/assets/starcrowndoll/textures/gui/eternal_return/frame.png"
W, H = 512, 576
im = Image.new("RGBA", (W, H), (0, 0, 0, 0))
rng = random.Random(33550336)
pix = im.load()
# Four-corner ink wash across the FULL reading surface. Indigo at the crown dissolves
# through plum into the lower ember glow; the luminance stays low enough for status colours.
crown_left, crown_right = (40, 23, 57), (17, 34, 61)
foot_left, foot_right = (48, 21, 42), (65, 35, 25)
def smooth(t):
    return t*t*(3-2*t)
def between(a,b,t):
    return (1-t)*a+t*b
for y in range(512):
    for x in range(512):
        u, v = x / 511, y / 511
        cloud = math.exp(-(((u-.87)/.24)**2 + ((v-.27)/.23)**2))*.74
        fire = math.exp(-(((u-.87)/.25)**2 + ((v-.86)/.20)**2))*.5
        tex = (.58*math.sin(x*.026+y*.018)+.28*math.sin(x*.081-y*.044) + rng.uniform(-.7,.7))
        top_u, down = smooth(u), smooth(v)
        light = (5*cloud + 6*fire, 2*cloud + 2*fire, 6*cloud)
        rgb = tuple(round(between(between(a,b,top_u), between(c,d,top_u),down)+e+tex)
                    for a,b,c,d,e in zip(crown_left,crown_right,foot_left,foot_right,light))
        pix[x,y] = (*rgb,255)
d = ImageDraw.Draw(im)
def stroke(pts, col, w):
    d.line(pts,fill=col,width=w,joint="curve")
def star(x,y,r,bright):
    # Hand-cut jewel: four facets, not a font glyph.
    points=[(x,y-r),(x+r*.28,y-r*.24),(x+r*.78,y),(x+r*.28,y+r*.24),(x,y+r),(x-r*.28,y+r*.24),(x-r*.78,y),(x-r*.28,y-r*.24)]
    palette=("#fff0a8","#d98b46","#bc713c","#f9c177") if bright else ("#9b7449","#765030","#694d37","#a67d50")
    for a,b,c in [(0,1,2),(2,3,4),(4,5,6),(6,7,0)]:
        d.polygon([(x,y),points[a],points[b],points[c]],fill=palette[a//2])
def gold(pts,w=2):
    stroke(pts,"#593a33",w+2);stroke(pts,"#bb8b55",w)
# Static dust is deterministic: no per-frame particles or UI layout invalidations.
for n in range(115):
    x,y=rng.randrange(26,486),rng.randrange(20,493)
    edge=abs((x-256)/256)
    if edge<.56 and rng.random()<.88:continue
    c=rng.choice(["#3d3341","#2e2937","#453439","#614747","#554140"])
    d.point((x,y),fill=c)
    if n%16==0: stroke([(x-1,y+1),(x+1,y-1)],c,1)
for x,y,r in [(484,103,5),(32,407,3),(462,372,2)]:
    star(x,y,r,False)
# Two thin rails. Texture features in the 48x48 corners keep their proportions in game.
for inset,col,w in [(1,"#3b2929",3),(3,"#815b43",2),(5,"#c79a65",2),(7,"#5b413a",1),(11,"#735340",2)]:
    d.rectangle((inset,inset,511-inset,511-inset),outline=col,width=w)
for flipx,flipy in [(0,0),(1,0),(0,1),(1,1)]:
    def trans(pts):return [(511-x if flipx else x,511-y if flipy else y) for x,y in pts]
    gold(trans([(3,48),(3,29),(10,24),(17,20),(21,12),(24,4),(49,4)]),2)
    gold(trans([(10,41),(10,30),(16,27),(24,24),(27,16),(32,10),(42,10)]),2)
    stroke(trans([(4,42),(4,29),(14,23),(20,17),(22,12)]),"#e4b97c",1)
    stroke(trans([(8,16),(15,9),(20,9)]),"#c09259",1)
# Decor strip below the backdrop. Drawn separately so its center medallions never stretch.
# Opaque dark jewel plaques mask the rails exactly where they meet the metal.
d.polygon([(8,536),(20,528),(31,527),(48,514),(65,527),(76,528),(88,536),(76,543),(65,544),(48,557),(31,544),(20,543)],fill="#201c28")
for side in [-1,1]:
    def spec(pts):return [(48+side*x,536+y) for x,y in pts]
    gold(spec([(39,0),(26,-2),(14,-8),(9,-8)]),2)
    gold(spec([(39,0),(26,2),(14,8),(9,8)]),2)
star(48,536,17,True)
OUT.parent.mkdir(parents=True,exist_ok=True)
im.save(OUT,optimize=True)

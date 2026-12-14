"""Render the three-character title. Pass a YujiBoku-Regular.ttf path (SIL OFL 1.1).
https://github.com/google/fonts/tree/main/ofl/yujiboku
Only the flattened title artwork goes in the mod. No installed CJK font is needed at runtime.
"""
from pathlib import Path
from PIL import Image,ImageDraw,ImageFont
import numpy as np
from scipy.ndimage import gaussian_filter,map_coordinates,distance_transform_edt
import sys

font=ImageFont.truetype(sys.argv[1],610)
rng=np.random.default_rng(20261214)
width,height=2048,512
dest=Path(__file__).resolve().parents[2]/'src/main/resources/assets/starcrowndoll/textures/effect'
dest.mkdir(exist_ok=True,parents=True)
mask=Image.new('L',(width,height))
for glyph,x,y,size,tilt in zip("乖離劍",[400,1024,1648],[256,254,254],[443,430,450],[-1.8,.8,-1.5]):
    tmp=Image.new('L',(876,876))
    ImageDraw.Draw(tmp).text((438,438),glyph,fill=255,font=font,anchor='mm')
    tmp=tmp.crop(tmp.getbbox())
    tmp=tmp.resize((round(size*tmp.width/tmp.height),size),Image.Resampling.LANCZOS)
    tmp=tmp.rotate(tilt,resample=Image.Resampling.BICUBIC,expand=True)
    mask.paste(tmp,(x-tmp.width//2,y-tmp.height//2))
m=np.array(mask,dtype='f')/255.
def noise(y,x):
    a=gaussian_filter(rng.standard_normal(m.shape).astype('f'),(y,x))
    return a/a.std()
y,x=np.indices(m.shape,dtype='f')
dy=noise(1,5)*.75+noise(4,12)*.58
dx=noise(4,1)*.91+noise(14,4)*.81
m=map_coordinates(m,[y+dy,x+dx],order=1,mode="constant")
d=distance_transform_edt(m>.45)
fibres=np.maximum(0,noise(12,.6)*.42+noise(2,3)*.38+.26*noise(10,13))
ink=m*(1-np.clip((fibres-.19)*np.exp(-.174*d),0,.89))
ink*=np.clip(.993+.018*noise(1,2)+.03*noise(12,22),.79,1)
# A sparse spray of dry-brush pinpoints next to the longer strokes.
pin=Image.new('L',mask.size)
brush=ImageDraw.Draw(pin)
for _ in range(460):
    px=int(rng.uniform(125,1905));py=int(rng.uniform(19,height-17))
    if m[py,px]<.3:continue
    z=min(6,.7+rng.exponential(1.12));d=rng.normal(0,33)
    bx=px+rng.normal(0,18)-.14*d;by=py+d
    if not 12<by<height-14:continue
    brush.ellipse((bx-z*.79,by-z,bx+z*.79,by+z),int(rng.uniform(82,250)))
art=Image.fromarray(np.maximum(np.rint(ink*255).astype('uint8'),np.asarray(pin)))
out=Image.new("RGBA",art.size,"white")
out.putalpha(art)
out.save(dest/'ea_inscription.png',optimize=True)

#!/usr/bin/env python3
"""Bake shader-pack-only alpha silhouettes and colour atlases; no game-time shader dependency.

The four storm tiles, portal liquid and simple aura use the same parameters as their native
GLSL counterparts. Treasury's existing liquid_noise red/green channels carry its original
noise and CC0 water sample; the new atlas reads that source rather than adding artwork.
Run from any directory with Pillow and NumPy. Does not change the no-pack assets.
"""
from pathlib import Path
import math
import numpy as np
from PIL import Image, ImageFilter

ROOT = Path(__file__).resolve().parents[2]
TEX = ROOT / "src/main/resources/assets/starcrowndoll/textures"
OUT = TEX / "weapon_pack"
TAU = math.tau

def sat(x):
    return np.clip(x, 0, 1)

def smooth(a, b, x):
    t = sat((x - a) / (b - a))
    return t * t * (3 - 2 * t)

def lerp(a, b, t):
    a, b = np.asarray(a), np.asarray(b)
    return a + (b - a) * t[..., None]

def rgba(rgb, a):
    if np.ndim(rgb) == 1:
        rgb = np.broadcast_to(rgb, (*a.shape, 3))
    return Image.fromarray(np.uint8(np.rint(sat(np.dstack((rgb, a))) * 255)), "RGBA")

def coords(n):
    x = (np.arange(n) + .5) * 2 / n - 1
    return np.meshgrid(x, x[::-1])

def save(image, name):
    image.save(OUT / (name + ".png"), optimize=True)

def runes():
    ref = Image.open(TEX / "fate/ea_lame_glow.png").convert("RGB").getchannel("R")
    for i, width in enumerate((1, 3, 5, 7)):
        mask = smooth(.08, .84, np.asarray(ref.filter(ImageFilter.MaxFilter(width))) / 255)
        tone = min(i / 3, 1)
        rgb = lerp((.65, .008, .027), (1, .006 + .012 * tone, .007 + .098 * tone), mask)
        save(rgba(rgb, mask), f"rune_{i}")

def storm():
    n=256
    x,y=coords(n)
    u,v=(x+1)/2,(y+1)/2
    a=np.abs(y)
    atlas=Image.new("RGBA",(2*n,2*n))
    grain=(np.sin(65*u + 9*v + 2*np.sin(22*v))*np.sin(51*v + 12*u) + 1)/2
    offset=.100*np.sin(u*7.0)+.044*np.sin(u*17.0)+.075*(grain-.5)
    y2=v+offset
    main=smooth(.08,.23,y2)*(1-smooth(.61,.79,y2))
    rim=smooth(.72,.79,y2)*(1-smooth(.82,.89,y2))
    thread=smooth(.025,.048,y2)*(1-smooth(.061,.085,y2))
    slit=smooth(.38,.65,grain)*(1-smooth(.016,.1,np.abs(y2-.40-.12*np.sin(u*9))))
    paint=sat(main*(1-slit*.89)+rim*.86+thread*.66)
    lit=sat(.3+.34*grain+rim*.41)
    atlas.paste(rgba(lerp((.75,.73,.78),(1,1,1),lit), paint*(.71+.18*grain)*smooth(0,.09,u)*(1-smooth(.83,1,u))), (0,0))
    strand=1-smooth(.1,.60,a)
    atlas.paste(rgba(lerp((.96,.08,.32),(1,.56,.73),strand), (1-smooth(.36,1,a))*smooth(0,.13,u)*(1-smooth(.83,1,u))), (n,0))
    core=1-smooth(.06,.29,a)
    atlas.paste(rgba(lerp((1,.075,.24),(1,.91,.94),core), 1-smooth(.24,1,a)), (0,n))
    dx,dy=np.abs(x),a
    halo=np.exp(-6.5*np.hypot(dx*1.48,dy*.81))
    horizontal=np.exp(-dy*(23+63*dx)-2.24*dx)
    vertical=np.exp(-dx*(53+57*dy)-3.8*dy)
    light=np.maximum(horizontal,vertical)
    core=np.exp(-16*np.hypot(dx*1.7,dy))
    atlas.paste(rgba(lerp((.98,.025,.24),(1,.93,.97),smooth(.24,.83,light+core*.28)),
                     sat(light*1.6+halo*.94)*(1-smooth(.78,1,np.maximum(dx,dy)))), (n,n))
    save(atlas,"storm")

def treasury():
    n=128
    x,y=coords(n)
    x,y=x*1.26,y*1.26
    r,angle=np.hypot(x,y),np.arctan2(y,x)
    preview=Image.open(TEX / "treasury/liquid_noise.png").convert("RGB").crop((0,0,256,256))
    noise=np.asarray(preview.resize((n,n),Image.Resampling.BICUBIC)) / 255 - .5
    atlas=Image.new("RGBA",(4*n,4*n))
    for chain in (False,True):
        for i in range(8):
            time=i/8
            density=2.45 if chain else 3.48
            cycles=r*(density+.13*r)-time+.042*np.sin(time*TAU+angle)
            ridge=(cycles+.5)%1-.5
            rocking=.46*np.sin(1.7+2*angle+5.7*r+time*TAU)
            light=smooth(-.67,.90,-np.sin(angle)+rocking+noise[:,:,1]*.32)
            light=np.maximum(light,.77*smooth(.35,.91,np.cos(angle+2.7*r-.48)))
            spec=np.exp(-np.square(ridge/(.045+.12*light)))*(.28+.72*light)
            folds=.5+.5*np.cos(TAU*cycles)
            shoulder=folds*(.56+.44*folds)*(.47+.53*light)
            glint=.57*np.exp(-np.square((r-.978)/.035))*(.62+.38*light)
            reflection=sat(spec+.66*glint+.48*np.exp(-np.square(r/.18)))
            color=lerp((1,.54,.055),(1,.84,.32),.50+.2*light+.20*noise[:,:,0])
            color=lerp(color,(1,.92,.30),sat(.25+.64*shoulder+.49*glint))
            color=lerp(color,(1,.986,.81),reflection)
            inner=1-smooth(.97,1.015,r)
            mist=(1-inner)*np.exp(-np.maximum(r-1,0)*18)
            opacity=sat(.52+.12*light+.09*noise[:,:,0]-.23*(1-folds)+.30*shoulder)
            opacity=opacity+(1-opacity)*reflection
            if chain:
                opacity*=.35+.65*smooth(.06,.34,r)
            alpha=(inner*opacity+.31*mist)*(1-smooth(1.10,1.23,r))
            atlas.paste(rgba(color,alpha),(n*(i%4),n*(i//4+(2 if chain else 0))))
    save(atlas,"treasury_liquid")

def fate():
    x,y=coords(256)
    r=np.hypot(x,y); q=np.arctan2(y,x)
    depth=np.sqrt(np.maximum(0,1-r*r/.74))
    clouds=.45+.16*np.sin(9*x-6*y+6*depth)+.14*np.sin(19*y+11*depth+2*np.sin(x*5))+.06*np.cos(28*x-15*y)
    shell=np.exp(-np.square((r-.84)/.015))
    rim=np.exp(-np.square((r-.84)/.084))
    interior=(1-smooth(.72,.85,r))
    liquid=smooth(.27,.74,clouds+.52*(1.0-r))
    flare=np.exp(-np.abs(y)*60-np.abs(x)*1.65)
    color=lerp((.97,.53,.19),(1,.88,.32),liquid)
    color=lerp(color,(1,.987,.67),smooth(.33,.95,depth+clouds*.36))
    color=lerp(color,(1,.77,.36),rim*.55)+shell[...,None]*np.array([.15,.16,.13])+flare[...,None]*.37
    halo=np.exp(-np.maximum(r-.84,0)*19)*.52
    save(rgba(color,sat(interior+rim*.85+halo+flare*.90)*(1-smooth(.92,1,np.maximum(np.abs(x),np.abs(y))))),"fate_aperture")
    core=np.exp(-np.square(r/.16))
    pink=np.exp(-np.square(r/.49))
    split=(.68+.32*np.sin(11*q+4*r))*np.exp(-np.square((r-.44)/.18))
    color=lerp((.97,.005,.056),(1,.92,.70),sat(core+.08*split))
    save(rgba(color,sat(core+.47*pink+.37*split)*(1-smooth(.76,.99,r))),"fate_orb")

if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    runes()
    storm()
    treasury()
    fate()

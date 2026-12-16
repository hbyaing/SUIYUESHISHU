"""Original gilded skill emblems and meter for the Excalibur overlay. Run with Pillow and NumPy."""
from pathlib import Path
from math import sin,cos,pi
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageColor

DEST=Path(__file__).resolve().parents[2]/'src/main/resources/assets/starcrowndoll/textures/gui/excalibur_hud.png'
A=Image.new('RGBA',(1024,512))
ink='#071020'
gold='#f4cc79'
ivory='#fff5c6'
white='#fffff3'
def cut(x,y,w,h,r):
    return [(x+r,y),(x+w-r,y),(x+w,y+r),(x+w,y+h-r),(x+w-r,y+h),(x+r,y+h),(x,y+h-r),(x,y+r)]
def gem(d,x,y,w,h,c):
    d.polygon([(x-w,y),(x,y-h),(x+w,y),(x,y+h)],c)
def flare(d,x,y,w,h,c):
    d.polygon([(x-w,y),(x-w*.21,y-h*.17),(x,y-h),(x+w*.21,y-h*.17),(x+w,y),(x+w*.21,y+h*.17),(x,y+h),(x-w*.21,y+h*.17)],c)
def grad(img,pts,colors,horizontal=False):
    mask=Image.new('L',img.size)
    ImageDraw.Draw(mask).polygon(pts,255)
    box=mask.getbbox()
    x0,y0,x1,y1=box
    lay=Image.new('RGBA',(x1-x0,y1-y0))
    n=lay.width if horizontal else lay.height
    arr=np.array([ImageColor.getcolor(k,'RGBA') for k in colors])
    vals=np.array([np.interp(np.linspace(0,len(arr)-1,n),np.arange(len(arr)),c) for c in arr.T],dtype=np.uint8).T
    fill=Image.fromarray(vals.reshape(1,n,4) if horizontal else vals.reshape(n,1,4)).resize(lay.size)
    img.paste(fill,(x0,y0),mask.crop(box))
def icon(num,top,bottom,accent):
    im=Image.new('RGBA',(128,128))
    d=ImageDraw.Draw(im)
    d.polygon(cut(1,1,125,125,18),ink)
    grad(im,cut(4,4,119,119,16),[ivory,'#ddad5c','#815522','#f7ce77','#a7692d',ivory])
    d.polygon(cut(8,8,111,111,14),'#152039')
    grad(im,cut(11,11,105,105,13),[top,bottom,top])
    # Thin inset metalwork, a radial burst and four corner studs.
    for i in range(18):
        a=2*pi*i/18+.034
        r=50 if i%2 else 42
        d.polygon([(64+14*cos(a),62+14*sin(a)),(64+r*cos(a-.045),62+r*sin(a-.045)),(64+r*cos(a+.045),62+r*sin(a+.045))],bottom)
    d.ellipse((18,18,109,109),outline=bottom,width=2)
    for x,y in ((17,17),(17,110),(110,17),(110,110)):
        gem(d,x,y,7,7,'#704524')
        gem(d,x,y,5,5,ivory)
    symbol=Image.new('RGBA',im.size)
    sh=ImageDraw.Draw(symbol)
    def shape(seq,c=white):
        sh.polygon(seq,c)
    def rotate(pts,theta):
        return [(64+x*cos(theta)-y*sin(theta),64+x*sin(theta)+y*cos(theta)) for x,y in pts]
    if num==0:
        # Three nested, tapering blades wrap an empty eye.
        for i in range(3):
            a=i*2*pi/3+.17
            outside=[];inside=[]
            for t in np.linspace(0,1,48):
                r=9+37*t
                phi=a+2.45*t
                b=8.7*sin(pi*t)**.72
                outside.append(((r+b)*cos(phi),(r+b)*sin(phi)))
                inside.append(((r-b)*cos(phi),(r-b)*sin(phi)))
            shape(rotate(outside+inside[::-1],0))
            shape(rotate([(x*1.09,y*1.09) for x,y in outside]+outside[::-1],0),accent)
        flare(sh,64,64,11,11,ivory)
    if num==1:
        # Winged thrust with separated primary feathers.
        shape([(21,96),(62,54),(38,49),(106,26),(80,91),(74,67)],white)
        shape([(21,96),(85,47),(74,67)],accent)
        shape([(22,53),(53,58),(43,68)],ivory)
        shape([(19,68),(39,71),(32,79)],white)
        shape([(48,96),(66,78),(70,87)],white)
        flare(sh,35,32,12,15,ivory)
    if num==2:
        for i in range(8):
            a=pi*i/4
            shape(rotate([(-4,-22),(0,-46),(4,-22)],a),gold)
        shape([(64,17),(75,35),(71,78),(56,78),(53,35)])
        shape([(64,18),(64,78),(56,78),(53,35)],'#bceaff')
        shape([(28,67),(56,74),(64,67),(72,74),(100,67),(95,81),(72,84),(69,105),(59,105),(56,84),(33,81)],ivory)
        gem(sh,64,79,7,8,'#1d6bb6')
        flare(sh,81,43,15,18,white)
    if num==3:
        for theta in (-.75,.75):
            shape(rotate([(0,-53),(9,-34),(6,16),(22,18),(20,26),(5,24),(5,41),(-5,41),(-5,24),(-20,26),(-22,18),(-6,16),(-9,-34)],theta))
            shape(rotate([(0,-47),(0,16),(-6,16),(-9,-33)],theta),accent)
        flare(sh,64,61,16,22,ivory)
    if num==4:
        shape([(26,36),(47,40),(64,24),(81,40),(102,36),(98,70),(86,89),(64,105),(42,89),(30,70)],ivory)
        shape([(35,45),(50,48),(64,36),(78,48),(93,45),(89,69),(80,82),(64,94),(48,82),(39,69)],top)
        flare(sh,64,63,25,29,white)
        gem(sh,64,63,6,10,gold)
    edge=symbol.getchannel('A').filter(ImageFilter.MaxFilter(7))
    im.paste(ink,(0,0,128,128),edge.point(lambda p:p*.61))
    im.alpha_composite(symbol)
    A.alpha_composite(im,(num*128,0))

def panel(w,h,tab):
    im=Image.new('RGBA',(w,h))
    d=ImageDraw.Draw(im)
    d.polygon(cut(2,5,w-5,h-9,28),'#06111bed')
    grad(im,cut(5,8,w-11,h-15,25),['#825527','#fff2ae','#ae7f46','#efd083','#916138','#fff1aa','#81542f'],True)
    grad(im,cut(9,12,w-19,h-23,22),['#15334af8','#09172af7','#0c1a31fa','#18303eed'])
    d.line((40,18,w-45,18),'#3e5864',1)
    d.line((40,h-17,w-45,h-17),'#51636d',1)
    for x,s in ((8,1),(w-9,-1)):
        d.polygon([(x,h//2-17),(x+15*s,h//2),(x,h//2+17)],gold)
        d.line([(x+27*s,12),(x+46*s,25),(x+106*s,25)],'#d6ac62',2)
        d.line([(x+27*s,h-12),(x+46*s,h-24),(x+106*s,h-24)],'#d6ac62',2)
        gem(d,x+22*s,h//2,5,10,ivory)
    if tab:
        d.line([(152,30),(152,h-30)],'#7b775f',2)
        gem(d,152,h//2,5,10,gold)
    return im
def bar(row,cols):
    im=Image.new('RGBA',(608,40))
    d=ImageDraw.Draw(im)
    if row==0:
        grad(im,[(0,20),(15,4),(592,4),(607,20),(592,35),(15,35)],['#d4b470','#674422','#e9c679'])
        d.polygon([(4,20),(17,8),(590,8),(603,20),(590,31),(17,31)],ink)
    pts=[(8,20),(20,11),(587,11),(599,20),(587,28),(20,28)]
    grad(im,pts,cols)
    for x in range(26,576,22):
        if row==0:d.line((x,26,x+7,14),'#274356',2)
        else:d.polygon([(x,26),(x+10,13),(x+19,13)],cols[1])
    A.alpha_composite(im,(0,288+row*40))
def main():
    for i,colors in enumerate([
        ('#053657','#1796af','#8affff'),('#0a366e','#357ae3','#8cecff'),
        ('#6c260c','#cc7017','#fef1a1'),('#610f2a','#d82c4f','#ffb35e'),('#2b185d','#7253bb','#d4bdff')]):
        icon(i,*colors)
    A.alpha_composite(panel(800,160,True),(0,128))
    A.alpha_composite(panel(640,96,False),(0,412))
    bar(0,['#071522','#18344e','#071522'])
    bar(1,['#f0ffff','#89ffff','#36ceea','#096191'])
    bar(2,['#fffdec','#fff6ad','#ffc352','#bc5c09'])
    for i in range(3):
        d=ImageDraw.Draw(A)
        x=650+i*64
        gem(d,x,320,22,28,ink)
        gem(d,x,320,19,24,ivory if i else '#a78f6c')
        gem(d,x,320,14,18,'#071b31')
        gem(d,x,320,9,13,['#3c526a','#7dfcff','#ffcb49'][i])
        if i:flare(d,x,320,10,16,white)
    # Number plaques, key cap, and a moving star at the filled end of the meter.
    d=ImageDraw.Draw(A)
    for x,y,w,h in ((648,18,152,97),(660,420,192,60)):
        grad(A,cut(x,y,w-1,h-1,13),['#f1d082','#81613c','#eaba69'])
        grad(A,cut(x+3,y+3,w-7,h-7,11),['#24425d','#071529','#0b1c2b'])
    gem(d,885,320,5,28,ivory)
    flare(d,885,320,36,20,white)
    # Cooldown uses the same silhouette and a dark, desaturated enamel inlay.
    # The lit scanline and the two smaller status badges have no text backing.
    for i in range(3):
        x=i*128
        data=np.array(A.crop((x,0,x+128,128)))
        rgb=data[:,:,:3].astype('f')
        data[:,:,:3]=rgb*.115+rgb.mean(axis=2,keepdims=True)*[.21,.26,.34]+[2,5,12]
        A.paste(Image.fromarray(data),(x,128))
        yy,xx=np.indices((25,128))
        arr=np.zeros((25,128,4),dtype=np.uint8)
        edge=np.exp(-((yy-12)/6.3)**2)
        core=np.exp(-((yy-12)/1.8)**2)
        tint=np.array([(72,202,255),(102,185,255),(255,169,45)][i])
        arr[:,:,:3]=np.minimum(255,tint+core[:,:,None]*211)
        arr[:,:,3]=np.clip((.6*edge+.83*core)*np.clip((62-abs(xx-63.5))/8,0,1),0,1)*255
        A.paste(Image.fromarray(arr),(x,256))
    DEST.parent.mkdir(parents=True,exist_ok=True)
    A.save(DEST,optimize=True)
if __name__=='__main__':main()

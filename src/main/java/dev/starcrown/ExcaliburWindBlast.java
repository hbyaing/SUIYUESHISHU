package dev.starcrown;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import static dev.starcrown.ExcaliburWindMesh.*;

/** A moving, hollow pressure front clipped to the same segment as the server's wind strike. */
final class ExcaliburWindBlast {
    private record Contact(Vec3 p, double when, int tint, boolean wet) {}
    private final List<Contact> ground=new ArrayList<>(12);
    private final Vec3 from, end, dir, u, v, normal;
    private final double distance, travel, sizeFactor;
    private final int salt;
    private final boolean surface;
    private static final Vec3 UP=new Vec3(0,1,0);

    ExcaliburWindBlast(ExcaliburEffects.Effect e, ClientLevel level) {
        from=e.start();end=e.end();salt=e.owner()*101;
        Vec3 path=end.subtract(from);
        distance=path.length();
        surface=e.hitFace()!=null;
        normal=surface?Vec3.atLowerCornerOf(e.hitFace().getNormal()):Vec3.ZERO;
        dir=distance>.001?path.scale(1/distance):surface?normal.reverse():UP;
        u=perpendicular(dir);v=dir.cross(u);
        travel=ExcaliburWindStrike.duration(distance);
        sizeFactor=ExcaliburWindStrike.scale(e.strength());
        var entity=level.getEntity(e.owner());
        if(entity==null || distance<.25 || Math.abs(dir.y)>.82)return;
        // Sample once per event. Only actual ground or water under the passing wave can shed spray.
        int n=Math.min(12,(int)Math.ceil(distance/1.65));
        for(int i=0;i<n;i++){
            double s=(i+.21+.43*seed(salt+355+i))/n;
            Vec3 point=from.lerp(end,s);
            if(!level.hasChunkAt(BlockPos.containing(point)))continue;
            var hit=level.clip(new ClipContext(point,point.add(0,-2.28,0),ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.ANY,entity));
            if(hit.getType()!=HitResult.Type.BLOCK || hit.getDirection()!=Direction.UP)continue;
            var pos=hit.getBlockPos();
            boolean water=level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER);
            if(!water && !level.getFluidState(pos).isEmpty())continue;
            int rgb=level.getBlockState(pos).getMapColor(level,pos).col;
            int tint=water?ICE:rgb==0?0xcac3b0:((rgb & 0xfefefe)>>1)+0x787875;
            ground.add(new Contact(hit.getLocation(),s*travel,tint,water));
        }
    }

    private Vec3 outside(Vec3 p){
        if(!surface)return p;
        double d=p.subtract(end).dot(normal);
        return d<.032?p.add(normal.scale(.032-d)):p;
    }
    private Vec3 onPath(double along, double angle, double r) {
        return outside(from.add(dir.scale(Math.min(along,distance))).add(radial(u,v,angle).scale(r)));
    }

    // A close wall can fill the entire view. Attenuate only its flash and
    // scattered light, leaving the travelling front and wall silhouette intact.
    private double impactLight(ExcaliburWindMesh m){
        return .105+.895*ease((m.eye.distanceTo(end)-2.3)/6.45);
    }

    void draw(ExcaliburWindMesh m,double age){
        if(age<0 || age>=24)return;
        double t=sat(age/travel), after=age-travel, head=distance*t;
        double lead=ease(age/1.25), bloom=ease((age-1.8)/2.8)*(1-ease((after-.5)/5.0));
        double scale=Math.min(1,.24+distance*.23)*sizeFactor;
        double gain=lead*(1-ease((after-1.35)/8.5));
        double spill=surface?impactLight(m):1;
        double radius=(.30+scale*(.58*ease(head/2.7)+.93*ease(head/7)))*(1+.24*ease(after/4));
        if(distance>.04 && gain>.001){
            // A short warm centre is visible through the open eye for just the thrust.
            double flash=(1-ease((age-1.55)/3.4))*lead*(.56+.44*spill);
            if(flash>.001){
                var glow=m.strip(FLUX,0xff9e0e);var core=m.strip(BRUSH,0xfffba4);
                var across=m.f.side(from.lerp(end,.34),dir);
                for(int j=0;j<=12;j++){
                    double f=j/12.; Vec3 p=from.add(dir.scale(Math.min(head,3.1)*f));
                    glow.push(p,across.scale((.28+.31*f)*scale),f,flash);
                    core.push(p,across.scale((.13+.13*f)*scale),f,flash);
                }
            }
            // Separate births and different travel speeds leave a tunnel after the
            // leading lip has hit. Its open spaces stay aligned with the real path.
            int layers=Math.min(7,1+(int)Math.ceil(distance/3.5));
            for(int i=0;i<layers;i++){
                double newborn=age-i*.93, life=ease(newborn/1.63)*(1-ease((newborn-5.4)/6.55));
                if(life<.001)continue;
                double pos=Math.min(distance,head*(1.-i*.087)*sat(newborn/Math.max(.01,age)));
                double outer=(.42+scale*(.73+.36*bloom+.3*seed(i+83)))*ease(newborn/2.05);
                double size=i==0?radius:outer*(.84+.23*ease(pos/6.));
                double a=age*.33+i*1.451+.36*Math.sin(.68*age-i);
                double light=life*gain*(i==0?1:i%2==1?.89:.66);
                if(i>0 && pos<.3)continue;
                for(int blade=0;blade<2;blade++){
                    double at=a+blade*Math.PI;
                    double span=(i==0?3.44:3.14)+.65*seed(i+17*blade);
                    double z0=pos-size*(i==0?.59:.32);
                    double width=i==0?.74:(i%2==1?.43:.32);
                    roll(m,z0,at,span,size,width,light,bloom*(i%2==0?1:.59),i+blade);
                }
            }
            // Long translucent lanes connect the breaking wave fronts. Do not draw
            // a solid tube: the reticle and target remain in negative space.
            double wake=ease((age-1.75)/2.5)*gain*(.38+.62*spill);
            for(int j=0;j<8 && wake>.002;j++){
                double phase=j*2.39996+.29*age, k=seed(j+salt+11);
                var veil=m.strip(SAIL,0x478e92);var thread=m.strip(FLUX,j%3==1?0xe1fffb:0x82d9d5);
                for(int i=0;i<=28;i++){
                    double s=i/28.,z=(.05+.95*s)*head,a=phase+(s-.5)*(4.17+k*3.1);
                    double r=radius*(.56+.44*s+.21*k+.07*Math.sin(6*s+age*.39+j));
                    double l=wave(s)*wake*(.35+.31*k);
                    Vec3 p=onPath(z,a,r),d=radial(u,v,a+1.14).scale(radius*(.15+.09*k));
                    veil.push(p,d.scale(1.85),s,l*.7);
                    thread.push(p,d.scale(.64),s,l);
                }
            }
            for(int i=0;i<90;i++){
                double delay=seed(salt+i*13)*travel*.91;
                double k=(age-delay)/(3.4+seed(i+7)*6.5);if(k<=0 || k>=1)continue;
                double a=2.39996*i+1.1*k;
                double z=Math.min(head,(delay/travel)*distance+k*(1.25+seed(i+15)*5));
                Vec3 side=radial(u,v,a);
                Vec3 p=onPath(z,a,radius*(.67+.49*seed(i)+.60*k));
                double opacity=wave(k)*gain;
                Vec3 d=dir.scale(.12+.69*seed(i+22)).add(side.scale(.094));
                m.fleck(p,d,.026+.065*seed(i+31),i%3==0?0xa8f0e8:0xf6fffd,opacity);
                if(i%4==0)m.cloud(AURA,p,.58,.38,a,0x66a9aa,opacity*.44);
            }
            // The pale sea-green pulse overtakes the brief golden core, strongest just off-axis.
            if(bloom>.001)for(int j=0;j<5;j++){
                double a=age*.24+j*TAU/5;
                Vec3 p=onPath(head*.78,a,radius*.88);
                m.cloud(AURA,p,radius*1.43,radius*1.27,a,0x69c5bf,.30*bloom*spill);
            }
        }
        if(after>=0){
            if(surface)burst(m,after);
            else if(after<11)echo(m,end,dir,after/11,1.95*sizeFactor,false,salt+34);
            impact(m,after,scale);
        }
        dust(m,age);
    }

    // One curved vane. Its inner and outer rails have different pitch, so the
    // crest turns edge-on and opens again as the view travels around it.
    private void roll(ExcaliburWindMesh m,double z0,double start,double span,double r,
                      double width,double gain,double heat,int index){
        var back=m.strip(SAIL,0x457f86);
        var sheet=m.strip(CREST,(int)(125+42*heat)<<16 | (int)(206+28*heat)<<8 | (int)(201+26*heat));
        var brush=m.strip(FLUX,index%3==0?0xf3fffe:0xcafffa);
        var rim=m.strip(THREAD,0xf1fffd);
        for(int j=0;j<=27;j++){
            double s=j/27.,w=Math.sqrt(wave(s)),a=start+s*span;
            double x=z0+r*(.81*(s-.48)+.17*Math.sin(a*2.03+index));
            double radius=r*(.83+.23*s+.086*Math.cos(a*2+.4*index));
            double size=width*w*(1.21-.55*s);
            double z=Math.max(.035,x);
            Vec3 inner=onPath(Math.max(0,x-r*size*.67),a-.28*w,radius*(1-size*.75));
            Vec3 outer=onPath(Math.max(0,x+r*size*.46),a+.16*w,radius*(1+size*.48));
            Vec3 p=inner.lerp(outer,.73),cross=outer.subtract(inner);
            Vec3 halo=onPath(Math.max(0,z-r*.48*w),a-.063*w,radius*1.21);
            double alpha=gain*ease((x+.73*r)/(.9*r+.001));
            back.edge(halo,inner,s,alpha*.61);
            sheet.edge(inner,outer,s,alpha*(.73+.11*heat));
            brush.push(p,cross.scale(.61),s,alpha*(.15+.40*heat));
            rim.push(outer,cross.scale(.109),s,alpha*(.22+.62*heat));
        }
    }

    private void impact(ExcaliburWindMesh m,double dt,double scale){
        if(dt>=13)return;
        double k=dt/13, fade=1-ease((k-.19)/.81);
        Vec3 centre=surface?end.add(normal.scale(.13)):end;
        Vec3 n=surface?normal:dir.reverse(),x=perpendicular(n),y=n.cross(x);
        double radius=scale*(.64+2.89*(1-(1-k)*(1-k)*(1-k)));
        for(int j=0;j<4;j++){
            var sweep=m.strip(CREST,j%2==0?0x80d2ca:0xb6f4ef);var seam=m.strip(FLUX,0xeefffd);
            for(int i=0;i<=22;i++){
                double s=i/22.,w=wave(s),a=j*TAU/4+2.44*s+k*3.46;
                Vec3 p=centre.add(radial(x,y,a).scale(radius*(.82+.23*s))).add(n.scale(.24+.75*w*k*scale));
                Vec3 across=radial(x,y,a).scale(radius*(.31-.17*k)*w);
                sweep.push(p,across,s,fade*.75);seam.push(p.add(across.scale(.49)),across.scale(.71),s,fade*(.53+.47*impactLight(m)));
            }
        }
        double flash=(1-ease(dt/6.75))*impactLight(m);
        m.cloud(AURA,centre,scale*4.42,scale*4.12,0,0x65bfbc,flash);
        m.cloud(AURA,centre,scale*2.33,scale*2.18,0,0xd4fffb,flash);
        m.cloud(DASH,centre,scale*4.75,scale*.59,.11,WHITE,flash*.88);
    }


    // Short, intersecting wakes separate to the left and right. The trails only occupy
    // water cells touched by the cast, and the small jets follow independent parabolas.
    private void water(ExcaliburWindMesh m, Contact c, int id, double dt) {
        double k=dt/12, fade=wave(k);
        if(k<=0 || k>=1)return;
        Vec3 forward=new Vec3(dir.x,0,dir.z).normalize();
        for(int sign=-1;sign<=1;sign+=2){
            double offset=seed(id+45+sign);
            double spread=.21+sizeFactor*(1.12+.61*offset)*(1-(1-k)*(1-k));
            var surface=m.strip(WISP,ICE);
            var foam=m.strip(BRUSH,FOAM);
            for(int h=0;h<=10;h++){
                double s=h*.1;
                double z=(s-.5)*(1.48+.74*offset);
                double floor=.026+.062*wave(s)*fade;
                Vec3 p=c.p.add(u.scale(sign*(spread+.18*Math.sin(Math.PI*s)-.24*z)))
                        .add(forward.scale(z)).add(0,floor,0);
                Vec3 w=u.scale(.16*wave(s));
                surface.push(p,w.scale(1.74),s,fade*.54);
                foam.push(p,w,s,fade*.97);
            }
        }
        for(int i=0;i<17;i++){
            int j=id*73+i;
            double t=(dt-seed(j+42)*1.34)/(4.3+5.7*seed(j+27));
            if(t<=0 || t>=1)continue;
            double target=(i%2==0?1:-1)*(.58+1.86*seed(j+12));
            double top=.11+1.11*Math.pow(seed(j+13),2);
            Vec3 lateral=u.scale(target);
            Vec3 p=c.p.add(forward.scale((seed(j+90)-.5)*1.5+t*.73)).add(lateral.scale(.21+.79*t))
                    .add(0,.022+4*top*t*(1-t),0);
            Vec3 d=lateral.scale(.041).add(0,.18*top*(1-2*t),0);
            double a=wave(t)*(.55+.43*seed(j+5));
            m.fleck(p,d,.024+.016*seed(j+19),FOAM,a);
            if(i%3==0)m.cloud(FLAKE,p,.062,.046,6*t+j,WHITE,a);
            if(i%5==0)m.cloud(PUFF,p,.36,.19,t+j,ICE,a*.34);
        }
    }

    private void dust(ExcaliburWindMesh m,double age){
        int index=0;
        for(var c:ground){
            double dt=age-c.when;
            index++;
            if(dt<=0 || dt>=12)continue;
            if(c.wet){water(m,c,index+salt,dt);continue;}
            for(int i=0;i<10;i++){
                int j=19*index+i+salt;
                double k=(dt-.82*seed(j+27))/(6.3+4.7*seed(j));
                if(k<=0 || k>=1)continue;
                double side=(i%2==0?1:-1);
                double spread=(.52+1.52*seed(j+4))*(1-(1-k)*(1-k));
                double rise=(.12+.57*seed(j+65))*4*k*(1-k);
                double z=k*1.12+(seed(j+11)-.5)*1.53;
                Vec3 p=outside(c.p.add(u.scale(side*(.29+spread))).add(dir.x*z,rise+.048,dir.z*z));
                double a=wave(k);
                if(i<4)m.cloud(PUFF,p,.39+k*.76,.13+k*.32,k*side*2+j,c.tint,.41*a);
                else if(i!=7 && i!=8) {
                    double spin=k*(side*4.5+j%3)+j;
                    double height=(.38+1.07*seed(j+357))*4*k*(1-k)*sizeFactor;
                    Vec3 shard=outside(p.add(0,height,0));
                    double size=(.033+.099*seed(j+61))*sizeFactor*(1-.44*k);
                    Vec3 right=m.f.right.scale(Math.cos(spin)).add(m.f.up.scale(Math.sin(spin)));
                    Vec3 top=m.f.up.scale(Math.cos(spin)).subtract(m.f.right.scale(Math.sin(spin)));
                    m.patch(CHIP,shard,right.scale(size),top.scale(size*(.48+.38*seed(j+71))),(c.tint & 0xfefefe)>>1,.99*Math.sqrt(a));
                    if(i%2==0)m.fleck(shard.add(top.scale(.49*size)),right.scale(size),.025,0xd9fffa,a);
                }
            }
            // Short branching glints skim the sampled floor. No mark in water or air.
            double flash=wave(dt/8);
            if(dt<8)for(int sign=-1;sign<=1;sign+=2){
                var crack=m.strip(FLUX,0x80ded6);var rim=m.strip(THREAD,0xedfffc);
                for(int j=0;j<=7;j++){
                    double f=j/7.,z=(f-.43)*1.93;
                    double spread=(.38+f*1.03+.37*seed(index*27+j))*sizeFactor;
                    Vec3 p=outside(c.p.add(u.scale(sign*spread)).add(dir.x*z,.029,dir.z*z));
                    crack.push(p,u.scale(.117),f,flash*.82);
                    rim.push(p,u.scale(.041),f,flash);
                }
            }
        }
    }

    private void burst(ExcaliburWindMesh m,double dt){
        if(dt>=13)return;
        double k=dt/13, size=sizeFactor*Math.min(1.0,.36+distance*.24);
        Vec3 center=end.add(normal.scale(.085));
        echo(m,center,normal,k,2.73*size,true,salt);
        if(dt<7 && distance>3)echo(m,center.add(normal.scale(.28)),normal,dt/7,2.15*size,true,salt+25);
        Vec3 right=perpendicular(normal),vertical=normal.cross(right);
        double flash=(1-ease(dt/4.0))*impactLight(m);
        if(flash>.002){
            m.cloud(HAZE,center,2.2*size,1.7*size,0,ICE,.61*flash);
            m.cloud(DASH,center,3.95*size,.32*size,.08,WHITE,.76*flash);
            for(int i=0;i<14;i++){
                Vec3 tangent=radial(right,vertical,i*2.39996);
                double reach=(.93+1.05*seed(salt+i)+1.3*(1-flash))*size;
                Vec3 tip=center.add(tangent.scale(reach)).add(normal.scale(.38));
                m.fleck(tip.lerp(center,.44),tip.subtract(center).scale(-.5),.18*size,WHITE,flash);
            }
        }
        // A wall splash is resolved in its tangent plane. Spray and rims peel back into free space.
        for(int j=0;j<65;j++){
            double t=(dt-seed(j+salt+37)*1.6)/(6.35+5.05*seed(j+42));
            if(t<=0 || t>=1)continue;
            double a=j*2.39996+.54*t, speed=seed(j+15);
            Vec3 radial=radial(right,vertical,a);
            double r=size*(.18+(1.42+2.5*speed)*(1-(1-t)*(1-t)));
            Vec3 pos=center.add(radial.scale(r)).add(normal.scale(size*(.12+t*t*(.35+1.55*seed(j+81)))));
            double opacity=Math.sqrt(wave(t))*(.43+.57*impactLight(m));
            Vec3 d=radial.scale((.22+.52*speed)*(1-t)).add(normal.scale(t*.135));
            m.fleck(pos,d,.053*size,j%4==0?CYAN:WHITE,opacity);
            if(j%3==0)m.cloud(PUFF,pos,(.42+.83*t)*size,(.24+.48*t)*size,a,0xbcebe7,.44*opacity);
        }
    }

    /** The smaller echo also marks melee contact and deflection while the veil is active. */
    static void echo(ExcaliburWindMesh m, Vec3 point, Vec3 direction, double t, double size, boolean wall, int salt){
        if(t<0 || t>=1)return;
        Vec3 u=perpendicular(direction),v=direction.cross(u);
        double k=1-(1-t)*(1-t),a=1-ease((t-.15)/.85);
        for(int j=0;j<(wall?9:5);j++){
            double ph=j*2.39996+seed(j+salt)*.69+t*(j%2==0?1.7:-1.3);
            double r=size*(.15+k*(.67+.42*seed(j+salt+14)));
            var veil=m.strip(SAIL,j%2==0?ICE:FOAM);
            var edge=m.strip(BRUSH,WHITE);
            for(int i=0;i<=14;i++){
                double s=i/14.,w=wave(s),theta=ph+s*(1.35+.94*seed(j+20));
                Vec3 radial=radial(u,v,theta);
                Vec3 p=point.add(radial.scale(r*(.83+.19*w+.19*s)))
                        .add(direction.scale(size*(wall?.03+.36*t*t*s:.67*k+.12*w)));
                Vec3 h=radial.scale((.12-.07*t)*size*w);
                veil.push(p,h.scale(1.63),s,a*.71*w);
                edge.push(p,h,s,a*w);
            }
        }
    }
}

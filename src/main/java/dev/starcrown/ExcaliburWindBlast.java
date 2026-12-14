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

    void draw(ExcaliburWindMesh m,double age){
        if(age<0 || age>=24)return;
        double t=sat(age/travel);
        double after=age-travel, fade=1-ease(after/(surface?3.7:7.4));
        double head=distance*t;
        double r=(.32+(1.52*sizeFactor-.18)*ease(head/5.2)+.18*t)*(1+.43*ease(after/5));
        if(fade>.001 && distance>.025){
            // Successive lips are offset along the path. From the side they read as
            // backwards curling bowls, from the cast axis as broken rings around a clear eye.
            double scale=fade*(.46+.54*ease(age/1.5));
            // A flared sheet rolls outwards from the pressure core. It follows the path
            // in 3D so the front reads as a bow in profile, without obscuring the centre.
            for(int arc=0;arc<4;arc++){
                double phase=arc*TAU/4+.155*age;
                var face=m.strip(SAIL,FOAM);
                var knife=m.strip(THREAD,WHITE);
                var drain=m.strip(WISP,DEEP);
                for(int j=0;j<=22;j++){
                    double s=j/22.,theta=phase+1.85*s;
                    double w=Math.sqrt(wave(s));
                    double roll=.04*Math.sin(3*theta-age*.35);
                    Vec3 core=onPath(Math.max(0,head-.02*r),theta,r*(.48+roll));
                    Vec3 peak=onPath(Math.max(0,head-r*(.32+.29*(1-w))),theta,r*(1.04+roll));
                    Vec3 curl=onPath(Math.max(0,head-r*(1.28+.23*w)),theta+.15,r*(1.21+.1*w+roll));
                    double density=scale*ease(head/1.45)*w;
                    face.edge(peak,core,s,density*.85);
                    knife.push(peak,radial(u,v,theta).add(dir).scale(.115*r*w),s,.94*density);
                    drain.edge(curl,peak,s,density*.68);
                }
            }
            for(int layer=0;layer<2;layer++){
                double delay=(layer==0?.36:1.48)*r;
                if(head<=delay)continue;
                double waveR=r*(layer==0?1.08:.93);
                for(int j=0;j<3;j++){
                    int id=layer*11+j;
                    double a=j*TAU/3+layer*1.71+age*(layer==1?-.25:.21);
                    double span=2.38+.5*seed(id+salt+74);
                    var shell=m.strip(SAIL,layer==0?FOAM:CYAN);
                    var rim=m.strip(BRUSH,WHITE);
                    var curl=m.strip(THREAD,layer==0?WHITE:ICE);
                    for(int i=0;i<=18;i++){
                        double s=i/18.,w=wave(s),theta=a+span*s;
                        double fold=w*w, rr=waveR*(.86+.16*fold+.08*Math.sin(2*theta+age*.39));
                        double z=head-delay-r*(.025+(.78+.23*layer)*(1-fold)+.1*s);
                        if(z<0)z=0;
                        double envelope=Math.sqrt(w)*scale*(layer==0?.85:.62)*ease(head*.9);
                        Vec3 lip=onPath(z,theta,rr);
                        Vec3 low=onPath(Math.max(0,z-r*(.41+.31*s)*w),theta-.28*w,rr*(1-.31*w));
                        Vec3 high=onPath(Math.max(0,z-r*.26*w),theta+.12*w,rr*(1+.14*w));
                        Vec3 half=radial(u,v,theta).subtract(dir.scale(.69)).scale(r*w*.15);
                        shell.edge(high,low,s,envelope*.85);
                        rim.push(lip,half,s,envelope);
                        curl.push(low,half.scale(.36),s,envelope*.88);
                    }
                }
            }
            // Long outer sheets are drawn from tail to head. Each has its own pitch and trail length.
            for(int j=0;j<10;j++){
                double k=seed(j+salt+32),span=Math.min(head,(5+8*k)*(1-.73*ease(after/4.3)));
                double ph=j*2.39996+age*.18;
                var veil=m.strip(j%2==0?WISP:SAIL,j%3==0?CYAN:ICE);
                var line=m.strip(j%3==0?BRUSH:THREAD,j%2==0?WHITE:FOAM);
                for(int i=0;i<=17;i++){
                    double s=i/17.,w=wave(s);
                    double angle=ph+(s-1)*(2.45+1.14*k);
                    double radius=r*(.28+.7*s+.26*k+.092*Math.cos(7*s+age*.41+j));
                    Vec3 p=onPath(Math.max(0,head-(1-s)*span-r*(.17+.62*k)),angle,radius);
                    Vec3 other=onPath(Math.max(0,head-(1-s)*span-r*(.28+.68*k)),angle-.53*w,radius*(1-.16*w));
                    Vec3 edge=m.f.side(p,dir).scale(r*w*(.048+.079*k));
                    double strength=scale*w*(.52+.43*k)*ease(head/1.6);
                    veil.edge(p.add(edge),other.subtract(edge),s,strength*.70);
                    line.push(p,edge,s,strength);
                }
            }
            // Open streamers torn off the front are independent of the ribbon tessellation.
            for(int i=0;i<96;i++){
                double delay=seed(salt+i*13)*travel*.95;
                double k=(age-delay)/(2.7+seed(i+7)*5.3);
                if(k<=0 || k>=1)continue;
                double a=2.39996*i+.82*k;
                double z=Math.min(head,(delay/travel)*distance+k*(.7+seed(i+15)*5));
                Vec3 side=radial(u,v,a);
                Vec3 p=onPath(z,a,r*(.68+.53*seed(i)+.88*k));
                double opacity=wave(k)*fade;
                Vec3 d=dir.scale(.07+.44*seed(i+22)).add(side.scale(.084));
                m.fleck(p,d,.025+.047*seed(i+31),i%3==0?ICE:WHITE,opacity);
                if(i%3==0)m.cloud(PUFF,p,.54,.34,a,FOAM,opacity*.41);
            }
        }
        if(age<7)echo(m,from,dir,age/7,.78,false,salt);
        if(after>=0){
            if(surface)burst(m,after);
            else if(after<9)echo(m,end,dir,after/9,1.72,false,salt+34);
        }
        dust(m,age);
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
                if(i<4)m.cloud(PUFF,p,.41+k*.87,.2+k*.41,k*side*2+j,c.tint,.49*a);
                else {
                    Vec3 vel=u.scale(side*.086).add(0,.135*(1-2*k),0);
                    m.fleck(p,vel,.042,c.tint,.92*a);
                }
            }
        }
    }

    private void burst(ExcaliburWindMesh m,double dt){
        if(dt>=13)return;
        double k=dt/13, size=sizeFactor*Math.min(1.0,.36+distance*.24);
        Vec3 center=end.add(normal.scale(.085));
        echo(m,center,normal,k,3.55*size,true,salt);
        if(dt<7)echo(m,center.add(normal.scale(.28)),normal,dt/7,2.15*size,true,salt+25);
        Vec3 right=perpendicular(normal),vertical=normal.cross(right);
        double flash=1-ease(dt/4.0);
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
            double opacity=Math.sqrt(wave(t));
            Vec3 d=radial.scale((.22+.52*speed)*(1-t)).add(normal.scale(t*.135));
            m.fleck(pos,d,.053*size,j%4==0?CYAN:WHITE,opacity);
            if(j%3==0)m.cloud(PUFF,pos,(.42+.83*t)*size,(.24+.48*t)*size,a,FOAM,.51*opacity);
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

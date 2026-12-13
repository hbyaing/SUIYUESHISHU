package dev.eavfx;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.phys.Vec3;

import static dev.eavfx.EaBeam.*;

/**
 * Ea's broken pressure front. Geometry depends only on the packet, interpolated release
 * age and view. No particles in the level, no history buffer and no client collision ray.
 */
final class EaRelease {
    private static final double TAU=2*Math.PI;
    private static final int WHITE=0xffffff;
    private final PoseStack pose;
    private final Vec3 origin, axis, side, up, across, right, vertical;
    private final Brush ink, light;
    private final boolean pack;
    private final double t, seed, length, alpha, opening, flash, after, contraction, near;
    private final double closest, lateral, eyeDistance, eyeLine;

    EaRelease(PoseStack pose, Vec3 origin, Vec3 axis, Vec3 side, Vec3 up, EaFrame frame,
              boolean pack, Brush ink, Brush light) {
        this.pose=pose;
        // The fully extended hand and blade reach about 0.55 blocks beyond the server's
        // protected near plane. Shorten only the visible path so the far end stays exact.
        double tip=Math.min(.55,frame.length()*.15);
        this.origin=origin.add(axis.scale(tip));
        this.axis=axis;
        this.side=side;
        this.up=up;
        this.ink=ink;
        this.light=light;
        this.pack=pack;
        t=frame.blastAge();
        seed=(frame.seed()&0xffff)*TAU/65536;
        length=frame.length()-tip;
        opening=.33+.67*smooth(0,6,t);
        flash=1-smooth(1,11,t);
        after=smooth(143,181,t);
        contraction=1-.66*smooth(174,190,t);
        closest=-this.origin.dot(axis);
        lateral=this.origin.add(axis.scale(closest)).length();
        eyeDistance=this.origin.length();
        near=1-smooth(1.8,5.5,eyeDistance);
        eyeLine=(1-smooth(.3,2.9,lateral))*smooth(-8,-1,closest);
        // Only thin the view along the outgoing stream when the terminal sphere ignites.
        double clear=smooth(EaServer.DETONATION_TICK-1,EaServer.DETONATION_TICK+3,t);
        alpha=frame.fade()*(1-.88*clear*eyeLine);
        Vec3 perpendicular=axis.cross(origin);
        across=perpendicular.lengthSqr()<1.e-6 ? side : perpendicular.normalize();
        var camera=WeaponPackGeometry.inverseView(pose.last());
        right=WeaponPackGeometry.direction(camera,1,0,0).normalize();
        vertical=WeaponPackGeometry.direction(camera,0,1,0).normalize();
    }

    void draw() {
        // Only refine the neighbourhood of the camera, including for an observer halfway
        // along the path. Keep a continuous, cheap distant spine on both sides.
        double dist=origin.add(axis.scale(clamp(closest,0,length))).length();
        beam();
        if(dist<145){
            for(int i=0;i<6;i++) wind(i);
            fragments();
            lightning();
            waves();
        }
        if(eyeDistance<118) ignition();
    }

    private static double clamp(double v,double a,double b) { return Math.max(a,Math.min(b,v)); }
    private static double smooth(double a,double b,double t) {
        double x=clamp((t-a)/(b-a),0,1);
        return x*x*(3-2*x);
    }
    private Vec3 radial(double angle) {
        return side.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
    }
    private Vec3 at(double z) { return origin.add(axis.scale(z)); }

    /** Distance to the actual camera, not the player's head; moving through a strip is safe. */
    private double visible(Vec3 p) {
        return alpha*smooth(.52,2.45,p.lengthSqr())*(1-smooth(90*90,144*144,p.lengthSqr()));
    }

    private double radius(double z) {
        double open=.045+.955*(1-Math.exp(-z*.255));
        double ripple=1+.084*Math.sin(z*1.32-t*.59)+.15*Math.sin(z*.49-t*.21);
        double tip=.035+.965*smooth(0,10,length-z);
        return EaServer.BEAM_RADIUS*opening*contraction*open*ripple*tip;
    }

    private double pressure(double z) {
        double ripple=1+.084*Math.sin(z*1.32-t*.59)+.15*Math.sin(z*.49-t*.21);
        return EaSpiral.windRadius(z+.55,t,length+.55)*contraction*ripple*(1-.15*near);
    }

    // A regular grid in world units, independent of FPS and of the moving far end.
    private double step(double z) {
        double d=Math.abs(z-closest);
        return d<26 ? .40 : d<57 ? .8 : d<96 ? 1.6 : 2.4;
    }

    private void beam() {
        double start=clamp(Math.floor(closest-144),0,length);
        double end=clamp(Math.ceil(closest+144),0,length);
        for(int i=0;i<3;i++){
            double z=0;
            boolean first=true;
            while(true) {
                double r=radius(z), a=seed+z*.48-t*.31;
                double base=alpha*(1-.46*eyeLine);
                Vec3 p=at(z).add(radial(a).scale(.082*r));
                Vec3 w;
                double u,opacity;
                int tile;
                Brush dst;
                if(i==0){
                    // Soft dark-red envelope behind the hot cuts, broken by the rotating lobes.
                    w=across.scale(r*(1.10+.14*Math.sin(a*.62)));
                    u=z*.055-t*.032;
                    opacity=base*(.83+.13*Math.cos(a));
                    tile=HAZE; dst=ink;
                }else if(i==1){
                    w=across.scale(r*(.47+.08*Math.cos(a)));
                    u=z*.085-t*.062;
                    opacity=base*.99;
                    tile=FIRE; dst=ink;
                }else{
                    w=across.scale(.76*r);
                    u=z*.074-t*.053;
                    opacity=base*(.43+.31*flash)*(1-.70*after);
                    tile=EDGE; dst=light;
                }
                opacity*=smooth(.25,2.25,p.lengthSqr())*smooth(0,2.5,length-z);
                if(first)dst.start(p,w,u,WHITE,opacity);
                else dst.to(tile,p,w,u,WHITE,opacity);
                if(z>=length)break;
                first=false;
                if(z<start)z=start;
                else if(z<end)z=Math.min(end,z+step(z)*2);
                else z=length;
            }
        }
    }

    /** Six asymmetric swathes, in three counter-rotating pairs. Width lies on a
     * tilted radial plane, so looking into the stream reveals the negative space. */
    private void wind(int i) {
        int pair=i/2;
        double sign=pair==1?-1:1;
        double phase=seed+i*2.39996-t*sign*(.181+.033*pair);
        double z0=Math.max(0,Math.floor(closest-144)), end=Math.min(length,Math.ceil(closest+144));
        double u0=i*.376+seed*.31-t*(.039+.004*i);
        double pitch=.31+.063*pair+.042*(i%2);
        double dr=EaServer.BEAM_RADIUS*(.37+.229*pair)*pitch;
        double uvRate=Math.sqrt(1+dr*dr)*(.048+.003*i);
        double z=z0;
        boolean first=true;
        while(z<=end) {
            double angle=phase+sign*pitch*z+.29*Math.sin(z*.71-t*.28+i);
            double lobe=Math.sin(phase*.88+z*(.59+i*.028)-t*.15);
            double r=pressure(z);
            double orbit=r*(.37+.229*pair+.094*lobe+.051*Math.cos(z*1.2-t*.3+i));
            double thickness=r*(.47-.063*pair)*(.76+.25*lobe);
            double veil=.36+.64*smooth(-.95,.52,lobe);
            double tail=(i==3 ? .35+.55*after : i==5 ? .14+.74*after : 1);
            Vec3 p=at(z).add(radial(angle).scale(orbit));
            Vec3 w=radial(angle+sign*(.61+.35*Math.sin(z*.6-t*.29))).scale(thickness);
            w=w.add(axis.scale(thickness*.36));
            double opacity=visible(p)*tail*veil*(1-.24*eyeLine)*smooth(0,1.6,z)*smooth(0,3,length-z);
            // Reference helix arclength in the fully opened frame. View-dependent LOD
            // must not change UV phase as the camera travels through the cast.
            double u=u0+z*uvRate;
            int material=i==3 || i==5 ? RIFT : WIND;
            if(first) ink.start(p,w,u,WHITE,opacity);
            else ink.to(material,p,w,u,WHITE,opacity);
            if(i<3){
                Vec3 edge=p.subtract(w.scale(.36+.22*Math.sin(angle*2)));
                Vec3 strand=w.scale(.31);
                double brightness=opacity*(.76-.55*after)*(.61+.39*lobe);
                if(first)light.start(edge,strand,u,WHITE,brightness);
                else light.to(FIRE,edge,strand,u,WHITE,brightness);
            }
            if(z>=end)break;
            first=false;
            z=Math.min(end,z+step(z));
        }
    }

    /** Crossing flash at the cast origin and two tightening, incomplete shock spirals. */
    private void ignition() {
        double pulse=.9+.1*Math.sin(t*.59), spark=(1.23+2.84*flash)*(.94+.06*pulse);
        double size=spark*(1-.66*near)*contraction;
        double power=visible(origin)*(1-.36*near)*(1-.53*after);
        light.quad(STAR,origin,right.scale(size*1.65),vertical.scale(size),WHITE,power);
        light.quad(STAR,origin,right.scale(size*3),vertical.scale(size*.29),0xff7444,power*(.33+.6*flash));
        for(int arm=0;arm<3;arm++){
            double angle=seed+arm*TAU/3-t*.29;
            for(int j=0;j<=30;j++){
                double f=j/30., a=angle+f*3.85;
                double span=opening*contraction*(.56+.12*arm+.39*flash);
                double r=span*(.22+f*1.78);
                Vec3 normal=radial(a);
                Vec3 p=at(.06+f*f*1.59).add(normal.scale(r));
                Vec3 w=normal.scale(span*.52*Math.sin(f*Math.PI));
                double opacity=visible(p)*Math.sin(Math.PI*f)*(.88-.32*near);
                double u=arm*.334+f*.52-t*.017;
                if(j==0) ink.start(p,w,u,WHITE,0);
                else ink.to(WIND,p,w,u,WHITE,opacity);
            }
        }
    }

    /** Launch pressure front, travelling crests and a final uncoiling wake. */
    private void waves() {
        if(t<19) crest(.34+t*.23, .52+8.75*(1-Math.pow(1-t/19,2)), (1-t/19)*1.12, 2.7);
        if(t>=168) {
            double f=(t-168)/22;
            crest(1+f*9,1.2+f*7.3,Math.sin(Math.PI*f)*.93,-.4);
        }
        if(length<12)return;
        double spacing=32.0;
        int cycle=(int)Math.floor(t/24);
        for(int n=cycle;n>=0;n--){
            double z=(t-24*n)*spacing/24;
            if(z>length || z>closest+108)break;
            if(z<closest-108 || z<1)continue;
            double strength=(1-smooth(38,106,z))*smooth(1,5,z);
            double r=pressure(z)*(1.03+.22*Math.sin(n*5.71)+.08*Math.sin(t*.4));
            if(strength>.005) crest(z,r,strength*.74,seed+n*1.632);
        }
        if(length<145+closest)crest(length-2.0,3.3,.81,seed);
    }

    private void crest(double z,double r,double amplitude,double phase) {
        if(z<=0 || z>=length || r<.01)return;
        for(int arm=0;arm<3;arm++){
            double a0=phase+TAU*arm/3-t*.14;
            for(int j=0;j<=23;j++){
                double f=j/23., a=a0+f*1.97;
                double wave=Math.sin(Math.PI*f);
                double distance=clamp(z+r*(.32*Math.sin(a*2.0+t*.18)+.34*f),0,length);
                Vec3 radial=radial(a);
                Vec3 p=at(distance).add(radial.scale(r*(.85+.22*f+.051*Math.sin(3*a))));
                Vec3 w=radial.subtract(axis.scale(.72)).scale(r*.168*wave);
                double opacity=amplitude*visible(p)*(.2+.80*wave);
                double u=f*.68-t*.028;
                if(j==0){
                    ink.start(p,w,u,WHITE,0);
                    light.start(p,w.scale(.45),u,WHITE,0);
                }else{
                    ink.to(WIND,p,w,u,WHITE,opacity);
                    light.to(EDGE,p,w.scale(.45),u,WHITE,opacity*.95);
                }
            }
        }
    }

    private static double fract(double x){return x-Math.floor(x);}
    private double hash(int i,int channel){
        return fract(Math.sin(i*87.51+channel*31.39+seed)*17371.17);
    }

    /** Analytic trajectories; changing frame rate or rewinding to the same instant
     * cannot accumulate debris. The shards are visual and never spawn block entities. */
    private void fragments() {
        double base=Math.max(0,Math.floor(closest/16)-3);
        for(int k=0;k<7;k++){
            int sector=(int)base+k;
            double z0=sector*16.;
            if(z0>length)break;
            for(int j=0;j<32;j++){
                int id=sector*32+j;
                double life=fract(t*(.025+.032*hash(id,1))+hash(id,2));
                double z=z0+life*16.0;
                if(z>=length)continue;
                double r=pressure(z);
                double angle=hash(id,3)*TAU+life*2.4*(j%3==0?-1:1);
                double extent=r*(.29+hash(id,4)*.76+.47*life+.36*flash);
                Vec3 p=at(z).add(radial(angle).scale(extent));
                double a=visible(p)*smooth(0,.17,life)*(1-smooth(.68,1,life))
                        *(1-smooth(27,47,Math.abs(z-closest)));
                if(a<.009)continue;
                double size=.04+.17*hash(id,5);
                if(j%3==0){
                    double spin=hash(id,6)*TAU+life*6.4;
                    Vec3 x=right.scale(Math.cos(spin)).add(vertical.scale(Math.sin(spin)));
                    Vec3 y=vertical.scale(Math.cos(spin)).subtract(right.scale(Math.sin(spin)));
                    ink.quad(SHARD,p,x.scale(size*1.55),y.scale(size*(.28+.74*Math.abs(Math.sin(spin*.79)))),WHITE,a);
                }else{
                    Vec3 v=axis.add(radial(angle+1.8).scale(.46)).normalize();
                    Vec3 w=v.cross(p).normalize().scale(size*.68);
                    light.quad(SPARK,p,v.scale(size*4.2),w,WHITE,a);
                }
            }
        }
    }

    /** A channel grows for two ticks and dies on the same branch topology. */
    private void lightning() {
        int first=Math.max(0,(int)(closest/18)-2);
        for(int sector=first;sector<first+5;sector++){
            if(sector*18>length)break;
            for(int arm=0;arm<3;arm++){
                double clock=t/7.6+arm*.373+sector*.26;
                double age=fract(clock);
                int id=sector*701+arm*53+(int)clock;
                double phase=hash(id,0)*TAU;
                double z=sector*18+hash(id,1)*3.5;
                double reach=8+hash(id,2)*10;
                double opacity=smooth(0,.08,age)*(1-smooth(.41,.99,age))*(1-smooth(24,44,Math.abs(z-closest)));
                if(opacity<.008)continue;
                double front=smooth(0,.30,age);
                Vec3 prev=null;
                for(int j=0;j<=24;j++){
                    double f=j/24.;
                    if(f>front+.04 || z+reach*f>=length)break;
                    double a=phase+f*2.34+age*.56;
                    double jitter=hash(id,11+j)-.5;
                    double r=pressure(z+reach*f);
                    double out=.19+Math.sin(Math.PI*f)*(.86+jitter*.23);
                    Vec3 p=at(z+reach*f).add(radial(a+jitter*.19).scale(r*out));
                    double power=opacity*visible(p)*smooth(0,.12,f)*(1-smooth(.8,1,f));
                    if(prev!=null && power>.004){
                        bolt(prev,p,power*(1-smooth(front-.09,front+.04,f)),1);
                        if((j==9 || j==15) && hash(id,j)>.34){
                            Vec3 fork=p;
                            for(int b=1;b<=5;b++){
                                Vec3 next=p.add(axis.scale(.36*b)).add(radial(a+.61).scale(b*.32))
                                        .add(radial(a-1).scale(.43*(hash(id+b,48)-.5)));
                                bolt(fork,next,power*(1-b/6.),.62);
                                fork=next;
                            }
                        }
                    }
                    prev=p;
                }
            }
        }
    }

    private void bolt(Vec3 a,Vec3 b,double opacity,double scale) {
        if(opacity<.01)return;
        float w=(float)((.096+.051*flash)*scale);
        float power=(float)opacity;
        EaRibbon.draw(pose,a,b,w*3.9f,1,.012f,.036f,power*.37f,pack);
        EaRibbon.draw(pose,a,b,w,1,.71f,.56f,power*.93f,pack);
    }
}

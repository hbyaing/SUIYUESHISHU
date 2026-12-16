package dev.starcrown;

import net.minecraft.world.phys.Vec3;
import static dev.starcrown.ExcaliburWindMesh.*;

/** Low front of light on the sampled contact surface, with lifted sparks in its wake. */
final class ExcaliburSunlight {
    private static final int AMBER=0xff8611, GOLD=0xffca27, LEMON=0xffec61, CORE=0xffffdd;
    private static final Vec3 UP=new Vec3(0,1,0);
    private ExcaliburSunlight() {}

    static void spark(ExcaliburWindMesh m,Vec3 p,double r,double a) {
        m.cloud(HAZE,p,r*1.6,r*1.6,0,0xffb114,.58*a);
        m.cloud(DASH,p,r,r*.15,.13,CORE,a);
        m.cloud(DASH,p,r*1.45,r*.17,Math.PI*.5+.13,CORE,a);
        m.cloud(FLAKE,p,r*.3,r*.3,0,CORE,a);
    }

    static void blink(ExcaliburWindMesh m,ExcaliburEffects.Effect cue,double t) {
        Vec3 d=cue.end().subtract(cue.start());
        Vec3 axis=d.lengthSqr()<1e-5?new Vec3(0,0,1):d.normalize();
        Vec3 side=axis.cross(UP).normalize();
        double fade=1-ease(t);
        for(int i=0;i<10;i++) {
            var rail=m.strip(i%3==0?BRUSH:THREAD,i%2==0?GOLD:CORE);
            double a=seed(i*21)*TAU;
            for(int j=0;j<=21;j++) {
                double s=j/21.,spin=a+.84*t+.79*s;
                Vec3 p=cue.start().add(d.scale(s)).add(0,.9,0)
                        .add(radial(side,UP,spin).scale((.36+.51*seed(31*i))*(1+.38*t)));
                rail.push(p,m.f.side(p,axis).scale(i%3==0?.21:.076),s,fade*wave(s));
            }
        }
        for(int i=0;i<108;i++) {
            double a=seed(i*19)*TAU, radial=.45+.86*seed(87+i)*t;
            Vec3 u=radial(side,UP,a);
            Vec3 p=cue.end().add(0,.97,0).add(u.scale(radial))
                    .add(axis.scale((seed(i+196)-.18)*(1.9+2.1*t)));
            m.fleck(p,axis.scale(.41*fade+.08),.042,i%2==0?GOLD:CORE,fade);
            if(i%6==0)spark(m,p,.12*fade,.92*fade);
        }
    }

    static void chargeFloor(ExcaliburWindMesh m,Vec3 feet,double age) {
        if(age<8 || feet.distanceToSqr(m.eye)>32*32)return;
        double gain=ease((age-8)/7);
        for(int i=0;i<3;i++) {
            double t=i==2?(age-30)/10:frac((age-10)/19+i*.5);
            if(t<0 || t>=1)continue;
            double r=.38+(i==2?3.3:1.68)*(1-(1-t)*(1-t));
            var ring=m.strip(i==2?BRUSH:THREAD,i==2?LEMON:GOLD);
            for(int k=0;k<=56;k++) {
                double f=k/56.,spin=f*TAU+age*.053+i*1.85;
                Vec3 dir=new Vec3(Math.cos(spin),0,Math.sin(spin));
                Vec3 p=feet.add(dir.scale(r)).add(0,.052+.055*wave(t),0);
                ring.push(p,dir.scale(i==2?.32:.094),f,gain*wave(t)*(i==2?.88:.58));
            }
        }
        for(int k=0;k<48;k++) {
            double f=frac(age*.046+seed(k)), spin=k*2.393+.8*f;
            Vec3 d=new Vec3(Math.cos(spin),0,Math.sin(spin));
            Vec3 p=feet.add(d.scale(.28+(1-f)*(.94+1.28*seed(k+20)))).add(0,.045+.98*f*f,0);
            m.fleck(p,d.scale(-.07).add(0,.096*f,0),.018,k%2==0?GOLD:CORE,wave(f)*gain*.82);
        }
    }

    static void draw(ExcaliburWindMesh m,ExcaliburWave.Surface surface,double age) {
        double t=age-ExcaliburWave.WINDUP;
        if(t<0)return;
        double radius=surface.tier.distance(age);
        if(radius<.1)return;
        surface.advance(radius);
        double fade=ease(radius/1.8)*(1-ease((t-surface.tier.travel+1)/5));
        // Each ribbon follows the crest in world space. Terminate the strip when
        // a ray hits cover, so a wall cannot get a luminous bridge across it.
        int steps=ExcaliburWave.SPOKES;
        double rise=surface.tier.height*ease(radius/3.2), size=.72+rise*.135;
        // One sharp cutting edge. The wider layers lean back and up from that
        // edge, so even a head-on view reads as a single, tapered crescent.
        double room=Math.min(1,radius/5.0);
        if(fade>0)for(int band=0;band<8;band++) {
            int tile=switch(band) {case 0,1 -> SAIL; case 2,3,4 -> BRUSH; default -> THREAD;};
            int color=switch(band) {case 0,1 -> AMBER; case 2,3 -> GOLD; case 4,5 -> LEMON; default -> CORE;};
            var rail=m.strip(tile,color);
            Vec3 previous=null;
            for(int i=0;i<=steps;i++) {
                double s=i/(double)steps, taper=Math.pow(wave(s),.74);
                double w=rise*(.035+.965*taper);
                Vec3 dir=surface.dir[i];
                Vec3 p=surface.point(i,radius,.15+.20*w);
                if(p==null){previous=null;continue;}
                if(previous!=null && Math.abs(previous.y-p.y)>1.1)rail=m.strip(tile,color);
                previous=p;
                double tail=Math.min(.57*radius,room*size*(.08+2.45*taper));
                double a=fade*(.31+.69*taper);
                switch(band) {
                    case 0 -> rail.push(p.add(0,-.08-.20*w,0),dir.scale(tail*.65),s,.30*a);
                    case 1 -> rail.push(p.add(0,.13*w,0).subtract(dir.scale(.35*tail)),UP.scale(.56*w).subtract(dir.scale(.83*tail)),s,.79*a);
                    case 2 -> rail.push(p.add(0,.09*w,0).subtract(dir.scale(.26*tail)),UP.scale(.32*w).subtract(dir.scale(.68*tail)),s,.96*a);
                    case 3 -> rail.push(p,UP.scale(.26*w).add(dir.scale(.14*tail)),s,.93*a);
                    case 4 -> rail.push(p,UP.scale(.125*w).subtract(dir.scale(.37*tail)),s,a);
                    case 5 -> rail.push(p,UP.scale(.158*w),s,a);
                    case 6 -> rail.push(p,UP.scale(.076*w).subtract(dir.scale(.20*tail)),s,a);
                    default -> rail.push(p,UP.scale(.043*w).add(dir.scale(.12*tail)),s,a);
                }
            }
        }
        // Stagger short strokes along the inside of the arc. Only their roots
        // touch the leading edge. Keep each stroke on one side of any gap.
        if(fade>0)for(int j=0;j<38;j++) {
            int root=1+(int)(seed(j*31+9)*(steps-1));
            int span=7+(int)(seed(j*31+8)*19);
            int sign=root<steps/2?1:-1;
            int tile=j%4==0?BRUSH:THREAD, color=j%3==0?LEMON:GOLD;
            var line=m.strip(tile,color);
            double f=frac(t*.064+seed(91+j)), strength=wave(f);
            double lift=(.09+seed(61+j)*.41)*strength*room;
            Vec3 prev=null;
            for(int k=0;k<=span;k++) {
                int i=root+k*sign;
                double u=k/(double)span, edge=wave(i/(double)steps);
                double back=room*size*(.13+1.83*u*u+f)*edge;
                Vec3 p=surface.point(i,radius,.15+rise*edge*(.20+lift*u));
                if(p==null || (prev!=null && Math.abs(prev.y-p.y)>1.1))break;
                prev=p;
                Vec3 width=UP.scale(j%4==0?.163:.042).subtract(surface.dir[i].scale(.095));
                line.push(p.subtract(surface.dir[i].scale(back)),width.scale(edge*size),u,
                        .62*fade*strength*wave(u));
            }
        }
        // A narrow glint rides the same fold as the wider gold body.
        if(fade>0) {
            var glint=m.strip(BRUSH,CORE);
            Vec3 previous=null;
            for(int i=0;i<=steps;i++) {
                double s=(double)i/steps, taper=Math.pow(wave(s),.74);
                double w=rise*(.035+.965*taper);
                Vec3 p=surface.point(i,radius,.15+.20*w);
                if(p==null){previous=null;continue;}
                if(previous!=null && Math.abs(previous.y-p.y)>1.1)glint=m.strip(BRUSH,CORE);
                previous=p;
                glint.push(p,UP.scale(.045*w).subtract(surface.dir[i].scale(.065*w)),s,fade*taper);
            }
        }
        // Project the previous front onto the ground at each spark's own birth time.
        // Flecks then leave it with lateral speed, a rising phase and downward acceleration.
        for(int j=0;j<216;j++) {
            int n=17*j+3;
            int i=(int)(seed(n)*(steps-1))+1;
            double elapsed=frac(t/10.+seed(n+1))*10;
            double born=t-elapsed;
            if(born<.2 || born>surface.tier.travel)continue;
            double r=surface.tier.distance(born+ExcaliburWave.WINDUP);
            Vec3 base=surface.point(i,r,.07);
            if(base==null)continue;
            Vec3 dir=surface.dir[i];
            Vec3 tangent=new Vec3(-dir.z,0,dir.x);
            double f=elapsed*.1;
            double lift=.9+seed(n+2)*3.2;
            Vec3 pos=base.add(dir.scale(f*(.35+seed(n+3)*1.9))).add(tangent.scale((seed(n+4)-.5)*(.45+f)))
                    .add(0,f*(lift-1.65*f),0);
            double a=(1-ease(f))*ease(r*.62)*ease(Math.min(i,steps-i)/8.);
            double w=.027+.041*seed(n+5);
            if(j%4==0) {
                Vec3 dust=base.add(dir.scale(f*.84)).add(0,.09+f*(1.55-1.36*f),0);
                m.cloud(PUFF,dust,.32+.44*f,.15+.32*f,seed(n)*TAU,0xeac47a,.38*a);
                m.cloud(FLAKE,dust,.043,.037,age*1.5,0xc89c5d,a*.73);
            }
            m.cloud(HAZE,pos,w*3.5,w*3.5,0,AMBER,.54*a);
            if(j%11==0)spark(m,pos,w*3.1,a);
            else m.fleck(pos,dir.scale(.054).add(0,.056+.058*seed(n+6),0),w,j%3==0?GOLD:CORE,a);
        }
        if(fade>0)for(int i=1;i<steps;i++) {
            Vec3 p=surface.point(i,radius,.20);
            if(p==null)continue;
            double edge=ease(Math.min(i,steps-i)/10.);
            double a=edge*fade;
            double phase=frac(t*.17+seed(i*19));
            double strength=.45+.55*wave(phase);
            double w=rise*Math.pow(wave(i/(double)steps),.74);
            p=p.add(0,-.05+.20*w,0);
            m.cloud(HAZE,p,.81,.42+strength*.27,0,GOLD,.26*a);
            if(i%9==0)spark(m,p,.31*strength,a);
            if(i%3!=0)continue;
            double lift=w*(.26+.48*seed(i+280))*room;
            var jet=m.strip(i%2==0?BRUSH:THREAD,i%2==0?GOLD:LEMON);
            for(int k=0;k<=7;k++) {
                double s=k/7.;
                Vec3 q=p.add(surface.dir[i].scale(-room*s*(.44+1.45*seed(i*51))))
                        .add(0,s*s*lift*strength,0);
                jet.push(q,m.f.side(q,UP).scale((1.08-s)*.22),s,.47*a*strength);
            }
        }
    }
}

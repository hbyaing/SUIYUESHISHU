package dev.starcrown;

import net.minecraft.world.phys.Vec3;
import static dev.starcrown.ExcaliburWindMesh.*;

/** Geometry for the empowered cut, the short mana step and the contact flash of a perfect guard. */
final class ExcaliburActionFx {
    static void draw(ExcaliburWindMesh m,ExcaliburEffects.Effect e,double t) {
        Vec3 direction=e.end().subtract(e.start()).normalize();
        if(direction.lengthSqr()<.9)return;
        switch(e.kind()) {
            case DASH -> dash(m,e.start(),e.end(),direction,t);
            case PARRY -> {
                ExcaliburWindBlast.echo(m,e.end(),direction,t,1.16,false,e.owner());
                Vec3 u=perpendicular(direction),v=direction.cross(u);
                for(int j=0;j<23;j++){
                    Vec3 edge=radial(u,v,j*2.4);
                    Vec3 p=e.end().add(edge.scale(.26+(1.04+.53*seed(j))*t));
                    m.fleck(p,edge.scale(.21*(1-t)),.065,j%2==0?HONEY:WHITE,wave(t));
                }
                m.cloud(DASH,e.end(),1.7,.10,0,HONEY,1-ease(t*2));
            }
            default -> {}
        }
    }

    /** A curved, tapered lens in the plane of flight. Each cross section has
     * a leading edge, two bevels, and a trailing ridge. No camera-facing
     * geometry is used for the blade. The side art remains a Photon emitter. */
    static void manaWake(ExcaliburWindMesh m,ExcaliburMana.Path path,double t) {
        if(path.length()<=.42)return;
        Vec3 c=path.center(t), axis=path.axis(), dir=path.direction(), side=path.lateral();
        double opening=path.opening(t), h=path.height()*opening, w=path.width()*opening;
        int tint=path.gold()?0xffbf38:0x37caff;
        int halo=path.gold()?0xff8216:0x1975ff;
        int core=path.gold()?0xfff6ce:0xe1fcff;
        double life=ease(t*13)*(1-ease((t-.69)/.31));
        double grow=ease(t*4.8),fall=ease((t-.66)/.34);
        double span=h*(.61+.265*grow-.30*fall);
        double front=w*(.33+.397*grow-.07*fall);
        double thick=Math.min(.148,w*.115)*(.62+.38*grow)*(1-.58*fall);
        // A brief afterglow links the small rising edge to the last illuminated
        // part of the sweep, then dissolves completely as the arc opens.
        if(t<.21 && path.length()>2.8) {
            double k=t/.21;
            Vec3 from=path.center(0),to=c.add(dir.scale(front*.58));
            var ember=m.strip(BRUSH,tint);
            var flash=m.strip(THREAD,core);
            for(int j=0;j<=12;j++) {
                double u=j/12.;
                Vec3 p=from.lerp(to,u).add(axis.scale(-.22*wave(u)*k));
                Vec3 half=axis.scale((.045+.124*u)*wave(k));
                ember.push(p,half.scale(1.9),u,.87*wave(k));
                flash.push(p,half.scale(.54),u,wave(k));
            }
        }
        Vec3 feet=path.foot(t);
        double depthY=h*Math.abs(axis.y)+front*Math.abs(dir.y)+thick*Math.abs(side.y);
        if(feet!=null && c.y-feet.y<depthY+.53) {
            double brightness=life*ease((depthY+.53-(c.y-feet.y))/.62);
            Vec3 across=path.right(), along=new Vec3(across.z,0,-across.x);
            double breadth=Math.abs(across.dot(axis))*span;
            m.patch(HAZE,feet,along.scale(1.74),across.scale(.68+breadth*.65),halo,.56*brightness);
            m.patch(HAZE,feet,along.scale(1.24),across.scale(.14+breadth*.44),tint,.49*brightness);
        }
        // Let the painted flank show through when looking across the path.
        double oblique=Math.abs(m.eye.subtract(c).normalize().dot(side));
        double axial=1-ease((oblique-.08)/.44);
        // Complete each translucent surface before starting the next one.
        // Alternating them per segment bands the spine in axial views, where
        // two portions of the bow project onto the same pixels.
        final int steps=36;
        Vec3[] tip=new Vec3[steps+1], mid=new Vec3[steps+1], back=new Vec3[steps+1];
        double[] radius=new double[steps+1], intensity=new double[steps+1];
        for(int i=0;i<=steps;i++) {
            double v=2.*i/steps-1, taper=Math.sqrt(Math.max(0,1-v*v));
            double bend=front-w*(.81+.37*grow-.42*fall)*(1-Math.sqrt(Math.max(0,1-.984*v*v)));
            double depth=w*(.24+.45*grow)*(1-.72*fall)*taper*taper;
            tip[i]=c.add(dir.scale(bend)).add(axis.scale(span*v));
            mid[i]=tip[i].subtract(dir.scale(depth*.5));
            back[i]=tip[i].subtract(dir.scale(depth));
            radius[i]=thick*taper*(.26+.74*taper)*(.94+.06*Math.cos(24.*i/steps-21*t));
            intensity[i]=life*Math.sqrt(taper)*(.19+.81*axial);
        }
        var glow=m.strip(BRUSH,halo);
        for(int i=0;i<=steps;i++)glow.push(mid[i],side.scale(3.9*radius[i]),i/(double)steps,.57*intensity[i]);
        for(int sign=-1;sign<=1;sign+=2) {
            var wake=m.strip(THREAD,tint);
            for(int i=0;i<=steps;i++) {
                double s=i/(double)steps;
                Vec3 p=back[i].lerp(tip[i],-.44);
                double r=radius[i]*sign;
                double curl=1.22+.48*Math.sin(7*s-10*t+2*sign);
                wake.push(p.add(side.scale(r*curl)),side.scale(.54*r),s,
                        intensity[i]*(.18+.44*wave(frac(s*1.55+sign*t*.73))));
            }
            // The two planes on each side meet above and below the core.
            var bevel=m.strip(SAIL,tint);
            for(int i=0;i<=steps;i++)bevel.edge(tip[i],mid[i].add(side.scale(sign*radius[i])),
                    i/(double)steps,intensity[i]*.78);
            var inner=m.strip(BRUSH,halo);
            for(int i=0;i<=steps;i++)inner.edge(mid[i].add(side.scale(sign*radius[i])),back[i],
                    i/(double)steps,intensity[i]*.80);
        }
        var shell=m.strip(BRUSH,tint);
        for(int i=0;i<=steps;i++)shell.push(mid[i],side.scale(1.76*radius[i]),i/(double)steps,intensity[i]*.96);
        var edge=m.strip(THREAD,core);
        for(int i=0;i<=steps;i++)edge.push(tip[i],side.scale(1.14*radius[i]),i/(double)steps,intensity[i]);
        var vein=m.strip(BRUSH,WHITE);
        for(int i=0;i<=steps;i++) {
            double s=i/(double)steps;
            vein.push(back[i],side.scale(.57*radius[i]),s,(.83+.17*Math.sin(15*s-19*t))*intensity[i]);
        }
        for(int i=0;i<34;i++) {
            double age=(t-.49*seed(i+11))/.55;
            if(age<=0 || age>=1)continue;
            double v=2*seed(i+155)-1;
            Vec3 p=c.add(dir.scale(w*(.4-.69*v*v))).add(axis.scale(v*span))
                    .subtract(dir.scale(Math.min(path.length()*.52,age*(.6+seed(i)*1.75))))
                    .add(side.scale((seed(i+65)-.5)*age*1.06));
            double gain=wave(age)*life;
            m.fleck(p,dir.scale(.08+.23*seed(i+23)).add(axis.scale(.11*v)),.054,
                    i%4==0?WHITE:tint,gain);
            if (i%3==0) m.cloud(FLAKE,p,.059,.059,i,WHITE,gain);
        }
        // A short spray detaches at the end of the clipped path.
        double burst=(t-.74)/.26;
        if(burst>0) {
            Vec3 impact=c.add(dir.scale(front));
            for(int i=0;i<18;i++) {
                Vec3 ray=side.scale(Math.cos(i*2.4)).add(axis.scale(Math.sin(i*2.4)))
                        .subtract(dir.scale(.25+.61*seed(i+74)));
                m.fleck(impact.add(ray.scale((.3+seed(i+19)*.53)*burst)),ray.scale(.16),.045,
                        i%3==0?WHITE:tint,.81*wave(burst));
            }
        }
    }

    private static void dash(ExcaliburWindMesh m,Vec3 from,Vec3 to,Vec3 dir,double t){
        Vec3 u=perpendicular(dir),v=dir.cross(u);
        Vec3 foot=from.add(0,.09,0),one=from.add(0,.94,0),two=to.add(0,.94,0);
        // Air spills past the shoulders and leaves the centre of the landing sight line open.
        double gain=(1-ease(t))*.88;
        for(int i=0;i<15;i++){
            double turn=i*2.4+.42*t;
            double phase=seed(i+87);
            Vec3 side=radial(u,v,turn);
            var edge=m.strip(THREAD,i%3==0?WHITE:ICE);
            var sheet=m.strip(SAIL,0x6dd5ff);
            for(int j=0;j<=10;j++){
                double q=j*.1,w=wave(q);
                Vec3 p=to.add(0,1.45,0).add(dir.scale(.30+q*(.91+.57*phase)-.85*t))
                        .add(side.scale(.39+.5*phase+.64*t*t+.27*q));
                Vec3 h=radial(u,v,turn+1.5708).scale(.07*w);
                edge.push(p,h.scale(.51),q,gain*w);
                sheet.push(p,h.scale(1.93),q,gain*w*.58);
            }
        }
        ExcaliburWindBlast.echo(m,foot,new Vec3(0,1,0),t,1.65,false,4);
        ExcaliburWindBlast.echo(m,one,dir,t,1.24,false,33);
        for(int j=0;j<13;j++){
            double theta=j*2.399;
            double width=.28+seed(j)*.61;
            var rim=m.strip(THREAD,j%3==0?WHITE:ICE);
            var sheet=m.strip(j%2==0?SAIL:WISP,j%3==0?0x65adff:CYAN);
            for(int i=0;i<=20;i++){
                double q=i*.05,w=wave(q),k=sat(t*t+q*(1-t*t));
                double a=theta+k*(2.9+1.65*seed(93+j))+1.96*t;
                Vec3 side=radial(u,v,a);
                Vec3 p=one.lerp(two,k).add(side.scale(width*(.43+.57*w+.51*t)));
                Vec3 half=radial(u,v,a+.89).scale((.084+.101*seed(j+5))*w);
                double alpha=(1-t)*(1-t)*Math.sqrt(w);
                rim.push(p,half.scale(.4),q,alpha);
                sheet.push(p,half,q,alpha*.86);
            }
        }
        for(int i=0;i<44;i++){
            Vec3 tangent=radial(u,v,i*2.4);
            Vec3 p=one.lerp(two,sat(seed(i)*.84+.16*t)).add(tangent.scale(.44+.72*t));
            m.fleck(p,dir.scale(.19+.53*seed(i+39)),.034,i%2==0?WHITE:ICE,wave(t));
        }
    }
}

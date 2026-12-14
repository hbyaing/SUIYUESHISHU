package dev.starcrown;

import net.minecraft.world.phys.Vec3;
import static dev.starcrown.ExcaliburWindMesh.*;

/** Geometry for the forward cut, the short mana step and the contact flash of a perfect guard. */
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
            case AIR_CUT,GOLD_CUT -> {
                boolean gold=e.kind()==ExcaliburEffects.Kind.GOLD_CUT;
                boolean burst=e.strength()>1;
                Vec3 u=perpendicular(direction),v=direction.cross(u);
                double length=e.start().distanceTo(e.end());
                double r=(gold?1.59:1.08)*(burst?1.36:1)*(.58+.6*ease(t*1.9));
                double reach=length*(1-(1-t)*(1-t));
                double gain=(1-ease((t-.33)/.67))*ease(t*9);
                for(int arc=0;arc<(burst?3:2);arc++){
                    double angle=arc==0?-.52:arc==1?-.64:1;
                    Vec3 along=radial(u,v,angle);
                    Vec3 across=radial(u,v,angle+Math.PI*.5);
                    var rim=m.strip(BRUSH,arc==0?WHITE:gold?HONEY:FOAM);
                    var sheet=m.strip(SAIL,gold?0xffb745:ICE);
                    for(int j=0;j<=30;j++){
                        double q=j/30.,x=2*q-1,w=wave(q);
                        double z=Math.max(.08*length,reach-.16*arc-.74*x*x*r);
                        Vec3 p=e.start().add(direction.scale(z)).add(along.scale(x*r))
                                .add(across.scale(.24*(1-x*x))).add(0,-.31,0);
                        Vec3 h=across.scale(.105*w*(burst?1.54:1));
                        double a=gain*Math.sqrt(w)*(arc==1?.55:.96);
                        rim.push(p,h,q,a);
                        sheet.edge(p.add(h),p.subtract(h).subtract(direction.scale(Math.min(z*.65,.9*w))),q,a*.84);
                    }
                }
            }
            default -> {}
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

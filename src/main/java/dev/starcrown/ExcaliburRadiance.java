package dev.starcrown;

import com.mojang.blaze3d.shaders.BlendMode;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Silver-gold accents shared by the sword, the pressure front and the delayed crown. */
final class ExcaliburRadiance {
    private static final ResourceLocation ATLAS=FateItemRenderer.id("textures/effect/excalibur_radiance.png");
    static final RenderType LAYER=ExcaliburWorldLight.material(ATLAS);
    private static final RenderType HAND=RenderType.entityTranslucentEmissive(ATLAS);
    private static final int CORE=8,VEIL=9,LANCE=10,CREST=11,HAZE=12,FLARE=13,SHARD=14,SHELL=15;
    private static final int LINE=0,FINE=1,HALO=2,STAR=3,SILK=4,STREAK=5,FLAKE=6,FIRE=7;
    private static final int WHITE=0xfffeeb,CREAM=0xffee99,YELLOW=0xffcf48,AMBER=0xff8c19,AZURE=0x93dbff;
    private static final double TAU=2*Math.PI;
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final BlendMode OPAQUE=new BlendMode();
    private record Key(double tick,Vec3 base,Vec3 tip){}
    private record ProjectedHand(Vector3f base,Vector3f tip,double time){}
    private static final ArrayDeque<Key> handCuts=new ArrayDeque<>();
    private static ProjectedHand handPass;
    private static final Map<UUID,ArrayDeque<Key>> cuts=new HashMap<>();
    private final ExcaliburVisuals.Frame f;
    private final Matrix4f inv;
    private ExcaliburRadiance(RenderLevelStageEvent event){
        f=new ExcaliburVisuals.Frame(event,LAYER);
        inv=new Matrix4f(f.pose).invert();
    }

    private ExcaliburRadiance(MultiBufferSource buffers){
        f=new ExcaliburVisuals.Frame(buffers,HAND,HAND);
        inv=null;
    }
    static void hand(MultiBufferSource buffers,Vec3 root,Vec3 tip,double t){
        if(ShaderPackCompat.active()){
            // Oculus renders the hand into its G-buffer before AFTER_LEVEL. Retain the
            // current sockets only, so the pack never alpha-tests the translucent sheet.
            Matrix4f clip=new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix());
            handPass=new ProjectedHand(clip.transformProject((float)root.x,(float)root.y,(float)root.z,new Vector3f()),
                    clip.transformProject((float)tip.x,(float)tip.y,(float)tip.z,new Vector3f()),t);
            return;
        }
        new ExcaliburRadiance(buffers).bladeLight(root,tip,t,true);
    }

    static void beginFrame(){handPass=null;}
    static void clear(){cuts.clear();handCuts.clear();beginFrame();}
    private void projectHand(){
        if(handPass==null || !handPass.base.isFinite() || !handPass.tip.isFinite())return;
        Matrix4f unproject=new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix())
                .mul(f.pose).invert();
        // Reconstruct a plane in front of the world, behind the opaque hand.
        Vector3f a=unproject.transformProject(handPass.base.x,handPass.base.y,.87f,new Vector3f());
        Vector3f b=unproject.transformProject(handPass.tip.x,handPass.tip.y,.87f,new Vector3f());
        if(!a.isFinite() || !b.isFinite())return;
        Vec3 root=f.camera.add(a.x,a.y,a.z),tip=f.camera.add(b.x,b.y,b.z);
        bladeLight(root,tip,handPass.time(),true);
    }
    static void draw(RenderLevelStageEvent event,ClientLevel level,float partial){
        double now=ExcaliburVisuals.beamClock()+partial;
        cuts.values().removeIf(q->q.isEmpty() || now-q.peekLast().tick>8 || now<q.peekLast().tick);
        var painter=new ExcaliburRadiance(event);
        if(handPass!=null)painter.projectHand();
        if(ExcaliburChant.Client.hasActiveCasts())for(var p:level.players()){
            double t=ExcaliburChant.elapsed(p);
            boolean contact=ExcaliburChant.Client.awaitingRelease(p);
            if((!contact && (t<0 || ExcaliburChargePose.chantHand(p)==null)) || p.distanceToSqr(painter.f.camera)>80*80)continue;
            var socket=ExcaliburVisuals.socket(p.getId());
            var base=p.getPosition(partial);
            Vec3 forward=Vec3.directionFromRotation(0,p.getViewYRot(partial));
            boolean hand=p==event.getCamera().getEntity() && !event.getCamera().isDetached();
            if(contact){
                var history=cuts.get(p.getUUID());
                if(history!=null)painter.trail(history,now);
                Vec3 point=base.add(forward.scale(1.85)).add(0,1,0);
                if(!hand && socket!=null)painter.ascent(painter.world(socket.foot()),painter.world(socket.tip()),232,false);
                painter.star(point,hand?1.15:3.5,-.34,CREAM,.75);
                painter.glow(point,1.65,1.35,AMBER,.4);
                continue;
            }
            Vec3 root=socket==null||hand?base.add(forward.scale(.54)).add(0,1.46,0):painter.world(socket.foot());
            Vec3 tip=socket==null||hand?root.add(0,1.06,0):painter.world(socket.tip());
            var stroke=ExcaliburChant.Client.swordStroke(p,partial);
            painter.gather(base,root,tip,forward,stroke==null?t+partial:stroke.tick(),hand);
            if(!hand && socket!=null && t>=216)painter.history(p.getUUID(),now,root,tip);
        }
        for(var active:ExcaliburVisuals.activeEffects()){
            var cue=active.cue();
            if(cue.kind()!=ExcaliburEffects.Kind.BEAM)continue;
            double t=active.age(level.getGameTime())+partial;
            if(t<0 || t>=ExcaliburVisuals.RELEASE_VISUAL_TICKS)continue;
            if(t<25){
                painter.release(cue.path(),t);
                var p=level.getEntity(cue.owner());
                if(p!=null && t<7 && cuts.containsKey(p.getUUID()))painter.trail(cuts.get(p.getUUID()),now);
            }
            if(t>=ExcaliburEffects.IMPACT_DELAY_TICKS)painter.crown(cue,t-ExcaliburEffects.IMPACT_DELAY_TICKS);
        }
        ExcaliburVisuals.flushRadiance();
        // Keep the following HUD vignette in vanilla's blend convention.
        OPAQUE.apply();
    }
    private static double smooth(double v){v=Math.min(1,Math.max(0,v));return v*v*(3-2*v);}
    private static double fade(double t,double a,double b){return smooth((t-a)/(b-a));}
    private static double bell(double t,double a,double radius){double d=(t-a)/radius;return Math.exp(-d*d);}
    private static double frac(double x){return x-Math.floor(x);}
    // A second golden-angle sequence for speed would send the fast particles to one side.
    private static double variation(int index){
        int n=index*0x7feb352d;
        n=(n^(n>>>16))*0x846ca68b;
        return ((n^(n>>>16))&0xffffff)/16777216.;
    }
    private static Vec3 radial(Vec3 x,Vec3 y,double a){return x.scale(Math.cos(a)).add(y.scale(Math.sin(a)));}
    private static Vec3 horizontal(double a){return new Vec3(Math.cos(a),0,Math.sin(a));}
    private Vec3 world(Vec3 p){
        Vector3f v=inv.transformPosition((float)p.x,(float)p.y,(float)p.z,new Vector3f());
        return f.camera.add(v.x,v.y,v.z);
    }

    private void strip(int row,Vec3 a,Vec3 b,Vec3 ha,Vec3 hb,double u,double v,int color,double aa,double ab){
        if(Math.max(aa,ab)<.006)return;
        int ia=(int)(255*Math.min(1,Math.max(0,aa))),ib=(int)(255*Math.min(1,Math.max(0,ab)));
        float lo=(row+.004f)/16,hi=(row+.996f)/16;
        f.vertex(a.subtract(ha),(float)u,lo,color,ia);
        f.vertex(b.subtract(hb),(float)v,lo,color,ib);
        f.vertex(b.add(hb),(float)v,hi,color,ib);
        f.vertex(a.add(ha),(float)u,hi,color,ia);
    }
    private void sprite(int row,Vec3 p,Vec3 a,Vec3 b,int rgb,double alpha){
        if(alpha<.006 || inv!=null && p.distanceToSqr(f.camera)<.16)return;
        strip(row,p.subtract(a),p.add(a),b,b,.0005,.9995,rgb,alpha,alpha);
    }
    private void glow(Vec3 p,double w,double h,int color,double power){
        sprite(HALO,p,f.right.scale(w),f.up.scale(h),color,power);
    }
    private void star(Vec3 point,double span,double turn,int color,double power){
        if(power<.005)return;
        Vec3 x=radial(f.right,f.up,turn),y=radial(f.right,f.up,turn+Math.PI*.5);
        sprite(STAR,point,x.scale(span),y.scale(span*.71),color,power);
        sprite(STREAK,point,x.scale(span*1.36),y.scale(span*.038),WHITE,power*.78);
    }
    private void curl(Vec3 origin,Vec3 axis,Vec3 x,Vec3 y,double radius,double height,double angle,double span,
                      double thickness,int rgb,double energy,double scroll){
        if(energy<.006)return;
        int count=Math.max(20,(int)(Math.abs(span)*11));
        Vec3 last=null,half=null;
        double power=0,tex=scroll;
        for(int j=0;j<=count;j++){
            double u=(double)j/count,theta=angle+u*span,w=Math.sin(u*Math.PI);
            Vec3 d=radial(x,y,theta);
            double r=radius*(.96+.052*Math.sin(theta*3+angle));
            Vec3 p=origin.add(d.scale(r)).add(axis.scale(height*(.37*Math.sin(theta+angle)+.24*u)));
            Vec3 h=axis.add(d.scale(.48)).scale(thickness*Math.sqrt(w));
            double a=energy*w*fade(p.distanceToSqr(f.camera),.56,4.6);
            if(last!=null){
                double next=tex+p.distanceTo(last)/Math.max(2,radius*2.8);
                strip(SILK,last,p,half,h,tex,next,rgb,power,a);
                strip(FINE,last,p,half.scale(.44),h.scale(.44),0,1,CREAM,power*.91,a*.91);
                tex=next;
            }
            last=p;half=h;power=a;
        }
    }
    private void gather(Vec3 base,Vec3 root,Vec3 tip,Vec3 forward,double t,boolean hand){
        double gather=fade(t,0,36),opened=fade(t,101,110)*(1-fade(t,145,160));
        double held=fade(t,145,182),finish=fade(t,207,228),draw=gather*(1-fade(t,222,232));
        Vec3 side=forward.cross(UP);
        if(!hand){
            Vec3 heart=root.lerp(tip,.62);
            glow(heart,1.28,1.68,AMBER,.32*draw);
            glow(tip,1.75+held,1.65+held,YELLOW,(.24+.2*held)*draw);
            star(tip,.65+.24*Math.sin(t*.14)+.86*held+1.38*finish,.13,CREAM,draw*(.65+.21*finish));
            Vec3 half=f.side(heart,tip.subtract(root)).scale(.19+.16*gather);
            strip(LINE,root,tip,half,half.scale(.72),0,1,WHITE,draw*.68,draw*.92);
            if(t>96)bladeLight(root,tip,t,false);
        }
        for(int i=0;i<3;i++){
            double r=(3.1+i*1.68);
            Vec3 p=base.add(0,.21+.33*i+.32*Math.sin(.078*t+i)+held*.85,0);
            curl(p,UP,forward,side,r,.46+i*.44,i*2.09+t*(.029+.009*i),3.95,
                    .15+.088*i,i==1?CREAM:YELLOW,draw*(.32+.26*held+.32*opened),-.015*t+i);
        }
        // Discrete, drifting blades of light follow the state of the cast, not the frame count.
        for(int i=0;i<78;i++){
            double seed=frac(i*.618034+.43),u=frac(i*.2473+t*(.0105+.006*seed));
            double theta=TAU*seed+.47*u+t*.006;
            double reach=(1.7+frac(i*.4321)*6.6);
            double y=.05+u*u*(3.6+3*frac(i*.713)+4*opened);
            Vec3 p=base.add(horizontal(theta).scale(reach)).add(0,y,0);
            double pull=fade(u,.38,1)*(.24+.73*held);
            if(i%3==0)p=p.lerp(tip,pull);
            double alpha=Math.sin(Math.PI*u)*draw*fade(p.distanceToSqr(f.camera),.65,5);
            if(alpha<.015)continue;
            double l=.04+.12*seed+.13*opened;
            glow(p,l*2.6,l*2.9,AMBER,alpha*.28);
            if(i%4==0)star(p,l*2.75,.08,CREAM,alpha);
            else sprite(FLAKE,p,radial(f.up,f.right,.27*Math.sin(i+t*.16)).scale(l),
                    f.right.scale(l*.43),i%7==0?AZURE:CREAM,alpha*.85);
            sprite(STREAK,p.add(0,-l,0),UP.scale(l*(2+2*opened)),f.right.scale(.026),YELLOW,alpha*.78);
        }
        if(finish>.001 && !hand){
            double span=Math.min(3.7+2.9*finish,tip.distanceTo(f.camera)*.91);
            star(tip,span,-.34,WHITE,finish*.79);
        }
    }
    private void history(UUID owner,double now,Vec3 root,Vec3 tip){
        var q=cuts.computeIfAbsent(owner,id->new ArrayDeque<>());
        if(!q.isEmpty() && (q.peekLast().tip.distanceToSqr(tip)>10 || now-q.peekLast().tick>2.5))q.clear();
        if(q.isEmpty() || now-q.peekLast().tick>=.32)q.addLast(new Key(now,root,tip));
        trail(q,now);
    }
    private void trail(ArrayDeque<Key> q,double now){
        while(!q.isEmpty() && now-q.peekFirst().tick>6.5)q.removeFirst();
        if(q.size()<2)return;
        Vec3 last=null,half=null;
        double previous=0,tex=0;
        // Ease both rails into the moving edge, including the last sample retained
        // after contact. Keep the texture phase stable as the deque sheds old keys.
        double head=q.peekLast().tick;
        double begin=q.peekFirst().tick;
        for(var key:q){
            double edge=fade(key.tick-begin,0,1.05)*fade(head-key.tick,0,.76);
            double w=(1-fade(now-key.tick,.26,6.5))*edge;
            Vec3 p=key.base.lerp(key.tip,1.47);
            Vec3 h=key.tip.subtract(key.base).scale(1.28*Math.sqrt(w));
            double next=(key.tick-head)*.19;
            if(last!=null){
                strip(SILK,last,p,half,h,tex,next,AMBER,.89*previous,.89*w);
                strip(LINE,last.add(half.scale(.45)),p.add(h.scale(.45)),half.scale(.31),h.scale(.31),0,1,WHITE,previous,w);
            }
            last=p;half=h;previous=w;tex=next;
        }
    }

    /** Outward launch velocities are evaluated from cast time in a fixed basis.
     * Rotating the camera only turns the facet, never the particle's orbit. */
    private void fountain(Vec3 source, Vec3 axis, Vec3 across, double t, double size, boolean hand) {
        if (t < 101 || t > 186) return;
        Vec3 x = hand ? across : new Vec3(1,0,0);
        Vec3 y = axis.cross(x).normalize();
        int count = hand ? 168 : 760;
        double unit = hand ? size * .093 : 1;
        double fadeOut = 1-fade(t,154,186);
        for (int i = 0; i < count; i++) {
            double speed = variation(i+712);
            double life = 18 + 19*variation(i+1945);
            double cycle = (t-101)/life + variation(i+50);
            double flight = frac(cycle), dt = flight*life;
            double birth = t-dt;
            if (birth < 101 || birth > 154) continue;
            double theta = 2.399963*i + 1.81*Math.floor(cycle);
            // Eject from staggered heights in the column, then drift and fall.
            double open = fade(birth,101,109)*(1-fade(birth,146,156));
            double seed = variation(i+194);
            double z0 = open*(.35+13.5*seed*seed);
            double vertical = .18+.28*variation(i+333);
            double z = z0 + dt*(vertical-.0108*dt);
            if (z < -1.52) continue;
            double radius = .15+.48*open+(.14+.47*speed)*dt*(1-.37*flight);
            theta += .31*flight + .095*Math.sin(t*.16 + i);
            Vec3 d = radial(x,y,theta);
            if(hand) d = x.scale(Math.cos(theta)).add(y.scale(.042*Math.sin(theta)));
            Vec3 point = source.add(axis.scale(z*unit)).add(d.scale(radius*unit));
            double vis = fade(flight,0,.11)*(1-fade(flight,.60,1))*fadeOut*fade(z,-1.52,-.6);
            if (!hand) vis *= fade(point.distanceToSqr(f.camera),.49,5.8);
            if (vis < .012) continue;
            double blink = .66+.34*Math.sin(t*(.31+.12*speed)+i*.813);
            double length = unit*(.050+.151*variation(i+844))*(.69+.51*blink);
            Vec3 a = radial(f.right,f.up,theta+t*.098);
            Vec3 b = radial(f.right,f.up,theta+t*.098+Math.PI*.5);
            int tint = i%7==0 ? WHITE : i%3==0 ? CREAM : YELLOW;
            sprite(HALO,point,a.scale(length*3.8),b.scale(length*3.8),AMBER,vis*(.27+.30*blink));
            if(i%9==0) {
                sprite(STAR,point,a.scale(length*4.35),b.scale(length*4.35),CREAM,vis*blink);
            } else {
                sprite(SHARD,point,a.scale(length*1.34),b.scale(length*(.34+.49*blink)),tint,vis);
            }
            if (i%5==0 && flight<.52) {
                Vec3 v = axis.scale(vertical-.0216*dt).add(d.scale((.115+.38*speed)*(1-.76*flight)));
                sprite(STREAK,point.subtract(v.scale(unit*.64)),v.scale(unit*1.8),
                        f.side(point,v).scale(length*.48),CREAM,vis*.69*(1-fade(flight,.21,.52)));
            }
        }
    }

    /** The wave grows along the same clipped ray as its core. Each station is
     * fixed in world space. Its blade opens once, then disintegrates in place. */
    private void breakers(ExcaliburGroundPath path, Vec3 axis, Vec3 side, Vec3 up, double t,
                          double length, double tail, double head) {
        double size = Math.min(1, length/12.);
        if (size < .06 || t>24) return;
        int n = Math.max(8,(int)Math.ceil(length*2.7));
        Vec3 look = f.up.cross(f.right);
        for (int k=-1;k<=1;k+=2) {
            Vec3 outward = side.scale(k);
            Vec3 prev=null, prevH=null, prevFoot=null, prevW=null;
            double prevAlpha=0, prevU=0;
            // The two luminous banks are open toward the advancing end.
            for(int i=0;i<=n;i++){
                double s = (i+.63*(variation(i+348)-.5))/(double)n;
                if(s < tail || s > head) continue;
                double dist=length*s;
                double spread=ExcaliburGroundPath.expansion(dist);
                double width=size*ExcaliburGroundPath.halfWidth(dist)*.91;
                Vec3 base=path.core(s).add(outward.scale(width)).subtract(up.scale(size*.97));
                double z=base.subtract(f.camera).dot(look);
                double rise=fade(dist,.22,4.6)*fade((head-s)*length,0,2.2);
                double alpha=fade(z,.55,3.7)*rise*fade((s-tail)*length,.0,2.5)*(1-fade(t,14,20));
                double h=size*(1.32+spread*(2.55+.78*s)+(.38+.41*spread)*Math.sin(dist*1.56-t*.47))*rise;
                Vec3 half=up.scale(h).add(outward.scale(.32*h));
                Vec3 p=base.add(half.scale(.59));
                Vec3 w=outward.scale((.78+1.58*spread+1.12*s)*size).add(up.scale(.38*size));
                double u=dist*.117-t*.13;
                if(prev!=null) {
                    strip(FIRE,prev,p,prevH.scale(1.85),half.scale(1.85),prevU,u,AMBER,.83*prevAlpha,.83*alpha);
                    strip(CORE,prev,p,prevH,half,prevU,u,CREAM,prevAlpha,alpha);
                    strip(LINE,prevFoot,base,prevW.scale(2.2),w.scale(2.2),0,1,YELLOW,.56*prevAlpha,.56*alpha);
                    strip(FINE,prevFoot,base,prevW,w,0,1,WHITE,prevAlpha,alpha);
                }
                prev=p;prevH=half;prevFoot=base;prevW=w;prevAlpha=alpha;prevU=u;
                if(alpha < .007)continue;
                int index = i+320*(k+1);
                double seed=variation(index+88);
                double lift=h*(1.14+seed*1.36+.35*Math.sin(.73*t+dist*1.34)+.16*Math.sin(1.13*t+index));
                double tilt=.085+.32*variation(index+57);
                Vec3 lance=up.scale(lift).add(outward.scale(tilt*lift)).subtract(axis.scale((.09+.36*variation(index+319))*lift));
                Vec3 tip=base.add(lance);
                Vec3 across=f.side(base,lance).scale(size*(.45+.53*seed));
                strip(LANCE,base,tip,across.scale(1.8),across.scale(.34),0,1,YELLOW,alpha,.89*alpha);
                strip(STREAK,base,tip,across.scale(.83),across.scale(.17),0,1,WHITE,alpha,.52*alpha);
            }
            // Larger facets separate from the front even after the root has gone dark.
            for(int i=0;i<n;i++){
                int j=i+(k+1)*191;
                double s=(i+.35)/n;
                double birth=16*inverseSmooth((s-.05)/.95);
                double age=t-birth;
                if(age<=0 || age>14)continue;
                double seed=variation(j+13);
                double h=age*(.46+1.28*seed-.065*age);
                Vec3 p=path.core(s).add(outward.scale(size*(.91*ExcaliburGroundPath.halfWidth(length*s)+age*(.08+.31*variation(j+12)))))
                        .add(up.scale(size*(h+.27)));
                double op=fade(age,0,.85)*(1-fade(age,5,14))*fade(h,-.27,.53)*fade(p.distanceToSqr(f.camera),1,10);
                double r=(.065+.16*variation(j+422))*size;
                if(op<.01)continue;
                glow(p,r*3.1,r*3.1,AMBER,.56*op);
                if(j%7==0) star(p,r*2.4,.37+.04*age,CREAM,op);
                else sprite(SHARD,p,radial(f.right,f.up,age*.19+i).scale(r),
                        radial(f.right,f.up,age*.19+i+Math.PI*.5).scale(r*.64),YELLOW,op);
            }
        }
    }

    /** A traveling prow. Each broken arc is swept back from its crown to two
     * ground contacts. Successive shells travel with the front, never at the target. */
    private void bowShock(ExcaliburGroundPath path,Vec3 side,double t,double tail,double head){
        double size=fade(path.length,1,13), light=fade(t,.25,3)*(1-fade(t,14.9,18.2))*size;
        if(light<.002)return;
        for(int k=0;k<3;k++){
            double offset=.38+2.85*k;
            double gain=light*fade((head-tail)*path.length-offset,.2,4.8)*(1-.18*k);
            if(gain<.004)continue;
            double r=ExcaliburGroundPath.HALF_WIDTH*(.87+.12*k)+.25*Math.cos(.81*t+k);
            Vec3 prev=null,half=null;
            double power=0,tex=0;
            for(int i=0;i<=52;i++){
                double u=i/52.,a=Math.PI*u,crest=Math.sin(a),wing=Math.cos(a);
                double s=head-(offset+4.8*wing*wing+.41*Math.sin(a*5+t*.35))/path.length;
                Vec3 dir=side.scale(wing).add(UP.scale(crest));
                double open=.43+.57*ExcaliburGroundPath.expansion(s*path.length);
                Vec3 p=path.core(Math.max(tail,s)).add(side.scale(wing*r*open))
                        .add(0,-.84+crest*open*(ExcaliburGroundPath.CREST_HEIGHT-1.2+.78*k),0);
                double alpha=gain*fade((s-tail)*path.length,0,1.6)*fade(p.distanceToSqr(f.camera),2,14);
                Vec3 h=dir.scale((.62+.41*crest)*(1-.12*k)).subtract(path.forward.scale(.87+.78*crest));
                if(prev!=null){
                    double next=tex+p.distanceTo(prev)*.21;
                    strip(CREST,prev,p,half.scale(2.3),h.scale(2.3),tex-t*.12,next-t*.12,AMBER,power*.70,alpha*.70);
                    strip(SILK,prev,p,half,h,tex-t*.19,next-t*.19,YELLOW,power,alpha);
                    strip(FINE,prev,p,half.scale(.48),h.scale(.48),0,1,WHITE,power,alpha);
                    tex=next;
                }
                prev=p;half=h;power=alpha;
            }
        }
        // Streaks shoot back in pairs as the leading edge splits against the floor.
        for(int i=0;i<54;i++){
            double v=variation(i+163),a=frac(.135*t+variation(i+600));
            double s=head-(.4+9*a*v)/path.length;
            if(s<=tail)continue;
            Vec3 out=side.scale((i&1)==0?1:-1);
            Vec3 p=path.core(s).add(out.scale(2.8+a*(5.6+v*5.3))).add(0,-.75+11.2*a*(1-a)*v,0);
            Vec3 streak=out.scale(.31+.88*v).add(0,.47*(1-2*a),0).subtract(path.forward.scale(.61+.74*a));
            double gain=light*Math.sin(a*Math.PI)*fade(p.distanceToSqr(f.camera),1,16);
            sprite(STREAK,p,streak,f.side(p,streak).scale(.065+.044*v),i%5==0?WHITE:CREAM,gain);
            if(i%4==0)star(p,.46+v*.51,.24+t*.07,YELLOW,gain*.73);
        }
    }

    private static double inverseSmooth(double s) {
        return .5-Math.sin(Math.asin(1-2*Math.min(1,Math.max(0,s)))/3);
    }

    private void release(ExcaliburGroundPath path,double age){
        double length=path.length;
        Vec3 axis=path.forward, side=axis.cross(UP), high=UP;
        double rush=fade(age,0,4),stop=1-fade(age,11,19),enter=bell(age,2.5,3.7);
        double reach=ExcaliburVisuals.beamReach(age),tail=ExcaliburVisuals.beamTail(age);
        double cap=Math.min(1,length/7.);
        Vec3 foot=path.core(Math.min(1.7/length,.24));
        double close=fade(foot.distanceTo(f.camera),1.8,4);
        star(foot,cap*(2.5+3.5*rush),-.26,WHITE,enter*(.09+.72*close));
        glow(foot,cap*5,cap*2.3,AMBER,enter*(.15+.39*close));
        // The slash splits into two broad, tapered wings before the leading pulse runs out.
        for(int k=-1;k<=1;k+=2){
            Vec3 last=null,half=null;
            double op=0;
            for(int j=0;j<=28;j++){
                double u=j/28.,s=Math.sin(u*Math.PI),offset=u*cap*(1.2+8*rush);
                double light=enter*(.34+.66*close)*fade(u,0,.09)*(1-fade(u,.64,1));
                Vec3 p=foot.add(side.scale(k*offset)).add(high.scale(k*.35*offset+.48*s-.21*u))
                        .add(axis.scale(Math.min(length*.32,rush*3*s)));
                Vec3 h=high.scale(cap*(.17+.66*s)*(1-u));
                if(last!=null){
                    strip(SILK,last,p,half,h,(u-1./28)*1.3-age*.07,u*1.3-age*.07,YELLOW,op*.76,light*.76);
                    strip(LINE,last,p,half.scale(.42),h.scale(.42),0,1,WHITE,op,light);
                }
                last=p;half=h;op=light;
            }
        }
        breakers(path,axis,side,high,age,length,tail,reach);
        bowShock(path,side,age,tail,reach);
        if(tail>=reach)return;
        for(int k=0;k<9;k++){
            Vec3 last=null,half=null;
            double op=0,s0=0;
            for(int j=0;j<=32;j++){
                double u=j/32.,s=tail+(reach-tail)*u;
                double angle=k*TAU/9+s*(k%2==0?5.1:-4.2)+age*.031+Math.sin(7*s+k)*.32;
                Vec3 d=radial(side,high,angle);
                double envelope=Math.pow(Math.sin(Math.PI*u),.46);
                double w=cap*(1.86+1.44*frac(k*.342)+.4*Math.sin(17*s+k))*envelope*fade(s*length,.1,5.6);
                double spread=ExcaliburGroundPath.expansion(s*length);
                Vec3 p=path.core(s).add(d.scale(w*(1+1.12*spread))).add(0,2.58*spread*envelope,0);
                double dist=f.camera.distanceTo(p);
                double a=envelope*stop*fade(dist,1.32,4.7)*(.26+.74*fade(s*length,1,7));
                Vec3 h=f.side(p,axis).scale(cap*(.38+.36*frac(.547*k))*envelope*(1+.48*spread));
                if(j>0){
                    strip(SILK,last,p,half,h,s0,s*length*.112-age*.116,k%3==0?CREAM:AMBER,op*.72,a*.72);
                    strip(FINE,last,p,half.scale(.65),h.scale(.65),0,1,WHITE,op*.91,a*.91);
                }
                last=p;half=h;op=a;s0=s*length*.112-age*.116;
            }
        }
        double spread=ExcaliburGroundPath.expansion(reach*length);
        Vec3 front=path.core(reach).add(0,2.6*spread,0);
        double flash=fade(age,1,7)*(1-fade(age,15,19));
        star(front,cap*(3.7+age*.22+3.8*spread),.28,WHITE,flash);
        glow(front,cap*(8+6*spread),cap*(6+5*spread),YELLOW,flash*.48);
        for(int i=0;i<43;i++){
            double u=frac(i*.614+age*.041),s=tail+(reach-tail)*u;
            Vec3 d=radial(side,high,i*2.396+.13*age);
            double open=ExcaliburGroundPath.expansion(s*length);
            Vec3 p=path.core(s).add(d.scale((1.7+2.81*frac(i*.765))*cap*(1+open))).add(0,2.6*open,0);
            double a=stop*Math.sin(Math.PI*u)*fade(p.distanceToSqr(f.camera),3,11);
            sprite(STREAK,p,axis.scale(Math.min(.38+1.62*frac(.41*i),s*length)),f.side(p,axis).scale(.091),CREAM,a);
        }
    }
    /** Run a pulse up the rendered blade during the overhead movement. Curves,
     * flecks and the final point share its actual transformed guard and tip. */
    private void strokeLight(Vec3 root, Vec3 tip, double t, boolean hand) {
        double power=fade(t,193,217)*(1-fade(t,232,237.5));
        double size=root.distanceTo(tip);
        if(size<.0005 || power<.003)return;
        Vec3 axis=tip.subtract(root).scale(1/size);
        Vec3 side=f.side(root,axis), across=side.cross(axis);
        double swing=fade(t,218,232);
        double bloom=power*(.31+.69*fade(t,215,225));
        double flow=fade(t,215,232);
        for(int k=-1;k<=1;k++) {
            Vec3 prev=null,half=null;
            double alpha=0,u0=0;
            for(int i=0;i<=27;i++){
                double v=i/27., edge=fade(v,0,.115)*(1-fade(v,.89,1));
                double phase=7.3*v-.32*t+k*.7;
                double run=bell(v,flow,.165);
                double off=k*(.046+.032*Math.sin(phase)+.014*Math.cos(phase*2.2));
                double taper=1-fade(v,.66,1);
                Vec3 point=root.lerp(tip,v).add(side.scale(off*size*taper))
                        .add(across.scale(k*size*.027*Math.cos(phase)*taper));
                Vec3 h=side.scale(size*(k==0?.018:.010)*(.52+.54*edge+.61*run));
                double a=edge*power*(k==0?.97:.50+.22*Math.sin(phase))*(.79+.55*run);
                double u=v*1.7-.093*t;
                if(prev!=null){
                    strip(VEIL,prev,point,half.scale(5.8),h.scale(5.8),u0,u,AMBER,.72*alpha,.72*a);
                    strip(LINE,prev,point,half.scale(1.4),h.scale(1.4),0,1,k==0?WHITE:YELLOW,alpha,a);
                    strip(FINE,prev,point,half,h,0,1,WHITE,alpha,a);
                }
                prev=point;half=h;alpha=a;u0=u;
            }
        }
        // One moving knot, then a sharply timed crest on the last blade sample.
        Vec3 knot=root.lerp(tip,.035+.955*flow);
        glow(knot,.26*size,.34*size,YELLOW,.59*bloom);
        star(knot,.27*size,-.25-.41*swing,WHITE,.73*bloom);
        double contact=bell(t,231.5,1.57);
        star(tip,size*.50,.23,WHITE,.93*contact);
        for(int i=0;i<(hand?21:37);i++) {
            double phase=frac(.079*t+variation(i+322));
            double start=variation(i+141), arc=(.058+.17*phase)*(1-.53*swing);
            double v=frac(.054*t+variation(i+112));
            Vec3 edge=radial(side,across,2.39996*i+.19*t);
            Vec3 point=root.lerp(tip,v).add(edge.scale(size*arc*(.52+start)));
            double a=power*Math.sin(Math.PI*v)*Math.sin(Math.PI*phase);
            sprite(STREAK,point,axis.scale(size*(.022+.079*start)),side.scale(.009*size),CREAM,a);
            if(i%4==1)star(point,size*(.042+.048*start),.31+i,WHITE,.89*a);
        }
        if(hand && t>=217)handTrail(root,tip,t,power);
    }

    /** Sample the actual first-person sockets. A short pair of trailing ribbons
     * remains readable when a vertical cut projects to a very narrow line. */
    private void handTrail(Vec3 root,Vec3 tip,double t,double power) {
        var q=handCuts;
        if(!q.isEmpty() && (t<q.peekLast().tick || t-q.peekLast().tick>2.4
                || q.peekLast().base.distanceToSqr(root)>1.25))q.clear();
        while(!q.isEmpty() && t-q.peekFirst().tick>4.4)q.removeFirst();
        if(q.isEmpty() || t-q.peekLast().tick>=.26)q.addLast(new Key(t,root,tip));
        if(q.size()<3)return;
        for(int k=-1;k<=1;k+=2) {
            Vec3 previous=null,half=null;
            double last=0,tex=0;
            for(var frame:q){
                double a=(t-frame.tick)/4.4;
                double length=frame.base.distanceTo(frame.tip);
                double wave=Math.sin(Math.PI*a);
                double op=power*fade(frame.tick,218,225)*wave*(1-a);
                double bend=(.038+.082*wave)*k*length*(1-fade(t,230,236));
                Vec3 p=frame.base.lerp(frame.tip,.57+.19*a).add(f.right.scale(bend));
                Vec3 h=frame.tip.subtract(frame.base).scale(.39*wave).add(f.right.scale(.041*k*length*wave));
                if(previous!=null){
                    strip(SILK,previous,p,half,h,tex,a*1.5,AMBER,last*.62,op*.62);
                    strip(FINE,previous,p,half.scale(.60),h.scale(.60),0,1,CREAM,last*.81,op*.81);
                }
                previous=p;half=h;last=op;tex=a*1.5;
            }
        }
    }

    private void bladeLight(Vec3 root,Vec3 tip,double t,boolean hand){
        if(t>96 && t<=236)ascent(root,tip,t,hand);
        double charged=fade(t,146,157)*(1-fade(t,231,237));
        if(t>193 && t<238)strokeLight(root,tip,t,hand);
        if(charged<.005)return;
        double length=tip.distanceTo(root);
        Vec3 axis=tip.subtract(root).normalize(),side=f.side(root,axis);
        for(int k=-1;k<=1;k+=2){
            Vec3 previous=null,half=null;
            double op=0;
            for(int j=0;j<=24;j++){
                double u=j/24.,swell=Math.sin(Math.PI*u);
                double width=length*(.059+.021*swell+.009*Math.sin(u*9-.23*t+k));
                Vec3 p=root.lerp(tip,u).add(side.scale(k*width*(1-fade(u,.72,1))));
                Vec3 h=side.scale(length*(.02+.037*swell));
                double alpha=charged*fade(u,0,.11)*(1-fade(u,.91,1));
                double v=u*1.7-t*.057;
                if(previous!=null){
                    strip(VEIL,previous,p,half.scale(2.03),h.scale(2.03),v-1.7/24,v,YELLOW,.6*op,.6*alpha);
                    strip(FINE,previous,p,half,h,0,1,CREAM,op,alpha);
                }
                previous=p;half=h;op=alpha;
            }
        }
        if(hand){
            double strength=bell(t,221,5)*.52;
            Vec3 p=root.lerp(tip,.18);
            Vec3 a=radial(f.right,f.up,-.32),b=radial(f.right,f.up,Math.PI*.5-.32);
            sprite(STREAK,p,a.scale(length*.67),b.scale(length*.03),WHITE,strength);
        }
    }

    // The hand uses its own projection. Both passes share the same optical profile and clock.
    private void ascent(Vec3 guard,Vec3 tip,double t,boolean hand){
        double open=fade(t,102.25,107.4),turn=fade(t,153,182);
        double power=fade(t,99,104.4)*(1-fade(t,232,236));
        double pulse=bell(t,103.85,3.02),second=bell(t,150.7,4.8);
        double size=guard.distanceTo(tip);
        if(size<.001)return;
        Vec3 blade=tip.subtract(guard).normalize();
        Vec3 axis=hand?blade:UP.lerp(blade,turn).normalize();
        Vec3 across=f.side(guard,axis);
        Vec3 depth=axis.cross(across);
        Vec3 origin=guard.lerp(tip,hand?.048:.73);
        fountain(origin,axis,across,t,size,hand);
        if(power<.003 && pulse<.003)return;
        double scale=hand?size:.97;
        double reach=scale*(hand?2.45:54)*open;
        double spread=scale*(hand?.15:1.63)*(.24+.76*open)*(1+.16*fade(t,215,231));
        double angle=.24+.077*Math.sin(t*.056);
        Vec3 h=radial(f.right,f.up,angle),v=radial(f.right,f.up,angle+Math.PI/2);
        double radius=hand?.94*size:Math.min(8.8,guard.distanceTo(f.camera)*1.27);
        Vec3 socket=guard.lerp(tip,hand?.088:.60);
        double light=pulse+.47*second+.52*bell(t,230,2.8);
        sprite(FLARE,socket,h.scale(radius),v.scale(radius*.55),WHITE,light*(hand?.67:.82));
        sprite(STREAK,socket,h.scale(radius*1.33),v.scale(radius*.052),CREAM,.91*light);
        if(!hand)glow(socket,.47*radius,.32*radius,YELLOW,.34*light);
        if(reach<.002)return;
        // A narrow white column opens first. The warmer blades peel off at different heights.
        Vec3 prior=null,width=null;
        double op=0,tex=0;
        int steps=hand?22:33;
        for(int i=0;i<=steps;i++){
            double s=Math.pow((double)i/steps,1.77),z=s*reach;
            double m=z/(hand?size*.34:3.97);
            double grow=1-Math.exp(-m);
            double taper=1-.56*fade(s,.45,1);
            double w=spread*(.19+grow*.97)*taper*(1+.052*Math.sin(.67*m-.45*t));
            Vec3 p=origin.add(axis.scale(z));
            Vec3 half=across.scale(w);
            double a=power*fade(s,0,.036)*(1-fade(s,.57,1))*(hand?.8:1);
            double u=s*(hand?2.1:4.4)-t*.061;
            if(prior!=null){
                strip(LINE,prior,p,width.scale(3.43),half.scale(3.43),tex,u,AMBER,op*.38,a*.38);
                strip(VEIL,prior,p,width.scale(1.85),half.scale(1.85),tex,u,YELLOW,op*.84,a*.84);
                strip(CORE,prior,p,width,half,tex,u,WHITE,op,a);
                strip(FINE,prior,p,width.scale(.73),half.scale(.73),tex,u,WHITE,op,a);
            }
            prior=p;width=half;op=a;tex=u;
        }
        int blades=hand?8:13;
        for(int k=0;k<blades;k++){
            double seed=variation(k+82),phase=k*2.399963+.054*t;
            double length=reach*(.38+.61*seed);
            double distance=spread*(.86+2.56*frac(k*.718+.31));
            double drift=.23+.47*seed;
            double scroll=.029+.033*seed;
            double wave=.18*seed+.35;
            double start=frac(k*.417+.27)*.13;
            double tex0=0,energy=0;
            Vec3 prev=null,prevWidth=null;
            int n=hand?13:23;
            for(int j=0;j<=n;j++){
                double s=Math.pow((double)j/n,1.55),z=length*s;
                double m=z/(hand?size*.37:4.2);
                double unfold=1-Math.exp(-m*(1.3+.84*seed));
                double theta=phase+drift*m*.42+.2*Math.sin(m*.81-.26*t+k);
                double flare=distance*unfold*(.59+.37*s+.24*Math.sin(m*wave+k-.19*t));
                Vec3 d=radial(across,depth,theta);
                // In item space keep the strips close to the blade plane and clear of the near plane.
                if(hand)d=across.scale(((k&1)==0?1:-1)*(.81+.19*Math.cos(theta))).add(depth.scale(.028*Math.sin(theta)));
                Vec3 p=origin.add(axis.scale(z)).add(d.scale(flare));
                Vec3 half=across.scale(spread*(.12+.43*seed)*(.17+.96*unfold)*(1-.62*s));
                double a=power*fade(s,0,.038+start*.26)*(1-fade(s,.47+.28*seed,1));
                if(hand)a*=.77;
                double u=s*2.21+seed-t*scroll;
                if(prev!=null){
                    strip(VEIL,prev,p,prevWidth,half,tex0,u,k%4==0?WHITE:YELLOW,energy*.82,a*.82);
                    strip(FINE,prev,p,prevWidth.scale(.69),half.scale(.69),0,1,k%5==0?AZURE:CREAM,energy*.89,a*.89);
                }
                prev=p;prevWidth=half;energy=a;tex0=u;
            }
        }
        // Staggered rising chips and a pressure wave moving up the column.
        for(int i=0;i<(hand?22:68);i++){
            double seed=frac(i*.41771+.27),u=frac(i*.682139+t*(.017+.027*seed));
            double z=reach*(hand?.5:.46)*u*u;
            double angle0=i*2.39996+t*.036;
            Vec3 d=hand?across.scale((i&1)==0?1:-1):radial(across,depth,angle0);
            Vec3 p=origin.add(axis.scale(z)).add(d.scale(spread*(.4+2.72*seed)*Math.sqrt(u)));
            double l=scale*(hand?.019:.21)*(.45+1.17*seed);
            double a=power*Math.sin(Math.PI*u);
            sprite(SHARD,p,axis.scale(l),across.scale(l*.17),i%6==0?AZURE:WHITE,a*.83);
            sprite(STREAK,p.add(axis.scale(-l)),axis.scale(l*3.4),across.scale(l*.22),YELLOW,.83*a);
        }
        if(!hand){
            for(int i=0;i<2;i++){
                double u=fade(t,103+i*12,132+i*12);
                if(u>0 && u<1){
                    double r=(1+u*6)*spread;
                    curl(origin.add(axis.scale(reach*u*.51)),axis,across,depth,r,.93,
                            .037*t+3.1*i,5.74,.35+.32*u,CREAM,power*Math.sin(Math.PI*u)*.91,.036*t);
                }
            }
        }
    }

    /** The propagating pressure edge stays in the plane that was actually struck. */
    private void wave(Vec3 center,Vec3 normal,Vec3 a,Vec3 b,double radius,double breadth,double time,double energy){
        if(energy<.008)return;
        Vec3 last=null,half=null;
        double old=0;
        int n=112;
        for(int j=0;j<=n;j++){
            double u=(double)j/n,alpha=TAU*u;
            Vec3 dir=radial(a,b,alpha);
            double ripple=Math.sin(7*alpha-time*.12)*.53+Math.sin(13*alpha+time*.26)*.24;
            Vec3 pos=center.add(dir.scale(radius*(1+.018*ripple))).add(normal.scale(.34+.36*ripple));
            Vec3 w=dir.scale(.46*breadth).add(normal.scale(breadth*(.61+.26*ripple)));
            double light=energy*(.71+.23*Math.sin(4*alpha+time*.09)+.06*Math.cos(19*alpha));
            if(last!=null){
                double uv=u*8-time*.046;
                strip(CREST,last,pos,half,w,uv-8./n,uv,YELLOW,old,light);
                strip(FINE,last,pos,half.scale(.43),w.scale(.43),0,1,WHITE,old,light);
            }
            last=pos;half=w;old=light;
        }
    }

    private void detonation(Vec3 foot,Vec3 axis,Vec3 a,Vec3 b,double t,double energy){
        double birth=fade(t,0,2.2),run=1-Math.pow(1-fade(t,0,21),.75);
        double flash=energy*birth*(1-fade(t,5,21));
        if(flash<.005)return;
        Vec3 epicentre=foot.add(axis.scale(1.47));
        double r=2.5+27*run;
        double height=1+13.8*Math.sin(Math.PI*fade(t,0,20));
        // The crest folds into a round lip. Both halves exist in three dimensions, including from above.
        Vec3 last=null,half=null;
        double old=0;
        for(int j=0;j<=96;j++){
            double u=j/96.,angle=TAU*u;
            Vec3 d=radial(a,b,angle);
            double slope=.94+.086*Math.sin(5*angle+.32*t)+.043*Math.sin(8*angle-.24*t);
            Vec3 p=foot.add(d.scale(r*.73*slope)).add(axis.scale(height*.51));
            Vec3 w=axis.scale(height*.57*slope).subtract(d.scale(r*.33));
            double op=flash*(.49+.23*Math.sin(4*angle+.2*t));
            if(last!=null){
                double v=6*u-.03*t;
                strip(SHELL,last,p,half,w,v-6./96,v,CREAM,old,op);
            }
            last=p;half=w;old=op;
        }
        for(int k=0;k<25;k++){
            double seed=variation(k+31),local=t-1.4*seed;
            if(local<=0)continue;
            Vec3 d=radial(a,b,2.39996*k);
            Vec3 direction=d.scale(.77+.35*frac(k*.367)).add(axis.scale(.16+1.47*seed)).normalize();
            double extent=(16+23*variation(59+k))*fade(local,0,6+3*seed);
            double tail=fade(local,7,21);
            Vec3 from=epicentre.add(direction.scale(tail*extent));
            Vec3 to=epicentre.add(direction.scale(extent));
            Vec3 w=f.side(from,direction).scale((.64+2.22*seed)*(1-tail));
            double alpha=flash*(1-tail);
            strip(LANCE,from,to,w,w.scale(.56),0,1,k%5==0?WHITE:YELLOW,alpha,alpha);
            strip(STREAK,from,to,w.scale(.18),w.scale(.29),0,1,WHITE,alpha,alpha);
        }
    }

    /** Project a broad, streaked shaft onto the impact axis. The silhouette and
     * orbit are purely visual. Terrain still uses the original server bounds. */
    private void solarPillar(Vec3 foot, Vec3 axis, Vec3 a, Vec3 b, double t, double energy) {
        double open = fade(t, .6, 7.5);
        double dim = fade(t, 35, 64);
        double strength = energy * (1-dim) * fade(t,0,3.6);
        if(strength<.005) return;
        double radius = (3.1+10.4*open)*(1-.61*dim);
        double height = (5.+75.*open)*(1-.4*dim);
        Vec3 transverse = f.side(foot,axis);
        Vec3 prev = foot, old = transverse.scale(radius*1.18);
        double previousAlpha = 0;
        // The tight amber edge shades into a broad, hotter column at the back.
        for(int j=1;j<=28;j++) {
            double u = j/28.;
            double width = radius*(.87 + .32*Math.exp(-u*12.)+.045*Math.sin(14*u-.22*t));
            Vec3 p = foot.add(axis.scale(u*height));
            Vec3 h = transverse.scale(width);
            double alpha = strength*fade(u,0,.048)*(1-fade(u,.55,1));
            double v = u*2.23-.058*t;
            strip(LINE,prev,p,old.scale(2.33),h.scale(2.33),0,1,AMBER,.46*previousAlpha,.46*alpha);
            strip(VEIL,prev,p,old.scale(1.68),h.scale(1.68),v-2.23/28,v,YELLOW,.91*previousAlpha,.91*alpha);
            strip(CORE,prev,p,old,h,v-2.23/28,v,0xffda48,previousAlpha,alpha);
            strip(LINE,prev,p,old.scale(.68),h.scale(.68),0,1,CREAM,.82*previousAlpha,.82*alpha);
            prev=p;old=h;previousAlpha=alpha;
        }
        // Crossed curtains keep a round foot when viewed from the side or above.
        for(int k=0;k<26;k++){
            double seed=variation(k+604);
            double angle=k*2.399963+.029*t;
            Vec3 d=radial(a,b,angle);
            Vec3 start=foot.add(d.scale(radius*(.31+.5*seed)));
            Vec3 end=foot.add(axis.scale(height*(.43+.53*variation(k+314))))
                    .add(d.scale(radius*(.49+.55*seed)));
            Vec3 half=f.side(start,axis).scale(radius*(.17+.23*variation(k+256)));
            double uv=-t*(.024+.039*seed);
            double alpha=strength*(.63+.23*Math.cos(angle+t*.13));
            Vec3 join=start.lerp(end,.055);
            int color=k%4==0?CREAM:AMBER;
            strip(VEIL,start,join,half.scale(.64),half,uv,uv+.1155,color,0,alpha);
            strip(FINE,start,join,half.scale(.27),half.scale(.53),uv,uv+.1155,YELLOW,0,alpha);
            strip(VEIL,join,end,half,half.scale(.54),uv+.1155,uv+2.1,color,alpha,0);
            strip(FINE,join,end,half.scale(.53),half.scale(.18),uv+.1155,uv+2.1,YELLOW,alpha,0);
        }
        double u=fade(t,2.5,36);
        double life=strength*fade(u,0,.065)*(1-fade(u,.53,1));
        Vec3 center=foot.add(axis.scale(4.4+24.*u));
        double orbit=radius*(.85+1.72*u);
        if(life>.006) {
            wave(center,axis,a,b,orbit,1.9,t,life*.53);
            for(int k=0;k<204;k++){
                double v=variation(k+179);
                double theta=k*2.39996+.017*t;
                Vec3 p=center.add(radial(a,b,theta).scale(orbit+(v-.5)*(1.4+6*u)))
                        .add(axis.scale((variation(k+55)-.5)*(1.5+5*u)+1.25*Math.sin(4*theta+t*.18)));
                double span=.13+.37*v;
                glow(p,span*3.3,span*3.3,AMBER,.78*life);
                if(k%6==0)star(p,span*4,.47+v,CREAM,life);
                else sprite(SHARD,p,f.right.scale(span),f.up.scale(.69*span),WHITE,life);
            }
        }
        wave(foot.add(axis.scale(.43)),axis,a,b,radius*1.58,2.3,t,strength);
    }

    private void crown(ExcaliburEffects.Effect cue,double t){
        boolean solid=cue.hitFace()!=null;
        Vec3 axis=ExcaliburImpact.axis(cue.hitFace());
        Vec3 normal=solid?Vec3.atLowerCornerOf(cue.hitFace().getNormal()):axis;
        Vec3 a=axis.cross(Math.abs(axis.y)<.87?UP:new Vec3(1,0,0)).normalize(),b=axis.cross(a);
        Vec3 foot=cue.end().add(normal.scale(ExcaliburImpact.FOOT_OFFSET));
        double distance=f.camera.distanceTo(foot);
        double energy=(.11+.89*fade(distance,.68,9))*(1-fade(t,44,68));
        if(energy<.003)return;
        Vec3 center=foot.add(axis.scale(2.04));
        double burst=(.74*bell(t,.05,1.29)+bell(t,3.58,3.25))*energy;
        double glare=(1-fade(t,12,31))*energy;
        double r=6.8+32*fade(t,.12,6.8);
        glow(center,r,r*.79,YELLOW,.53*burst);
        glow(foot.add(axis.scale(3)),32,13,AMBER,glare*.53);
        Vec3 x=radial(f.right,f.up,.132),y=radial(f.right,f.up,.132+Math.PI*.5);
        sprite(FLARE,center,x.scale(r*1.36),y.scale(r*.97),WHITE,burst);
        sprite(STREAK,center,x.scale(r*2.35),y.scale(1.42),CREAM,burst);
        if(t<22)detonation(foot,axis,a,b,t,energy);
        solarPillar(foot,axis,a,b,t,energy);
        Vec3 wa=normal.cross(Math.abs(normal.y)<.87?UP:new Vec3(1,0,0)).normalize(),wb=normal.cross(wa);
        for(int i=0;i<3;i++){
            double local=t-2-i*3.89;
            double u=1-Math.pow(1-Math.min(1,Math.max(0,local/(24+i*4.5))),2);
            double radius=1+u*(44.-i*4.7);
            double alpha=energy*fade(local,0,2.5)*(1-fade(u,.63,1));
            wave(foot.add(normal.scale(i*.87)),normal,wa,wb,radius,2.3-i*.27,t,alpha);
        }
        for(int k=0;k<32;k++){
            double seed=variation(k+152);
            double u=fade(t,3+seed*7,41+seed*16);
            double power=energy*fade(u,0,.11)*(1-fade(u,.28,1));
            if(power<.004)continue;
            Vec3 d=radial(wa,wb,k*2.39996);
            Vec3 p=foot.add(d.scale(4+u*21+4*seed)).add(normal.scale(1.1+u*(2+4*seed)));
            double w=3+6*u+2.1*seed;
            sprite(HAZE,p,f.right.scale(w),f.up.scale(w*.65),solid?0xffb252:0xffebaa,power*.31);
        }
        for(int i=0;i<148;i++){
            double seed=variation(i+19),start=variation(i+291)*(i%4==0?26:8);
            double age=t-start;
            if(age<=0)continue;
            Vec3 dir=radial(a,b,2.39996*i);
            double drift=.46+1.12*seed,vy=.82+1.62*variation(i+538);
            double z=age*vy-.028*age*age;
            if(z<0)continue;
            double alpha=energy*fade(age,0,1.8)*(1-fade(age,13,33+13*seed))*fade(z,0,.86);
            if(alpha<.008)continue;
            Vec3 p=foot.add(dir.scale(drift*age)).add(axis.scale(z));
            Vec3 velocity=dir.scale(drift).add(axis.scale(vy-.056*age));
            Vec3 width=f.side(p,velocity);
            double l=(.16+.39*seed)*(1-fade(age,8,37));
            if(i%6==0)star(p,1.3+seed*.66,.16,CREAM,alpha);
            else sprite(SHARD,p,velocity.scale(l),width.scale(.16),i%9==0?AZURE:YELLOW,alpha);
            sprite(STREAK,p.subtract(velocity.scale(l*1.6)),velocity.scale(l*4),width.scale(.18),CREAM,alpha);
        }
    }

}

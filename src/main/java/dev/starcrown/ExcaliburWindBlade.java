package dev.starcrown;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static dev.starcrown.ExcaliburWindMesh.*;

/** The grip is opaque. Its missing blade is drawn entirely from the two live OBJ sockets. */
public final class ExcaliburWindBlade {
    private static final MultiBufferSource.BufferSource LATE=MultiBufferSource.immediate(new BufferBuilder(131072));
    private static final Map<Long, Cast> PENDING=new java.util.LinkedHashMap<>();
    private static boolean resolved;
    private record Cast(Vec3 root,Vec3 tip,Vec3 side,Vec3 feet,boolean close,boolean left,boolean hidden,
                        double time,double hold,double windAge,double cut,double twist,double opacity,double peel,double gold,double glow,double mana,
                        double solar,double sweepAge,double cover,boolean ready,Matrix4f projection) {}

    private static final Map<Long, ExcaliburSweep> SWEEPS=new HashMap<>();
    private static final Matrix4f VIEW=new Matrix4f(), INV=new Matrix4f();
    private static Vec3 camera=Vec3.ZERO;
    private final ExcaliburWindMesh mesh;
    private final Vec3 root, line, axis, u, v;
    private final double size, time, power, swing, width, visibility;
    private final boolean first;
    private final int handed;
    static Vec3 releasePoint(int owner,boolean left,long contact,Vec3 aim) {
        long key=((long)owner<<2)|(left?2L:0L);
        var trail=SWEEPS.get(key);
        return trail==null?null:trail.release(contact,aim);
    }

    static void beginWorld(Matrix4f view, Vec3 eye) {
        camera=eye;
        VIEW.set(view);
        INV.set(view).invert();
        double now=ExcaliburVisuals.beamClock();
        SWEEPS.values().removeIf(s->s.expired(now));
    }

    static void beginFrame() { PENDING.clear(); resolved=false; }
    static void reset() { SWEEPS.clear(); beginFrame(); }

    static void finishFrame() {
        resolved=true;
        if(PENDING.isEmpty())return;
        try(VfxRenderState saved=new VfxRenderState()){
            RenderSystem.setShaderColor(1,1,1,1);
            for(var entry:PENDING.entrySet()) {
                Cast cast=entry.getValue();
                ExcaliburWorldLight.windProjection(cast.projection,cast.close);
                render(LATE,entry.getKey(),cast);
                LATE.endBatch(AIR);
            }
        }finally{
            ExcaliburWorldLight.windProjection(null,false);
            PENDING.clear();
        }
    }
    private static Vec3 pos(Matrix4f m,double x,double y,double z){
        Vector3f p=m.transformPosition((float)x,(float)y,(float)z,new Vector3f());
        return new Vec3(p.x,p.y,p.z);
    }

    public static void draw(LivingEntity bearer,ItemStack stack,ItemDisplayContext display,boolean left,
                            PoseStack pose,MultiBufferSource buffers){
        if(!(stack.getItem() instanceof ExcaliburItem) || bearer==null || ShaderPackCompat.shadowPass())return;
        boolean close=display.firstPerson();
        if(!close && display!=ItemDisplayContext.THIRD_PERSON_RIGHT_HAND && display!=ItemDisplayContext.THIRD_PERSON_LEFT_HAND)return;
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.level!=bearer.level() || !bearer.isAlive())return;
        var hand=left==(bearer.getMainArm()==HumanoidArm.LEFT)?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;
        boolean hidden=ExcaliburItem.isConcealed(stack);
        long key=((long)bearer.getId()<<2)|(left?2:0)|(close?1:0);
        float partial=mc.getFrameTime();
        double twist=-1, windAge=-1;
        for(var active:ExcaliburVisuals.activeEffects()){
            if(active.cue().owner()!=bearer.getId())continue;
            var k=active.cue().kind();
            if(k==ExcaliburEffects.Kind.WIND)windAge=active.age(mc.level.getGameTime())+partial;
            if((hidden && k==ExcaliburEffects.Kind.VEIL && active.cue().strength()==0)||(!hidden && k==ExcaliburEffects.Kind.REVEAL)){
                twist=(active.age(mc.level.getGameTime())+partial)/k.ticks;
            }
        }
        boolean guard=bearer.isUsingItem() && bearer.getUsedItemHand()==hand && ExcaliburItem.guarding(stack);
        boolean returning=windAge<0 && !guard && hand==InteractionHand.MAIN_HAND && !ExcaliburItem.invoking(stack)
                && bearer.getOffhandItem().isEmpty();
        double linger=returning && bearer instanceof net.minecraft.world.entity.player.Player player
                ? ExcaliburMotion.guardReturn(player,partial):-1;
        if(guard || windAge>=7.5 || bearer.swinging || ExcaliburItem.invoking(stack))windAge=-1;
        double peel=ExcaliburItem.unsealing(stack) && bearer instanceof net.minecraft.world.entity.player.Player player
                && ExcaliburChargePose.chantHand(player)==hand ? ExcaliburChargePose.chargeAge(player,partial):-1;
        if (hidden) peel = ExcaliburUnseal.closing(bearer, stack);
        double gold=!hidden && bearer instanceof net.minecraft.world.entity.player.Player player
                ? ExcaliburGleam.phase(player,hand,partial):0;
        double glow=gold>0 && bearer instanceof net.minecraft.world.entity.player.Player player
                ? ExcaliburGleam.pulse(player,hand,partial):0;
        double mana=bearer instanceof net.minecraft.world.entity.player.Player player
                ? ExcaliburMotion.manaAge(player,hand,partial):-1;
        var player=bearer instanceof net.minecraft.world.entity.player.Player p?p:null;
        double solar=player==null?-1:ExcaliburGleam.charge(player,hand,partial);
        double sweepAge=player==null || solar>=0?-1:ExcaliburGleam.cutAge(player,hand,partial);
        if(sweepAge>=0 && sweepAge<12) {
            double held=ExcaliburGleam.preparation(player,hand);
            solar=ExcaliburGleam.tier(player,hand)==3?Math.max(30,held):held;
        }
        boolean ready=player==mc.player && ExcaliburCombatClient.mana()==100 && !ExcaliburItem.invoking(stack);
        double cover=hidden || gold>0 || ExcaliburItem.invoking(stack)?-1:
                ExcaliburItem.revealLeft(stack,bearer.level().getGameTime())-partial;
        if(solar>=0){guard=false;linger=0;windAge=-1;}
        boolean striking=mana>=0 && mana<12 || sweepAge>=0 && sweepAge<12;
        if(!striking)SWEEPS.remove(key);
        if(!ready && cover<0 && solar<0 && linger<=0 && windAge<0 && !striking && gold<=0 && !hidden && !guard && (twist<0 || twist>=1) && (peel<0 || peel>=ExcaliburUnseal.END))return;
        var model=mc.getItemRenderer().getModel(stack,bearer.level(),bearer,bearer.getId()+display.ordinal());
        Vec3 base,tip,side;
        pose.pushPose();
        try {
            model.applyTransform(display,pose,left);
            var m=pose.last().pose();
            base=pos(m,0,.167382,0);
            tip=pos(m,0,1.210300,0);
            side=pos(m,.12,.167382,0).subtract(base).normalize();
        }finally{pose.popPose();}
        if(base.distanceToSqr(tip)<1e-6 || !close && base.lengthSqr()>48*48)return;
        double now=ExcaliburVisuals.beamClock()+partial;
        double held=guard?bearer.getTicksUsingItem()+partial:Math.max(0,linger);
        if(guard && ExcaliburItem.instant(stack))held+=60;
        double cut=hidden && bearer.swinging && bearer.swingingArm==hand ? bearer.getAttackAnim(partial):0;
        if(striking)cut=0;
        double visible=hidden?(twist<0?1:ease(twist*2.8)):guard?.92:twist<0?0:1-ease(twist*1.7);
        // With an external pack the hand is drawn into a deferred G-buffer. Replay only air,
        // using its own exact projection, once the opaque scene has resolved. Share no pack textures.
        boolean late=ShaderPackCompat.active() && !resolved;
        Matrix4f projection=late ? new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()) : null;
        var cast=new Cast(base,tip,side,bearer.getPosition(partial),close,left,hidden,now,held,windAge,cut,twist,visible,peel,gold,glow,mana,solar,sweepAge,cover,ready,projection);
        if(late)PENDING.put(key,cast);
        else render(buffers,key,cast);
    }

    private static void render(MultiBufferSource buffers,long key,Cast cast) {
        var b=new ExcaliburWindBlade(new ExcaliburWindMesh(buffers,cast.projection!=null),cast.root,cast.tip,
                cast.side,cast.close,cast.left,cast.time,(.63*ease(cast.hold/12)+.21*ease((cast.hold-12)/18)+.16*ease((cast.hold-30)/30)),wave(cast.cut),cast.opacity);
        boolean sweep = cast.peel>=0 && cast.peel<ExcaliburUnseal.END;
        if (sweep && cast.hidden) {
            b.reseal(cast.peel);
        } else if (sweep) {
            b.unseal(cast.peel);
            if (cast.peel < 10) b.currents(1-ease(cast.peel/10));
        } else if (cast.opacity>0 && cast.hidden) b.currents(1-.69*ease(cast.hold/8));
        if(!cast.close && cast.hold>0 && cast.root.lengthSqr()<32*32)b.vortex(cast.feet,cast.hold);
        if(!sweep && cast.twist>=0 && cast.twist<1)b.switching(cast.twist,cast.hidden);
        if(cast.hold>0)b.gather(cast.hold,1);
        else if(cast.windAge>=0)b.discharge(cast.windAge);
        if(cast.gold>0)b.overflow(cast.gold,cast.glow);
        if(cast.solar>=0) {
            double age=cast.sweepAge;
            double power=1-ease((age-6.82)/2.6);
            double reach=.50*ease((cast.solar-7)/12)+.50*ease((cast.solar-19)/11);
            if(power>0)b.concentrate(cast.solar,reach,power,age<0);
            if(age>=4.55 && age<12) {
                SWEEPS.remove(key^1L);
                var trail=SWEEPS.computeIfAbsent(key,k->new ExcaliburSweep());
                // Extend the moving tip only while the stored light is on the sword.
                Vec3 edge=cast.tip.add(b.line.scale(reach*power));
                trail.draw(b.mesh,b.store(cast.root),b.store(edge),b::project,cast.time,age,cast.close,false);
            }
        } else if(cast.cover>0 && cast.cover<=100 && cast.hold<=0)b.reforming(cast.cover);
        if(cast.ready && cast.gold<=0 && !sweep)b.fullMotes();
        if(cast.mana>=0 && cast.mana<12 && cast.solar<0) {
            if(cast.mana>=4.55) {
                SWEEPS.remove(key^1L); // F5 changes projection and invalidates the old strip.
                var trail=SWEEPS.computeIfAbsent(key,k->new ExcaliburSweep());
                trail.draw(b.mesh,b.store(cast.root),b.store(cast.tip),b::project,
                        cast.time,cast.mana,cast.close,cast.hidden);
            }
            if(cast.mana<11)b.manaLight(cast.mana,cast.hidden);
        }
    }

    private void fullMotes() {
        for(int i=0;i<9;i++) {
            double t=frac(.029*time+i*.618);
            Vec3 p=point(.13+.81*seed(i+69),.045+.12*t,i*2.145+t).add(mesh.f.up.scale(t*t*.12*size));
            double r=(.004+.004*seed(17*i))*size;
            mesh.cloud(FLAKE,p,r,1.28*r,t,0xffea75,wave(t)*.89);
            mesh.cloud(HAZE,p,4*r,4*r,0,0xffb723,wave(t)*.33);
        }
    }

    // Ordinary wind leaves a few loose strands. During the final two seconds
    // the spirals re-form from the guard outwards, before the opaque veil closes.
    private void reforming(double remaining) {
        double front=ease(1-remaining/40), drift=ease((100-remaining)/9);
        for(int i=0;i<5;i++) {
            double len=.16+.84*front, offset=(1-front)*.82*frac(i*.38+time*.018);
            var silk=mesh.strip(i%2==0?WISP:THREAD,i%2==0?ICE:FOAM);
            for(int k=0;k<=18;k++) {
                double f=k/18.,h=offset+f*len;
                Vec3 p=point(h,(.07+.025*seed(i+1))*(1-.65*h*h),i*2.414+9*h-.136*time);
                silk.push(p,mesh.f.side(p,axis).scale(size*(i%2==0?.028:.012)),f,drift*(.24+.55*front)*wave(f));
            }
        }
    }

    // Nothing fan-shaped is drawn here. All five ribbons share the live OBJ
    // base and the projected long axis, including in the first-person pass.
    private void concentrate(double held,double extra,double release,boolean charging) {
        double q=ease(held/30), a=ease(held/5)*release, length=1+extra;
        double throb=.89+.11*Math.cos(.48*time);
        Vec3 edge=mesh.f.side(root.add(line.scale(.6)),axis);
        for(int i=0;i<5;i++) {
            var rail=mesh.strip(i==0?SAIL:i==1?BRUSH:THREAD,i==0?0xff8e13:i==1?0xffcc2d:0xfffbd7);
            for(int k=0;k<=26;k++) {
                double s=k/26.,r=.071*size*(1+.21*q)*(.79+.21*wave(s))*(1-ease((s-.83)/.17));
                Vec3 center=root.add(line.scale(length*s));
                Vec3 at=center.add(edge.scale(i==3?r:i==4?-r:0));
                double w=i==0?3.5*r:i==1?1.56*r:i==2?.7*r:.18*r;
                rail.push(at,edge.scale(w),s,a*(i==0?.39:i==1?.76:.91)*throb);
            }
        }
        for(int i=0;i<4;i++) {
            var thread=mesh.strip(THREAD,i%2==0?0xffc01d:0xffffbb);
            for(int j=0;j<=14;j++) {
                double f=j/14.,t=frac(time*.026+i*.27), h=.1+.87*t+.23*(f-.5);
                Vec3 p=point(h*length,(.062+.066*(1-f))*(1-ease((h-.81)/.18)),i*2.39+7.6*h-time*.22);
                thread.push(p,mesh.f.side(p,axis).scale(.010*size),f,wave(f)*wave(t)*a);
            }
        }
        for(int i=0;i<(first?31:52);i++) {
            double t=frac(time*(.033+.02*seed(i+9))+seed(i*37)), h=(.15+.78*seed(i*9+3))*length;
            double r=(1-t)*(1-t)*(.31+.61*seed(i+1));
            Vec3 p=point(h,r+.053,i*2.394+t*2), target=root.add(line.scale(h));
            double alpha=a*wave(t)*(.45+.55*q);
            mesh.fleck(p,target.subtract(p).normalize().scale(size*(.01+.041*t)),size*.008,i%2==0?0xffbf25:0xffffbd,alpha);
            mesh.cloud(HAZE,p,size*.024,size*.024,0,0xffc529,.58*alpha);
        }
        Vec3 tip=root.add(line.scale(length));
        double flash=charging && held>=30?1-ease((held-30)/7):0;
        if(extra>.01)ExcaliburSunlight.spark(mesh,tip,size*(.045+.035*q+.19*flash),a*(.49+.31*q+.64*flash));
    }

    // The flash travels from guard to point on the same blade sockets as the
    // visible model. It does not keep a screen-space position across F5 changes.
    private void manaLight(double age,boolean hidden) {
        double gain=ease(age/2.4)*(1-ease((age-7.2)/2.75))*(first?.57:1);
        double head=.12+.88*ease(age/4.6);
        int tint=hidden?0x58d4ff:0xffc158;
        Vec3 across=mesh.f.side(root.add(line.scale(.52)),axis);
        var glow=mesh.strip(BRUSH,tint);
        var core=mesh.strip(THREAD,WHITE);
        for(int i=0;i<=14;i++) {
            double t=i/14.;
            Vec3 p=root.add(line.scale(t*head));
            glow.push(p,across.scale(.16*size),t,(.71+.29*ease((age-4.5)/1.55))*gain);
            core.push(p,across.scale(.042*size),t,gain);
        }
        double r=size*(.105+.084*wave((age-2)/4.7));
        Vec3 p=root.add(line.scale(head));
        mesh.cloud(HAZE,p,r*1.73,r*1.73,0,tint,gain*.68);
        mesh.cloud(DASH,p,r*1.48,.16*r,.19,WHITE,gain);
        mesh.cloud(DASH,p,r,.12*r,Math.PI*.5+.19,WHITE,gain);
        mesh.cloud(FLAKE,p,.28*r,.28*r,0,WHITE,gain);
    }

    private ExcaliburWindBlade(ExcaliburWindMesh mesh,Vec3 base,Vec3 tip,Vec3 side,boolean first,boolean left,
                              double clock,double power,double swing,double opacity){
        this.mesh=mesh;this.root=base;line=tip.subtract(base);
        size=line.length();axis=line.scale(1/size);u=side;v=axis.cross(side).normalize();
        this.first=first;this.power=power;this.swing=swing;time=clock;
        visibility=opacity*(first?.83:1);
        width=size*(first?1.12:1.60);handed=left?-1:1;
    }

    private Vec3 point(double h,double r,double angle){
        return root.add(line.scale(h)).add(radial(u,v,angle*handed).scale(size*r));
    }

    /** Emit along the two actual OBJ sockets, including during a strike or an F5 change. */
    private void overflow(double phase,double glow) {
        double head=phase<=1?sat(phase):sat(2-phase), tail=0;
        double span=head-tail;
        if(span<.005)return;
        double e=glow*ease(span*6);
        Vec3 broadside=mesh.f.side(root.add(line.scale(.55)),axis);
        for(int band=0;band<3;band++) {
            var halo=mesh.strip(band==2?THREAD:BRUSH,band==0?0xff940a:band==1?0xffca1f:0xffffaf);
            for(int i=0;i<=22;i++) {
                double s=i/22., h=tail+span*s;
                double r=(band==0?.55:band==1?.31:.115)*size;
                double flow=.8+.2*Math.cos(h*9-time*.29);
                halo.push(root.add(line.scale(h)),broadside.scale(r*(.75+.25*flow)),s,
                        e*flow*(band==0?.23:band==1?.46:.63));
            }
        }
        for(int k=0;k<6;k++) {
            double t=frac(time*(.019+k*.00086)+k*.17);
            var curl=mesh.strip(THREAD,k%2==0?0xfff484:0xffbc16);
            for(int i=0;i<=13;i++) {
                double s=i/13.,h=t*1.38-.41+s*.36, angle=k*2.326+h*2.4+time*.045;
                double w=.054+.025*wave(t)+.012*wave(s);
                Vec3 p=point(h,w,angle);
                curl.push(p,mesh.f.side(p,axis).scale(.013*size),s,e*wave(s)*ease((h-tail)*9)*ease((head-h)*8));
            }
        }
        int count=first?84:76;
        for(int i=0;i<count;i++) {
            int n=i*19+17;
            double t=frac(time/(10+17*seed(n))+seed(n+1));
            double h=seed(n+2)*.94+.06;
            double fade=e*wave(t)*ease((head-h+.035)*22)*ease((h-tail+.035)*22);
            if(fade<.01)continue;
            double angle=seed(n+3)*TAU+t*(.5+seed(n+4));
            double r=.037+t*(.025+.075*seed(n+5))+.107*t*t;
            Vec3 p=point(h+t*.073,r,angle).add(mesh.f.up.scale(size*t*t*(.045+.16*seed(n+6))));
            double w=size*(.003+.007*seed(n+7))*(.65+.5*wave(t));
            mesh.cloud(HAZE,p,w*4.6,w*4.6,0,0xff9b00,.44*fade);
            mesh.cloud(FLAKE,p,w*1.12,w*1.35,angle,0xfff480,fade*1.35);
            if(i%7==0)ExcaliburSunlight.spark(mesh,p,w*(3.5+2*wave(t)),fade);
        }
        if(phase!=1) {
            Vec3 p=root.add(line.scale(head));
            ExcaliburSunlight.spark(mesh,p,size*.135,e);
        }
    }

    // Advect strands in the blade's own frame. The two sides of each veil turn at
    // slightly different radii. Highlights use the tangent of the live centreline.
    private Vec3 stream(int i, double h, double drift, double radius, double phase) {
        double neck = 1 - .90 * ease((h-.69)/.31);
        double swell = .8 + .21 * Math.sin(5.1*h + .087*time + i*1.87) + .09 * Math.sin(11*h - drift);
        double a = i*2.39996 + phase + (i%3 == 1 ? -1:1) * (h*(6.5+2.5*seed(i+66)) - drift
                + .40*Math.sin(4.8*h + i*.8 + time*.062) + .23*Math.sin(8.7*h-time*.073+i));
        return point(h, radius*neck*swell, a);
    }

    // Existing wind stays in continuous motion while the visible span grows
    // down the blade. Only the narrow travelling seam needs extra geometry.
    private void reseal(double age) {
        double front=ExcaliburUnseal.front(age);
        currents(1,front);
        double glow=ease((1-front)*7)*ease(age/12);
        if(glow<.001)return;
        Vec3 seam=root.add(line.scale(front));
        mesh.cloud(HAZE,seam,width*.131,width*.094,0,HONEY,.46*glow);
        mesh.cloud(DASH,seam,width*.138,width*.014,0,WHITE,.76*glow);
        for(int i=0;i<3;i++) {
            var rim=mesh.strip(i==0?THREAD:BRUSH,i==2?HONEY:WHITE);
            for(int j=0;j<=14;j++) {
                double t=j/14., a=TAU*i/3+3.7*t-.23*time;
                Vec3 p=point(front+.008+.045*t*t,.050+.023*t,a);
                rim.push(p,axis.scale(width*.011*wave(t)),t,glow*wave(t));
            }
        }
    }

    private void currents(double mix){currents(mix,0);}
    private void currents(double mix,double front){
        double alpha = visibility*mix;
        boolean far = !first && root.lengthSqr()>17*17;
        boolean near = first || root.lengthSqr()<6*6;
        int count = far ? 3 : near ? 9 : 6;
        for(int i=0;i<count;i++){
            double drift=time*(.097+.054*seed(i+74))+.51*power;
            double life=frac(time*(.022+.015*seed(i+47))+i*.618034+power*.145);
            boolean longFlow=i<3;
            double span=.26+.41*seed(i+10);
            double lo=longFlow?0:Math.max(0,life*(1+span)-span);
            double hi=longFlow?1:Math.min(1,life*(1+span));
            lo=Math.max(lo,front);
            if(hi-lo<.018)continue;
            double r=(.044+.041*seed(i+29))*(1+.21*power+.15*swing);
            double gain=alpha*(longFlow?1:.89*wave(life))*ease((1-front)*8);
            int steps=far?10:Math.max(9,(int)Math.ceil((near?45:25)*(hi-lo)));
            var veil=mesh.strip(i%2==0?SAIL:WISP,i%3==1?CYAN:ICE);
            var core=mesh.strip(i%3==1?BRUSH:THREAD,i%3==1?FOAM:WHITE);
            var split=mesh.strip(THREAD,FOAM);
            Vec3 prev=stream(i,lo,drift,r,0), p=prev, lastSide=null;
            for(int k=0;k<=steps;k++){
                double s=k/(double)steps,h=lo+(hi-lo)*s;
                Vec3 next=k==steps?p:stream(i,lo+(hi-lo)*(k+1.)/steps,drift,r,0);
                Vec3 tangent=next.subtract(prev);
                Vec3 normal=mesh.f.side(p,tangent);
                if(lastSide!=null && normal.dot(lastSide)<0)normal=normal.reverse();
                lastSide=normal;
                double w=wave(s), taper=Math.sqrt(w)*(1-.79*ease((h-.74)/.26));
                double pulse=.66+.34*Math.cos(h*13-2.2*drift+i*1.7);
                double shade=.74+.26*p.subtract(root.add(line.scale(h))).normalize().dot(p.reverse().normalize());
                double strength=gain*shade*(.62+.38*pulse)*ease(w*3.2);
                Vec3 edge=stream(i,h,drift,r*(1-.32*w),(.54+.23*pulse)*w);
                Vec3 half=normal.scale(width*(.016+.009*power+.008*swing)*taper);
                veil.edge(p.subtract(half.scale(1.25)),edge.add(half.scale(1.25)),s,strength*(.49+.17*power));
                core.push(p,half.scale(longFlow?.87:.64),s,strength*(1.08+.28*power));
                if(near && i<5)split.push(edge,half.scale(.34),s,strength*.59*wave(s));
                prev=p;p=next;
            }
        }
        if(far)return;
        // Fleeting pieces of the same flow peel into the air, keeping a curved
        // cross section even at the hand FOV. Both ends die inside the ribbon.
        for(int i=0;i<12;i++){
            double k=frac(time*(.024+seed(i+38)*.020)+seed(i+137));
            double h0=.87*k, len=.05+.16*seed(49+i), drift=time*.13+i*1.27;
            if(h0<front)continue;
            double edge=ease((h0-front)/Math.min(.071,Math.max(h0,1e-6)));
            var wisp=mesh.strip(THREAD,i%3==0?ICE:WHITE);
            Vec3 prev=stream(i,h0,drift,.078,0);
            for(int j=0;j<=8;j++){
                double s=j/8.,h=h0+len*s;
                Vec3 p=stream(i,h,drift,.078+.036*k+.013*s,.32*s*s);
                Vec3 w=mesh.f.side(p,p.subtract(prev)).scale(width*.005*wave(s));
                wisp.push(p,w,s,wave(k)*wave(s)*alpha*edge*(.66+.25*power)*(1-ease((h-.82)/.18)));
                prev=p;
            }
        }
    }

    // The intake rises from the caster's feet to the actual hilt, including left-hand grips.
    // Convert each point back into the hand pass just once. This also follows moving players.
    private void vortex(Vec3 feet,double held){
        Vec3 top=store(root.lerp(root.add(line),.38));
        if(top.distanceToSqr(feet)>16 || top.y<feet.y+.32)return;
        double strength=.34*power*ease(held/8)*ease((root.length()-.72)/1.42);
        if(strength<=.003)return;
        for(int i=0;i<6;i++){
            double phase=frac(held*(.024+.005*seed(i+4))+i*.618);
            double spin=held*.092+2.39996*i;
            double radius=.95+.56*seed(i+41);
            var skin=mesh.strip(i%2==0?WISP:SAIL,ICE);
            var curl=mesh.strip(BRUSH,FOAM);
            for(int j=0;j<=22;j++){
                double q=j/22.,k=phase*.56+.44*q;
                double theta=spin+3.98*k+2.23*q;
                double ring=radius*(1-ease(k))+.12;
                Vec3 p=feet.lerp(top,k*k).add(Math.cos(theta)*ring,.09+.12*wave(k),Math.sin(theta)*ring);
                Vec3 edge=project(p),w=project(p.add(0,(.052+.14*(1-k))*wave(q),0)).subtract(edge);
                double a=wave(phase)*wave(q)*strength;
                skin.push(edge,w,q,a*.68);
                curl.push(edge,w.scale(.38),q,a);
            }
        }
        for(int i=0;i<21;i++){
            double t=frac(held*(.025+.045*seed(i+7))+seed(i+81));
            double angle=i*2.4+t*3.7,r=(1.28+.94*seed(i+40))*(1-ease(t));
            Vec3 p=feet.lerp(top,t*t).add(r*Math.cos(angle),.08+.37*t,r*Math.sin(angle));
            Vec3 c=project(p);
            Vec3 step=project(p.add(-.076*r*Math.sin(angle),.078*t,.076*r*Math.cos(angle))).subtract(c);
            mesh.fleck(c,step,.014+.019*seed(i+41),i%4==0?ICE:WHITE,wave(t)*strength);
            if(i%5==0)mesh.cloud(PUFF,c,.46,.2,angle,ICE,wave(t)*strength*.39);
        }
    }

    // The outer crescents roll in towards the blade. Each ribbon has its own
    // axial phase, edge and wake. The view-model uses the actual hand projection.
    private void gather(double held,double gain){
        double open=ease((held-1.5)/8), pulse=wave((held-10)/5)+wave((held-28)/5)+wave((held-57)/6);
        double strength=gain*open*(.60+.40*power)*(first?.66:.91), spin=held*.215+.055*held*power;
        if(strength<.001)return;
        double aperture=(first?.25:.445)*(.72+.28*power+.13*pulse);
        Vec3 across=mesh.f.side(point(.5,0,0),axis);
        for(int i=0;i<3;i++) {
            var body=mesh.strip(i==0?SAIL:FLUX,i==0?0x509998:i==1?0x83ded6:0xeefffa);
            for(int j=0;j<=20;j++) {
                double s=j/20.,a=7*s-spin;
                Vec3 p=point(s*1.05,.008*i*Math.sin(s*5),a);
                double width=(i==0?.21:i==1?.126:.034)*size*(1-.52*s);
                body.push(p,across.scale(width),s,strength*(i==2?.98:.82));
            }
        }
        int count=first?5:7;
        for(int k=0;k<count;k++){
            double life=frac(held*.038+k*.618034),h=1-life;
            double z=.07+1.07*h, radius=aperture*(.23+.92*h*h);
            double angle=spin+2.40*k+life*3.0;
            double alpha=Math.sqrt(wave(life))*strength;
            var sheet=mesh.strip(CREST,k%3==1?0x67c2bf:0x92dcd5);
            var lip=mesh.strip(FLUX,k%3==1?0xc8fff5:0xf2fffe);
            var veil=mesh.strip(SAIL,0x4c868b);
            for(int j=0;j<=23;j++) {
                double s=j/23.,swell=Math.sqrt(wave(s));
                double a=angle+s*(3.87+.65*seed(k+28));
                double x=z+(.5-s)*(.27+.14*h)+.04*Math.sin(a*2);
                double r=radius*(1.12-.23*s+.07*Math.sin(a*2.0+spin*.65));
                Vec3 inside=point(x-.055*swell,r*(1-.34*swell),a-.19*swell);
                Vec3 outside=point(x+.088*swell,r*(1+.16*swell),a+.09*swell);
                Vec3 p=inside.lerp(outside,.77), width=outside.subtract(inside);
                sheet.edge(inside,outside,s,alpha*(.79-.31*h));
                veil.push(p,width.scale(1.05),s,alpha*.48);
                lip.push(p,width.scale(.46),s,alpha*(.94-.32*h));
            }
        }
        for(int i=0;i<(first?21:41);i++){
            double t=frac(held*(.042+seed(19+i)*.021)+seed(12+i));
            double a=i*2.39996+4.1*t+held*.069, r=aperture*(.92+.55*seed(i+55))*(1-t)+.043;
            double h=1.21-.99*t+.18*seed(i+32);
            Vec3 p=point(h,r,a),d=point(h-.042,r*.94,a+.132).subtract(p);
            double alpha=wave(t)*strength;
            mesh.fleck(p,d.scale(.54),size*.009,i%4==0?WHITE:0xd6fff9,alpha);
            if(i%4==0)mesh.cloud(AURA,p,.091*size,.079*size,a,0x69c2bd,.43*alpha);
        }
        Vec3 p=point(.095,0,0);
        double scale=size*(.19+.06*pulse);
        mesh.cloud(AURA,p,scale,scale,0,0x53b5b5,.53*strength);
        mesh.cloud(AURA,p,scale*.48,scale*.38,0,0xcffff9,strength);
        mesh.cloud(DASH,p,scale*1.17,scale*.071,.24,0xfcfffd,strength*(.28+.7*pulse));
    }

    // Gold is a short contact accent tied to the live item, not a second beam.
    private void discharge(double age){
        double light=(1-ease((age-2.4)/4.3))*(first?.55:1.0);
        if(light<=.001)return;
        double out=ease(age/2.25),h=.15+.84*out;
        Vec3 across=mesh.f.side(point(.5,0,0),axis);
        var aura=mesh.strip(FLUX,0xff9609);var core=mesh.strip(BRUSH,0xffffa6);
        for(int i=0;i<=16;i++){
            double s=i/16.;Vec3 p=point(s*h,0,0);
            aura.push(p,across.scale(.128*size),s,light);
            core.push(p,across.scale(.054*size),s,light);
        }
        Vec3 k=point(.08,0,0), end=point(h,0,0);
        double r=size*(.226+.11*wave(age/4));
        mesh.cloud(AURA,k,r,r,0,0xff8209,light);
        mesh.cloud(AURA,k,r*.53,r*.53,0,0xffdf36,light);
        mesh.cloud(FLAKE,k,r*.27,r*.26,.69,0xffffbc,light);
        mesh.cloud(DASH,k,r*1.22,r*.109,.26,0xffec89,light);
        mesh.cloud(AURA,end,r*.67,r*.61,0,0xffbf19,light);
        for(int i=0;i<18;i++){
            double l=age/(3.6+2.2*seed(i+31));if(l>=1)continue;
            double a=i*2.39, radius=l*(.25+.23*seed(i+38));
            Vec3 p=point(.08+l*seed(114+i)*.42,radius,a);
            mesh.fleck(p,p.subtract(k).scale(.24),size*.012,0xffdd61,light*wave(l));
        }
    }


    /** Compress the veil first. Then peel it off from the same advancing plane that clips the OBJ.
     * The loose ends keep moving outside the tip while the guard catches the first gold reflection. */
    private void unseal(double age) {
        double clamp=ease(age/10), split=ease((age-9.5)/21.5), done=1-ease((age-29)/14);
        double front=ExcaliburUnseal.front(age);
        double breath=(1-ease((age-19)/14))*ease(age/9);
        double stretch=first?.82:1.27;
        // Air attached to the as-yet unrevealed part. The free edge detaches as a translucent curl.
        for(int i=0;i<8;i++){
            double start=i*2.399963+.115*age;
            double phase=(i%2==0?.9:-.86);
            var skin=mesh.strip(i%2==0?WISP:SAIL,i%3==0?CYAN:ICE);
            var line=mesh.strip(i%3==0?BRUSH:THREAD,i%2==0?FOAM:WHITE);
            for(int j=0;j<=18;j++){
                double q=j/18.,h=front+(1-front)*q,w=wave(q);
                double radius=(.062+.045*seed(i))* (1-.31*clamp)*(1-.64*q*q)+.025*breath*(1-q);
                double theta=start+phase*(q*(6.4+1.45*seed(i+43))+.18*age);
                Vec3 mid=point(h,radius,theta);
                Vec3 half=mesh.f.side(mid,axis).scale(width*(.014+.034*w));
                double alpha=Math.sqrt(w)*(.60+.34*clamp)*(1-ease((split-.7)/.3))*clamp;
                skin.push(mid,half,q,alpha*.72);
                line.push(mid,half.scale(.25),q,alpha);
            }
        }
        // Two opposing sprays travel out from the moving seam and turn backwards.
        for(int i=0;i<12;i++) {
            double k=sat((age-8.5-seed(51+i)*15)/(15+4*seed(i+36)));
            if(k<=0 || k>=1)continue;
            double sign=(i&1)==0?1:-1;
            double angle=(i&1)*Math.PI+.63*(seed(i+99)-.5)+age*.051;
            var sail=mesh.strip(SAIL,i%3==0?HONEY:ICE);
            var thread=mesh.strip(i%2==0?THREAD:BRUSH,WHITE);
            for(int j=0;j<=19;j++) {
                double q=j/19., w=wave(q);
                double lift=q*(.32+.67*k);
                double r=.053+stretch*lift*(.36+.25*seed(i))+.055*Math.sin(q*3.25);
                double h=front*(.42+.58*(1-q)) + .04 + q*(.24+.36*seed(i+11))-.5*q*q*k;
                double a=angle+sign*(1.24*k+q*2.48+.24*Math.sin(3*q));
                Vec3 p=point(h,r,a);
                Vec3 other=point(h+.08*w,r+.028*w,a+sign*.32*w);
                Vec3 side=mesh.f.side(p,axis).scale(width*(.018+.018*k)*w);
                double alpha=wave(k)*Math.sqrt(w)*done;
                sail.edge(p.subtract(side),other.add(side),q,.56*alpha);
                thread.push(p,side.scale(.6),q,.95*alpha);
            }
        }
        // A copper-white edge stays locked to the separating line, including on a left-handed grip.
        Vec3 seam=point(front,0,0);
        double flare=ease(age/10)*(1-ease((age-28)/7));
        mesh.cloud(HAZE,seam,width*.235,width*.15,0,HONEY,.78*flare);
        mesh.cloud(DASH,seam,width*(.19+.21*breath),width*.028,0,WHITE,flare);
        for(int i=0;i<3;i++){
            var halo=mesh.strip(BRUSH,i==0?WHITE:HONEY);
            for(int j=0;j<=16;j++){
                double q=j/16.,a=TAU*i/3+q*2.39-.25*age;
                Vec3 p=point(front+.016*Math.sin(a*2),.072+.054*breath,a);
                halo.push(p,axis.scale(width*.019*wave(q)),q,flare);
            }
        }
        for(int i=0;i<54;i++){
            double release=8.5+seed(i+159)*21;
            double t=(age-release)/(5.7+6*seed(i+65));
            if(t<=0 || t>=1)continue;
            double h=ExcaliburUnseal.front(release)+(.27*seed(i+4)-.16)*t;
            double r=.055+(.15+.29*seed(i+38))*t*(2-t),a=i*2.4+t*.79;
            Vec3 p=point(h,r,a);
            Vec3 d=point(h+.012,r+.024,a+.051).subtract(p);
            mesh.fleck(p,d,width*(.006+.004*seed(i+17)),i%3==0?HONEY:WHITE,wave(t));
            if(i%4==0)mesh.cloud(FLAKE,p,width*.012,width*.01,a,FOAM,wave(t));
        }
    }

    private void switching(double t,boolean sealing){
        double k=sealing?1-ease(t):ease(t);
        for(int i=0;i<7;i++){
            var ripple=mesh.strip(i%2==0?BRUSH:SAIL,sealing?FOAM:i%3==0?HONEY:WHITE);
            for(int j=0;j<=13;j++){
                double s=j/13.,a=2.4*i+3.3*s-4.2*k;
                double h=(i+.2)/7+.23*(s-.4)+.16*Math.sin(a);
                Vec3 p=point(h,.06+k*(.17+.33*s),a);
                ripple.push(p,mesh.f.side(p,axis).scale(width*.045*wave(s)),s,wave(s)*wave(t));
            }
        }
    }

    private Vec3 store(Vec3 p){return first?p:camera.add(pos(INV,p.x,p.y,p.z));}
    private Vec3 project(Vec3 p){
        if(first)return p;
        Vec3 q=p.subtract(camera);return pos(VIEW,q.x,q.y,q.z);
    }
}

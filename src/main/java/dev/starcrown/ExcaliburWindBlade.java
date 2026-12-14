package dev.starcrown;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayDeque;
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
                        double time,double hold,double cut,double twist,double opacity,double peel,Matrix4f projection) {}

    private static final Map<Long, Trace> CUTS=new HashMap<>();
    private static final Matrix4f VIEW=new Matrix4f(), INV=new Matrix4f();
    private static Vec3 camera=Vec3.ZERO;
    private static final double STEP=.25, LIFE=2.30;
    private final ExcaliburWindMesh mesh;
    private final Vec3 root, line, axis, u, v;
    private final double size, time, power, swing, width, visibility;
    private final boolean first;
    private final int handed;
    private static final class Trace {
        final ArrayDeque<Sample> nodes=new ArrayDeque<>();
        Sample last;
        double next;
    }
    private record Sample(double time, Vec3 start, Vec3 end) {}

    static void beginWorld(Matrix4f view, Vec3 eye) {
        camera=eye;
        VIEW.set(view);
        INV.set(view).invert();
        double now=ExcaliburVisuals.beamClock();
        CUTS.values().removeIf(c->c.last==null || now-c.last.time>4 || now<c.last.time-1);
    }

    static void beginFrame() { PENDING.clear(); resolved=false; }
    static void reset() { CUTS.clear(); beginFrame(); }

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
        double twist=-1;
        if(!hidden)CUTS.remove(key);
        for(var active:ExcaliburVisuals.activeEffects()){
            if(active.cue().owner()!=bearer.getId())continue;
            var k=active.cue().kind();
            if((hidden && k==ExcaliburEffects.Kind.VEIL)||(!hidden && k==ExcaliburEffects.Kind.REVEAL)){
                twist=(active.age(mc.level.getGameTime())+partial)/k.ticks;
            }
        }
        boolean guard=bearer.isUsingItem() && bearer.getUsedItemHand()==hand && ExcaliburItem.guarding(stack);
        double peel=ExcaliburItem.unsealing(stack) && bearer instanceof net.minecraft.world.entity.player.Player player
                && ExcaliburChargePose.chantHand(player)==hand ? ExcaliburChargePose.chargeAge(player,partial):-1;
        if(!hidden && !guard && (twist<0 || twist>=1) && (peel<0 || peel>=ExcaliburUnseal.END))return;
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
        double held=guard?bearer.getTicksUsingItem()+partial:0;
        if(guard && ExcaliburItem.instant(stack))held+=60;
        double cut=hidden && bearer.swinging && bearer.swingingArm==hand ? bearer.getAttackAnim(partial):0;
        double visible=hidden?(twist<0?1:ease(twist*2.8)):guard?.92:twist<0?0:1-ease(twist*1.7);
        // With an external pack the hand is drawn into a deferred G-buffer. Replay only air,
        // using its own exact projection, once the opaque scene has resolved. Share no pack textures.
        boolean late=ShaderPackCompat.active() && !resolved;
        Matrix4f projection=late ? new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()) : null;
        var cast=new Cast(base,tip,side,bearer.getPosition(partial),close,left,hidden,now,held,cut,twist,visible,peel,projection);
        if(late)PENDING.put(key,cast);
        else render(buffers,key,cast);
    }

    private static void render(MultiBufferSource buffers,long key,Cast cast) {
        var b=new ExcaliburWindBlade(new ExcaliburWindMesh(buffers,cast.projection!=null),cast.root,cast.tip,
                cast.side,cast.close,cast.left,cast.time,(.63*ease(cast.hold/12)+.21*ease((cast.hold-12)/18)+.16*ease((cast.hold-30)/30)),wave(cast.cut),cast.opacity);
        if(cast.peel>=0 && cast.peel<ExcaliburUnseal.END){b.unseal(cast.peel);return;}
        if(cast.opacity>0 && cast.hidden)b.currents();
        if(!cast.close && cast.hold>0 && cast.root.lengthSqr()<32*32)b.vortex(cast.feet,cast.hold);
        if(cast.twist>=0 && cast.twist<1)b.switching(cast.twist,cast.hidden);
        if(cast.hold>0)b.gather(cast.hold);
        if(cast.cut>0 || CUTS.containsKey(key))b.slash(key,cast.cut);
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

    private void currents(){
        // Air is clearest through the middle. Asymmetric sheets wrap the empty blade,
        // narrowing near the point and flaring at the crossguard.
        boolean far=!first && root.lengthSqr()>17*17;
        for(int j=0;j<(far?3:6);j++){
            double drift=time*(.105+.016*j)+power*.54;
            double head=frac(time*(.033+.002*j)+power*.125+j*.618);
            double span=(j<2?.98:.57)+.13*seed(j);
            double from=Math.max(0,head*(1+span)-span);
            double end=Math.min(1,head*(1+span));
            if(j<2){from=0;end=1;}
            if(end-from<.006)continue;
            boolean inner=j==1 || j==4;
            var film=mesh.strip(j==0||j==3?SAIL:WISP,inner?DEEP:ICE);
            var crest=mesh.strip(j%3==2?BRUSH:THREAD,inner?FOAM:WHITE);
            int steps=far?9:j<2?27:14;
            for(int k=0;k<=steps;k++){
                double s=k/(double)steps, h=from+(end-from)*s;
                double a=(inner?-1:1)*((7.6+1.2*seed(j+80))*h-drift+.51*Math.sin(6*h-j+time*.08))+j*2.4;
                double widthScale=(1-.85*ease((h-.76)/.24))*(.94+.13*Math.sin(11*h+time*.17+j));
                double r=(inner?.04:.067+.019*seed(j+90))*widthScale*(1+.18*power+.2*swing);
                double weight=Math.sqrt(wave(s))*visibility;
                double broken=.58+.42*ease((.85+Math.cos(h*16-drift*1.4+j*1.8))*.72);
                Vec3 p=point(h,r,a);
                Vec3 q=point(h,.64*r,a+.57);
                Vec3 across=mesh.f.side(p,axis);
                double front=.65+.35*radial(u,v,a*handed).dot(p.reverse().normalize());
                double opacity=broken*weight*front;
                Vec3 w=across.scale(width*(.023+.016*power+.016*swing)*widthScale*weight);
                film.push(p.lerp(q,.35),w.scale(1.7),s,(.43+.21*power)*opacity);
                crest.push(p,w.scale(j<2?.54:.38),s,(.97+.24*power)*opacity);
            }
        }
        if(far)return;
        // Striations travel along the blade instead of tracing a static cutting edge.
        for(int i=0;i<6;i++){
            double h=frac(time*(.028+seed(31+i)*.023)+i*.31+power*.12);
            double peak=h*1.36-.18, span=.17+.32*seed(49+i);
            double angle=i*2.40+time*.144;
            var eddy=mesh.strip(i%2==0?WISP:SAIL,i%3==1?CYAN:FOAM);
            var silk=mesh.strip(THREAD,WHITE);
            for(int k=0;k<=12;k++){
                double s=k/12.,height=peak+span*(s-.56),a=angle+1.82*s;
                double envelope=wave(s)*ease(height/.078)*(1-ease((height-.89)/.11));
                double r=(.044+.05*seed(i))*(1-.69*ease((height-.74)/.26));
                Vec3 tip=point(height,r,a);
                Vec3 half=mesh.f.side(tip,axis).scale(width*(.045+.03*power)*wave(s));
                eddy.push(tip,half,s,envelope*visibility*(.36+.31*power));
                silk.push(tip,half.scale(.21),s,envelope*visibility*.73);
            }
        }
        // Loose motes separate from the surface and vanish just beyond the point.
        for(int j=0;j<15;j++){
            double h=frac(time*(.022+seed(19+j)*.023)+seed(j*117));
            double a=2.4*j+time*.15+5.7*h;
            double r=(.066+.065*seed(j+36))*(1-.74*ease((h-.7)/.3));
            Vec3 p=point(h,r,a);
            Vec3 tangent=point(h+.038,r,a+.26).subtract(p);
            mesh.fleck(p,tangent.scale(.18+.61*seed(j+77)),width*(.004+.004*power),
                    j%3==0?ICE:WHITE,wave(h)*(.64+.32*power)*visibility);
        }
    }

    // The intake rises from the caster's feet to the actual hilt, including left-hand grips.
    // Convert each point back into the hand pass just once. This also follows moving players.
    private void vortex(Vec3 feet,double held){
        Vec3 top=store(root.lerp(root.add(line),.38));
        if(top.distanceToSqr(feet)>16 || top.y<feet.y+.32)return;
        double strength=power*ease(held/8)*ease((root.length()-.72)/1.42);
        if(strength<=.003)return;
        for(int i=0;i<6;i++){
            double phase=frac(held*(.024+.005*seed(i+4))+i*.618);
            double spin=held*.092+2.39996*i;
            double radius=1.26+.76*seed(i+41);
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
        for(int i=0;i<54;i++){
            double t=frac(held*(.025+.045*seed(i+7))+seed(i+81));
            double angle=i*2.4+t*3.7,r=(1.28+.94*seed(i+40))*(1-ease(t));
            Vec3 p=feet.lerp(top,t*t).add(r*Math.cos(angle),.08+.37*t,r*Math.sin(angle));
            Vec3 c=project(p);
            Vec3 step=project(p.add(-.076*r*Math.sin(angle),.078*t,.076*r*Math.cos(angle))).subtract(c);
            mesh.fleck(c,step,.014+.019*seed(i+41),i%4==0?ICE:WHITE,wave(t)*strength);
            if(i%5==0)mesh.cloud(PUFF,c,.46,.2,angle,ICE,wave(t)*strength*.39);
        }
    }

    private void gather(double held){
        // The two eddies tighten in opposite directions. Their broken rims collect
        // at the guard before the stream climbs along the blade.
        double pulse=wave((held-10)/7)+wave((held-28)/7)+wave((held-58)/7);
        int tier=ExcaliburItem.windTier((int)held);
        for(int j=0;j<6;j++){
            double h=frac(held*(.049+.004*(j%3))+j*.381966);
            double a=j*2.39996+held*.105;
            var veil=mesh.strip(SAIL,j%2==0?CYAN:FOAM);
            var lip=mesh.strip(BRUSH,WHITE);
            double gain=power*wave(h)*visibility;
            for(int i=0;i<=15;i++){
                double t=i/15.0,k=h*.75+t*.25;
                double radius=((first?.25:.46)+.11*seed(j+6)+.055*tier)*(1-ease(k))+.049;
                double turn=a+(j%2==0?1:-1)*(5.1*k+t*1.5);
                double y=.011+(first?.52:.83)*k*k-.063*(1-k)*Math.sin(turn);
                Vec3 p=point(y,radius,turn);
                Vec3 w=mesh.f.side(p,axis).scale(width*wave(t)*(.022+.036*(1-k)));
                veil.push(p,w.scale(1.4),t,gain*.6);
                lip.push(p,w.scale(.58),t,gain);
            }
        }
        for(int i=0;i<34;i++){
            double k=frac(held*(.047+.035*seed(51+i))+seed(12+i));
            double a=i*2.4+k*2.8;
            double r=(.24+.26*seed(28+i))*(1-k)*(1-k)+.055;
            double y=.03+k*.36+.19*seed(34+i);
            Vec3 p=point(y,r,a),d=point(y+.016,r*.83,a+.16).subtract(p);
            mesh.fleck(p,d.scale(.36),width*(.003+.008*seed(i+11)),i%3==0?ICE:WHITE,wave(k)*power*.94);
        }
        if(held>10){
            Vec3 p=point(.09,.01,0);
            mesh.cloud(HAZE,p,size*.26,size*.16,0,ICE,.28*pulse);
            for(int i=0;i<3;i++){
                var rim=mesh.strip(THREAD,i==0?WHITE:tier==3?HONEY:FOAM);
                double phase=time*.18+i*TAU/3;
                for(int j=0;j<=16;j++){
                    double s=j/16.,a=phase+2*s;
                    double r=.152+.019*Math.cos(phase)+.114*pulse;
                    Vec3 c=point(.09+.06*Math.sin(a),r,a);
                    rim.push(c,axis.scale((.011+.035*pulse)*width*wave(s)),s,wave(s)*(.6+.4*pulse)*power);
                }
            }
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
                double alpha=Math.sqrt(w)*(.60+.34*clamp)*(1-ease((split-.7)/.3));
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
    private void slash(long key,double attack){
        Trace trace=CUTS.computeIfAbsent(key,k->new Trace());
        Sample last=trace.last;
        Sample here=new Sample(time,store(root),store(root.add(line)));
        if(last!=null && (time<last.time || time-last.time>1.7 || here.start.distanceToSqr(last.start)>4)){
            trace.nodes.clear();last=null;
        }
        if(attack>0){
            if(last==null){trace.nodes.add(here);trace.next=time+STEP;}
            else if(time>last.time){
                while(trace.next<=time){
                    double t=sat((trace.next-last.time)/(time-last.time));
                    trace.nodes.add(new Sample(trace.next,last.start.lerp(here.start,t),last.end.lerp(here.end,t)));
                    trace.next+=STEP;
                }
            }
            trace.last=here;
        }
        while(!trace.nodes.isEmpty() && time-trace.nodes.peekFirst().time>LIFE)trace.nodes.removeFirst();
        if(trace.nodes.size()<2)return;
        var sheet=mesh.strip(SAIL,ICE);
        var edge=mesh.strip(BRUSH,WHITE);
        var wake=mesh.strip(THREAD,FOAM);
        for(var p:trace.nodes){
            double s=1-sat((time-p.time)/LIFE),alpha=ease(s)*(.27+.62*swing);
            Vec3 a=project(p.start), b=project(p.end), d=b.subtract(a);
            sheet.edge(a.add(d.scale(.26+.38*(1-s))),b,s,alpha*.46);
            edge.push(b,d.scale(.045),s,alpha);
            wake.push(a.lerp(b,.83),d.scale(.021),s,alpha*.8);
        }
    }
}

package dev.starcrown;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A renderer-only interchange format. Each view and action is an independent resource.
 * The game owns the clock. Timeline annotations never drive movement or game events. */
public final class StudioClips {
    private StudioClips() {}
    enum Slot { READY, REST, WALK, SPRINT, DRAW, SWING, RETURN, GUARD, PARRY, WIND, VEIL, DASH,
        RISE, SWEEP, BACK, DROP, BLINK, SUNWAVE, PREPARE, EXCALIBUR, EA_READY, EA_WALK, EA_SPRINT, SPRINT_FAST }
    private static final String[] NAMES=("hips waist chest head r_upper r_fore r_hand r_thigh r_shin r_foot " +
            "l_upper l_fore l_hand l_thigh l_shin l_foot prop camera").split(" ");
    private static final float[] X={0,0,0,0,-6,-6,-6,-2,-2,-2,6,6,6,2,2,2,0,0};
    private static final float[] Y={12,11,6,0,2,6,10,12,17.25F,22.5F,2,6,10,12,17.25F,22.5F,0,0};
    private static final Map<Slot,Clip> FIRST=new EnumMap<>(Slot.class), THIRD=new EnumMap<>(Slot.class);
    private static final Map<Player,Transition> HANDS=new WeakHashMap<>(),BODY=new WeakHashMap<>();
    private static final int WIDTH=18*7;
    private static final Map<Slot,Clip> LOCAL_FIRST=new EnumMap<>(Slot.class), LOCAL_THIRD=new EnumMap<>(Slot.class);
    private static final Map<Slot,Clip> MY_FIRST=new EnumMap<>(Slot.class), MY_THIRD=new EnumMap<>(Slot.class);
    private static void refreshLocal() {
        MY_FIRST.clear();MY_FIRST.putAll(FIRST);MY_FIRST.putAll(LOCAL_FIRST);
        MY_THIRD.clear();MY_THIRD.putAll(THIRD);MY_THIRD.putAll(LOCAL_THIRD);
        // An older personal A replaces the entire run, even over a two-stage pack.
        if(LOCAL_THIRD.containsKey(Slot.SPRINT) && !LOCAL_THIRD.containsKey(Slot.SPRINT_FAST))
            MY_THIRD.remove(Slot.SPRINT_FAST);
        HANDS.clear();BODY.clear();resetRuns();
    }
    /** Replace just this client's personal overrides, leaving packs and other actors alone. */
    public static void applyLocal(Map<String,float[][]> entries) {
        var near=new EnumMap<Slot,Clip>(Slot.class);var full=new EnumMap<Slot,Clip>(Slot.class);
        for(var entry:entries.entrySet()) {
            String key=entry.getKey();var path=key.split("/");
            if(path.length!=2 || !(path[0].equals("first")||path[0].equals("third")))throw new IllegalArgumentException(key);
            Slot slot=Slot.valueOf(path[1].toUpperCase(Locale.ROOT));var rows=entry.getValue();
            if(rows.length<2 || rows.length>1201)throw new IllegalArgumentException(key);
            var copy=new float[rows.length][];
            for(int i=0;i<rows.length;i++) {
                var row=rows[i];if(row.length!=WIDTH)throw new IllegalArgumentException(key);
                for(float x:row)if(!Float.isFinite(x)||Math.abs(x)>=256)throw new IllegalArgumentException(key);
                for(int j=3;j<WIDTH;j+=7) {
                    float norm=0;for(int k=j;k<j+4;k++)norm+=row[k]*row[k];
                    if(Math.abs(norm-1)>.01F)throw new IllegalArgumentException(key);
                }
                copy[i]=row.clone();
            }
            (path[0].equals("first")?near:full).put(slot,new Clip((copy.length-1)*.5F,copy));
        }
        LOCAL_FIRST.clear();LOCAL_FIRST.putAll(near);LOCAL_THIRD.clear();LOCAL_THIRD.putAll(full);refreshLocal();
    }
    static void reload(ResourceManager manager) {
        FIRST.clear();THIRD.clear();HANDS.clear();BODY.clear();
        var sources=new EnumMap<Slot,String>(Slot.class);
        for (String view:new String[]{"first","third"}) for (Slot s:Slot.values()) {
            if(s==Slot.SPRINT_FAST && view.equals("first"))continue;
            var key=s.name().toLowerCase(Locale.ROOT);
            var name=new ResourceLocation(StarcrownDoll.ID,"poses/studio/"+view+"/"+key+".json");
            var stack=manager.getResourceStack(name);
            for (int n=stack.size()-1;n>=0;n--) {
                try(var r=stack.get(n).openAsReader()) {
                    var json=JsonParser.parseReader(r).getAsJsonObject();
                    if(json.get("format").getAsInt()!=2 || json.get("fps").getAsInt()!=40 ||
                       !key.equals(json.get("slot").getAsString()) || !view.equals(json.get("view").getAsString()))
                        throw new IllegalArgumentException("Wrong clip identity");
                    var channels=json.getAsJsonArray("channels");
                    if(channels.size()!=NAMES.length) throw new IllegalArgumentException("Bone count");
                    for(int i=0;i<NAMES.length;i++) if(!NAMES[i].equals(channels.get(i).getAsString()))throw new IllegalArgumentException("Bone order");
                    float ticks=json.get("ticks").getAsFloat();var a=json.getAsJsonArray("frames");
                    if(!Float.isFinite(ticks)||ticks<.5F||ticks>600 || a.size()<1 || a.size()>1201 ||
                            (a.size()!=1 && Math.abs(ticks*2-a.size()+1)>.001F)) throw new IllegalArgumentException("Duration");
                    float[][] data=new float[a.size()][WIDTH];
                    for(int i=0;i<data.length;i++) {
                        var row=a.get(i).getAsJsonArray();if(row.size()!=WIDTH)throw new IllegalArgumentException("Invalid row");
                        for(int j=0;j<WIDTH;j++) {
                            float x=row.get(j).getAsFloat();
                            if(!Float.isFinite(x)||Math.abs(x)>=256)throw new IllegalArgumentException("Invalid value");data[i][j]=x;
                        }
                        for(int j=3;j<WIDTH;j+=7) {
                            float norm=0;for(int k=0;k<4;k++)norm+=data[i][j+k]*data[i][j+k];
                            if(Math.abs(norm-1)>.01F)throw new IllegalArgumentException("Invalid rotation");
                        }
                    }
                    if(view.equals("third"))sources.put(s,stack.get(n).sourcePackId());
                    (view.equals("first")?FIRST:THIRD).put(s,new Clip(ticks,data));break;
                } catch(Exception ex) {LogUtils.getLogger().warn("Skipping invalid Starcrown clip {} from {}",name,stack.get(n).sourcePackId(),ex);}
            }
        }
        // Do not silently pair the new B with a different pack's higher priority A.
        if(THIRD.containsKey(Slot.SPRINT_FAST) && !sources.get(Slot.SPRINT_FAST).equals(sources.get(Slot.SPRINT)))
            THIRD.remove(Slot.SPRINT_FAST);
        refreshLocal();
        if(!FIRST.isEmpty() || !THIRD.isEmpty())LogUtils.getLogger().info("Starcrown Studio clips: first={} third={}",FIRST.keySet(),THIRD.keySet());
    }
    private record Clip(float ticks,float[][] frames) {
        Frame sample(float tick,boolean mirror) {
            float t=Mth.clamp(tick*2,0,frames.length-1);
            int lo=(int)t;return new Frame(frames[lo],frames[Math.min(lo+1,frames.length-1)],t-lo,mirror);
        }
    }
    static final class Frame {
        boolean closeGrip,mirror;
        float carry,itemScale=1.28F;
        JointMesh.Bend carryRight,carryLeft;
        final Vector3f[] pos=new Vector3f[18];final Quaternionf[] rot=new Quaternionf[18];
        Frame(float[] a,float[] b,float f,boolean left) {
            for(int i=0;i<18;i++) {
                int j=7*(left && i>=4 && i<16 ? i+(i<10?6:-6) : i);
                var p=pos[i]=new Vector3f(Mth.lerp(f,a[j],b[j]),Mth.lerp(f,a[j+1],b[j+1]),Mth.lerp(f,a[j+2],b[j+2]));
                var q=rot[i]=new Quaternionf(a[j+3],a[j+4],a[j+5],a[j+6]).slerp(new Quaternionf(b[j+3],b[j+4],b[j+5],b[j+6]),f).normalize();
                if(left){p.x=-p.x;q.y=-q.y;q.z=-q.z;}
            }
        }
        void mix(Frame last,float f) {
            for(int i=0;i<18;i++){pos[i].lerp(last.pos[i],f);rot[i].slerp(last.rot[i],f);}
        }
        // A palm bound to a shared socket must travel with the prop's rotation,
        // not along a chord between its endpoint positions. Leave free hands alone.
        private Vector3f offset(int hand) {
            return rot[16].transformInverse(new Vector3f(pos[hand]).sub(pos[16]));
        }
        void blendStride(Frame other,float weight) {
            var right=offset(6);var left=offset(12);
            boolean lockR=right.distanceSquared(other.offset(6))<.0001F;
            boolean lockL=left.distanceSquared(other.offset(12))<.0001F;
            mix(other,weight);
            if(lockR)pos[6].set(rot[16].transform(right)).add(pos[16]);
            if(lockL)pos[12].set(rot[16].transform(left)).add(pos[16]);
        }
        Matrix4f skin(int i,float x,float y) {
            return new Matrix4f().translation(pos[i]).rotate(rot[i]).translate(x-X[i],y-Y[i],0);
        }
    }
    private static final Map<Player,Stride> RUNS=new WeakHashMap<>();
    static void resetRuns(){RUNS.clear();}
    static void stopRun(Player p){RUNS.remove(p);}
    private static boolean moving(Slot slot){return slot==Slot.WALK || slot==Slot.SPRINT;}
    /** Only paired third-person clips opt in. Advance once per client tick even
     * off camera. No render pass writes to the stride clock or the player's speed. */
    static void advanceRun(AbstractClientPlayer p) {
        var lib=p==Minecraft.getInstance().player?MY_THIRD:THIRD;
        if(!lib.containsKey(Slot.SPRINT_FAST) || !lib.containsKey(Slot.SPRINT)
                || !(p.getMainHandItem().getItem() instanceof ExcaliburItem) || !p.getOffhandItem().isEmpty()
                || p.isPassenger() || p.isUsingItem() || p.isSleeping() || p.isSwimming() || p.isVisuallyCrawling()
                || p.isFallFlying() || p.onClimbable() || (p.walkAnimation.speed()<=.065F && p.walkAnimation.speed(0)<=.065F)) {
            stopRun(p);return;
        }
        var stride=RUNS.get(p);
        if(stride==null && !p.isSprinting())return;
        // Keep the offset through the last interpolated walking frame, including
        // the tick in which the speed crosses the idle threshold.
        var time=clock(p,p.walkAnimation.speed()>.065F?1:0,false,lib);
        if(time==null || !moving(time.slot)){stopRun(p);return;}
        if(stride==null){stride=new Stride(p.walkAnimation.position(0));RUNS.put(p,stride);}
        stride.advance(p.walkAnimation.speed(),time.slot==Slot.SPRINT);
    }
    // Which foot has just come down, using the very same clock as the blended sprint.
    static int plantedFoot(Player p) {
        var stride = RUNS.get(p);
        float phase = stride == null ? p.walkAnimation.position(1) * Stride.CYCLE : stride.phase + stride.delta;
        return (Mth.floor(phase * 2) & 1) == 0 ? 1 : -1;
    }
    /** Cadence of a full left/right cycle, also used by the optional editor. */
    public static float sprintCyclesPerSecond(boolean fast){
        return 20*Stride.CYCLE*(fast?1+Stride.EXTRA:1);
    }
    private static final class Stride {
        private static final float CYCLE=.6662F/(2*Mth.PI), EXTRA=.10F;
        private static final int STEADY=12, LOWER=12;
        int held;
        float phase,delta,oldRun,run,oldFast,fast;
        Stride(float start){phase=start*CYCLE;phase-=Mth.floor(phase);}
        private static float smooth(float x){return x*x*(3-2*x);}
        void advance(float speed,boolean sprinting) {
            oldRun=run;oldFast=fast;
            if(sprinting) {
                held=Math.min(STEADY+LOWER,held+1);
                run=Math.min(1,run+.25F);
                if(held>=STEADY+LOWER)fast=1;
                else if(held>STEADY || fast>0)fast=Math.min(1,fast+1F/LOWER);
            } else {
                held=0;
                fast=Math.max(0,fast-.25F);
                if(fast==0)run=Math.max(0,run-.25F);
            }
            // Accumulate just the new step. Multiplying lifetime walk distance by
            // a changing rate would swap feet at the acceleration boundary.
            phase+=delta;phase-=Mth.floor(phase);
            delta=speed*CYCLE*(1+EXTRA*smooth((oldFast+fast)*.5F));
        }
        Frame sample(Map<Slot,Clip> lib,float partial,boolean left) {
            float t=Mth.clamp(partial,0,1),u=phase+t*delta;u-=Mth.floor(u);
            float a=smooth(Mth.lerp(t,oldRun,run)),b=smooth(Mth.lerp(t,oldFast,fast));
            var walk=lib.get(Slot.WALK);var steady=lib.get(Slot.SPRINT);var low=lib.get(Slot.SPRINT_FAST);
            if(a<=0 && walk!=null)return walk.sample(u*walk.ticks,left);
            if(b>=1)return low.sample(u*low.ticks,left);
            var pose=steady.sample(u*steady.ticks,left);
            if(b>0)pose.blendStride(low.sample(u*low.ticks,left),b);
            if(a<1 && walk!=null)pose.blendStride(walk.sample(u*walk.ticks,left),1-a);
            return pose;
        }
    }
    private static final class Transition { Slot prior;float start;Frame last,from;boolean left; }
    private record Time(Slot slot,float age) {}
    private static final InteractionHand MAIN=InteractionHand.MAIN_HAND;
    private static Time event(Player p,ExcaliburEffects.Kind kind,Slot slot,float t) {
        float newest=Float.MAX_VALUE;
        for(var fx:ExcaliburVisuals.activeEffects()) {
            var cue=fx.cue();if(cue.kind()!=kind || cue.owner()!=p.getId())continue;
            if(kind==ExcaliburEffects.Kind.VEIL && ((cue.strength()&1)==0 || !fx.sameGrip(p,1)))continue;
            float age=fx.age(p.level().getGameTime())+t;
            if(age>=0 && age<kind.ticks) newest=Math.min(newest,age);
        }
        return newest==Float.MAX_VALUE?null:new Time(slot,newest);
    }
    private static Time clock(AbstractClientPlayer p,float t,boolean ea,Map<Slot,Clip> lib) {
        if(ea) {
            if(p.isUsingItem() || p.swinging || EaReleasePose.forArm(p,p.getMainArm()==HumanoidArm.LEFT,t)!=null || FateClient.CASTS.containsKey(p.getUUID()))return null;
        } else {
            var stroke=ExcaliburChant.Client.swordStroke(p,t);
            if(stroke!=null)return stroke.hand()==MAIN?new Time(Slot.EXCALIBUR,stroke.tick()):null;
            int chant=ExcaliburChant.elapsed(p);
            if(chant>=0)return ExcaliburChant.activeHand(p)==MAIN?new Time(Slot.EXCALIBUR,chant+t):null;
            if(ExcaliburItem.invoking(p.getMainHandItem()))return new Time(Slot.PREPARE,p.getTicksUsingItem()+t);
            float sun=ExcaliburGleam.cutAge(p,MAIN,t);
            if(ExcaliburGleam.charging(p,MAIN))return null;
            if(sun>=0 && sun<22)return new Time(Slot.SUNWAVE,sun);
            float blink=ExcaliburGleam.blinkAge(p,MAIN,t);
            if(blink>=0 && blink<13)return new Time(Slot.BLINK,blink);
            float mana=ExcaliburMotion.manaAge(p,MAIN,t);
            if(mana>=0)return new Time(switch(ExcaliburMotion.cut(p,false)) {
                case RISE -> Slot.RISE; case SWEEP -> Slot.SWEEP;case BACK -> Slot.BACK;case DROP -> Slot.DROP;},mana);
            var parry=event(p,ExcaliburEffects.Kind.PARRY,Slot.PARRY,t);
            if(parry!=null && lib.containsKey(Slot.PARRY))return parry;
            if(p.isUsingItem() && p.getUsedItemHand()==MAIN && ExcaliburItem.guarding(p.getUseItem()))
                return new Time(Slot.GUARD,p.getTicksUsingItem()+t);
            var dash=event(p,ExcaliburEffects.Kind.DASH,Slot.DASH,t);
            if(dash!=null && lib.containsKey(Slot.DASH))return dash;
            var wind=event(p,ExcaliburEffects.Kind.WIND,Slot.WIND,t);
            float swing=ExcaliburMotion.strokeAge(p,MAIN,t);
            if(wind!=null && swing>=wind.age()-.5F)return wind;
            if(wind==null && lib.containsKey(Slot.GUARD)) {
                float recovery=ExcaliburMotion.guardReturn(p,t);
                if(recovery>=0)return new Time(Slot.GUARD,recovery);
            }
            if(swing<31 && !ExcaliburMotion.manaRecovery(p,MAIN,t,swing))return new Time(ExcaliburMotion.reversingPose(p)?Slot.RETURN:Slot.SWING,swing);
            var veil=event(p,ExcaliburEffects.Kind.VEIL,Slot.VEIL,t);
            if(veil!=null && lib.containsKey(Slot.VEIL))return veil;
            float rest=ExcaliburMotion.rest(p,MAIN,t);
            if(rest>.001F)return new Time(Slot.REST,rest*23);
            float draw=ExcaliburMotion.drawAge(p,t);
            if(draw>=0)return new Time(Slot.DRAW,draw);
        }
        if(p.isCrouching() || !p.onGround() || p.isInWaterOrBubble())return null;
        boolean run=p.isSprinting(),walk=p.walkAnimation.speed(t)>.065F;
        Slot slot=ea?(run?Slot.EA_SPRINT:walk?Slot.EA_WALK:Slot.EA_READY):(run?Slot.SPRINT:walk?Slot.WALK:Slot.READY);
        var c=lib.get(slot);if(c==null)return null;
        if(run||walk) {
            float phase=p.walkAnimation.position(t)*.6662F/(2*Mth.PI);
            return new Time(slot,(phase-Mth.floor(phase))*c.ticks);
        }
        return new Time(slot,(p.tickCount+t)%c.ticks);
    }
    static Frame sample(AbstractClientPlayer p,float t,boolean first) {
        boolean local=p==Minecraft.getInstance().player;
        var lib=first?(local?MY_FIRST:FIRST):(local?MY_THIRD:THIRD);
        if(lib.isEmpty() || p instanceof GripProfile.Preview)return null;
        var history=first?HANDS:BODY;
        boolean ea=p.getMainHandItem().is(StarcrownDoll.EA.get());
        if(!p.getOffhandItem().isEmpty() || !(ea || p.getMainHandItem().getItem() instanceof ExcaliburItem) ||
                !p.isAlive() || p.isPassenger() || p.isSleeping() || p.isSwimming() || p.isFallFlying() || p.isVisuallyCrawling() || p.onClimbable()) {
            history.remove(p);return null;
        }
        var clock=clock(p,t,ea,lib);var clip=clock==null?null:lib.get(clock.slot);
        if(clip==null){history.remove(p);return null;}
        boolean left=p.getMainArm()==HumanoidArm.LEFT;
        var stride=!first && moving(clock.slot)?RUNS.get(p):null;
        var f=stride==null?clip.sample(clock.age,left):stride.sample(lib,t,left);
        if(stride!=null && clock.slot==Slot.WALK && lib.containsKey(Slot.READY)) {
            float settle=1-ExcaliburSwordStroke.ease(p.walkAnimation.speed(t),.065F,.33F);
            if(settle>0) {
                var rest=lib.get(Slot.READY);
                f.blendStride(rest.sample((p.tickCount+t)%rest.ticks,left),settle);
            }
        }
        var h=history.computeIfAbsent(p,k->new Transition());float now=p.tickCount+t;
        if(h.prior!=clock.slot || h.left!=left || now<h.start) {
            // Stride transitions sample both clips at the current phase. A frozen last
            // frame here would delay one foot and then snap it forward two ticks later.
            h.from=h.left==left && !(stride!=null && moving(h.prior))?h.last:null;
            h.start=now;h.prior=clock.slot;h.left=left;
        }
        // Keep the forward extension on the same clock as the pressure front.
        // Even a short guard retains both live grip sockets during this handoff.
        float blend=clock.slot==Slot.WIND?1.15F:2F;
        if(h.from!=null && now-h.start<blend) {
            float t0=1-ExcaliburSwordStroke.ease(now-h.start,0,blend);
            if(clock.slot==Slot.GUARD || clock.slot==Slot.WIND)f.blendStride(h.from,t0);
            else f.mix(h.from,t0);
        } else h.from=null;
        if(first && (clock.slot==Slot.GUARD || clock.slot==Slot.WIND)) {
            f.closeGrip=true;f.mirror=left;
            if(!lib.containsKey(Slot.READY)) {
                float toEdge=clock.slot==Slot.GUARD?clock.age:clip.ticks-clock.age;
                f.carry=1-ExcaliburSwordStroke.ease(toEdge,0,4.5F);
            }
        }
        h.last=f;return f;
    }
    // Skin matrices operate in the local coordinate system of each vanilla cube.
    // The second skin layer and armour receive the same matrices and keep their own UVs.
    private static Matrix4f mix(Matrix4f a,Matrix4f b,float w) {
        if(w<=0)return a;if(w>=1)return b;return new Matrix4f(a).lerp(b,w);
    }
    // A first-person elbow is large on screen. Rotate each section around its
    // own centre. Lerp of whole skin matrices pinches the inside of a bend.
    private static JointMesh.Bend gripArm(Frame f,int root,float x) {
        var shoulder=f.pos[root];var elbow=f.pos[root+1];var palm=f.pos[root+2];
        var upper=new Vector3f(elbow).sub(shoulder).mul(.25F);
        var fore=new Vector3f(palm).sub(elbow).mul(.25F);
        var a=f.rot[root];var b=f.rot[root+1];var hand=f.rot[root+2];
        // Transport the humerus frame through the bend before pronating. This
        // leaves the elbow free to flex while the forearm carries the roll.
        var hinge=new Quaternionf().rotationTo(a.transformPositiveY(new Vector3f()),
                b.transformPositiveY(new Vector3f())).mul(a).normalize();
        // Only the residual roll belongs to the forearm. Blending the full
        // rotations here a second time would also double the elbow bend.
        var residual=new Quaternionf(hinge).conjugate().mul(b);
        float roll=2*(float)Math.atan2(residual.w<0?-residual.y:residual.y,Math.abs(residual.w));
        // Studio and the native view-model use different bind axes. Align
        // their skin faces once, rather than twisting the wrist on entry.
        float bind=((root==4)!=f.mirror?-159F:180F)*(f.mirror?-1:1)*Mth.DEG_TO_RAD;
        var idle=root==4?f.carryRight:f.carryLeft;
        float offset=X[root]-x,width=Math.abs(x)==5.5F?.76F:.68F;
        return new JointMesh.Bend(row->{
            float v=(float)row,d=v-4,band=2.60F;
            float t=Mth.clamp(.5F+.5F*d/band,0,1);
            // Quadratic fillet, tangent to both centre lines at its endpoints.
            float h=band*t*t+Math.max(0,d-band);
            var centre=new Vector3f(elbow).fma(d-h,upper).fma(h,fore);
            var q=new Quaternionf(a).slerp(hinge,t);
            if(v>3)q.rotateY(roll*ExcaliburSwordStroke.ease(v,3,7.5F));
            if(v>6)q.slerp(hand,ExcaliburSwordStroke.ease(v,6,8));
            if(v>=8)centre.set(0,(v-8)*.68F,0).rotate(hand).add(palm);
            var skin=new Matrix4f().translation(centre).rotate(q.rotateY(bind)).scale(width,1,.68F).translate(-offset,-v,0);
            return idle==null?skin:skin.lerp(idle.row(v),f.carry);
        });
    }
    private static void part(Frame f,ModelPart m,ModelPart layer,int channel,float x,float y,boolean first) {
        if(first && f.closeGrip && (channel==4 || channel==10)) {
            var arm=gripArm(f,channel,x);JointMesh.bind(m,arm);JointMesh.bind(layer,arm);return;
        }
        Matrix4f inv=first?new Matrix4f():new Matrix4f().translation(m.x,m.y,m.z).rotateZYX(m.zRot,m.yRot,m.xRot).invert();
        var a=new Matrix4f(inv).mul(f.skin(channel,x,y));
        var b=new Matrix4f(inv).mul(f.skin(channel==2?1:channel+1,x,y));
        var c=new Matrix4f(inv).mul(f.skin(channel==2?0:channel+2,x,y));
        boolean leg=channel==7 || channel==13;
        var skin=new JointMesh.Bend(v->{
            float u=(float)v+(leg||channel==2?0:2);
            if(channel==2)return u<=7?mix(a,b,(u-5)/2):mix(b,c,(u-10)/2);
            return u<=8?mix(a,b,(u-(leg?3:4))/4):mix(b,c,(u-8)/2);
        });
        JointMesh.bind(m,skin);JointMesh.bind(layer,skin);
    }
    static void arms(Frame f,PlayerModel<?> m,boolean slim,boolean first) {
        float x=slim?5.5F:5F;
        part(f,m.rightArm,m.rightSleeve,4,-x,2,first);part(f,m.leftArm,m.leftSleeve,10,x,2,first);
    }
    /** A pose in model-pixel space for a client preview. No gameplay events or world entities. */
    public static void preview(AbstractClientPlayer player,PoseStack pose,
            net.minecraft.client.renderer.MultiBufferSource buf,net.minecraft.world.item.ItemStack item,
            float[] row,boolean first,boolean left) {
        var mc=Minecraft.getInstance();
        if(!(mc.getEntityRenderDispatcher().getRenderer(player) instanceof net.minecraft.client.renderer.entity.player.PlayerRenderer renderer))return;
        var m=renderer.getModel();var f=new Frame(row,row,0,left);
        var texture=player.getSkinTextureLocation();int light=0xF000F0;
        JointMesh.push();
        try {
            arms(f,m,"slim".equals(player.getModelName()),true);
            if(!first){
                part(f,m.body,m.jacket,2,0,0,true);
                part(f,m.rightLeg,m.rightPants,7,-2,12,true);part(f,m.leftLeg,m.leftPants,13,2,12,true);
                var head=new JointMesh.Bend(y->f.skin(3,0,0));JointMesh.bind(m.head,head);JointMesh.bind(m.hat,head);
            }
            var solid=buf.getBuffer(net.minecraft.client.renderer.RenderType.entitySolid(texture));
            for(var piece:first?new ModelPart[]{m.rightArm,m.leftArm}:new ModelPart[]{m.head,m.body,m.rightArm,m.leftArm,m.rightLeg,m.leftLeg})
                ExcaliburChantHands.drawPart(piece,pose,solid,light);
            var layer=buf.getBuffer(net.minecraft.client.renderer.RenderType.entityTranslucent(texture));
            var outer=new ModelPart[]{m.rightSleeve,m.leftSleeve,m.hat,m.jacket,m.rightPants,m.leftPants};
            var flags=new net.minecraft.world.entity.player.PlayerModelPart[]{net.minecraft.world.entity.player.PlayerModelPart.RIGHT_SLEEVE,
                    net.minecraft.world.entity.player.PlayerModelPart.LEFT_SLEEVE,net.minecraft.world.entity.player.PlayerModelPart.HAT,
                    net.minecraft.world.entity.player.PlayerModelPart.JACKET,net.minecraft.world.entity.player.PlayerModelPart.RIGHT_PANTS_LEG,
                    net.minecraft.world.entity.player.PlayerModelPart.LEFT_PANTS_LEG};
            for(int i=0;i<(first?2:6);i++)if(player.isModelPartShown(flags[i]))ExcaliburChantHands.drawPart(outer[i],pose,layer,light);
        } finally {JointMesh.pop();}
        boolean ea=item.is(StarcrownDoll.EA.get());
        var display=first?(left?ItemDisplayContext.FIRST_PERSON_LEFT_HAND:ItemDisplayContext.FIRST_PERSON_RIGHT_HAND):
                (left?ItemDisplayContext.THIRD_PERSON_LEFT_HAND:ItemDisplayContext.THIRD_PERSON_RIGHT_HAND);
        var preset=new PoseStack();mc.getItemRenderer().getModel(item,player.level(),player,player.getId()).applyTransform(display,preset,left);
        if(ea)preset.mulPose(Axis.YP.rotationDegrees(180));
        var mat=preset.last().pose();var shift=mat.getTranslation(new Vector3f());float scale=(ea?1:1.28F)/Math.max(.001F,mat.getScale(new Vector3f()).x);
        var pivot=f.pos[16];pose.pushPose();
        try {
            pose.translate(pivot.x/16F,pivot.y/16F,pivot.z/16F);pose.mulPose(f.rot[16]);pose.scale(scale,scale,scale);
            pose.mulPose(mat.getUnnormalizedRotation(new Quaternionf()).conjugate());pose.translate(-shift.x,-shift.y,-shift.z);
            mc.getItemRenderer().renderStatic(player,item,display,left,pose,buf,player.level(),light,
                    net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,player.getId());
        } finally {pose.popPose();}
    }
    record Alignment(Vector3f pivot,Quaternionf turn,Vector3f destination) {
        void apply(PoseStack pose) {
            pose.translate(destination.x/16F,destination.y/16F,destination.z/16F);pose.mulPose(turn);
            pose.translate(-pivot.x,-pivot.y,-pivot.z);
        }
    }
    static Alignment third(AbstractClientPlayer p,PlayerModel<?> m,float t,HumanoidArm arm,boolean slim) {
        var f=sample(p,t,false);if(f==null)return null;
        boolean left=arm==HumanoidArm.LEFT;var stack=p.getMainHandItem();var item=new PoseStack();
        ExcaliburGrip.applyWrist(p,arm,item);m.translateToHand(arm,item);
        item.mulPose(Axis.XP.rotationDegrees(-90));item.mulPose(Axis.YP.rotationDegrees(180));
        item.translate((left?-1:1)/16F,.125F,-.625F);
        var display=left?ItemDisplayContext.THIRD_PERSON_LEFT_HAND:ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        Minecraft.getInstance().getItemRenderer().getModel(stack,p.level(),p,p.getId()).applyTransform(display,item,left);
        if(stack.is(StarcrownDoll.EA.get()))item.mulPose(Axis.YP.rotationDegrees(180));
        var mat=item.last().pose();var current=mat.getUnnormalizedRotation(new Quaternionf());
        arms(f,m,slim,false);part(f,m.body,m.jacket,2,0,0,false);
        part(f,m.rightLeg,m.rightPants,7,-2,12,false);part(f,m.leftLeg,m.leftPants,13,2,12,false);
        // Keep vanilla look input and head-layer attachments around the authored neck.
        var angles=ExcaliburSwordStroke.modelAngles(new Quaternionf(f.rot[3]).rotateZYX(m.head.zRot,m.head.yRot,m.head.xRot));
        JointMesh.saveHead(m.head,m.hat);
        var neck=f.pos[3];m.head.setPos(neck.x,neck.y,neck.z);m.head.setRotation(angles.x,angles.y,angles.z);m.hat.copyFrom(m.head);
        return new Alignment(mat.getTranslation(new Vector3f()),new Quaternionf(f.rot[16]).mul(current.conjugate()),f.pos[16]);
    }
}

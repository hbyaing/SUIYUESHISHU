package dev.starcrown;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static dev.starcrown.ExcaliburSwordStroke.ease;
import static dev.starcrown.GripProfile.Channel.*;

/** Client-only articulation. Vanilla still owns the player pose and equipment
 * layers. The item and both palms use one translation in player-model space. */
public final class WeaponRig {
    private WeaponRig() {}
    private static final Map<Player,State> STATES=new WeakHashMap<>();
    private static final class State {
        float level,previous,run,previousRun;
        boolean custom,limited;
        StudioClips.Alignment authored;
        final Vector3f anchor=new Vector3f(),tip=new Vector3f();
        final Quaternionf turn=new Quaternionf();
        InteractionHand hand;
        boolean ea;
        final Vector3f move=new Vector3f();
        PartPose main,other,body;
        HumanoidArm arm;
        float contact;
        float bend,rest;
    }
    private static boolean eligible(Player p) {
        return p.isAlive() && !p.isSpectator() && !p.isRemoved() && !p.isPassenger() && !p.isSleeping()
                && !p.isSwimming() && !p.isFallFlying() && !p.isAutoSpinAttack() && !p.isVisuallyCrawling()
                && !p.onClimbable();
    }
    private static boolean supported(ItemStack item) {
        return item.getItem() instanceof ExcaliburItem || item.is(StarcrownDoll.EA.get());
    }
    private static ItemStack held(Player p,HumanoidArm arm) {
        return arm==p.getMainArm()?p.getMainHandItem():p.getOffhandItem();
    }
    private static InteractionHand equipped(Player p) {
        if (p.getMainHandItem().getItem() instanceof ExcaliburItem) return InteractionHand.MAIN_HAND;
        if (p.getOffhandItem().getItem() instanceof ExcaliburItem) return InteractionHand.OFF_HAND;
        return supported(p.getMainHandItem())?InteractionHand.MAIN_HAND:
                supported(p.getOffhandItem())?InteractionHand.OFF_HAND:null;
    }
    static void tick(AbstractClientPlayer p) {
        var hand=equipped(p);
        var s=STATES.get(p);
        if (hand==null && s==null) return;
        if (hand==null && (!p.getMainHandItem().isEmpty() || !p.getOffhandItem().isEmpty())) {
            STATES.remove(p);return;
        }
        if (!eligible(p)) {STATES.remove(p);return;}
        if (s==null) { s=new State(); STATES.put(p,s); }
        s.previous=s.level;
        s.previousRun=s.run;
        s.run=Mth.approach(s.run,p.isSprinting()?1:0,.14F);
        if (hand!=null) {
            boolean ea=p.getItemInHand(hand).is(StarcrownDoll.EA.get());
            if (s.hand!=hand || s.ea!=ea) {s.previous=s.level=0; s.main=null;}
            s.ea=ea; s.hand=hand;
        }
        s.level=Mth.approach(s.level,hand!=null?1:0,hand!=null?.14F:.17F);
        if (s.previous==0 && s.level==0) STATES.remove(p);
    }
    static void reset() {STATES.clear();JointMesh.clear();}
    static float weight(Player p,float partial) {
        var s=STATES.get(p);
        if(p instanceof GripProfile.Preview) return 1;
        return s==null?0:ease(Mth.lerp(partial,s.previous,s.level),0,1);
    }
    private static Quaternionf rotation(ModelPart p) {
        return new Quaternionf().rotationZYX(p.zRot,p.yRot,p.xRot);
    }
    private static void blend(ModelPart part,PartPose target,float a) {
        if (target==null) return;
        part.setPos(Mth.lerp(a,part.x,target.x),Mth.lerp(a,part.y,target.y),Mth.lerp(a,part.z,target.z));
        var angles=ExcaliburSwordStroke.modelAngles(rotation(part).slerp(new Quaternionf().rotationZYX(target.zRot,target.yRot,target.xRot),a));
        part.setRotation(angles.x,angles.y,angles.z);
    }
    static void translate(AbstractClientPlayer player,HumanoidArm arm,PoseStack pose) {
        var state=STATES.get(player);
        if (state==null || state.arm!=arm || !supported(held(player,arm))) return;
        if(state.authored!=null)state.authored.apply(pose);
        var v=state.move;
        if(player instanceof GripProfile.Preview actor) {
            actor.project(new org.joml.Matrix4f(pose.last().pose()).scale(1/16F),
                    new Vector3f(state.anchor).add(v),new Vector3f(state.tip).add(v),state.limited);
        }
        pose.translate(v.x/16F,v.y/16F,v.z/16F);
        if(state.custom) {
            var a=state.anchor;
            pose.translate(a.x/16F,a.y/16F,a.z/16F);
            pose.mulPose(state.turn);
            pose.translate(-a.x/16F,-a.y/16F,-a.z/16F);
        }
    }
    public static void begin() { JointMesh.push(); }
    public static void finish() { JointMesh.pop(); }
    public static void pose(PlayerModel<?> m,AbstractClientPlayer p,float t) {
        if (p instanceof GripProfile.Preview) {
            var preview=STATES.computeIfAbsent(p,k->new State());
            preview.hand=InteractionHand.MAIN_HAND;
            preview.ea=p.getMainHandItem().is(StarcrownDoll.EA.get());
        }
        var s=STATES.get(p);
        if (s==null) return;
        s.authored=null;
        s.custom=false;
        s.move.zero();
        if (!eligible(p)) return;
        float w=weight(p,t);
        if (w<.001F) return;
        var hand=equipped(p);
        boolean exit=hand==null;
        if (exit && (s.main==null || p.isUsingItem() || p.swinging)) return;
        if (!exit && (hand!=s.hand || p.getItemInHand(hand).is(StarcrownDoll.EA.get())!=s.ea)) return;
        HumanoidArm arm=exit?s.arm:hand==InteractionHand.MAIN_HAND?p.getMainArm():p.getMainArm().getOpposite();
        int side=arm==HumanoidArm.RIGHT?1:-1;
        var lead=side>0?m.rightArm:m.leftArm;
        var support=side>0?m.leftArm:m.rightArm;
        float editWeight=w;
        if (exit) {
            editWeight=0;
            // Yield immediately to another equipped item. Empty hands can ease out.
            if (!p.getMainHandItem().isEmpty() || !p.getOffhandItem().isEmpty()) return;
            blend(lead,s.main,w);
            if (s.contact>0) blend(support,s.other,w);
            blend(m.body,s.body,w);
        } else {
            s.arm=arm;
            s.contact=s.ea?0:ExcaliburGrip.contact(p,arm);
            s.rest=s.ea?0:ExcaliburMotion.rest(p,hand,t);
            float age=s.ea?32:ExcaliburMotion.strokeAge(p,hand,t);
            float mana=s.ea?-1:ExcaliburMotion.manaAge(p,hand,t);
            if (mana>=0) age=mana;
            if(s.ea) {
                if(p.isUsingItem() || EaReleasePose.forArm(p,side<0,t)!=null) editWeight=0;
                else editWeight*=1-Mth.clamp(m.attackTime*5,0F,1F);
            } else if(ExcaliburChargePose.twoHanded(p)!=null || ExcaliburGleam.charging(p,hand)
                    || ExcaliburGleam.cutAge(p,hand,t)>=0) editWeight=0;
            else editWeight*=1-ease(age,0,4)*(1-ease(age,14,21));
            float extend=ease(age,3,7)*(1-ease(age,8,15));
            if (s.ea) {
                float present=w*(1-Mth.clamp(m.attackTime*5,0F,1F));
                if (!p.isUsingItem() && EaReleasePose.forArm(p,side<0,t)==null) {
                    lead.xRot=Mth.lerp(present,lead.xRot,-.69F+.30F*lead.xRot);
                    lead.zRot+=side*.145F*present;
                    m.body.yRot+=side*.105F*present;
                }
                s.bend=p.isUsingItem()||EaReleasePose.forArm(p,side<0,t)!=null?.20F:1.24F;
            } else if (ExcaliburChargePose.twoHanded(p)!=null) s.bend=.63F;
            else {
                float amount=Mth.lerp(ExcaliburMotion.brace(p,t),1.23F,1.56F);
                amount=Mth.lerp(s.rest,amount,1.37F);
                s.bend=Mth.lerp(extend,amount,.26F);
                s.bend=Mth.lerp(s.contact,.76F,s.bend);
            }
            s.main=lead.storePose(); s.other=support.storePose(); s.body=m.body.storePose();
        }
        float contact=s.contact;
        var a=rotation(lead).transform(new Vector3f(0,1,0));
        var b=rotation(support).transform(new Vector3f(0,1,0));
        // Translate the grip in the common reach plane. The shared displacement
        // leaves blade roll, spacing, the tip trace and the two palm centres aligned.
        var v=s.move.set(a);
        v.lerp(b,.5F*contact);
        v.y*=1-.98F*s.rest;
        float length=v.length();
        if (length>.001F) {
            v.div(length);
            float capacity=Math.min(a.dot(v),Mth.lerp(contact,1,b.dot(v)));
            v.mul(-Math.min(s.bend*w*w,Math.max(0,capacity*6F)));
        } else v.zero();
        boolean slim="slim".equals(p.getModelName());
        m.rightSleeve.copyFrom(m.rightArm);m.leftSleeve.copyFrom(m.leftArm);m.jacket.copyFrom(m.body);
        if(!held(p,arm.getOpposite()).isEmpty() || arm!=p.getMainArm()) editWeight=0;
        float run=s.ea?ease(Mth.lerp(t,s.previousRun,s.run),0,1):ExcaliburMotion.sprint(p,hand,t);
        var edit=GripProfile.sample(p,s.ea,run,ExcaliburMotion.brace(p,t),s.rest,editWeight,t);
        var other=new Vector3f(v).mul(contact);
        float elbow=0;
        if(edit!=null) {
            adjust(s,edit,m,p,lead,support,side,slim,a,b,contact,other);
            elbow=edit.get(ELBOW)*Mth.DEG_TO_RAD;
        }
        arm(m,lead,side,slim,v,w,s.rest,elbow);
        if (contact>.001F) arm(m,support,-side,slim,other,w*contact,s.rest,elbow*contact);
        lower(m,p,t,w);
        if(!exit && hand==InteractionHand.MAIN_HAND)s.authored=StudioClips.third(p,m,t,arm,slim);
    }
    // Apply a rigid edit around the leading palm, then project the two sockets
    // onto the intersection of both reach volumes. A dragged grip can never
    // leave the sword behind or stretch the arm to an arbitrary length.
    private static void adjust(State s,GripProfile.Pose edit,PlayerModel<?> m,AbstractClientPlayer p,
                               ModelPart lead,ModelPart support,int side,boolean slim,Vector3f a,Vector3f b,
                               float contact,Vector3f other) {
        var item=new PoseStack();
        ExcaliburGrip.mount(p,s.arm,item);
        m.translateToHand(s.arm,item);
        item.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-90));
        item.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180));
        item.translate(side/16F,.125F,-.625F);
        var stack=held(p,s.arm);
        var display=side>0?net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_RIGHT_HAND:
                net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
        net.minecraft.client.Minecraft.getInstance().getItemRenderer().getModel(stack,p.level(),p,p.getId())
                .applyTransform(display,item,side<0);
        var mat=item.last().pose();
        var axis=mat.transformDirection(0,1,0,new Vector3f()).normalize();
        float offset=side*(slim?.5F:1F);
        var origin=rotation(lead).transform(s.anchor.set(-offset,8,0)).add(lead.x,lead.y,lead.z);
        var span=rotation(support).transform(new Vector3f(offset,8,0)).add(support.x,support.y,support.z).sub(origin);
        var across=new Vector3f(-axis.z,0,axis.x);
        if(across.lengthSquared()<.0001F) across.set(1,0,0);
        across.normalize();
        var turn=s.turn.rotationY(side*edit.get(YAW)*Mth.DEG_TO_RAD)
                .rotateAxis(-edit.get(PITCH)*Mth.DEG_TO_RAD,across)
                .rotateAxis(side*edit.get(ROLL)*Mth.DEG_TO_RAD,axis);
        mat.transformPosition(s.ea?-.026F:0,s.ea?1.849F:1.2103F,0,s.tip).mul(16).sub(origin);
        turn.transform(s.tip).add(origin);
        s.custom=true;
        var change=turn.transform(new Vector3f(span)).sub(span);
        var v=s.move.add(-side*edit.get(LATERAL),-edit.get(LIFT),-edit.get(FORWARD));
        var requested=new Vector3f(v);
        if(!edit.empty()) {
            a.mul(8);b.mul(8);
            var d=new Vector3f();
            for(int i=0;i<10;i++) {
                boolean done=limit(v,d.set(a).add(v),1);
                if(contact>.001F) done&=limit(v,d.set(v).add(change).mul(contact).add(b),contact);
                if(done) break;
            }
        }
        s.limited=v.distanceSquared(requested)>.0025F;
        other.set(v).add(change).mul(contact);
    }
    private static boolean limit(Vector3f v,Vector3f bone,float weight) {
        float len=bone.length();
        if(len<.001F) { v.y+=3.7F/weight; return false; }
        float goal=Mth.clamp(len,3.7F,7.995F);
        if(Math.abs(goal-len)<.0001F) return true;
        v.fma((goal/len-1)/weight,bone);
        return false;
    }
    private static void arm(PlayerModel<?> m,ModelPart part,int side,boolean slim,Vector3f delta,float w,float rest,float elbow) {
        var inverse=rotation(part).conjugate();
        var goal=inverse.transform(new Vector3f(delta)).add(0,8,0);
        // Elbows move out from the rib cage and down. Fade near the singular
        // direction to a local pole instead of flipping at a high guard.
        var pole=inverse.transform(new Vector3f(-side*(.84F+.35F*rest),1.15F,.63F));
        pole.y=0;
        float bias=1-ease(pole.lengthSquared(),.01F,.35F);
        pole.lerp(new Vector3f(-side*.35F,0,.23F),bias);
        pole.rotateY(side*elbow);
        var chain=JointMesh.Bend.solve(-side*(slim?.5F:1F),8,new Vector3f(),goal,pole,side*.15F*w);
        JointMesh.bind(part,chain);
        JointMesh.bind(side>0?m.rightSleeve:m.leftSleeve,chain);
    }
    private static void lower(PlayerModel<?> m,AbstractClientPlayer p,float t,float w) {
        float swing=p.walkAnimation.position(t)*.6662F;
        float gait=Mth.clamp(p.walkAnimation.speed(t),0,1)*w;
        float load=p.onGround() ? w*(.085F+.13F*Math.abs(m.body.yRot))+.10F*gait*Math.abs(Mth.cos(swing)) : 0;
        float sway=.26F*gait*Mth.sin(swing) + .48F*w*Mth.clamp(m.body.yRot,-.78F,.78F)*(1-gait);
        // A turn loads the outside leg while the soles stay on the same ground plane.
        if (p.onGround()) load+=.14F*Math.abs(sway);
        float yaw=-Mth.clamp(m.body.yRot,-1F,1F)*.79F*w+.07F*gait*Mth.cos(swing);
        var hips=new Vector3f(sway,12+load,0);
        var waist=new Quaternionf().rotationYXZ(yaw,-m.body.xRot*.34F*w,-sway*.035F);
        var body=new JointMesh.Bend(0,6,12,new Vector3f(),new Vector3f(0,6,0),hips,new Quaternionf(),waist,waist);
        JointMesh.bind(m.body,body);JointMesh.bind(m.jacket,body);
        for (int side=-1;side<=1;side+=2) {
            var leg=side==1?m.rightLeg:m.leftLeg;
            float phase=Math.max(0,side*Mth.sin(swing));
            float lift=(p.onGround()?1.35F*gait*phase*phase:.35F*w);
            var origin=rotation(leg).conjugate().transform(new Vector3f(sway,load,0));
            var foot=new Vector3f(0,12-lift,0);
            var knee=JointMesh.Bend.solve(0,12,origin,foot,new Vector3f(-.09F*side,0,-1),0);
            JointMesh.bind(leg,knee);JointMesh.bind(side>0?m.rightPants:m.leftPants,knee);
        }
    }
}

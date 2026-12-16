package dev.starcrown;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.EnumMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Pose the equipped sword on its blue grip in model space, shared by the item and its light layer. */
public final class ExcaliburGrip {
    private static final float PALM_Y = 8.25F;
    private static final Map<AbstractClientPlayer, EnumMap<HumanoidArm, Wrist>> WRISTS = new WeakHashMap<>();
    private record Wrist(Vector3f pivot, Vector3f target, Quaternionf turn, float contact, boolean twoHands) {}

    public static void settle(PlayerModel<?> model, AbstractClientPlayer player, float partial) {
        WRISTS.remove(player);
        var stroke = ExcaliburChant.Client.swordStroke(player, partial);
        var hand = stroke == null ? ExcaliburChargePose.chargingHand(player) : stroke.hand();
        if (hand != null) {
            boolean charging = stroke!=null || ExcaliburChargePose.chantHand(player)==hand
                    || (player.isUsingItem() && player.getUsedItemHand()==hand && ExcaliburItem.guarding(player.getItemInHand(hand)));
            settleHand(model, player, hand, charging, stroke, partial);
        } else {
            if (player.getMainHandItem().getItem() instanceof ExcaliburItem)
                settleHand(model, player, InteractionHand.MAIN_HAND, false, null, partial);
            if (player.getOffhandItem().getItem() instanceof ExcaliburItem)
                settleHand(model, player, InteractionHand.OFF_HAND, false, null, partial);
        }
    }

    private static void settleHand(PlayerModel<?> model, AbstractClientPlayer player, InteractionHand hand,
                                   boolean charging, ExcaliburChant.Client.SwordStroke stroke, float partial) {
        var stack = player.getItemInHand(hand);
        float hold=stroke!=null || ExcaliburItem.invoking(stack)?0:ExcaliburGreatswordPose.weight(player,hand,partial);
        // A free support hand stays on the handle while entering a wind guard.
        // Chanting and occupied hands keep their existing animations.
        if (hold>0) charging=false;
        var arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        boolean right = arm == HumanoidArm.RIGHT;
        var lead = right ? model.rightArm : model.leftArm;
        var support = right ? model.leftArm : model.rightArm;
        boolean slim = "slim".equals(player.getModelName());
        // PlayerModel.translateToHand moves the slim shoulder half a pixel before rotating.
        float slimX = slim ? (right ? .5F : -.5F) : 0F;
        var bind = new PoseStack();
        bind.mulPose(Axis.XP.rotationDegrees(-90));
        bind.mulPose(Axis.YP.rotationDegrees(180));
        bind.translate((right ? 1 : -1) / 16F, .125F, -.625F);
        var display = right ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND : ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
        Minecraft.getInstance().getItemRenderer().getModel(stack, player.level(), player, player.getId())
                .applyTransform(display, bind, !right);
        // Both positions are on the blue winding, in arm-local skin pixels.
        var lower = bind.last().pose().transformPosition(0, -.090F, 0, new Vector3f()).mul(16);
        var upper = bind.last().pose().transformPosition(0, .075F, 0, new Vector3f()).mul(16);
        var mountTurn=new Quaternionf().setFromUnnormalized(bind.last().normal()).conjugate();
        float sign=right?1F:-1F;
        // Vanilla handheld.json rotates the diagonal iron sword by 55 degrees.
        // Its long axis thus sits 80 degrees forward in arm space. The OBJ already
        // runs along +Y. Keep the original arm, walk, crouch and attack transforms.
        var lowArm=rotation(lead);
        var freeArm=rotation(support);
        var face=new Quaternionf().rotationX(-80F*Mth.DEG_TO_RAD).rotateY(sign*86F*Mth.DEG_TO_RAD);
        var atSide=new Quaternionf(face).mul(mountTurn);
        float raised = stroke != null ? 1F - ExcaliburSwordStroke.recovery(stroke.tick())
                : charging ? ExcaliburChargePose.ease(ExcaliburChargePose.chargeAge(player, partial) / 10F) : 0F;
        var castTurn = new Quaternionf();
        var castOffset = new Vector3f();

        if (charging) {
            float windSwing = Mth.sin(Mth.sqrt(model.attackTime) * Mth.PI);
            lead.xRot = -1.38F + .32F * Mth.clamp(model.head.xRot, -.6F, .6F) - .36F * raised - .65F * windSwing;
            float palmX = (right ? 1F : -1F) * (slim ? .5F : 1F);
            alignHands(lead, support, new Vector3f(lower).add(slimX, 0, 0), palmX, right);
            if (stroke != null || ExcaliburItem.invoking(stack)) {
                var leadRot = rotation(lead);
                var shoulder = new Vector3f(lead.x, lead.y, lead.z);
                var otherShoulder = new Vector3f(support.x, support.y, support.z);
                var mount = new Vector3f(shoulder).add(slimX, 0, 0);
                var grip = leadRot.transform(upper, new Vector3f()).add(mount);
                var secondGrip = leadRot.transform(lower, new Vector3f()).add(mount);
                var pose = ExcaliburSwordStroke.solve(stroke == null ? 0F : stroke.tick(), model.head.yRot,
                        shoulder, otherShoulder, grip, secondGrip);
                var delta = new Vector3f(pose.shoulders()).mul(raised);
                lead.setPos(lead.x + delta.x, lead.y + delta.y, lead.z + delta.z);
                support.setPos(support.x + delta.x, support.y + delta.y, support.z + delta.z);
                setRotation(lead, new Quaternionf(pose.leadArm()).mul(leadRot));
                setRotation(support, new Quaternionf(pose.supportArm()).mul(rotation(support)));
                var pivot = pose.leadArm().transform(grip.sub(mount, new Vector3f())).add(mount).add(delta);
                castOffset.set(pose.upper()).sub(pose.shoulders()).add(delta).sub(pivot);
                castTurn.set(pose.blade()).mul(new Quaternionf(pose.leadArm()).conjugate());
            }
        }
        var castArm = rotation(lead);
        var armRot = castArm;
        var turn = castTurn;
        if (raised < 1F) {
            var localTurn=atSide;
            if (raised > 0F) {
                var castingLocal = new Quaternionf(castArm).conjugate().mul(castTurn).mul(castArm);
                localTurn.slerp(castingLocal, raised);
            }
            armRot = lowArm.slerp(castArm, raised);
            setRotation(lead, armRot);
            if (charging) setRotation(support, freeArm.slerp(rotation(support), raised));
            turn = new Quaternionf(armRot).mul(localTurn).mul(new Quaternionf(armRot).conjugate());
        }
        var pivot = armRot.transform(upper, new Vector3f()).add(lead.x + slimX, lead.y, lead.z);
        // The grip centre is y=0. The previous pivot was .075 above it,
        // almost at the guard. Move that centre onto the skin's actual palm.
        // The half-pixel offset in translateToHand is in parent space, while
        // the slim palm runs from local x=-2 to +1 (mirrored for the left).
        var target = new Vector3f(pivot).fma(raised,castOffset);
        var palm=new Vector3f(-sign*(slim?.5F:1F),8.0F,0F);
        var centreToUpper=upper.sub(bind.last().pose().transformPosition(0,0,0,new Vector3f()).mul(16),new Vector3f());
        if(raised<1F) {
            var socket=armRot.transform(palm,new Vector3f()).add(lead.x,lead.y,lead.z);
            var carried=turn.transform(armRot.transform(centreToUpper,new Vector3f())).add(socket);
            target=carried.lerp(target,raised);
        }
        float idle=ExcaliburMotion.rest(player,hand,partial);
        if (hold>0) {
            // Keep the guard visible above the leading glove. The casting
            // sockets are separate and must not move during invocation.
            var high=bind.last().pose().transformPosition(0,.038F,0,new Vector3f()).mul(16);
            var low=bind.last().pose().transformPosition(0,-.116F,0,new Vector3f()).mul(16);
            var pose=ExcaliburGreatswordPose.solve(model,player,hand,lead,support,sign,
                    palm.lengthSquared(),high.distance(low),hold,idle,partial);
            var targetTurn=new Quaternionf(turn).mul(armRot)
                    .slerp(pose.blade().mul(mountTurn),hold);
            armRot=new Quaternionf(armRot).slerp(reach(lead,palm,pose.upper()),hold);
            setRotation(lead,armRot);
            var otherPalm=new Vector3f(-palm.x,palm.y,0);
            setRotation(support,rotation(support).slerp(reach(support,otherPalm,pose.lower()),hold));
            pivot=armRot.transform(upper,new Vector3f()).add(lead.x+slimX,lead.y,lead.z);
            var socket=armRot.transform(palm,new Vector3f()).add(lead.x,lead.y,lead.z);
            // Slide the leading palm from the centre to the upper grip without
            // moving the wrist off the handle during a sprint or rest transition.
            var offset=new Vector3f(centreToUpper).lerp(upper.sub(high,new Vector3f()),hold*pose.highGrip());
            target=targetTurn.transform(offset).add(socket);
            turn=targetTurn.mul(new Quaternionf(armRot).conjugate());
        }
        if(idle>0 && hold==0) {
            // Grounded rest. Both hands close over the same vertical grip. Drive
            // the arm rotations from the desired palms, leaving the feet planted.
            float centre=ExcaliburSwordStroke.ease(idle,.02F,.73F);
            float drop=ExcaliburSwordStroke.ease(idle,.60F,.94F);
            float settle=ExcaliburSwordStroke.ease(idle,.94F,1F);
            float join=ExcaliburSwordStroke.ease(idle,.36F,.93F);
            // Ease the shoulders by less than a pixel as the sword settles.
            // The stagger lets two equal-length arms share a vertical axis
            // below the face, with each palm at its own reachable height.
            float dy=.23F+3.15F*drop-.11F*settle;
            float upperDy=dy-3.72F;
            float span=palm.lengthSquared()-lead.x*lead.x;
            float front=Mth.sqrt(Math.max(.01F,span-dy*dy));
            float back=Mth.sqrt(Math.max(.01F,span-upperDy*upperDy));
            float stagger=.5F*(front-back)*centre;
            float lowerShoulder=.56F*drop;
            lead.setPos(lead.x,lead.y+lowerShoulder,lead.z+stagger);
            support.setPos(support.x,support.y+lowerShoulder,support.z-stagger);
            var seat=new Vector3f(0,lead.y+dy,lead.z-front);
            var restTurn=new Quaternionf().rotationY(sign*.04F);
            var targetTurn=new Quaternionf(turn).mul(armRot).slerp(restTurn.mul(mountTurn),centre);
            var top=new Vector3f(0,support.y+upperDy,support.z-back);
            var main=reach(lead,palm,seat);
            var second=reach(support,new Vector3f(-palm.x,palm.y,0),top);
            armRot=new Quaternionf(armRot).slerp(main,centre);
            setRotation(lead,armRot);
            setRotation(support,rotation(support).slerp(second,join));
            pivot=armRot.transform(upper,new Vector3f()).add(lead.x+slimX,lead.y,lead.z);
            var socket=armRot.transform(palm,new Vector3f()).add(lead.x,lead.y,lead.z);
            var placed=targetTurn.transform(centreToUpper,new Vector3f()).add(socket);
            target=placed.lerp(target,raised*(1-centre));
            turn=targetTurn.mul(new Quaternionf(armRot).conjugate());
        }
        float contact=Math.max(hold,ExcaliburSwordStroke.ease(idle,.02F,.28F));
        if (charging) contact=Math.max(contact,stroke==null?1F:raised);
        var wrist = new Wrist(pivot, target, turn, contact, hold>.5F || idle>.24F || charging && (stroke == null || raised >= .5F));
        WRISTS.computeIfAbsent(player, ignored -> new EnumMap<>(HumanoidArm.class)).put(arm, wrist);
        (right ? model.rightSleeve : model.leftSleeve).copyFrom(lead);
        if (charging || idle>0 || hold>0) (right ? model.leftSleeve : model.rightSleeve).copyFrom(support);
    }

    /** Both third-person render layers apply this in model space before vanilla translates to the hand. */
    public static void applyWrist(AbstractClientPlayer player, HumanoidArm arm, PoseStack pose) {
        WeaponRig.translate(player,arm,pose);
        mount(player,arm,pose);
    }

    static void mount(AbstractClientPlayer player,HumanoidArm arm,PoseStack pose) {
        var hands = WRISTS.get(player);
        var wrist = hands == null ? null : hands.get(arm);
        if (wrist == null) return;
        pose.translate(wrist.target.x / 16F, wrist.target.y / 16F, wrist.target.z / 16F);
        pose.mulPose(wrist.turn);
        pose.translate(-wrist.pivot.x / 16F, -wrist.pivot.y / 16F, -wrist.pivot.z / 16F);
    }

    static float contact(AbstractClientPlayer player,HumanoidArm arm) {
        var hands=WRISTS.get(player);
        var wrist=hands==null?null:hands.get(arm);
        return wrist==null?0:wrist.contact;
    }

    public static boolean stillGripping(AbstractClientPlayer player, HumanoidArm arm) {
        var hands = WRISTS.get(player);
        var opposite = hands == null ? null : hands.get(arm.getOpposite());
        return opposite != null && opposite.twoHands;
    }

    private static Quaternionf rotation(ModelPart arm) {
        return new Quaternionf().rotationZYX(arm.zRot, arm.yRot, arm.xRot);
    }

    private static void setRotation(ModelPart arm, Quaternionf rotation) {
        var angles = ExcaliburSwordStroke.modelAngles(rotation);
        arm.setRotation(angles.x, angles.y, angles.z);
    }

    private static Quaternionf reach(ModelPart arm,Vector3f local,Vector3f goal) {
        return new Quaternionf().rotationTo(local,new Vector3f(goal).sub(arm.x,arm.y,arm.z));
    }

    private static void alignHands(ModelPart lead, ModelPart support, Vector3f grip, float palmX, boolean right) {
        lead.xRot = Mth.clamp(lead.xRot, -2.55F, -1.18F);
        lead.zRot = 0;
        grip.rotateX(lead.xRot);
        float dx = lead.x - support.x, dy = lead.y - support.y, dz = lead.z - support.z;
        float shoulderSpan = Mth.sqrt(dx * dx + dz * dz);
        if (shoulderSpan < .01F) return;

        // Intersect the lead hand's horizontal arc with the support arm's reach sphere.
        float arcRadius = Mth.sqrt(grip.x * grip.x + grip.z * grip.z);
        float palmLengthSq = PALM_Y * PALM_Y + palmX * palmX;
        float along = (palmLengthSq - shoulderSpan * shoulderSpan - grip.lengthSquared() - dy * dy
                - 2 * dy * grip.y) / (2 * shoulderSpan);
        along = Mth.clamp(along, -arcRadius, arcRadius);
        float across = Mth.sqrt(Math.max(0, arcRadius * arcRadius - along * along)) * (right ? 1F : -1F);
        float gx = (along * dx - across * dz) / shoulderSpan;
        float gz = (along * dz + across * dx) / shoulderSpan;
        lead.yRot = (float)(Math.atan2(grip.z, grip.x) - Math.atan2(gz, gx));

        // Rotate the second cuboid from its own shoulder so its palm center lands on that exact point.
        float tx = dx + gx, ty = dy + grip.y, tz = dz + gz;
        support.xRot = (float)Math.asin(Mth.clamp(tz / PALM_Y, -1F, 1F));
        support.yRot = 0;
        support.zRot = (float)(Math.atan2(ty, tx) - Math.atan2(PALM_Y * Mth.cos(support.xRot), palmX));
    }
}

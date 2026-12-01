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
    private record Wrist(Vector3f pivot, Vector3f target, Quaternionf turn, boolean twoHands) {}

    public static void settle(PlayerModel<?> model, AbstractClientPlayer player, float partial) {
        WRISTS.remove(player);
        var stroke = ExcaliburChant.Client.swordStroke(player, partial);
        var hand = stroke == null ? ExcaliburChargePose.chargingHand(player) : stroke.hand();
        if (hand != null) {
            settleHand(model, player, hand, true, stroke, partial);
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
        var bladeAxis = upper.sub(lower, new Vector3f()).normalize();

        // Vanilla ITEM lifts the stationary arm by 18 degrees. Keep its walking and attack motion around the hip.
        float lowPitch = Mth.clamp((lead.xRot + Mth.PI / 10F) * .80F - .11F, -2.6F, .15F);
        var lowArm = new Quaternionf().rotationZYX(lead.zRot, lead.yRot, lowPitch);
        var freeArm = rotation(support);
        float strokeWeight = stroke == null ? 0F : ExcaliburSwordStroke.weight(stroke.tick());
        boolean recovering = stroke != null && stroke.tick() > ExcaliburChant.DURATION;
        float raised = recovering ? strokeWeight : charging ? ExcaliburChargePose.ease(
                ExcaliburChargePose.chargeAge(player, partial) / 10F) : 0F;
        var castTurn = new Quaternionf();
        var castOffset = new Vector3f();

        if (charging) {
            float swing = Mth.sin(Mth.sqrt(model.attackTime) * Mth.PI);
            lead.xRot = -1.38F + .32F * Mth.clamp(model.head.xRot, -.6F, .6F) - .36F * raised - .65F * swing;
            float palmX = (right ? 1F : -1F) * (slim ? .5F : 1F);
            alignHands(lead, support, new Vector3f(lower).add(slimX, 0, 0), palmX, right);
            if (!ExcaliburItem.isConcealed(stack)) {
                var leadRot = rotation(lead);
                var shoulder = new Vector3f(lead.x, lead.y, lead.z);
                var otherShoulder = new Vector3f(support.x, support.y, support.z);
                var mount = new Vector3f(shoulder).add(slimX, 0, 0);
                var grip = leadRot.transform(upper, new Vector3f()).add(mount);
                var secondGrip = leadRot.transform(lower, new Vector3f()).add(mount);
                var pose = ExcaliburSwordStroke.solve(stroke == null ? 0F : stroke.tick(), strokeWeight, model.head.xRot, model.head.yRot,
                        shoulder, otherShoulder, grip, secondGrip);
                var delta = pose.shoulders();
                lead.setPos(lead.x + delta.x, lead.y + delta.y, lead.z + delta.z);
                support.setPos(support.x + delta.x, support.y + delta.y, support.z + delta.z);
                setRotation(lead, new Quaternionf(pose.leadArm()).mul(leadRot));
                setRotation(support, new Quaternionf(pose.supportArm()).mul(rotation(support)));
                var pivot = pose.leadArm().transform(grip.sub(mount, new Vector3f())).add(mount).add(delta);
                castOffset.set(pose.upper()).sub(pivot);
                castTurn.set(pose.blade()).mul(new Quaternionf(pose.leadArm()).conjugate());
            }
        }
        var castArm = rotation(lead);
        var armRot = castArm;
        var turn = castTurn;
        if (raised < 1F) {
            // The point clears the outside of the leg when seen from behind. Rotate about the grip in the palm.
            var lowAxis = new Vector3f(right ? -.44F : .44F, .62F, -.65F).normalize();
            // Let the wrist lift slightly on the backswing and while crouching so the toe clears the ground.
            lowAxis.rotateX(-Math.max(0F, lowPitch + .11F) - (model.crouching ? .28F : 0F));
            var localTurn = new Quaternionf().rotationTo(bladeAxis, lowAxis);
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
        var target = new Vector3f(pivot).fma(raised, castOffset);
        var wrist = new Wrist(pivot, target, turn, charging && (!recovering || strokeWeight >= .5F));
        WRISTS.computeIfAbsent(player, ignored -> new EnumMap<>(HumanoidArm.class)).put(arm, wrist);
        (right ? model.rightSleeve : model.leftSleeve).copyFrom(lead);
        if (charging) (right ? model.leftSleeve : model.rightSleeve).copyFrom(support);
    }

    /** Both third-person render layers apply this in model space before vanilla translates to the hand. */
    public static void applyWrist(AbstractClientPlayer player, HumanoidArm arm, PoseStack pose) {
        var hands = WRISTS.get(player);
        var wrist = hands == null ? null : hands.get(arm);
        if (wrist == null) return;
        pose.translate(wrist.target.x / 16F, wrist.target.y / 16F, wrist.target.z / 16F);
        pose.mulPose(wrist.turn);
        pose.translate(-wrist.pivot.x / 16F, -wrist.pivot.y / 16F, -wrist.pivot.z / 16F);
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

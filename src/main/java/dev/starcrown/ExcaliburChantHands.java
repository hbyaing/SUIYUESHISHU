package dev.starcrown;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** First-person sword grips using the local player's vanilla arm and sleeve meshes. */
@Mod.EventBusSubscriber(modid = StarcrownDoll.ID, value = Dist.CLIENT)
public final class ExcaliburChantHands {
    private static InteractionHand controlledHand(Minecraft mc) {
        if (mc.player == null || mc.getCameraEntity() != mc.player || !mc.options.getCameraType().isFirstPerson()) return null;
        var active=ExcaliburChargePose.chargingHand(mc.player);
        if (active!=null) return active;
        // Vanilla draws a bare main arm even when the other hand holds an
        // item. The paired off-hand rig already submits both arms.
        if (mc.player.getOffhandItem().getItem() instanceof ExcaliburItem
                && ExcaliburView.paired(mc.player,InteractionHand.OFF_HAND))
            return InteractionHand.OFF_HAND;
        return null;
    }

    static boolean hidesSupport(RenderHandEvent event) {
        var hand = controlledHand(Minecraft.getInstance());
        return hand != null && event.getHand() != hand;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void hideSupport(RenderHandEvent event) {
        var mc = Minecraft.getInstance();
        var occupied = controlledHand(mc);
        if (occupied == null || event.getHand() == occupied) return;
        event.setCanceled(true);
        // Vanilla renders only the weapon hand while using a bow, or only the main hand with a loaded crossbow.
        // When that is the support hand, this event is the only opportunity to draw the chanting sword.
        var player = mc.player;
        if (ExcaliburChargePose.twoHanded(player) != occupied && ExcaliburMotion.restingHand(player)!=occupied) return;
        boolean swordHandSkipped = player.isUsingItem()
                ? player.getUsedItemHand() == event.getHand() && (player.getUseItem().is(Items.BOW) || player.getUseItem().is(Items.CROSSBOW))
                : occupied == InteractionHand.OFF_HAND && player.getMainHandItem().is(Items.CROSSBOW)
                        && CrossbowItem.isCharged(player.getMainHandItem());
        if (swordHandSkipped) grip(event, player, occupied, player.getItemInHand(occupied), true);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hands(RenderHandEvent event) {
        var mc = Minecraft.getInstance();
        var stack = event.getItemStack();
        if (mc.player==null || mc.getCameraEntity()!=mc.player || !mc.options.getCameraType().isFirstPerson()
                || !(stack.getItem() instanceof ExcaliburItem) || mc.player.isInvisible()
                || !(mc.player.getItemInHand(event.getHand()).getItem() instanceof ExcaliburItem)) return;
        var occupied=controlledHand(mc);
        if (occupied!=null && occupied!=event.getHand()) return;
        grip(event, mc.player, event.getHand(), stack, false);
    }

    private static void grip(RenderHandEvent event, LocalPlayer player, InteractionHand hand, ItemStack stack, boolean drawSword) {
        var mc = Minecraft.getInstance();
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        boolean left = arm == HumanoidArm.LEFT;
        var context = left ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
        // A fallback call receives the other hand's equip progress, so its already-held sword stays level.
        var weapon = new PoseStack();
        var view=ExcaliburView.sample(player,arm,event.getPartialTick(),drawSword?0F:event.getEquipProgress());
        view.apply(weapon,left);
        if (drawSword) {
            var pose = event.getPoseStack();
            pose.pushPose();
            try {
                pose.mulPoseMatrix(weapon.last().pose());
                pose.last().normal().mul(weapon.last().normal());
                mc.getItemRenderer().renderStatic(player, stack, context, left, pose, event.getMultiBufferSource(),
                        player.level(), event.getPackedLight(), OverlayTexture.NO_OVERLAY, player.getId());
                if (ExcaliburChargePose.chantHand(player) == hand) ExcaliburChargePose.gatherOnBlade(pose, event.getMultiBufferSource(), player, stack, context, left, event.getPartialTick());
            } finally {
                pose.popPose();
            }
        }
        if (player.isInvisible() || !(mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer)) return;
        mc.getItemRenderer().getModel(stack, player.level(), player, player.getId()).applyTransform(context, weapon, left);
        arm(event,player,renderer,arm,weapon,view,true);
        if(view.paired() || (view.support()>0F &&
                (ExcaliburChargePose.twoHanded(player)==hand || ExcaliburMotion.restingHand(player)==hand)))
            arm(event,player,renderer,arm.getOpposite(),weapon,view,false);
    }

    /** Reuse the same camera-space socket as the item. Rotation about the long
     * axis turns the broad face edge-on without carrying either arm through it. */
    private static void arm(RenderHandEvent event, LocalPlayer player, PlayerRenderer renderer, HumanoidArm arm,
                            PoseStack weapon, ExcaliburView view, boolean upper) {
        var grip=sampleArm(player,arm,weapon,view,upper);
        drawArm(event.getPoseStack(),event.getMultiBufferSource(),event.getPackedLight(),
                player,renderer,arm,grip.wrist,grip.direction,grip.roll,grip.scale,view.straight());
    }

    record Grip(Vector3f wrist,Vector3f direction,float roll,float scale) {}
    static Grip sampleArm(LocalPlayer player,HumanoidArm arm,PoseStack weapon,ExcaliburView view,boolean upper) {
        int side=arm==HumanoidArm.RIGHT?1:-1;
        boolean slim="slim".equals(player.getModelName());
        float high=view.overhead(), rest=view.planted();
        float reach=upper ? view.grip() : view.support();
        float along=upper ? -.018F+.080F*reach : -.085F;
        along=net.minecraft.util.Mth.lerp(rest,along,upper ? .009F : -.100F);
        float stroke=net.minecraft.util.Mth.clamp(view.reach(),0F,1F);
        float carry=view.paired() ? (1F-reach)*(1F-stroke) : 0F;
        along=net.minecraft.util.Mth.lerp(stroke,along,upper?.052F:-.106F);
        // The steady pose seats the two hand boxes against one another.
        // Keep the guard hand fixed and bring the rear hand up the wrap.
        along=net.minecraft.util.Mth.lerp(carry,along,upper?.048F:-.075F);
        var wrist=weapon.last().pose().transformPosition(0,along,0,new Vector3f());
        wrist.add(side*(upper ? .005F : .011F),upper?-.005F:.003F,-.016F);
        if(!upper && !view.paired()) wrist=new Vector3f(side*.34F,-.68F,-.49F).lerp(wrist,Math.max(stroke,reach));
        var direction=upper ? new Vector3f(-side*.43F,.42F,-.74F) : new Vector3f(-side*.63F,.34F,-.63F);
        if(upper) direction.lerp(new Vector3f(-side*.52F,.55F,-.64F),reach);
        direction.lerp(new Vector3f(-side*(upper?.36F:.42F),.96F,-.67F),high)
                 .lerp(upper ? new Vector3f(-side*.94F,.105F,-.34F)
                             : new Vector3f(-side*.82F,.34F,-.52F),rest).normalize();
        if(carry>0) {
            // Keep a visible V between the two sleeves. The sockets are on
            // the blue wrap, so both hands move with breathing and walking.
            var relaxed=upper ? new Vector3f(-side*.56F,.43F,-.73F)
                    : new Vector3f(-side*.76F,.28F,-.62F);
            direction.lerp(relaxed.normalize(),carry).normalize();
        }
        if(stroke>0) {
            // Each arm has its own line back to the lower frame. Once both
            // hands leave the screen the elbows travel with the shared grip.
            float elbowX=wrist.x+side*(upper?.174F:.148F)+wrist.x*.14F;
            var elbow=new Vector3f(elbowX,Math.min(-.486F,wrist.y-.12F),-.145F);
            var flex=new Vector3f(wrist).sub(elbow).normalize();
            direction.lerp(flex,stroke).normalize();
        }
        float roll=side*((upper?.20F:.45F)+view.bank()*(upper?1F:.63F))*(1-.6F*rest);
        float scale=upper?net.minecraft.util.Mth.lerp(reach,.60F,.435F):.424F;
        scale=net.minecraft.util.Mth.lerp(stroke,scale,upper?.594F:.55F);
        scale=net.minecraft.util.Mth.lerp(carry,scale,upper?.473F:.454F);
        scale=net.minecraft.util.Mth.lerp(rest,scale+.058F*high,upper?.404F:.407F);
        if(slim) scale*=1.08F;
        // The vanilla arm origin is its end cap. Put the palm, not the end
        // cap, over each grip socket when the pommel is uppermost.
        wrist.fma(scale*net.minecraft.util.Mth.lerp(rest,.113F*(upper?1-reach:stroke+carry),.121F),direction);
        return new Grip(wrist,direction,roll,scale);
    }

    // Both the vanilla draw and the first few frames of a wind clip use this
    // exact arm projection, including the sleeve, wrist offset and slim skin.
    static JointMesh.Bend armProjection(PoseStack pose,int side,boolean slim,Vector3f wrist,
                                         Vector3f forward,float roll,float scale) {
        return armProjection(pose,side,slim,wrist,forward,roll,scale,0);
    }

    private static JointMesh.Bend armProjection(PoseStack pose,int side,boolean slim,Vector3f wrist,
                                               Vector3f forward,float roll,float scale,float straight) {
        Vector3f across = new Vector3f(-forward.z, 0, forward.x).normalize();
        Vector3f normal = across.cross(forward, new Vector3f());
        var rotation = new Quaternionf().setFromNormalized(new Matrix3f(across, forward, normal)).rotateY(-roll);
        pose.translate(wrist.x, wrist.y, wrist.z);
        pose.mulPose(rotation);
        // Keep the last two pixels of the fist at the socket even during a high
        // guard. Only the upper arm reaches back out of the camera frustum.
        float deck=(wrist.y-.83F*wrist.z+scale*.27F)/Math.max(.2F,forward.y-.83F*forward.z);
        float span=Math.max(1F,deck/(.75F*scale));
        float centre=-side*(slim?.5F:1F);
        pose.scale(scale,scale,scale);
        pose.translate(-centre/16F,-10F/16F,0);
        var back=new Quaternionf(rotation).conjugate();
        var outside=back.transform(new Vector3f(side*.94F,-1.02F,.32F));
        // Bending towards the outside of the frame leaves the sight line clear.
        outside.y=0;
        var palm=new Vector3f(0,8,0);
        var elbow=new Vector3f(outside).add(0,4-2*(span-1),0);
        var shoulder=back.transform(new Vector3f(-side*.25F,-1.62F,1.35F));
        shoulder.y=-10*(span-1);
        // Fade out the lateral joint offsets while preserving the socket and
        // the length needed to keep the shoulder cap outside the hand camera.
        if (straight > 0) {
            elbow.lerp(new Vector3f(0,10-6*span,0),straight);
            shoulder.lerp(new Vector3f(0,10-10*span,0),straight);
        }
        var top=new Vector3f(elbow).sub(shoulder);
        var fore=new Vector3f(palm).sub(elbow);
        return new JointMesh.Bend(centre,4,8,shoulder,elbow,palm,
                new Quaternionf().rotationTo(0,1,0,top.x,top.y,top.z),
                new Quaternionf().rotationTo(0,1,0,fore.x,fore.y,fore.z),new Quaternionf());
    }

    static void drawArm(PoseStack pose, MultiBufferSource buffers, int light, LocalPlayer player,
                                PlayerRenderer renderer, HumanoidArm arm, Vector3f wrist, Vector3f forward,
                                float roll, float scale) {
        drawArm(pose,buffers,light,player,renderer,arm,wrist,forward,roll,scale,0);
    }

    private static void drawArm(PoseStack pose,MultiBufferSource buffers,int light,LocalPlayer player,
                                PlayerRenderer renderer,HumanoidArm arm,Vector3f wrist,Vector3f forward,
                                float roll,float scale,float straight) {
        boolean right = arm == HumanoidArm.RIGHT;
        int side = right ? 1 : -1;
        boolean slim = "slim".equals(player.getModelName());
        var model = renderer.getModel();
        var skin = player.getSkinTextureLocation();
        boolean hasSleeve = player.isModelPartShown(right ? PlayerModelPart.RIGHT_SLEEVE : PlayerModelPart.LEFT_SLEEVE);
        pose.pushPose();
        try {
            var chain=armProjection(pose,side,slim,wrist,forward,roll,scale,straight);
            var limb=right?model.rightArm:model.leftArm;
            var sleeve=right?model.rightSleeve:model.leftSleeve;
            JointMesh.push();
            try {
                JointMesh.bind(limb,chain);
                JointMesh.bind(sleeve,chain);
                drawPart(limb,pose,buffers.getBuffer(RenderType.entitySolid(skin)),light);
                if (hasSleeve) drawPart(sleeve,pose,buffers.getBuffer(RenderType.entityTranslucent(skin)),light);
            } finally {
                JointMesh.pop();
            }
        } finally {
            pose.popPose();
        }
    }

    static void drawPart(ModelPart part, PoseStack pose, VertexConsumer vertices, int light) {
        var previous = part.storePose();
        boolean visible = part.visible;
        try {
            part.setPos(0, 0, 0);
            part.setRotation(0, 0, 0);
            part.visible = true;
            part.render(pose, vertices, light, OverlayTexture.NO_OVERLAY);
        } finally {
            part.loadPose(previous);
            part.visible = visible;
        }
    }
}

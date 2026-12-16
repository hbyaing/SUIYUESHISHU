package dev.starcrown;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** View-model camera space only. Never changes the world camera, hitboxes or clocks. */
@Mod.EventBusSubscriber(modid=StarcrownDoll.ID,value=Dist.CLIENT)
public final class StudioHands {
    private static WeakReference<RenderHandEvent> submitted=new WeakReference<>(null);
    static boolean rendered(RenderHandEvent e){return submitted.get()==e;}
    @SubscribeEvent(priority=EventPriority.HIGH)
    public static void draw(RenderHandEvent e) {
        var mc=Minecraft.getInstance();var p=mc.player;
        if(p==null || e.getHand()!=InteractionHand.MAIN_HAND || p.isInvisible() || mc.getCameraEntity()!=p ||
                !mc.options.getCameraType().isFirstPerson() || !e.getItemStack().is(p.getMainHandItem().getItem()) ||
                !(mc.getEntityRenderDispatcher().getRenderer(p) instanceof PlayerRenderer renderer))return;
        var f=StudioClips.sample(p,e.getPartialTick(),true);if(f==null)return;
        var model=renderer.getModel();var pose=e.getPoseStack();var buffers=e.getMultiBufferSource();int light=e.getPackedLight();
        var stack=e.getItemStack();boolean left=p.getMainArm()==HumanoidArm.LEFT,ea=stack.is(StarcrownDoll.EA.get());
        var display=left?ItemDisplayContext.FIRST_PERSON_LEFT_HAND:ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
        var skin=p.getSkinTextureLocation();var cam=f.pos[17];var anchor=f.pos[16];
        if(f.carry>0) {
            // Convert the native pose once to the clip's model-pixel coordinates.
            var view=ExcaliburView.sample(p,p.getMainArm(),e.getPartialTick(),0,false);
            var idle=new PoseStack();view.apply(idle,left);
            mc.getItemRenderer().getModel(stack,p.level(),p,p.getId()).applyTransform(display,idle,left);
            var intoClip=new Matrix4f().rotate(new Quaternionf(f.rot[17]).conjugate())
                    .translate(-cam.x,-cam.y,-cam.z).scale(16);
            var prop=new Matrix4f(intoClip).mul(idle.last().pose());
            anchor.lerp(prop.getTranslation(new Vector3f()),f.carry);
            f.rot[16].slerp(prop.getUnnormalizedRotation(new Quaternionf()),f.carry);
            f.itemScale+=(prop.getScale(new Vector3f()).x/16F-f.itemScale)*f.carry;
            boolean slim="slim".equals(p.getModelName());
            for(int i=0;i<2;i++) {
                var arm=i==0?HumanoidArm.RIGHT:HumanoidArm.LEFT;
                var g=ExcaliburChantHands.sampleArm(p,arm,idle,view,arm==p.getMainArm());
                var base=new PoseStack();
                var bend=ExcaliburChantHands.armProjection(base,i==0?1:-1,slim,g.wrist(),g.direction(),g.roll(),g.scale());
                var local=new Matrix4f(intoClip).mul(base.last().pose()).scale(1F/16F);
                var carry=new JointMesh.Bend(v->new Matrix4f(local).mul(bend.row((float)v)));
                if(i==0)f.carryRight=carry;else f.carryLeft=carry;
            }
        }
        e.setCanceled(true);submitted=new WeakReference<>(e);pose.pushPose();
        try {
            pose.translate(cam.x/16F,cam.y/16F,cam.z/16F);pose.mulPose(f.rot[17]);
            JointMesh.push();
            try {
                StudioClips.arms(f,model,"slim".equals(p.getModelName()),true);
                var solid=buffers.getBuffer(RenderType.entitySolid(skin));
                ExcaliburChantHands.drawPart(model.rightArm,pose,solid,light);
                ExcaliburChantHands.drawPart(model.leftArm,pose,solid,light);
                var layer=buffers.getBuffer(RenderType.entityTranslucent(skin));
                if(p.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE))ExcaliburChantHands.drawPart(model.rightSleeve,pose,layer,light);
                if(p.isModelPartShown(PlayerModelPart.LEFT_SLEEVE))ExcaliburChantHands.drawPart(model.leftSleeve,pose,layer,light);
            } finally {JointMesh.pop();}
            // Blender and both render paths share one item pivot. Undo only the display preset.
            var preset=new PoseStack();mc.getItemRenderer().getModel(stack,p.level(),p,p.getId()).applyTransform(display,preset,left);
            if(ea)preset.mulPose(Axis.YP.rotationDegrees(180));
            var mat=preset.last().pose();var shift=mat.getTranslation(new Vector3f());
            float scale=(ea?1:f.itemScale)/Math.max(.001F,mat.getScale(new Vector3f()).x);
            pose.translate(anchor.x/16F,anchor.y/16F,anchor.z/16F);pose.mulPose(f.rot[16]);
            pose.scale(scale,scale,scale);pose.mulPose(mat.getUnnormalizedRotation(new Quaternionf()).conjugate());
            pose.translate(-shift.x,-shift.y,-shift.z);
            if(!ea && ExcaliburItem.isConcealed(stack))ExcaliburAirRefraction.draw(p,stack,display,left,pose);
            mc.getItemRenderer().renderStatic(p,stack,display,left,pose,buffers,p.level(),light,OverlayTexture.NO_OVERLAY,p.getId());
            if(!ea) {
                ExcaliburWindBlade.draw(p,stack,display,left,pose,buffers);
                ExcaliburChargePose.afterFirstPersonSword(pose,buffers,p,stack,display,left);
            }
        } finally {pose.popPose();}
    }
}

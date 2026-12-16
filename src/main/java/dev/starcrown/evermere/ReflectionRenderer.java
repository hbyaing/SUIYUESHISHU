package dev.starcrown.evermere;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import dev.starcrown.StarcrownDoll;

@Mod.EventBusSubscriber(modid=Evermere.ID,bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class ReflectionRenderer implements BlockEntityRenderer<Evermere.Reflection> {
    private ItemStack image=ItemStack.EMPTY;
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(Evermere.IMAGE.get(),ctx -> new ReflectionRenderer());
    }
    @Override public void render(Evermere.Reflection be,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay) {
        var state=be.getBlockState();
        if(be.getLevel()==null || !state.is(Evermere.HEART.get()) || state.getValue(Glyph.PHASE)!=3) return;
        if(image.isEmpty()) {
            Item item=StarcrownDoll.EXCALIBUR.get();
            if(item==Items.AIR) return;
            image=new ItemStack(item);
        }
        double t=(be.getLevel().getGameTime()%24000+partial)*Math.PI/120;
        pose.pushPose();
        pose.translate(.5,2.52+.095*Math.sin(t*3),.5);
        pose.mulPose(Axis.YP.rotationDegrees(180-state.getValue(Glyph.FACING).toYRot()+(float)Math.sin(t)*21));
        pose.mulPose(Axis.ZP.rotationDegrees(180));
        pose.scale(2.48f,2.48f,2.48f);
        Minecraft.getInstance().getItemRenderer().renderStatic(image,ItemDisplayContext.FIXED,LightTexture.FULL_BRIGHT,
            OverlayTexture.NO_OVERLAY,pose,buffers,be.getLevel(),0);
        pose.popPose();
    }
}

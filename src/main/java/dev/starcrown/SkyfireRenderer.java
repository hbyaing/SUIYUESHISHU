package dev.starcrown;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Blocks;

final class SkyfireRenderer extends EntityRenderer<SkyfireProjectileEntity>{
    SkyfireRenderer(EntityRendererProvider.Context context){super(context);shadowRadius=0;}
    @Override public ResourceLocation getTextureLocation(SkyfireProjectileEntity entity){return InventoryMenu.BLOCK_ATLAS;}
    @Override public void render(SkyfireProjectileEntity entity,float yaw,float partial,PoseStack pose,MultiBufferSource buf,int light){
        pose.pushPose();
        pose.translate(-.75,-.05,-.75);
        pose.scale(1.5f,1.5f,1.5f);
        net.minecraft.client.Minecraft.getInstance().getBlockRenderer().renderSingleBlock(
                Blocks.MAGMA_BLOCK.defaultBlockState(),pose,buf,light,OverlayTexture.NO_OVERLAY);
        pose.popPose();
        super.render(entity,yaw,partial,pose,buf,light);
    }
}

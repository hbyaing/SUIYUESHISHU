package dev.starcrown.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.starcrown.ExcaliburGold;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(ItemRenderer.class)
public abstract class ExcaliburBladeMaterial {
    private static final String HELD = "(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;"
            + "Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/level/Level;III)V";

    // Forge enumerates each baked submodel's RenderType here for every ItemDisplayContext,
    // before choosing glint/outline buffers. Retain the original pass list and baked quads.
    private static final String BAKED = "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;"
            + "ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;"
            + "IILnet/minecraft/client/resources/model/BakedModel;)V";

    @ModifyVariable(method = {"render" + BAKED, "m_115143_" + BAKED}, at = @At("STORE"),
            ordinal = 0, remap = false, require = 1)
    private RenderType packBladeMaterial(RenderType type, ItemStack stack, ItemDisplayContext display) {
        return ExcaliburGold.displayMaterial(type);
    }

    @ModifyVariable(method = {"renderStatic" + HELD, "m_269491_" + HELD}, at = @At("HEAD"),
            argsOnly = true, ordinal = 0, remap = false, require = 1)
    private MultiBufferSource chargeBlade(MultiBufferSource buffers, LivingEntity bearer, ItemStack stack,
                                          ItemDisplayContext display, boolean leftHand, PoseStack pose) {
        return ExcaliburGold.heldMaterial(buffers, bearer, stack, display, leftHand, pose);
    }
}

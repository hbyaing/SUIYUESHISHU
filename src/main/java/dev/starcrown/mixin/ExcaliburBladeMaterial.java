package dev.starcrown.mixin;

import dev.starcrown.ExcaliburGold;
import net.minecraft.client.renderer.MultiBufferSource;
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

    @ModifyVariable(method = {"renderStatic" + HELD, "m_269491_" + HELD}, at = @At("HEAD"),
            argsOnly = true, ordinal = 0, remap = false, require = 1)
    private MultiBufferSource chargeBlade(MultiBufferSource buffers, LivingEntity bearer, ItemStack stack,
                                          ItemDisplayContext display, boolean leftHand) {
        return ExcaliburGold.heldMaterial(buffers, bearer, stack, display, leftHand);
    }
}

package dev.starcrown.mixin;

import dev.starcrown.ExcaliburItem;
import dev.starcrown.ShaderPackCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Optional Oculus 1.8.0 hand bridge. The native thin contours don't depend on this injection. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.pathways.HandRenderer", remap = false)
public abstract class ExcaliburOculusHand {
    // Oculus recognizes only translucent BlockItems by default. Invisible Air is a plain item.
    @Inject(method = "isHandTranslucent(Lnet/minecraft/world/InteractionHand;)Z", at = @At("HEAD"),
            cancellable = true, remap = false, require = 0)
    private void starcrown$windIsTranslucent(InteractionHand hand, CallbackInfoReturnable<Boolean> result) {
        var player = Minecraft.getInstance().player;
        if (player != null && ShaderPackCompat.active() && player.getItemInHand(hand).getItem() instanceof ExcaliburItem
                && ExcaliburItem.isConcealed(player.getItemInHand(hand))) {
            result.setReturnValue(true);
        }
    }
}

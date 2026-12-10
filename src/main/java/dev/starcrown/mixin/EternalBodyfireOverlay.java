package dev.starcrown.mixin;

import dev.starcrown.EternalReturn;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Change only vanilla's visual conditional, leaving its Forge cancelable fire-overlay hook intact. */
@Mixin(value=ScreenEffectRenderer.class,priority=900)
public abstract class EternalBodyfireOverlay {
    @Redirect(method="renderScreenEffect",at=@At(value="INVOKE",target="Lnet/minecraft/client/player/LocalPlayer;isOnFire()Z"),
            remap=false,require=0)
    private static boolean starcrown$namedBodyfire(LocalPlayer player){
        return player.isOnFire()||EternalReturn.showBodyfire(player);
    }

    @Redirect(method="m_110718_",at=@At(value="INVOKE",target="Lnet/minecraft/client/player/LocalPlayer;m_6060_()Z"),
            remap=false,require=0)
    private static boolean starcrown$srgBodyfire(LocalPlayer player){
        return player.isOnFire()||EternalReturn.showBodyfire(player);
    }
}

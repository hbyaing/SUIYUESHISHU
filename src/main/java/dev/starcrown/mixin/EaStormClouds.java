package dev.starcrown.mixin;

import dev.starcrown.EaAtmosphere;
import dev.starcrown.ExcaliburDawn;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The eclipse substitutes the vanilla cloud plane for this draw only. Never change Options. */
@Mixin(LevelRenderer.class)
public abstract class EaStormClouds {
    @Inject(method={"renderClouds","m_253054_"},at=@At("HEAD"),cancellable=true,remap=false,require=1)
    private void starcrown$stormClouds(CallbackInfo ci){
        if(EaAtmosphere.replacesClouds() || ExcaliburDawn.replacesClouds())ci.cancel();
    }
}

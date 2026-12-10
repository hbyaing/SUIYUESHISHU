package dev.starcrown.mixin;

import dev.starcrown.EternalResonance;
import net.minecraft.world.effect.MobEffectInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MobEffectInstance.class)
public abstract class EternalPotionMark implements EternalResonance.InfusedPotion {
    @Unique private boolean starcrown$blessed;
    @Override public boolean starcrown$infused(){return starcrown$blessed;}
    @Override public void starcrown$infuse(boolean enabled){starcrown$blessed=enabled;}

    @Inject(method="<init>(Lnet/minecraft/world/effect/MobEffectInstance;)V",at=@At("RETURN"),remap=false,require=1)
    private void starcrown$preserve(MobEffectInstance source,CallbackInfo ci){
        starcrown$blessed=((EternalResonance.InfusedPotion)source).starcrown$infused();
    }
    @Inject(method={"update(Lnet/minecraft/world/effect/MobEffectInstance;)Z","m_19558_(Lnet/minecraft/world/effect/MobEffectInstance;)Z"},
            at=@At("RETURN"),remap=false,require=1)
    private void starcrown$merge(MobEffectInstance incoming,CallbackInfoReturnable<Boolean> ci){
        if(ci.getReturnValue()&&((EternalResonance.InfusedPotion)incoming).starcrown$infused())starcrown$blessed=true;
    }
}

package dev.starcrown.mixin;

import dev.starcrown.EternalResonance;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Forge 1.20 AttributesLib independently rolls a second crit in LivingHurtEvent. Opt out only for this item's policy. */
@Pseudo
@Mixin(targets="dev.shadowsoffire.attributeslib.impl.AttributeEvents",remap=false)
public abstract class EternalAttributesLibCritical {
    @Inject(method="apothCriticalStrike(Lnet/minecraftforge/event/entity/living/LivingHurtEvent;)V",
            at=@At("HEAD"),cancellable=true,remap=false,require=0)
    private void starcrown$oneCritOnly(LivingHurtEvent e,CallbackInfo ci){
        if(EternalResonance.supersedesAttributesLib(e.getSource()))ci.cancel();
    }
}

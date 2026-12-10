package dev.starcrown.mixin;

import dev.starcrown.EternalResonance;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MobEffect.class)
public abstract class EternalInstantEffect {
    private static final String METHOD="(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/LivingEntity;ID)V";
    @Inject(method={"applyInstantenousEffect"+METHOD,"m_19461_"+METHOD},at=@At("HEAD"),cancellable=true,remap=false,require=1)
    private void starcrown$blockInstant(Entity source,Entity cause,LivingEntity target,int amplifier,double dose,CallbackInfo ci){
        if(EternalResonance.blocks(target,(MobEffect)(Object)this))ci.cancel();
    }
    @ModifyVariable(method={"applyInstantenousEffect"+METHOD,"m_19461_"+METHOD},at=@At("HEAD"),argsOnly=true,ordinal=0,remap=false,require=1)
    private int starcrown$strongerDose(int value,Entity source,Entity cause,LivingEntity target){
        return EternalResonance.externalBenefit((MobEffect)(Object)this)&&EternalResonance.mode(target)>0?EternalResonance.stronger(value):value;
    }
}

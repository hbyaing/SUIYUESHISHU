package dev.starcrown.mixin;

import dev.starcrown.EternalResonance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.effect.MobEffectInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Add, force-add, and direct instant application are different vanilla paths. */
@Mixin(LivingEntity.class)
public abstract class EternalLife {
    private static final String ADD="(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z";
    private static final String FORCE="(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)V";
    @Inject(method={"addEffect"+ADD,"m_147207_"+ADD},at=@At("HEAD"),cancellable=true,remap=false,require=1)
    private void starcrown$reject(MobEffectInstance effect,Entity source,CallbackInfoReturnable<Boolean> result){
        if(EternalResonance.blocks((LivingEntity)(Object)this,effect.getEffect()))result.setReturnValue(false);
    }
    @Inject(method={"forceAddEffect"+FORCE,"m_147215_"+FORCE},at=@At("HEAD"),cancellable=true,remap=false,require=1)
    private void starcrown$rejectForce(MobEffectInstance effect,Entity source,CallbackInfo result){
        if(EternalResonance.blocks((LivingEntity)(Object)this,effect.getEffect()))result.cancel();
    }
    @ModifyVariable(method={"addEffect"+ADD,"m_147207_"+ADD,"forceAddEffect"+FORCE,"m_147215_"+FORCE},
            at=@At("HEAD"),argsOnly=true,ordinal=0,remap=false,require=2)
    private MobEffectInstance starcrown$bless(MobEffectInstance incoming){
        return EternalResonance.infuse((LivingEntity)(Object)this,incoming);
    }
}

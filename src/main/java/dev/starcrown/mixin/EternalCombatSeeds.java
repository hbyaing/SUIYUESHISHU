package dev.starcrown.mixin;

import java.util.ArrayDeque;
import dev.starcrown.EternalReturn;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observe only the health write inside actuallyHurt, not its cancellable Forge events.
 * Player overrides rather than calls LivingEntity.actuallyHurt. A stack isolates nested hits.
 */
@Mixin({LivingEntity.class,Player.class})
public abstract class EternalCombatSeeds {
    // The ordinary path makes no allocations. Only a nested health write needs a spill slot.
    @Unique private float starcrown$beforeDamage;
    @Unique private int starcrown$hitDepth;
    @Unique private ArrayDeque<Float> starcrown$outerHealth;
    @Inject(method={"actuallyHurt(Lnet/minecraft/world/damagesource/DamageSource;F)V",
            "m_6475_(Lnet/minecraft/world/damagesource/DamageSource;F)V"}, at={
            @At(value="INVOKE",target="Lnet/minecraft/world/entity/LivingEntity;setHealth(F)V"),
            @At(value="INVOKE",target="Lnet/minecraft/world/entity/LivingEntity;m_21153_(F)V"),
            @At(value="INVOKE",target="Lnet/minecraft/world/entity/player/Player;setHealth(F)V"),
            @At(value="INVOKE",target="Lnet/minecraft/world/entity/player/Player;m_21153_(F)V")},
            remap=false,require=1,allow=1)
    private void starcrown$snapshotDamage(DamageSource source,float raw,CallbackInfo ci){
        var target=(LivingEntity)(Object)this;
        if(target.level().isClientSide)return;
        if(starcrown$hitDepth++>0){
            if(starcrown$outerHealth==null)starcrown$outerHealth=new ArrayDeque<>();
            starcrown$outerHealth.push(starcrown$beforeDamage);
        }
        starcrown$beforeDamage=target.getHealth();
    }
    @Inject(method={"actuallyHurt(Lnet/minecraft/world/damagesource/DamageSource;F)V",
            "m_6475_(Lnet/minecraft/world/damagesource/DamageSource;F)V"}, at={
            @At(value="INVOKE",target="Lnet/minecraft/world/entity/LivingEntity;setHealth(F)V",shift=At.Shift.AFTER),
            @At(value="INVOKE",target="Lnet/minecraft/world/entity/LivingEntity;m_21153_(F)V",shift=At.Shift.AFTER),
            @At(value="INVOKE",target="Lnet/minecraft/world/entity/player/Player;setHealth(F)V",shift=At.Shift.AFTER),
            @At(value="INVOKE",target="Lnet/minecraft/world/entity/player/Player;m_21153_(F)V",shift=At.Shift.AFTER)},
            remap=false,require=1,allow=1)
    private void starcrown$countDamage(DamageSource source,float raw,CallbackInfo ci){
        var target=(LivingEntity)(Object)this;
        if(target.level().isClientSide)return;
        double before=starcrown$beforeDamage;
        if(--starcrown$hitDepth>0)starcrown$beforeDamage=starcrown$outerHealth.pop();
        EternalReturn.onCombatHealthLost(target,source,before-target.getHealth());
    }
}

package dev.starcrown.mixin;

import dev.starcrown.EternalReturn;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Unround only CombatRules' armour input, not the integer HUD/API or bypass selection. */
@Mixin(LivingEntity.class)
public abstract class EternalArmor {
    private static final String DAMAGE="(Lnet/minecraft/world/damagesource/DamageSource;F)F";
    private static final String RULE="Lnet/minecraft/world/damagesource/CombatRules;";
    @Group(name="starcrown$realArmor",min=1,max=1)
    @ModifyArg(method="getDamageAfterArmorAbsorb"+DAMAGE,
            at=@At(value="INVOKE",target=RULE+"getDamageAfterAbsorb(FFF)F"),
            index=1,remap=false,require=0,expect=0)
    private float starcrown$mappedArmor(float vanilla){
        return EternalReturn.armorForDamage((LivingEntity)(Object)this,vanilla);
    }
    @Group(name="starcrown$realArmor")
    @ModifyArg(method="m_21161_"+DAMAGE,
            at=@At(value="INVOKE",target=RULE+"m_19272_(FFF)F"),
            index=1,remap=false,require=0,expect=0)
    private float starcrown$productionArmor(float vanilla){
        return EternalReturn.armorForDamage((LivingEntity)(Object)this,vanilla);
    }
}

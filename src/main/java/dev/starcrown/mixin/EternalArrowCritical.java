package dev.starcrown.mixin;

import dev.starcrown.EternalResonance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractArrow.class)
public abstract class EternalArrowCritical {
    @Inject(method={"isCritArrow()Z","m_36792_()Z"},at=@At("RETURN"),cancellable=true,remap=false,require=1)
    private void starcrown$curseCrit(CallbackInfoReturnable<Boolean> ci){
        if(ci.getReturnValue()&&((AbstractArrow)(Object)this).getOwner() instanceof LivingEntity owner
                &&EternalResonance.mode(owner)<0)ci.setReturnValue(false);
    }
}

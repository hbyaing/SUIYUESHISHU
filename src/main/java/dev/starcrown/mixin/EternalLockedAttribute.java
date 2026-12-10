package dev.starcrown.mixin;

import dev.starcrown.EternalResonance;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AttributeInstance.class)
public abstract class EternalLockedAttribute {
    @Inject(method={"getValue()D","m_22135_()D"},at=@At("HEAD"),cancellable=true,remap=false,require=1)
    private void starcrown$readLock(CallbackInfoReturnable<Double> result){
        EternalResonance.lockValue((AttributeInstance)(Object)this,result);
    }
}

package dev.starcrown.mixin;

import dev.starcrown.EternalResonance;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
public abstract class EternalAbsorption {
    private static final String HIT="(Lnet/minecraft/world/damagesource/DamageSource;F)V";
    private static final String OWNER="Lnet/minecraft/world/entity/player/Player;";
    @Inject(method={"setAbsorptionAmount(F)V","m_7911_(F)V"},at=@At("HEAD"),remap=false,require=1)
    private void starcrown$trackOtherAbsorption(float next,CallbackInfo ci){
        EternalResonance.absorptionSet((Player)(Object)this,next);
    }
    @ModifyArg(method="actuallyHurt"+HIT,at=@At(value="INVOKE",target=OWNER+"setAbsorptionAmount(F)V"),index=0,remap=false,require=0)
    private float starcrown$debit(float next){return EternalResonance.damageDebit((Player)(Object)this,next);}
    @ModifyArg(method="m_6475_"+HIT,at=@At(value="INVOKE",target=OWNER+"m_7911_(F)V"),index=0,remap=false,require=0)
    private float starcrown$debitSrg(float next){return EternalResonance.damageDebit((Player)(Object)this,next);}
}

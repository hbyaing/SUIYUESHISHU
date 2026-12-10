package dev.starcrown;

import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.CriticalHitEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Functional two-item resonance, with independent ownership for transient effects. */
@Mod.EventBusSubscriber(modid=StarcrownDoll.ID)
public final class EternalResonance {
    private static final UUID LUCK_LOCK=UUID.fromString("40de8c8a-7e16-46d0-a931-3d193ed19d68"),
            CRIT_LOCK=UUID.fromString("40de8c8a-7e16-46d0-a931-3d193ed19d69");
    private static final ResourceLocation ATTRIBUTESLIB_CRIT=new ResourceLocation("attributeslib","crit_chance");
    private static final String OWN="eternal_warm_absorption", EXPIRY="eternal_warm_until";
    private static final int SHIELD_TICKS=100;
    private EternalResonance(){}

    /** -1 curse, 0 not wearing, +1 co-equipped. Never infer from backpack contents. */
    public static int mode(LivingEntity p){
        if(!(p instanceof ServerPlayer s)||!p.isAlive()||EternalReturn.equipped(s).isEmpty())return 0;
        return EternalReturn.bookWorn(s)?1:-1;
    }
    static void update(ServerPlayer p,boolean worn,boolean book){
        EternalReturn.modifier(p,Attributes.LUCK,LUCK_LOCK,worn?book?100:-100:0,AttributeModifier.Operation.ADDITION);
        var crit=ForgeRegistries.ATTRIBUTES.getValue(ATTRIBUTESLIB_CRIT);
        if(crit!=null)EternalReturn.modifier(p,crit,CRIT_LOCK,worn?book?1:-1:0,AttributeModifier.Operation.ADDITION);
        if(!book)removeShield(p);
        if(worn&&!book&&!p.getActiveEffects().isEmpty())
            for(var effect:new ArrayList<>(p.getActiveEffects()))if(externalBenefit(effect.getEffect()))p.removeEffect(effect.getEffect());
    }
    /** The value seen by vanilla commands, loot, and syncable attribute consumers. */
    public static void lockValue(AttributeInstance a,org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Double> result){
        if(a.getAttribute()==Attributes.LUCK){
            var marker=a.getModifier(LUCK_LOCK);
            if(marker!=null)result.setReturnValue(a.getAttribute().sanitizeValue(marker.getAmount()));
        }else{
            var marker=a.getModifier(CRIT_LOCK);
            if(marker!=null)result.setReturnValue(a.getAttribute().sanitizeValue(marker.getAmount()>0?1:0));
        }
    }

    public static boolean externalBenefit(MobEffect effect){
        if(!effect.isBeneficial())return false;
        var id=ForgeRegistries.MOB_EFFECTS.getKey(effect);
        return id==null||!StarcrownDoll.ID.equals(id.getNamespace());
    }
    public static boolean blocks(LivingEntity p,MobEffect effect){return externalBenefit(effect)&&mode(p)<0;}
    public static int stronger(int amplifier){return (int)Math.min(255,(long)amplifier+1);}
    /** Local marker, not an additional registered effect or a second potion dispatch. */
    public interface InfusedPotion{
        boolean starcrown$infused();
        void starcrown$infuse(boolean enabled);
    }
    public static MobEffectInstance infuse(LivingEntity p,MobEffectInstance incoming){
        if(!externalBenefit(incoming.getEffect())||mode(p)<=0
                ||(incoming instanceof InfusedPotion inf&&inf.starcrown$infused())||p.getEffect(incoming.getEffect())==incoming)
            return incoming;
        int duration=incoming.getDuration();
        if(duration>0&&!incoming.getEffect().isInstantenous())duration=(int)Math.min((long)duration*2,Integer.MAX_VALUE);
        var boosted=new MobEffectInstance(incoming.getEffect(),duration,stronger(incoming.getAmplifier()),
                incoming.isAmbient(),incoming.isVisible(),incoming.showIcon(),null,incoming.getFactorData());
        ((InfusedPotion)(Object)boosted).starcrown$infuse(true);
        return boosted;
    }

    @SubscribeEvent(priority=EventPriority.LOWEST) public static void meleeCrit(CriticalHitEvent e){
        int policy=mode(e.getEntity());
        if(policy==0)return;
        if(policy<0){e.setDamageModifier(1);e.setResult(Event.Result.DENY);}
        else {e.setDamageModifier(Math.max(1.5f,e.getDamageModifier()));e.setResult(Event.Result.ALLOW);}
    }
    public static boolean supersedesAttributesLib(DamageSource source){
        return source.is(EternalReturn.SKYFIRE)||source.is(EternalReturn.BODYFIRE)||source.is(EternalReturn.EMBERS)
                ||mode(EternalReturn.combatOwner(source))!=0;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void rangedCrit(LivingHurtEvent e){
        var source=e.getSource();
        if(source.is(DamageTypes.PLAYER_ATTACK)||source.is(EternalReturn.EMBERS)||source.is(EternalReturn.SKYFIRE)
                ||source.is(EternalReturn.BODYFIRE)||!EternalReturn.legitimate(source))return;
        var owner=EternalReturn.combatOwner(source);
        if(owner!=null&&owner!=e.getEntity()&&owner.level()==e.getEntity().level()&&mode(owner)>0
                &&(!(source.getDirectEntity() instanceof AbstractArrow a)||!a.isCritArrow())){
            // Melee already used CriticalHitEvent, and vanilla critical arrows keep their own crit.
            e.setAmount((float)Math.min(Float.MAX_VALUE,e.getAmount()*1.5d));
        }
    }

    private static CompoundTag existing(ServerPlayer p){return p.getPersistentData().getCompound(EternalReturn.ROOT);}
    private static float owned(ServerPlayer p,CompoundTag data){return Math.min(Math.max(0,data.getFloat(OWN)),p.getAbsorptionAmount());}
    static void clearTag(CompoundTag data){data.remove(OWN);data.remove(EXPIRY);}
    static void removeShield(ServerPlayer p){
        var d=existing(p);
        float own=owned(p,d);
        clearTag(d);
        if(own>0)p.setAbsorptionAmount(p.getAbsorptionAmount()-own);
    }
    static void tickShield(ServerPlayer p,boolean book,long now){
        var d=existing(p);
        float own=owned(p,d);
        if(own<=0){clearTag(d);return;}
        if(!book||now>=d.getLong(EXPIRY)){removeShield(p);return;}
        float cap=p.getMaxHealth()*.20f;
        if(own>cap){
            d.putFloat(OWN,cap);
            p.setAbsorptionAmount(p.getAbsorptionAmount()-own+cap);
        }
    }
    static void warm(ServerPlayer p,long t){
        float before=p.getHealth(), max=p.getMaxHealth();
        p.setHealth(Math.min(max,before+2));
        float overheal=Math.max(0,2-(p.getHealth()-before));
        if(overheal<=0)return;
        var d=EternalReturn.data(p);float own=owned(p,d);
        float added=Math.min(overheal*.5f,Math.max(0,max*.20f-own));
        if(added>0){
            float total=p.getAbsorptionAmount();
            p.setAbsorptionAmount(total+added);
            own+=Math.max(0,p.getAbsorptionAmount()-total);
            d.putFloat(OWN,own);
        }
        if(own>0)d.putLong(EXPIRY,t+SHIELD_TICKS);
    }
    /** The vanilla damage debit consumes our share first. Other setters are treated as
     * updates to the independent pool unless their new total is smaller than our share.
     */
    public static float damageDebit(LivingEntity target,float next){
        if(target instanceof ServerPlayer p){
            var d=existing(p);float own=owned(p,d);
            if(own>0&&next<p.getAbsorptionAmount()){
                float remaining=Math.max(0,own-(p.getAbsorptionAmount()-next));
                if(remaining<=0)clearTag(d);else d.putFloat(OWN,remaining);
            }
        }
        return next;
    }
    public static void absorptionSet(LivingEntity target,float next){
        if(target instanceof ServerPlayer p){
            var d=existing(p);float own=owned(p,d);
            if(own>Math.max(0,next)){
                if(next<=0)clearTag(d);else d.putFloat(OWN,next);
            }
        }
    }
}

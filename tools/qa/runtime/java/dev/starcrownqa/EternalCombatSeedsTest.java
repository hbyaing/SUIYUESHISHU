package dev.starcrownqa;

import static dev.starcrownqa.EternalReturnTests.*;
import dev.starcrown.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.gametest.*;

@GameTestHolder("eternalreturnqa") @PrefixGameTestTemplate(false)
public class EternalCombatSeedsTest {
    static DamageSource embers(ServerPlayer p){
        var key=ResourceKey.create(Registries.DAMAGE_TYPE,new ResourceLocation("starcrowndoll","eternal_embers"));
        return new DamageSource(p.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(key),p);
    }
    static void hit(LivingEntity target,DamageSource source,float raw){target.invulnerableTime=0;target.hurt(source,raw);}

    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=60)
    public static void damageCarriesAcrossTargetsWithOverkillAndCap(GameTestHelper h){
        var p=player(h);var a=enemy(p,2);var b=enemy(p,-2);
        try{
            equip(p);EternalReturn.data(p).putInt("recursions",20);
            hit(a,p.damageSources().playerAttack(p),10);
            var arrow=new Arrow(EntityType.ARROW,p.level());arrow.setOwner(p);
            hit(b,p.damageSources().arrow(arrow,p),10);
            hit(a,embers(p),25.5f);
            check(h,EternalReturn.seeds(p)==0,"49.5 across hits, weapons and enemies below 50");
            hit(b,embers(p),0.5f);check(h,EternalReturn.seeds(p)==1,"exactly 50 across melee + arrow + fractional hits");
            hit(a,embers(p),120);check(h,EternalReturn.seeds(p)==3,"120 in one hit gives two and carries 20");
            a.setHealth(2);hit(a,embers(p),900);check(h,EternalReturn.seeds(p)==3,"only remaining HP count on lethal overkill");
            hit(b,embers(p),28);check(h,EternalReturn.seeds(p)==4,"both last HP and prior 20 carried to next threshold");
            hit(b,embers(p),50);check(h,EternalReturn.seeds(p)==5,"strict fifth threshold even after first turn");
            hit(b,embers(p),400);check(h,EternalReturn.seeds(p)==12,"large hits stop at 12");
            h.succeed();
        }finally{a.discard();b.discard();close(p);}
    }
    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=60)
    public static void incomingCounterIndependentAndPersistent(GameTestHelper h){
        var p=player(h);var mob=enemy(p,2);try{
            var halo=equip(p);var from=p.damageSources().generic();
            hit(mob,embers(p),30);
            for(int i=0;i<4;i++)hit(p,from,.5f);
            check(h,EternalReturn.seeds(p)==0,"four small hits do not reach threshold");
            equip(p,ItemStack.EMPTY);hit(mob,embers(p),100);hit(p,from,.5f);equip(p,halo);
            p.setAbsorptionAmount(4);hit(p,from,1);p.setAbsorptionAmount(0);
            check(h,EternalReturn.seeds(p)==0,"unequipped and absorbed hits do not count");
            var snapshot=p.getPersistentData().getCompound("starcrown_eternal_return").copy();
            p.getPersistentData().put("starcrown_eternal_return",snapshot);
            EternalReturn.setKindling(halo,200_000);
            float before=p.getHealth();hit(p,from,1);
            near(h,before-p.getHealth(),1/1.02,"even a small guarded hit will lose health");
            check(h,EternalReturn.seeds(p)==1,"guarded fifth hit counts, preserving partial NBT");
            EternalReturn.setKindling(halo,0);
            hit(mob,embers(p),20);check(h,EternalReturn.seeds(p)==2,"offense independently finishes remaining 20");
            for(int i=0;i<4;i++)hit(p,from,.5f);
            check(h,EternalReturn.seeds(p)==2,"four more is not another seed");
            hit(p,from,.5f);check(h,EternalReturn.seeds(p)==3,"tenth impact grants next seed");h.succeed();
        }finally{mob.discard();close(p);}
    }
    // Public observer so Forge's generated handler can invoke it.
    public static final class CancelHits {
        final LivingEntity target;
        CancelHits(LivingEntity target){this.target=target;}
        @SubscribeEvent(priority=EventPriority.LOWEST)
        public void cancel(LivingDamageEvent event){if(event.getEntity()==target)event.setCanceled(true);}
    }
    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=60)
    public static void passiveFriendlyCancelledTransformedAndLegacy(GameTestHelper h){
        var p=player(h);var mob=enemy(p,2);var cow=ChastityTests.spawn(EntityType.COW,p,-2,0,0);
        var scoreboard=p.getScoreboard();var team=scoreboard.addPlayerTeam("seed"+p.getId());
        var cancel=new CancelHits(mob);
        try{
            var halo=equip(p);var d=EternalReturn.data(p);hit(mob,embers(p),45);hit(cow,embers(p),100);
            scoreboard.addPlayerToTeam(p.getScoreboardName(),team);scoreboard.addPlayerToTeam(mob.getScoreboardName(),team);
            hit(mob,embers(p),50);scoreboard.removePlayerFromTeam(mob.getScoreboardName(),team);
            MinecraftForge.EVENT_BUS.register(cancel);
            try{hit(mob,embers(p),100);}finally{MinecraftForge.EVENT_BUS.unregister(cancel);}
            hit(mob,embers(p),5);check(h,EternalReturn.seeds(p)==1,"only non-cancelled hostile real hits credited");
            d.putInt("equipped_day",23999);EternalReturn.tick(new net.minecraftforge.event.TickEvent.PlayerTickEvent(net.minecraftforge.event.TickEvent.Phase.END,p));
            EternalReturn.setKindling(halo,20000);p.setShiftKeyDown(true);EternalReturn.action(p);p.setShiftKeyDown(false);
            check(h,EternalReturn.seeds(p)==1&&EternalReturn.kindling(halo)==20000,"no retired daily or fuel purchase triggers");
            d.putInt("seeds",12);EternalReturn.action(p);check(h,EternalReturn.active(p),"ordinary R still activates");
            hit(mob,embers(p),250);for(int i=0;i<5;i++)hit(p,p.damageSources().generic(),1);
            check(h,EternalReturn.seeds(p)==6,"the worn relic counts actual damage during release too");h.succeed();
        }finally{scoreboard.removePlayerTeam(team);mob.discard();cow.discard();close(p);}
    }
}

package dev.starcrownqa;

import static dev.starcrownqa.EternalReturnTests.*;
import dev.starcrown.*;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.*;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder("eternalreturnqa") @PrefixGameTestTemplate(false)
public final class EternalDivineReleaseTest {
    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=100)
    public static void abilityLocksSquareAndHitsOnce(GameTestHelper h){
        var p=player(h);var level=p.serverLevel();
        var near=enemy(p,3);var corner=enemy(p,16);var far=enemy(p,17);var otherFloor=enemy(p,4);
        var cow=ChastityTests.spawn(EntityType.COW,p,3,0,0);
        var allies=p.getScoreboard().addPlayerTeam("sky"+p.getId());var ally=enemy(p,2);
        var targets=List.of(near,corner,far,otherFloor,ally);
        var area=p.getBoundingBox().inflate(26);
        try{
            level.getChunkAt(BlockPos.containing(p.getX()+16,p.getY(),p.getZ()+16));
            corner.moveTo(p.getX()+16,p.getY(),p.getZ()+16);
            otherFloor.moveTo(p.getX()+4,p.getY()+17,p.getZ());
            p.getScoreboard().addPlayerToTeam(p.getScoreboardName(),allies);
            p.getScoreboard().addPlayerToTeam(ally.getScoreboardName(),allies);
            var halo=equip(p);EternalReturn.setKindling(halo,12_500_000);
            var book=new ItemStack(ForgeRegistries.ITEMS.getValue(EternalLoveBook.ID));
            CuriosEquipment.slots(p,CuriosEquipment.BOOK).setStackInSlot(0,book);
            EternalReturn.updateAttributes(p);
            p.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(8);
            var d=EternalReturn.data(p);d.putInt("seeds",12);
            EternalReturn.action(p);
            var shots=level.getEntitiesOfClass(SkyfireProjectileEntity.class,area,shot->ownedShot(p,shot));
            check(h,EternalReturn.active(p)&&EternalReturn.seeds(p)==6&&shots.size()==2,"32x32 square includes corner, excludes other floor, ally and neutral; observed shots="+shots.size()+", seeds="+EternalReturn.seeds(p)+", active="+EternalReturn.active(p));
            for(var m:List.of(near,corner)){
                check(h,shots.stream().anyMatch(s->Math.abs(s.getX()-m.getX())<.01&&Math.abs(s.getZ()-m.getZ())<.01
                        &&Math.abs(s.getY()-m.getY()-6)<.01&&s.isNoGravity()),"one skyfire spawned six above each locked foe");
            }
            d.putInt("seeds",12);EternalReturn.action(p);
            check(h,level.getEntitiesOfClass(SkyfireProjectileEntity.class,area,shot->ownedShot(p,shot)).size()==2,"R while released never adds duplicate volleys");
            float cowBefore=cow.getHealth();
            for(int i=0;i<7;i++)for(var shot:shots)if(!shot.isRemoved())shot.tick();
            near(h,1000-near.getHealth(),74.25,"(8 x 3.5 + 20 x .25) x 2.25 exactly once, no extra crit or wearer +20%");
            near(h,1000-corner.getHealth(),74.25,"square corner took a single hit");
            for(var off:List.of(far,otherFloor,ally))near(h,off.getHealth(),1000,"non-target didn't take damage");
            near(h,cow.getHealth(),cowBefore,"neutral directly in the falling column was not hit");
            check(h,shots.stream().allMatch(Entity::isRemoved),"both short-lived projectiles were discarded");
            h.succeed();
        }finally{
            for(var s:level.getEntitiesOfClass(SkyfireProjectileEntity.class,area,shot->ownedShot(p,shot)))s.discard();
            p.getScoreboard().removePlayerTeam(allies);targets.forEach(Entity::discard);cow.discard();close(p);
        }
    }

    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=110)
    public static void repeatedSkyfireSchedulesExactlyThirtyFiveWaves(GameTestHelper h){
        var p=player(h);var mob=enemy(p,3);var moved=enemy(p,18);
        var level=p.serverLevel();var d=EternalReturn.data(p);
        var area=p.getBoundingBox().inflate(23);
        try{
            level.getChunkAt(BlockPos.containing(moved.getX(),moved.getY(),moved.getZ()));
            equip(p);
            d.putInt("seeds",12);
            int total=0;
            EternalReturn.action(p);int first=drainSkyfire(p,area);
            check(h,first==1,"an immediate first wave selects only the current hostile");
            total+=first;
            // Simulate one server-side second at a time using this player's existing release timer.
            // The actual tick subscriber and real registered projectile spawning are exercised.
            for(int second=1;second<35;second++){
                if(second==5){
                    mob.moveTo(p.getX()+18,p.getY(),p.getZ());
                    moved.moveTo(p.getX()+3,p.getY(),p.getZ());
                }
                d.putLong("divine_release_until",EternalReturn.now(p)+700-second*20+1);
                tickPlayer(p);
                check(h,drainSkyfire(p,area)==0,"no wave on the tick before second "+second);
                d.putLong("divine_release_until",EternalReturn.now(p)+700-second*20);
                tickPlayer(p);tickPlayer(p);
                int thisWave=drainSkyfire(p,area);total+=thisWave;
                check(h,thisWave==1,"one wave at second "+second+", with no duplicate on same server time");
            }
            d.putLong("divine_release_until",EternalReturn.now(p));
            tickPlayer(p);
            check(h,total==35&&drainSkyfire(p,area)==0&&!EternalReturn.active(p),
                    "exactly t=0..34, none at expiry");
            d.putInt("seeds",12);EternalReturn.action(p);check(h,drainSkyfire(p,area)==1,"new activation possible");
            d.putLong("divine_release_until",EternalReturn.now(p)+700-61);
            tickPlayer(p);check(h,drainSkyfire(p,area)==0,"missed boundaries never burst-catch-up");
            d.putLong("divine_release_until",EternalReturn.now(p)+700-80);
            tickPlayer(p);check(h,drainSkyfire(p,area)==1,"next exact boundary resumes with only one wave");
            // A pending shot cannot hit after the source loses the accessory.
            d.putLong("divine_release_until",EternalReturn.now(p)+700-100);
            tickPlayer(p);var pending=level.getEntitiesOfClass(SkyfireProjectileEntity.class,area,shot->ownedShot(p,shot));
            check(h,pending.size()==1,"one last pending shot");
            equip(p,ItemStack.EMPTY);
            pending.get(0).tick();
            check(h,pending.get(0).isRemoved()&&moved.getHealth()==1000,"pending shot aborted on unequip");
            tickPlayer(p);check(h,drainSkyfire(p,area)==0&&!d.contains("divine_release_last_wave"),"unequip cancels the schedule");
            equip(p);d.putInt("seeds",12);EternalReturn.action(p);drainSkyfire(p,area);
            EternalReturn.death(new net.minecraftforge.event.entity.living.LivingDeathEvent(p,p.damageSources().genericKill()));
            tickPlayer(p);check(h,drainSkyfire(p,area)==0&&!EternalReturn.active(p),"ordinary death clears the schedule");
            h.succeed();
        }finally{drainSkyfire(p,area);mob.discard();moved.discard();close(p);}
    }

    private static boolean ownedShot(net.minecraft.server.level.ServerPlayer p,SkyfireProjectileEntity shot){
        return p.getUUID().equals(net.minecraftforge.fml.util.ObfuscationReflectionHelper
                .getPrivateValue(SkyfireProjectileEntity.class,shot,"ownerId"));
    }
    private static int drainSkyfire(net.minecraft.server.level.ServerPlayer p,AABB area){
        var shots=p.serverLevel().getEntitiesOfClass(SkyfireProjectileEntity.class,area,shot->ownedShot(p,shot));
        shots.forEach(Entity::discard);
        return shots.size();
    }
    private static void tickPlayer(net.minecraft.server.level.ServerPlayer p){
        EternalReturn.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END,p));
    }

    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=70)
    public static void actualLethalSpendsFuelAndPersistsExactScars(GameTestHelper h){
        var p=player(h);var replacement=player(h);
        try{
            var halo=equip(p);EternalReturn.setKindling(halo,20_001);
            p.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.TOTEM_OF_UNDYING));
            p.setHealth(2);EternalCombatSeedsTest.hit(p,p.damageSources().generic(),90);
            check(h,p.isAlive()&&EternalReturn.kindling(halo)==10_001&&EternalReturn.scars(p)==1
                    &&p.getOffhandItem().is(Items.TOTEM_OF_UNDYING),"actual lethal used exactly fuel, not the carried totem");
            near(h,p.getAttribute(Attributes.MAX_HEALTH).getBaseValue(),22,"first rebirth adds two genuine base health");
            near(h,p.getHealth(),22,"rebirth fills new health cap");
            var effect=DivineEffects.SAMSARA_VULNERABILITY.get();
            check(h,p.hasEffect(effect)&&p.getEffect(effect).isInfiniteDuration(),"new permanent effect visible");
            p.removeEffect(effect);
            check(h,p.hasEffect(effect)&&EternalReturn.scars(p)==1,"ordinary cleanse can't remove permanent scars");

            p.setItemSlot(EquipmentSlot.OFFHAND,ItemStack.EMPTY);
            p.setHealth(2);EternalCombatSeedsTest.hit(p,p.damageSources().generic(),90);
            check(h,p.isAlive()&&EternalReturn.kindling(halo)==1&&EternalReturn.scars(p)==2&&EternalReturn.turns(p)==2,
                    "second legitimate death consumes independently");
            near(h,p.getHealth(),24,"second full heal uses accumulated base");
            check(h,EternalReturn.scarBonusPercent(2).equals("0.000004%"),"tiny vulnerability is not rounded out of the tooltip");

            var nbt=EternalReturn.data(p);nbt.putLong("recursion_count",50_000_000L);
            equip(p,ItemStack.EMPTY);p.setHealth(p.getMaxHealth());
            EternalCombatSeedsTest.hit(p,p.damageSources().generic(),5);
            near(h,p.getHealth(),14,"permanent independent 2× vulnerability persists after unequip (uncapped count)");
            equip(p,halo);
            p.setHealth(1);EternalCombatSeedsTest.hit(p,p.damageSources().generic(),50);
            check(h,!p.isAlive()&&EternalReturn.kindling(halo)==1,"insufficient fuel returns to ordinary death");
            EternalReturn.clone(new PlayerEvent.Clone(replacement,p,true));
            check(h,EternalReturn.scars(replacement)==50_000_000L,"NBT scar count survives actual death");
            near(h,replacement.getAttribute(Attributes.MAX_HEALTH).getBaseValue(),24,"normal clone does not lose earned base health");
            EternalReturn.respawn(new PlayerEvent.PlayerRespawnEvent(replacement,false));
            check(h,replacement.hasEffect(effect),"scar presentation is restored after respawn");
            h.succeed();
        }finally{close(p);close(replacement);}
    }

    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=70)
    public static void exactBodyfireBypassesAndCanReincarnate(GameTestHelper h){
        var p=player(h);
        try{
            var halo=equip(p);EternalReturn.setKindling(halo,20_000);
            var a=p.getAttribute(Attributes.MAX_HEALTH);a.setBaseValue(1023);
            p.getAttribute(Attributes.ARMOR).setBaseValue(20);
            p.setAbsorptionAmount(8);p.setHealth(4);
            curseTick(p);
            near(h,p.getHealth(),3,"curse costs exactly one HP despite fuel, vanilla armour and absorption");
            near(h,p.getAbsorptionAmount(),8,"curse does not debit someone else's shield");
            p.setHealth(1);curseTick(p);
            check(h,p.isAlive()&&EternalReturn.kindling(halo)==10000&&EternalReturn.scars(p)==1,"lethal bodyfire really goes through the rebirth event");
            near(h,a.getBaseValue(),1024,"respects vanilla upper bound");
            near(h,p.getHealth(),1024,"full health after the capped increment");
            p.setHealth(1);curseTick(p);
            near(h,a.getBaseValue(),1024,"does not climb past the vanilla cap");
            check(h,EternalReturn.scars(p)==2&&EternalReturn.kindling(halo)==0,"vulnerability still accumulates when effective HP is at cap");
            h.succeed();
        }finally{close(p);}
    }
    static void curseTick(net.minecraft.server.level.ServerPlayer p){
        EternalReturn.data(p).putLong("bodyfire_next",EternalReturn.now(p));
        EternalReturn.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END,p));
    }
}

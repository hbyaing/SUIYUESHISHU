package dev.starcrownqa;

import static dev.starcrownqa.EternalReturnTests.*;
import dev.starcrown.DivineWill;
import dev.starcrown.EternalReturn;
import dev.starcrown.StarcrownDoll;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.*;
import top.theillusivec4.curios.api.CuriosApi;

@GameTestHolder("eternalreturnqa") @PrefixGameTestTemplate(false)
public final class EternalFlightArmorTest {
    private static void tick(ServerPlayer p){
        EternalReturn.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END,p));
    }
    private static ItemStack relic(){return new ItemStack(StarcrownDoll.ETERNAL_RETURN.get());}

    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=60)
    public static void ordinaryFlightOnlyInFunctionalSlot(GameTestHelper h){
        var p=player(h);
        try {
            var halo=relic();
            var head=CuriosApi.getCuriosInventory(p).resolve().orElseThrow().getStacksHandler(EternalReturn.SLOT).orElseThrow();
            var a=p.getAbilities();
            float flyingSpeed=a.getFlyingSpeed();
            check(h,!a.mayfly&&!p.isCreative(),"ordinary survival starts without permission");
            p.setItemSlot(EquipmentSlot.OFFHAND,halo);
            p.setItemSlot(EquipmentSlot.HEAD,halo.copy());tick(p);
            check(h,!a.mayfly,"offhand and ordinary helmet do not qualify");
            p.setItemSlot(EquipmentSlot.OFFHAND,ItemStack.EMPTY);p.setItemSlot(EquipmentSlot.HEAD,ItemStack.EMPTY);
            head.getCosmeticStacks().setStackInSlot(0,halo);tick(p);
            check(h,!a.mayfly&&EternalReturn.equipped(p).isEmpty(),"cosmetic head does not grant flight");
            head.getCosmeticStacks().setStackInSlot(0,ItemStack.EMPTY);
            head.getStacks().setStackInSlot(0,halo);tick(p);
            check(h,a.mayfly&&!a.flying&&!a.invulnerable&&!p.isCreative()
                    &&EternalReturn.kindling(halo)==0&&EternalReturn.turns(p)==0&&!EternalReturn.active(p),
                    "even a fresh relic allows native flight permission without taking off or changing game mode");
            near(h,a.getFlyingSpeed(),flyingSpeed,"vanilla flight speed unaffected");
            a.flying=true;tick(p);
            check(h,a.flying,"refresh does not cancel user-chosen flight");
            head.getStacks().setStackInSlot(0,ItemStack.EMPTY);tick(p);
            check(h,!a.mayfly&&!a.flying,"removing the functional stack revokes our permission and flight");
            h.succeed();
        }finally{close(p);}
    }

    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=60)
    public static void flightLeasesDoNotStripOtherSources(GameTestHelper h){
        var p=player(h);var a=p.getAbilities();var halo=relic();
        try {
            a.mayfly=true;a.flying=true; // Independent grant whose owner is not this mod.
            equip(p,halo);equip(p,ItemStack.EMPTY);
            check(h,a.mayfly&&a.flying,"preserves permission and flight present before equip");
            a.mayfly=false;a.flying=false;
            equip(p,halo);DivineWill.update(p,true);a.flying=true;
            equip(p,ItemStack.EMPTY);
            check(h,a.mayfly&&a.flying,"Divine Will acquired second, remains after Eternal Return leaves");
            DivineWill.update(p,false);
            check(h,!a.mayfly&&!a.flying,"last in-mod lease ends without preserving stale flight");
            DivineWill.update(p,true);equip(p,halo);a.flying=true;
            DivineWill.update(p,false);
            check(h,a.mayfly&&a.flying,"Eternal Return acquired second, remains after Divine Will leaves");
            equip(p,ItemStack.EMPTY);
            check(h,!a.mayfly&&!a.flying,"reverse release also removes last survival permission");
            p.setGameMode(GameType.CREATIVE);
            check(h,p.isCreative()&&a.mayfly,"native creative mode supplied baseline flight");
            equip(p,halo);equip(p,ItemStack.EMPTY);
            check(h,a.mayfly&&p.isCreative(),"unequip never strips native creative flight");
            p.setGameMode(GameType.SPECTATOR);equip(p,halo);equip(p,ItemStack.EMPTY);
            check(h,a.mayfly&&a.flying&&p.isSpectator(),"spectator flight and mode retained");
            h.succeed();
        }finally{DivineWill.update(p,false);close(p);}
    }

    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=60)
    public static void flightRecoversOnLoginAndRespawnAndReleasesOnDeath(GameTestHelper h){
        var p=player(h);var a=p.getAbilities();var halo=relic();
        var replacement=player(h);
        try {
            equip(p,halo);a.flying=true;
            EternalReturn.logout(new PlayerEvent.PlayerLoggedOutEvent(p));
            check(h,!a.mayfly&&!a.flying&&EternalReturn.equipped(p)==halo,"logout revokes permission without losing the item");
            EternalReturn.login(new PlayerEvent.PlayerLoggedInEvent(p));
            check(h,a.mayfly&&!a.flying,"login restores permission without forced takeoff");
            EternalCombatSeedsTest.hit(p,p.damageSources().genericKill(),1000);
            check(h,!p.isAlive()&&!a.mayfly&&!a.flying,"actual death releases Eternal Return flight");
            EternalReturn.clone(new PlayerEvent.Clone(replacement,p,true));
            EternalReturn.respawn(new PlayerEvent.PlayerRespawnEvent(replacement,false));
            check(h,!replacement.getAbilities().mayfly,"respawn without the item cannot inherit the lease");
            CuriosApi.getCuriosInventory(replacement).resolve().orElseThrow().getStacksHandler(EternalReturn.SLOT)
                    .orElseThrow().getStacks().setStackInSlot(0,relic());
            EternalReturn.respawn(new PlayerEvent.PlayerRespawnEvent(replacement,false));
            check(h,replacement.getAbilities().mayfly&&!replacement.getAbilities().flying,"retained item resumes flight permission after respawn");
            h.succeed();
        }finally{close(p);close(replacement);}
    }

    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=60)
    public static void vanillaArmorFractionAffectsRealDamageButNotHudOrBypass(GameTestHelper h){
        var p=player(h);var armor=p.getAttribute(Attributes.ARMOR);
        var wornArmor=new ItemStack(Items.LEATHER_CHESTPLATE);
        var chestModifiers=wornArmor.getAttributeModifiers(EquipmentSlot.CHEST);
        try {
            // Apply the vanilla chestplate modifiers synchronously instead of waiting for
            // LivingEntity's next ordinary equipment-collection tick.
            p.setItemSlot(EquipmentSlot.CHEST,wornArmor);
            p.getAttributes().addTransientAttributeModifiers(chestModifiers);
            var cactus=p.damageSources().cactus();var bypass=p.damageSources().fall();
            check(h,!cactus.is(DamageTypeTags.BYPASSES_ARMOR)&&bypass.is(DamageTypeTags.BYPASSES_ARMOR),"ordinary vs bypass damage");
            near(h,armor.getValue(),3,"original leather chestplate gives three armour");
            check(h,p.getArmorValue()==3,"original HUD/API integer");
            float original=take(p,cactus,5);
            near(h,original,CombatRules.getDamageAfterAbsorb(5,3,0),"ordinary armour uses vanilla mitigation");
            float bypassBefore=take(p,bypass,4);
            var halo=equip(p);
            near(h,armor.getValue(),3.6,"+20% stacks on vanilla chestplate");
            check(h,p.getArmorValue()==3&&p.getItemBySlot(EquipmentSlot.CHEST)==wornArmor,"vanilla HUD remains three; chest stays equipped");
            float enhanced=take(p,cactus,5);
            near(h,enhanced,CombatRules.getDamageAfterAbsorb(5,3.6f,0),"HP loss uses full fractional armour");
            check(h,enhanced<original,"fractional gain measurably reduces HP lost");
            near(h,take(p,bypass,4),bypassBefore,"armour bypass remains unchanged");
            equip(p,ItemStack.EMPTY);
            near(h,armor.getValue(),3,"unequip restores three armour");
            near(h,take(p,cactus,5),original,"unequip restores ordinary damage too");
            p.getAttributes().removeAttributeModifiers(chestModifiers);p.setItemSlot(EquipmentSlot.CHEST,ItemStack.EMPTY);
            float zero=take(p,cactus,5);
            equip(p,halo);
            near(h,armor.getValue(),0,"zero armour cannot gain flat defence");
            near(h,take(p,cactus,5),zero,"zero-armour damage parity");
            h.succeed();
        }finally{
            p.getAttributes().removeAttributeModifiers(chestModifiers);p.setItemSlot(EquipmentSlot.CHEST,ItemStack.EMPTY);close(p);
        }
    }
    private static float take(ServerPlayer player,DamageSource source,float amount){
        player.setHealth(player.getMaxHealth());float before=player.getHealth();
        EternalCombatSeedsTest.hit(player,source,amount);
        return before-player.getHealth();
    }
}

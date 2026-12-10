package dev.starcrownqa;

import dev.starcrown.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.effect.*;
import net.minecraft.world.item.*;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.*;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;

@GameTestHolder("eternalreturnqa") @PrefixGameTestTemplate(false)
public final class EternalReturnTests {
    static ServerPlayer player(GameTestHelper h) {
        var p=ChastityTests.playerAt(h,h.absolutePos(new BlockPos(3,4,3)));
        net.minecraftforge.fml.util.ObfuscationReflectionHelper.setPrivateValue(ServerPlayer.class,p,0,"f_8921_");
        p.serverLevel().setBlockAndUpdate(p.blockPosition().below(),Blocks.STONE.defaultBlockState());
        return p;
    }
    static void equip(ServerPlayer p,ItemStack stack) {
        var handler=CuriosApi.getCuriosInventory(p).resolve().orElseThrow();
        handler.getStacksHandler(EternalReturn.SLOT).orElseThrow().getStacks().setStackInSlot(0,stack);
        EternalReturn.updateAttributes(p);
    }
    static ItemStack equip(ServerPlayer p) {var stack=new ItemStack(StarcrownDoll.ETERNAL_RETURN.get());equip(p,stack);return stack;}
    static void close(ServerPlayer p) {equip(p,ItemStack.EMPTY);ChastityTests.close(p);}
    static void check(GameTestHelper h,boolean ok,String message) {h.assertTrue(ok,message);}
    static void near(GameTestHelper h,double actual,double expected,String message) {check(h,Math.abs(actual-expected)<.001,message+": "+actual+" != "+expected);}
    static net.minecraft.world.entity.monster.Zombie enemy(ServerPlayer p,int x) {
        var mob=EntityType.ZOMBIE.create(p.serverLevel());mob.setNoAi(true);mob.setNoGravity(true);
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);mob.getAttribute(Attributes.ARMOR).setBaseValue(0);mob.setHealth(1000);
        mob.moveTo(p.getX()+x,p.getY(),p.getZ());p.serverLevel().addFreshEntity(mob);return mob;
    }
    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=60)
    public static void singleBulkOverflowAndContainerContents(GameTestHelper h) {
        var p=player(h);try {
            var halo=new ItemStack(StarcrownDoll.ETERNAL_RETURN.get());
            p.getInventory().setItem(9,halo);p.inventoryMenu.setCarried(new ItemStack(Items.COBBLESTONE,3));
            p.inventoryMenu.clicked(9,1,ClickType.PICKUP,p);
            check(h,p.inventoryMenu.getCarried().getCount()==2&&EternalReturn.kindling(halo)==1,"one right click burns exactly one");
            var rest=p.inventoryMenu.getCarried();EternalReturn.setKindling(halo,EternalReturn.CAP-1);
            check(h,EternalReturn.burn(p,halo,rest,rest.getCount())==1&&rest.isEmpty(),"whole stack consumed at overflow; credit is clamped");
            var box=new ItemStack(Items.SHULKER_BOX);
            box.getOrCreateTagElement("BlockEntityTag").putString("CustomName","contents stay inside");
            check(h,EternalReturn.burn(p,halo,box)==0&&box.isEmpty(),"at cap a container is still destroyed");
            check(h,EternalReturn.awakened(halo)&&EternalReturn.kindling(halo)==EternalReturn.CAP,"cap & legacy awakened bit retained");
            h.succeed();
        }finally{close(p);}
    }
    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=60)
    public static void headSlotProportionalDamageDefenseAndCurses(GameTestHelper h){
        var p=player(h);var mob=enemy(p,2);try{
            var halo=equip(p);
            check(h,EternalReturn.equipped(p)==halo,"Curios head uses the actual item, not a copied stack");
            EternalReturn.setKindling(halo,12_500_000);EternalReturn.updateAttributes(p);
            near(h,p.getMaxHealth(),20,"fuel no longer subtracts maximum health");
            EternalCombatSeedsTest.hit(mob,p.damageSources().playerAttack(p),10);
            near(h,mob.getHealth(),973,"normal 10 scales first to 12, then to 27 (+125%)");
            var arrow=new Arrow(EntityType.ARROW,p.level());arrow.setOwner(p);
            mob.setHealth(1000);EternalCombatSeedsTest.hit(mob,p.damageSources().arrow(arrow,p),10);
            near(h,mob.getHealth(),973,"the projectile owner's fuel has the same gain");
            var magic=p.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.INDIRECT_MAGIC);
            mob.setHealth(1000);EternalCombatSeedsTest.hit(mob,new DamageSource(magic,arrow,p),10);
            near(h,mob.getHealth(),973,"player-attributed spell damage gets both scales once");
            // An unowned source keeps these fixtures independent of Easy mob-damage scaling.
            float before=p.getHealth();
            EternalCombatSeedsTest.hit(p,p.damageSources().generic(),5);
            near(h,before-p.getHealth(),5/2.25,"+125% defence divides regular post-armour damage by 2.25");
            EternalReturn.data(p).putInt("seeds",5);
            before=p.getHealth();
            EternalCombatSeedsTest.hit(p,new DamageSource(magic),5);
            near(h,before-p.getHealth(),5/2.25,"revised curse does not add old damage-per-seed vulnerability");
            p.setHealth(4);p.heal(4);near(h,p.getHealth(),8,"ordinary healing is no longer halved");
            equip(p,ItemStack.EMPTY);near(h,p.getMaxHealth(),20,"unequip cleanup");
            h.succeed();
        }finally{mob.discard();close(p);}
    }
    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=60)
    public static void kindlingPrecisionCapAndUnequipped(GameTestHelper h){
        int[] fuels={-1,0,1,100_000,12_500_000,EternalReturn.CAP,Integer.MAX_VALUE};
        String[] text={"0.00000%","0.00000%","0.00001%","1.00000%","125.00000%","335.50336%","335.50336%"};
        double[] rates={0,0,1e-7,.01,1.25,3.3550336,3.3550336};
        for(int i=0;i<fuels.length;i++){
            check(h,EternalReturn.kindlingBonusPercent(fuels[i]).equals(text[i]),"exact tooltip value at fuel "+fuels[i]);
            check(h,Math.abs(EternalReturn.kindlingBonusRate(fuels[i])-rates[i])<1e-12,"one rate source for fuel "+fuels[i]);
        }
        var p=player(h);var mob=enemy(p,2);try{
            var halo=new ItemStack(StarcrownDoll.ETERNAL_RETURN.get());
            EternalReturn.setKindling(halo,Integer.MAX_VALUE);
            check(h,EternalReturn.kindling(halo)==EternalReturn.CAP,"item fuel clamps beyond limit");
            p.setItemSlot(EquipmentSlot.OFFHAND,halo);
            EternalCombatSeedsTest.hit(mob,p.damageSources().playerAttack(p),10);
            near(h,mob.getHealth(),990,"offhand with max fuel does not boost damage");
            EternalCombatSeedsTest.hit(p,p.damageSources().generic(),5);
            near(h,p.getHealth(),15,"offhand with max fuel does not provide defence");
            p.setItemSlot(EquipmentSlot.OFFHAND,ItemStack.EMPTY);
            equip(p,halo);
            mob.setHealth(1000);EternalCombatSeedsTest.hit(mob,p.damageSources().playerAttack(p),10);
            near(h,1000-mob.getHealth(),12*4.3550336,"cap fuel is applied to the resolved hit, not health points");
            float before=p.getHealth();
            EternalCombatSeedsTest.hit(p,p.damageSources().generic(),5);
            near(h,before-p.getHealth(),5/4.3550336,"max defence still takes positive damage");
            EternalReturn.setKindling(halo,100_000);
            mob.setHealth(1000);EternalCombatSeedsTest.hit(mob,p.damageSources().playerAttack(p),10);
            near(h,1000-mob.getHealth(),12.12,"100,000 fuel gives +1% actual damage");
            before=p.getHealth();EternalCombatSeedsTest.hit(p,p.damageSources().generic(),5);
            near(h,before-p.getHealth(),5/1.01,"100,000 fuel gives +1% actual defence rating");
            h.succeed();
        }finally{mob.discard();p.setItemSlot(EquipmentSlot.OFFHAND,ItemStack.EMPTY);close(p);}
    }
    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=60)
    public static void maximumProgressKeepsSingleProportionalBonus(GameTestHelper h){
        var p=player(h);var mob=enemy(p,2);try{
            var halo=equip(p);EternalReturn.setKindling(halo,EternalReturn.CAP);
            EternalReturn.data(p).putInt("recursions",EternalReturn.CAP);
            mob.setHealth(1000);EternalCombatSeedsTest.hit(mob,p.damageSources().playerAttack(p),10);
            near(h,1000-mob.getHealth(),12*4.3550336,"double cap still applies fuel exactly once on the same resolved hit");
            near(h,p.getMaxHealth(),20,"historic/debug turns do not invent free rebirth health");
            check(h,EternalReturn.scars(p)==0,"historical turns do not become scars");
            h.succeed();
        }finally{mob.discard();close(p);}
    }
    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=60)
    public static void innateBonusesFollowFunctionalHead(GameTestHelper h){
        var p=player(h);var mob=enemy(p,2);try{
            var halo=new ItemStack(StarcrownDoll.ETERNAL_RETURN.get());
            var head=CuriosEquipment.slots(p,EternalReturn.SLOT);
            var speed=p.getAttributeValue(Attributes.MOVEMENT_SPEED);
            p.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(.10);
            var resistance=p.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
            var toughness=p.getAttribute(Attributes.ARMOR_TOUGHNESS);
            var tick=new TickEvent.PlayerTickEvent(TickEvent.Phase.END,p);
            var arrow=new Arrow(EntityType.ARROW,p.level());
            var arrowDamage=p.damageSources().arrow(arrow,p);
            p.setItemSlot(EquipmentSlot.OFFHAND,halo);
            EternalReturn.tick(tick);
            near(h,p.getAttributeValue(Attributes.MOVEMENT_SPEED),speed,"offhand speed remains unchanged");
            near(h,p.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE),resistance,"offhand resistance remains unchanged");
            mob.hurt(arrowDamage,10);near(h,mob.getHealth(),990,"offhand does not boost damage");

            p.setItemSlot(EquipmentSlot.OFFHAND,ItemStack.EMPTY);
            head.setStackInSlot(0,halo);
            EternalReturn.tick(tick);
            near(h,p.getAttributeValue(Attributes.MOVEMENT_SPEED),speed*1.2,"first eligible tick grants +20% speed");
            near(h,p.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE),resistance+0.2,"20 percentage points of knockback resistance");
            near(h,p.getAttributeValue(Attributes.ARMOR_TOUGHNESS),0,"without toughness, multiplying does not invent toughness");
            var armor=p.getAttribute(Attributes.ARMOR);
            near(h,armor.getValue(),0,"multiplicative armor does not invent flat armor");
            armor.setBaseValue(10);
            near(h,armor.getValue(),12,"effective +20% total armor");
            EternalReturn.updateAttributes(p);
            near(h,armor.getValue(),12,"armor modifier is installed only once");
            toughness.setBaseValue(5);
            near(h,p.getAttributeValue(Attributes.ARMOR_TOUGHNESS),6,"+20% total armor toughness");
            var independent=new net.minecraft.world.entity.ai.attributes.AttributeModifier("Independent armor fixture",2,
                    net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADDITION);
            toughness.addTransientModifier(independent);
            near(h,p.getAttributeValue(Attributes.ARMOR_TOUGHNESS),8.4,"multiply other modifiers without replacing them");

            mob.invulnerableTime=0;mob.setHealth(1000);
            mob.hurt(p.damageSources().playerAttack(p),10);near(h,mob.getHealth(),988,"melee receives one multiplier");
            mob.invulnerableTime=0;mob.setHealth(1000);
            mob.hurt(arrowDamage,10);near(h,mob.getHealth(),988,"arrow receives one multiplier from its owner");
            mob.invulnerableTime=0;mob.setHealth(1000);
            var magicType=p.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.INDIRECT_MAGIC);
            var spell=new DamageSource(magicType,arrow,p); // Same direct projectile + causing caster contract as Iron's Magic Missile.
            mob.invulnerableTime=0;mob.setHealth(1000);mob.hurt(spell,10);
            near(h,mob.getHealth(),988,"player-attributed spell gets one 20% bonus");
            arrow.setOwner(p);
            mob.invulnerableTime=0;mob.setHealth(1000);mob.hurt(new DamageSource(magicType,arrow),10);
            near(h,mob.getHealth(),988,"spell projectile with owner but no explicit caster gets the same single bonus");
            mob.invulnerableTime=0;mob.setHealth(1000);mob.hurt(new DamageSource(magicType),10);
            near(h,mob.getHealth(),990,"unattributed magic cannot borrow a nearby player's bonus");
            var key=ResourceKey.create(Registries.DAMAGE_TYPE,new ResourceLocation(StarcrownDoll.ID,"eternal_embers"));
            var embers=new DamageSource(p.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(key),p);
            mob.invulnerableTime=0;mob.setHealth(1000);
            mob.hurt(embers,10);near(h,mob.getHealth(),990,"supplemental embers are never multiplied again");

            p.getInventory().setItem(9,new ItemStack(net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(EternalLoveBook.ID)));
            EternalReturn.updateAttributes(p);
            near(h,p.getAttributeValue(Attributes.MOVEMENT_SPEED),speed*1.2,"no prior speed penalty or false inventory resonance");
            check(h,!EternalReturn.resonant(p),"a carried book does not reverse the curse");

            head.setStackInSlot(0,ItemStack.EMPTY);
            EternalReturn.tick(tick);
            near(h,p.getAttributeValue(Attributes.MOVEMENT_SPEED),speed,"unequip restores speed");
            near(h,p.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE),resistance,"unequip restores knockback resistance");
            near(h,p.getAttributeValue(Attributes.ARMOR_TOUGHNESS),7,"unequip leaves unrelated toughness source untouched");
            near(h,armor.getValue(),10,"unequip restores original armor");
            mob.invulnerableTime=0;mob.setHealth(1000);
            mob.hurt(arrowDamage,10);near(h,mob.getHealth(),990,"unequip restores normal damage");
            h.succeed();
        }finally{mob.discard();p.setItemSlot(EquipmentSlot.OFFHAND,ItemStack.EMPTY);close(p);}
    }
    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=60)
    public static void invalidSlotsRemainRemovableAndInert(GameTestHelper h){
        var p=player(h);
        var legacy=CuriosEquipment.slots(p,CuriosEquipment.BOOK);
        try {
            var item=(EternalReturnItem)StarcrownDoll.ETERNAL_RETURN.get();
            var halo=new ItemStack(item);
            EternalReturn.setKindling(halo,12500000);
            var head=CuriosEquipment.slots(p,EternalReturn.SLOT);
            var valid=new SlotContext(EternalReturn.SLOT,p,0,false,true);
            check(h,head!=null&&head.isItemValid(0,halo)&&item.canEquipFromUse(valid,halo),"functional head accepts relic");
            for(String id:new String[]{CuriosEquipment.BOOK,"charm","curio","ring","body","offhand"}){
                var wrong=new SlotContext(id,p,0,false,true);
                check(h,!item.canEquip(wrong,halo)&&!item.canEquipFromUse(wrong,halo)&&item.canUnequip(wrong,halo),
                        "reject normal and quick equip but allow legacy removal in "+id);
            }
            var cosmetic=new SlotContext(EternalReturn.SLOT,p,0,true,true);
            check(h,!item.canEquip(cosmetic,halo)&&!item.canEquipFromUse(cosmetic,halo),"reject cosmetic head");
            check(h,legacy!=null&&!legacy.isItemValid(0,halo),"book slot rejects ordinary placement");
            p.setItemSlot(EquipmentSlot.OFFHAND,halo);
            p.setItemSlot(EquipmentSlot.HEAD,halo.copy());
            var legacyHalo=halo.copy();
            legacy.setStackInSlot(0,legacyHalo); // establish saved legacy data; bypass interactive validation
            var d=EternalReturn.data(p);d.putInt("seeds",12);
            EternalReturn.updateAttributes(p);EternalReturn.action(p);
            check(h,EternalReturn.equipped(p).isEmpty()&&!EternalReturn.active(p)&&EternalReturn.seeds(p)==12,
                    "legacy placements cannot activate or spend seeds");
            var death=new net.minecraftforge.event.entity.living.LivingDeathEvent(p,p.damageSources().generic());
            EternalReturn.death(death);
            check(h,!death.isCanceled(),"legacy placements cannot intercept death");
            near(h,p.getMaxHealth(),20,"legacy placements do not modify attributes");
            p.setHealth(4);p.heal(4);near(h,p.getHealth(),8,"legacy placements do not modify healing");
            check(h,p.getOffhandItem()==halo&&legacy.getStackInSlot(0)==legacyHalo
                    &&EternalReturn.kindling(legacyHalo)==12500000,"rejected relics and their stored fuel remain intact");

            p.setItemSlot(EquipmentSlot.OFFHAND,ItemStack.EMPTY);
            equip(p,halo);EternalReturn.action(p);
            check(h,EternalReturn.active(p)&&p.getAbilities().mayfly,"correct slot can transform");
            equip(p,ItemStack.EMPTY);
            p.setItemSlot(EquipmentSlot.OFFHAND,halo);
            check(h,!EternalReturn.active(p),"stale transformation is not active outside head");
            EternalReturn.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END,p));
            check(h,!p.getAbilities().mayfly&&!d.contains("divine_release_until")&&EternalReturn.turns(p)==0
                    &&EternalReturn.kindling(halo)==12500000,"unequip aborts and releases flight without reward or fuel loss");
            h.succeed();
        }finally{
            p.setItemSlot(EquipmentSlot.OFFHAND,ItemStack.EMPTY);
            if(legacy!=null)legacy.setStackInSlot(0,ItemStack.EMPTY);
            close(p);
        }
    }
    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=60)
    public static void releaseExpiresWithoutGrantingFreeProgress(GameTestHelper h){
        var p=player(h);try{
            var halo=equip(p);EternalReturn.setKindling(halo,20000);var d=EternalReturn.data(p);
            d.putInt("seeds",11);EternalReturn.action(p);check(h,!EternalReturn.active(p),"eleven cannot activate");
            d.putInt("seeds",12);EternalReturn.action(p);
            check(h,EternalReturn.active(p)&&EternalReturn.seeds(p)==0
                    &&d.getLong("divine_release_until")-EternalReturn.now(p)==700,"twelve flames buy exactly 35 seconds");
            check(h,p.getAbilities().mayfly,"the functional slot already allows flight");EternalReturn.action(p);
            check(h,EternalReturn.active(p)&&EternalReturn.turns(p)==0,"pressing again cannot grant a turn");
            d.putLong("divine_release_until",EternalReturn.now(p));
            EternalReturn.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END,p));
            check(h,EternalReturn.turns(p)==0&&EternalReturn.scars(p)==0&&EternalReturn.kindling(halo)==20000&&!EternalReturn.active(p),
                    "release expiry only ends the state; no fuel, recycled flames or free turn");
            check(h,p.getAbilities().mayfly,"expiry never strips worn flight");h.succeed();
        }finally{close(p);}
    }
    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=60)
    public static void oldProgressMigratesWithoutFreeRebirths(GameTestHelper h){
        var p=player(h);try{
            var legacy=new net.minecraft.nbt.CompoundTag();legacy.putInt("memory",19);legacy.putInt("seeds",7);legacy.putString("extra","untouched");
            legacy.putLong("savior_until",Long.MAX_VALUE);
            p.getPersistentData().put("starcrown_eternal_return",legacy);var halo=equip(p);EternalReturn.setKindling(halo,123456);
            check(h,EternalReturn.turns(p)==19&&EternalReturn.seeds(p)==7&&legacy.getString("extra").equals("untouched"),
                    "legacy progression migrated in place");
            check(h,!legacy.contains("savior_until")&&!EternalReturn.active(p)&&EternalReturn.scars(p)==0,"old timers and free-turn benefits do not carry into rebirth");
            near(h,p.getAttribute(Attributes.MAX_HEALTH).getBaseValue(),20,"no historical HP inflation");
            check(h,EternalReturn.kindling(halo)==123456,"saved fuel is preserved");h.succeed();
        }finally{close(p);}
    }
}

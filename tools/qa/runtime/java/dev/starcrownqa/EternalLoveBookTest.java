package dev.starcrownqa;

import static dev.starcrownqa.EternalReturnTests.*;
import dev.starcrown.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.*;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.gametest.*;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder("eternalreturnqa") @PrefixGameTestTemplate(false)
public final class EternalLoveBookTest {
    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=75)
    public static void strictTwoSlotsLockLuckAndPotions(GameTestHelper h){
        var p=player(h);
        try{
            var luck=p.getAttribute(Attributes.LUCK);luck.setBaseValue(7);
            luck.addTransientModifier(new AttributeModifier("external multiplier",.5,AttributeModifier.Operation.MULTIPLY_TOTAL));
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED,120,0));
            var halo=equip(p);var book=book();
            check(h,!p.hasEffect(MobEffects.MOVEMENT_SPEED),"equipping immediately removes an already-applied positive effect");
            near(h,luck.getValue(),-100,"exact cursed luck despite other modifiers");
            p.getInventory().setItem(9,book);EternalReturn.updateAttributes(p);
            check(h,!EternalReturn.resonant(p),"paper book art carried in inventory is not co-equipped");
            check(h,!p.addEffect(new MobEffectInstance(MobEffects.REGENERATION,100,0)),"curse rejects ordinary positive addEffect");
            p.forceAddEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED,100,1),null);
            check(h,!p.hasEffect(MobEffects.MOVEMENT_SPEED),"forced positive path also blocked");
            check(h,p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,120,0)),"harmful effects unchanged");
            p.setHealth(4);MobEffects.HEAL.applyInstantenousEffect(p,p,p,0,1);
            near(h,p.getHealth(),4,"direct instantaneous positive effect also blocked");

            p.getInventory().setItem(9,ItemStack.EMPTY);
            var slots=CuriosEquipment.slots(p,CuriosEquipment.BOOK);
            check(h,!book.isEmpty()&&slots!=null&&slots.isItemValid(0,book),"real item remains equippable in As I Have Written");
            slots.setStackInSlot(0,book);EternalReturn.updateAttributes(p);
            check(h,EternalReturn.resonant(p),"functional co-equipped book starts the complete reversal");
            near(h,luck.getValue(),100,"exact reversed luck despite other modifiers");
            var potion=new MobEffectInstance(MobEffects.MOVEMENT_SPEED,120,0,false,true,true);
            check(h,p.addEffect(potion),"positive effect now accepted");
            var applied=p.getEffect(MobEffects.MOVEMENT_SPEED);
            check(h,applied.getDuration()==240&&applied.getAmplifier()==1&&potion.getDuration()==120,"new finite duration doubles, level gains one, original object is untouched");
            p.addEffect(new MobEffectInstance(applied));
            check(h,p.getEffect(MobEffects.MOVEMENT_SPEED).getDuration()==240
                    &&p.getEffect(MobEffects.MOVEMENT_SPEED).getAmplifier()==1,"copying an already infused effect cannot compound it");
            p.forceAddEffect(new MobEffectInstance(MobEffects.NIGHT_VISION,-1,2),null);
            check(h,p.getEffect(MobEffects.NIGHT_VISION).isInfiniteDuration()
                    &&p.getEffect(MobEffects.NIGHT_VISION).getAmplifier()==3,"infinite time stays infinite, level increases once");
            p.setHealth(4);MobEffects.HEAL.applyInstantenousEffect(p,p,p,0,1);
            near(h,p.getHealth(),12,"instant healing dose gains one level, never a fake duration");
            slots.setStackInSlot(0,ItemStack.EMPTY);EternalReturn.updateAttributes(p);
            check(h,!p.hasEffect(MobEffects.NIGHT_VISION)&&!EternalReturn.resonant(p),"leaving resonance removes newly prohibited effects");
            near(h,luck.getValue(),-100,"removing only the book restores curse");
            equip(p,ItemStack.EMPTY);
            near(h,luck.getValue(),10.5,"removing the relic restores original luck and external modifier");
            check(h,p.addEffect(new MobEffectInstance(MobEffects.REGENERATION,100,0)),"normal gameplay mode after unequip");
            h.succeed();
        }finally{close(p);}
    }

    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=70)
    public static void goldenShieldOwnsOnlyItsTemporaryShare(GameTestHelper h){
        var p=player(h);
        try{
            equip(p);
            var book=book();var slots=CuriosEquipment.slots(p,CuriosEquipment.BOOK);
            slots.setStackInSlot(0,book);EternalReturn.updateAttributes(p);
            p.setAbsorptionAmount(5);p.setHealth(19);
            EternalDivineReleaseTest.curseTick(p);
            near(h,p.getHealth(),20,"heals health first");
            near(h,p.getAbsorptionAmount(),5.5,"half of one remaining overheal becomes gold shield");
            for(int i=0;i<8;i++)EternalDivineReleaseTest.curseTick(p);
            near(h,p.getAbsorptionAmount(),9,"only warm shield caps at four, not the external five");
            EternalCombatSeedsTest.hit(p,p.damageSources().cactus(),2);
            near(h,p.getAbsorptionAmount(),7,"two damage deducted from vanilla absorption");
            near(h,p.getHealth(),20,"shield absorbs damage");
            slots.setStackInSlot(0,ItemStack.EMPTY);EternalReturn.updateAttributes(p);
            near(h,p.getAbsorptionAmount(),5,"old shield used our two points, departure removes only our remaining two");

            slots.setStackInSlot(0,book);EternalReturn.updateAttributes(p);
            EternalDivineReleaseTest.curseTick(p);
            near(h,p.getAbsorptionAmount(),6,"one warm shield accrued at full health");
            EternalReturn.data(p).putLong("eternal_warm_until",EternalReturn.now(p));
            EternalReturn.tick(new net.minecraftforge.event.TickEvent.PlayerTickEvent(net.minecraftforge.event.TickEvent.Phase.END,p));
            near(h,p.getAbsorptionAmount(),5,"unrenewed ward expires without deleting external absorption");
            h.succeed();
        }finally{close(p);}
    }

    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=70)
    public static void criticalPolicyDoesNotDoubleNativeCrit(GameTestHelper h){
        var p=player(h);var target=enemy(p,2);
        try{
            equip(p);
            check(h,ForgeHooks.getCriticalHit(p,target,true,1.5f)==null,"native guaranteed critical is denied while cursed");
            p.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(10);
            p.resetAttackStrengthTicker();
            p.attack(target);
            double normal=1000-target.getHealth();
            check(h,normal>0,"actual Forge melee hit landed while cursed");
            var arrow=new Arrow(EntityType.ARROW,p.level());arrow.setOwner(p);arrow.setCritArrow(true);
            check(h,!arrow.isCritArrow(),"even a naturally critical arrow is not critical while cursed");

            CuriosEquipment.slots(p,CuriosEquipment.BOOK).setStackInSlot(0,book());EternalReturn.updateAttributes(p);
            var forced=ForgeHooks.getCriticalHit(p,target,false,1);
            check(h,forced!=null&&forced.getDamageModifier()==1.5f,"Forge direct hit forced to one crit");
            var nativeCrit=ForgeHooks.getCriticalHit(p,target,true,1.5f);
            check(h,nativeCrit!=null&&nativeCrit.getDamageModifier()==1.5f,"already-critical melee not multiplied twice");
            target.setHealth(1000);target.invulnerableTime=0;p.resetAttackStrengthTicker();p.attack(target);
            near(h,1000-target.getHealth(),normal*1.5,"actual player attack applies exactly one critical multiplier");

            target.setHealth(1000);EternalCombatSeedsTest.hit(target,p.damageSources().arrow(arrow,p),10);
            near(h,1000-target.getHealth(),12,"already flagged vanilla arrow isn't crit-boosted twice");
            arrow.setCritArrow(false);
            target.setHealth(1000);EternalCombatSeedsTest.hit(target,p.damageSources().arrow(arrow,p),10);
            near(h,1000-target.getHealth(),18,"ordinary attributed arrow gains one standard crit");
            var magic=p.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.INDIRECT_MAGIC);
            target.setHealth(1000);EternalCombatSeedsTest.hit(target,new DamageSource(magic,arrow,p),10);
            near(h,1000-target.getHealth(),18,"attributed spell also gains one standard crit");
            h.succeed();
        }finally{target.discard();close(p);}
    }
    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=70)
    public static void sixSeedFloorIsNeverMintedAsEarnedProgress(GameTestHelper h){
        var p=player(h);var mob=enemy(p,2);var book=book();
        try{
            var halo=equip(p);var d=EternalReturn.data(p);
            var slots=CuriosEquipment.slots(p,CuriosEquipment.BOOK);
            p.getInventory().setItem(9,book);
            check(h,EternalReturn.seeds(p)==0&&!EternalReturn.resonant(p),"backpack book cannot supply seeds");
            p.getInventory().setItem(9,ItemStack.EMPTY);
            slots.setStackInSlot(0,book);
            EternalReturn.tick(new net.minecraftforge.event.TickEvent.PlayerTickEvent(net.minecraftforge.event.TickEvent.Phase.END,p));
            check(h,EternalReturn.seeds(p)==6&&d.getInt("seeds")==0,"0 becomes a virtual 6 on the first wearing tick");
            slots.setStackInSlot(0,ItemStack.EMPTY);EternalReturn.updateAttributes(p);
            check(h,EternalReturn.seeds(p)==0,"unequip never converts the virtual grant into a real one");
            d.putInt("seeds",3);
            slots.setStackInSlot(0,book);EternalReturn.updateAttributes(p);
            check(h,EternalReturn.seeds(p)==6&&d.getInt("seeds")==3,"the floor tops up, rather than granting six on top of existing seeds");
            EternalCombatSeedsTest.hit(mob,EternalCombatSeedsTest.embers(p),100);
            check(h,EternalReturn.seeds(p)==8&&d.getInt("seeds")==5,"real thresholds can progress from floor");
            var copy=d.copy();
            p.getPersistentData().put("starcrown_eternal_return",copy);
            check(h,EternalReturn.seeds(p)==8,"saved NBT restores co-worn progress without minting it");
            slots.setStackInSlot(0,ItemStack.EMPTY);EternalReturn.updateAttributes(p);
            check(h,EternalReturn.seeds(p)==5&&!copy.contains("resonant_seed_floor"),"only earned seeds survive leaving resonance");
            slots.setStackInSlot(0,book);EternalReturn.updateAttributes(p);
            check(h,EternalReturn.seeds(p)==6,"cycling grants no farmable progress");
            EternalCombatSeedsTest.hit(mob,EternalCombatSeedsTest.embers(p),300);
            check(h,EternalReturn.seeds(p)==12&&copy.getInt("seeds")==11,"actual damage reaches the cap without writing the free credit");
            EternalReturn.action(p);
            check(h,EternalReturn.active(p)&&EternalReturn.seeds(p)==6&&copy.getInt("seeds")==0,"spending 12 keeps only the co-worn floor");
            equip(p,ItemStack.EMPTY);check(h,EternalReturn.seeds(p)==0,"removing either item disables the floor");
            equip(p,halo);check(h,EternalReturn.seeds(p)==6&&copy.getInt("seeds")==0,"re-equipping still has no permanent gift");
            h.succeed();
        }finally{mob.discard();close(p);}
    }

    @GameTest(template="empty",templateNamespace="eternalreturnqa",timeoutTicks=70)
    public static void curseFirePresentationDoesNotIgniteOrExtinguish(GameTestHelper h){
        var p=player(h);
        try{
            var halo=equip(p);
            check(h,EternalReturn.showBodyfire(p)&&!p.isOnFire()&&p.getRemainingFireTicks()<=0,"the negative curse requests visual fire, but never ignites");
            p.setHealth(10);EternalDivineReleaseTest.curseTick(p);
            near(h,p.getHealth(),9,"visual-only fire still costs exactly the existing 1 HP");
            check(h,!p.isOnFire(),"the damage tick does not set vanilla fire flags");
            p.setSecondsOnFire(5);int before=p.getRemainingFireTicks();
            var slots=CuriosEquipment.slots(p,CuriosEquipment.BOOK);
            slots.setStackInSlot(0,book());EternalReturn.updateAttributes(p);
            check(h,!EternalReturn.showBodyfire(p)&&p.isOnFire()&&p.getRemainingFireTicks()==before,"resonance removes only curse visualization");
            equip(p,ItemStack.EMPTY);
            check(h,!EternalReturn.showBodyfire(p)&&p.isOnFire()&&p.getRemainingFireTicks()==before,"unequip never extinguishes external fire");
            slots.setStackInSlot(0,ItemStack.EMPTY);equip(p,halo);p.clearFire();
            check(h,EternalReturn.showBodyfire(p)&&!p.isOnFire(),"external extinguishing never suppresses the curse visual");
            h.succeed();
        }finally{close(p);}
    }

    private static ItemStack book(){return new ItemStack(ForgeRegistries.ITEMS.getValue(EternalLoveBook.ID));}
}

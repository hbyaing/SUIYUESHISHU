package dev.starcrown;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = StarcrownDoll.ID)
public final class ExcaliburItem extends SwordItem {
    private static final String LEGACY = "ExcaliburRevealed";
    private static final String LIT = "ExcaliburLightUntil";
    private static final String RITUAL = "ExcaliburInvocation";
    private static final String SOLAR = "ExcaliburSolarCharge";
    private static final String FULL = "ExcaliburFullWind";
    public static final int WIND_CHARGE = 12;
    public static final int STORM_CHARGE = 30;
    public static final int TEMPEST_CHARGE = 60;
    public static final int REVEAL_TICKS = 100;
    public static final int LIGHT_CHARGE = ExcaliburChant.PREPARE_TICKS + ExcaliburChant.DURATION;
    private static final int HOLD_DURATION = 72_000;

    public ExcaliburItem() {
        super(Tiers.NETHERITE, 7, -2.4F, new Properties().fireResistant().rarity(Rarity.EPIC));
    }

    public static boolean isConcealed(ItemStack stack) {
        return stack.getTag()==null || !stack.getTag().contains(LIT) && !invoking(stack);
    }
    // 1 opens an already visible blade. 2 releases the sheath from the hilt towards the tip.
    public static boolean invoking(ItemStack stack) {
        return stack.getTag()!=null && stack.getTag().getByte(RITUAL)!=0;
    }
    static boolean unsealing(ItemStack stack) {
        return stack.getTag()!=null && stack.getTag().getByte(RITUAL)==2;
    }
    public static boolean guarding(ItemStack stack) {
        return stack.getItem() instanceof ExcaliburItem && !invoking(stack) && !solar(stack);
    }
    static boolean solar(ItemStack stack) {
        return stack.hasTag() && stack.getTag().getBoolean(SOLAR);
    }
    static boolean instantSweep(ItemStack stack) {
        return stack.hasTag() && stack.getTag().getByte(SOLAR)==2;
    }
    public static boolean instant(ItemStack stack) {
        return stack.getTag()!=null && stack.getTag().getBoolean(FULL);
    }
    static void markFull(ItemStack stack) { stack.getOrCreateTag().putBoolean(FULL,true); }
    // FULL is 1 for a gift from Avalon and 2 for an already rewarded parry.
    static boolean primeParry(ItemStack stack) {
        if(stack.getOrCreateTag().getByte(FULL)==2)return false;
        stack.getOrCreateTag().putByte(FULL,(byte)2);
        return true;
    }
    static void conceal(ItemStack stack) {
        stack.removeTagKey(SOLAR);
        stack.removeTagKey(LEGACY);
        stack.removeTagKey(LIT);
        stack.removeTagKey(RITUAL);
        stack.removeTagKey(FULL);
    }
    public static int windTier(int ticks) {
        return ticks>=TEMPEST_CHARGE?3:ticks>=STORM_CHARGE?2:ticks>=WIND_CHARGE?1:0;
    }
    static void finishRitual(ServerPlayer p,ItemStack stack,boolean completed) {
        stack.removeTagKey(RITUAL);
        if (completed) {
            stack.getOrCreateTag().putLong(LIT,ExcaliburCombat.now(p)+ExcaliburChant.AFTER_HIT_TICKS);
            ExcaliburSurge.begin(p,stack);
        }
        expire(p,stack);
    }
    static void finishGold(ServerPlayer p,ItemStack sword) {
        sword.removeTagKey(SOLAR);
        if(isConcealed(sword))return;
        sword.removeTagKey(LIT);
        if(p.isHolding(StarcrownDoll.EXCALIBUR.get()) && !p.isRemoved() && (p.getMainHandItem()==sword || p.getOffhandItem()==sword))
            ExcaliburEffects.reseal(p,p.getMainHandItem()==sword?1:2,true);
    }
    static long revealLeft(ItemStack stack,long now) {
        return stack.hasTag()?stack.getTag().getLong(LIT)-now:0;
    }
    private static void expire(ServerPlayer p,ItemStack sword) {
        var tag=sword.getTag();
        if (tag==null)return;
        if (tag.contains(LEGACY)) sword.removeTagKey(LEGACY);
        if (!invoking(sword) && tag.contains(LIT) && tag.getLong(LIT)<=ExcaliburCombat.now(p) && !ExcaliburSurge.holds(p,sword)) {
            sword.removeTagKey(LIT);
            if (p.getMainHandItem()==sword || p.getOffhandItem()==sword) ExcaliburEffects.reseal(p, p.getMainHandItem() == sword ? 1 : 2, false);
        }
    }

    @Override
    public void inventoryTick(ItemStack stack,Level level,net.minecraft.world.entity.Entity bearer,int slot,boolean selected) {
        if (!(bearer instanceof ServerPlayer p) || !stack.hasTag())return;
        // A copy, dropped sword or old save must never inherit a live cast or a perfect guard.
        if(p.getUseItem()!=stack) {
            if (instant(stack)) stack.removeTagKey(FULL);
            if (solar(stack)) stack.removeTagKey(SOLAR);
            var hand=ExcaliburChant.activeHand(p);
            if(invoking(stack) && (hand==null || p.getItemInHand(hand)!=stack)) stack.removeTagKey(RITUAL);
        }
        expire(p,stack);
    }

    @Override public boolean isDamageable(ItemStack stack) { return false; }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        // Entering and leaving the chant change the tags on the same sword. The hands
        // already carry the hilt through both transitions, so do not holster it again.
        if (!slotChanged && oldStack.is(this) && newStack.is(this)
                && (invoking(oldStack) || invoking(newStack)
                || solar(oldStack) || solar(newStack) || isConcealed(oldStack) != isConcealed(newStack))) return false;
        return super.shouldCauseReequipAnimation(oldStack, newStack, slotChanged);
    }
    @Override public boolean isFoil(ItemStack stack) { return !isConcealed(stack) && !invoking(stack) && super.isFoil(stack); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand) {
        ItemStack stack=player.getItemInHand(hand);
        if(!player.isAlive() || player.isSpectator() || AvalonItem.isSheltered(player)) return InteractionResultHolder.fail(stack);
        // Lock the action on the initial click. Letting go of sneak never turns a chant into wind.
        if(ExcaliburChant.activeHand(player)!=null) {
            if (player instanceof ServerPlayer server) {
                ExcaliburChant.cancel(server);
                ExcaliburCombat.notice(server,"cancel");
            } else if(level.isClientSide) ExcaliburChant.Client.blockUntilRelease(hand);
            return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
        }
        boolean invoke=player.isSecondaryUseActive();
        boolean dash=!invoke && player.isSprinting() && !player.isPassenger();
        if(dash) {
            if(player instanceof ServerPlayer p) {
                if(ExcaliburSurge.bound(p) && !ExcaliburSurge.active(p))return InteractionResultHolder.fail(stack);
                if(ExcaliburCombat.remaining(p,ExcaliburCombat.Skill.BURST)>0)
                    ExcaliburCombat.cooling(p,ExcaliburCombat.Skill.BURST);
                else if(ExcaliburSurge.holds(p,stack) && ExcaliburSurge.ready(p)) {
                    if(!ExcaliburSurge.blink(p,stack)) ExcaliburCombat.notice(p,"blocked");
                } else if(ExcaliburPower.afford(p,ExcaliburPower.DASH_COST) && !ExcaliburCombat.dash(p)) ExcaliburCombat.notice(p,"blocked");
            } else if(level.isClientSide) {
                ExcaliburChant.Client.blockUntilRelease(hand);
                if(ExcaliburGleam.reserved(player,hand))return InteractionResultHolder.consume(stack);
            }
            return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
        }
        if (player instanceof ServerPlayer p) {
            if(solar(stack))stack.removeTagKey(SOLAR);
            if(invoking(stack))stack.removeTagKey(RITUAL);
            if(instant(stack))stack.removeTagKey(FULL);
            expire(p,stack);
            if(invoke && ExcaliburCombat.remaining(p,ExcaliburCombat.Skill.LIGHT)>0) {
                ExcaliburCombat.cooling(p,ExcaliburCombat.Skill.LIGHT);
                return InteractionResultHolder.fail(stack);
            }
            if(invoke && !ExcaliburPower.afford(p,ExcaliburPower.MAX))return InteractionResultHolder.fail(stack);
            if(!invoke && ExcaliburSurge.holds(p,stack)) {
                if(!ExcaliburSurge.active(p) || ExcaliburCombat.remaining(p,ExcaliburCombat.Skill.WIND)>0)
                    return InteractionResultHolder.fail(stack);
                boolean instant=ExcaliburSurge.sweeping(p);
                stack.getOrCreateTag().putByte(SOLAR,(byte)(instant?2:1));
                ExcaliburEffects.sunCharge(p,instant?30:0);
                player.startUsingItem(hand);
                return InteractionResultHolder.consume(stack);
            }
            if(invoke) stack.getOrCreateTag().putByte(RITUAL,(byte)(isConcealed(stack)?2:1));
            else if(ExcaliburCombat.counterReady(p)) markFull(stack);
            ExcaliburEffects.startCharge(p,!invoke);
        } else if(level.isClientSide && (invoke && ExcaliburCombatClient.lightBlocked()
                || !invoke && ExcaliburGleam.reserved(player,hand) && (ExcaliburGleam.remaining(player)<=0 || ExcaliburCombatClient.windBlocked()))) {
            ExcaliburChant.Client.blockUntilRelease(hand);
            return InteractionResultHolder.fail(stack);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override public int getUseDuration(ItemStack stack) { return HOLD_DURATION; }
    @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.NONE; }

    @Override
    public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> extensions) {
        extensions.accept(new ExcaliburChargePose());
    }

    @Override
    public void onUseTick(Level level,LivingEntity user,ItemStack stack,int remaining) {
        if(!(user instanceof ServerPlayer p))return;
        int age=HOLD_DURATION-remaining+1;
        if(solar(stack)) {
            if(!ExcaliburSurge.active(p) || !ExcaliburSurge.holds(p,stack))p.stopUsingItem();
            else if((age==6 || age==16 || age==30) && !instantSweep(stack))ExcaliburEffects.sunCharge(p,age);
            return;
        }
        if(guarding(stack) && !instant(stack) && (age==WIND_CHARGE || age==STORM_CHARGE || age==TEMPEST_CHARGE))
            ExcaliburEffects.windStage(p,windTier(age));
        if(invoking(stack)) {
            if(age==ExcaliburChant.PREPARE_TICKS) ExcaliburChant.begin(p,stack,p.getUsedItemHand());
            return;
        }

    }

    @Override
    public void releaseUsing(ItemStack stack,Level level,LivingEntity user,int remaining) {
        if(!(user instanceof ServerPlayer p))return;
        if(invoking(stack)) {
            if(ExcaliburChant.activeHand(p)==null) {
                finishRitual(p,stack,false);
                ExcaliburCombat.notice(p,"interrupted");
            }
            return;
        }
        if(solar(stack)) {
            boolean instant=instantSweep(stack);
            stack.removeTagKey(SOLAR);
            ExcaliburSurge.release(p,stack,HOLD_DURATION-remaining,instant);
            return;
        }
        int tier=instant(stack)?3:windTier(HOLD_DURATION-remaining);
        if(instant(stack))stack.removeTagKey(FULL);
        if(!p.isAlive() || p.isSpectator() || AvalonItem.isSheltered(p) || p.getItemInHand(p.getUsedItemHand())!=stack || tier==0)return;
        if(ExcaliburCombat.remaining(p,ExcaliburCombat.Skill.WIND)>0){
            ExcaliburCombat.cooling(p,ExcaliburCombat.Skill.WIND);
            return;
        }
        if(!ExcaliburCombat.counterReady(p) && !ExcaliburPower.spend(p,ExcaliburPower.windCost(tier)))return;
        ExcaliburCombat.spendCounter(p);
        stack.getOrCreateTag().putLong(LIT,ExcaliburCombat.now(p)+REVEAL_TICKS);
        ExcaliburCombat.cooldown(p,ExcaliburCombat.Skill.WIND);
        ExcaliburWindStrike.launch(p,tier);
        ExcaliburCombat.notice(p,"wind");
    }

    static void releaseLight(ServerPlayer player, ExcaliburGroundPath path) {
        ExcaliburCombat.cooldown(player, ExcaliburCombat.Skill.LIGHT);
        ExcaliburPower.release(player);
        // Resolve one hit on the final syllable. Check side cover locally so a hill
        // pierced by the core cannot shadow the entire rest of the cast.
        Vec3 start = path.core(0);
        AABB bounds = new AABB(start, path.core(1)).inflate(2);
        int flashes = 0;
        for (LivingEntity target : player.level().getEntitiesOfClass(LivingEntity.class, bounds)) {
            if (!canStrike(player, target)) continue;
            AABB box = target.getBoundingBox();
            double center = box.getCenter().subtract(start).dot(path.forward);
            double extent = .5 * (Math.abs(path.forward.x) * box.getXsize() + Math.abs(path.forward.z) * box.getZsize());
            if (center + extent <= 0 || center - extent >= path.length) continue;
            double d = Mth.clamp(center, 0, path.length);
            Vec3 axis = start.add(path.forward.scale(d));
            Vec3 closest = new Vec3(Mth.clamp(axis.x, box.minX, box.maxX), Mth.clamp(axis.y, box.minY, box.maxY),
                    Mth.clamp(axis.z, box.minZ, box.maxZ));
            if (axis.distanceToSqr(closest) > 4) continue;
            if (!box.contains(axis) && trace(player, axis, closest).getType() != HitResult.Type.MISS) continue;
            if (target.hurt(player.damageSources().playerAttack(player), 40F) && flashes++ < 8)
                ExcaliburEffects.beamHit(player, box.getCenter());
        }
        ExcaliburEffects.releaseLight(player, path);
        ExcaliburTerrain.schedule(player, path);
        ExcaliburCombat.notice(player, "light");
    }

    static boolean canStrike(ServerPlayer player, LivingEntity target) {
        if (target==player || !target.isAlive() || !target.isAttackable() || target.isInvulnerable() || DivineSeven.ally(player, target)) return false;
        return !(target instanceof Player other) || (!other.isCreative() && !other.isSpectator() && player.canHarmPlayer(other));
    }

    static BlockHitResult trace(Player player, Vec3 from, Vec3 to) {
        return player.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
    }

    static boolean withinBeam(ServerPlayer player, AABB box, Vec3 start, Vec3 direction, double length, double radius) {
        double center = box.getCenter().subtract(start).dot(direction);
        double extent = (Math.abs(direction.x) * box.getXsize() + Math.abs(direction.y) * box.getYsize()
                + Math.abs(direction.z) * box.getZsize()) * .5;
        if (length < 1e-5 || center + extent <= 0 || center - extent >= length) return false;
        // A hit on the centre ray is already visible because it ends at the first solid block.
        Vec3 end = start.add(direction.scale(length));
        if (box.contains(start) || box.clip(start, end).isPresent()) return true;
        // At the edge of the beam, trace to the actual hitbox. A target behind a parallel wall is in cover.
        Vec3 onAxis = start.add(direction.scale(Mth.clamp(center, 0, length)));
        Vec3 onBody = new Vec3(Mth.clamp(onAxis.x, box.minX, box.maxX), Mth.clamp(onAxis.y, box.minY, box.maxY),
                Mth.clamp(onAxis.z, box.minZ, box.maxZ));
        return onAxis.distanceToSqr(onBody) <= radius * radius && trace(player, start, onBody).getType() == HitResult.Type.MISS;
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (attacker instanceof ServerPlayer player) {
            ExcaliburPower.contact(player,target);
            ExcaliburEffects.melee(player, target.getBoundingBox().getCenter(), isConcealed(stack));
        }
        return super.hurtEnemy(stack, target, attacker);
    }

    @SubscribeEvent
    public static void deflectArrow(ProjectileImpactEvent event) {
        if (event.getImpactResult() != ProjectileImpactEvent.ImpactResult.DEFAULT
                || !(event.getRayTraceResult() instanceof EntityHitResult hit)
                || !(hit.getEntity() instanceof ServerPlayer player) || !(event.getProjectile() instanceof AbstractArrow arrow)
                || arrow.getOwner() == player || !(player.getUseItem().getItem() instanceof ExcaliburItem)
                || !ExcaliburCombat.guarding(player)) return;
        Vec3 incoming = arrow.getDeltaMovement();
        if (incoming.normalize().dot(player.getLookAngle()) > -.5) return;
        if(!ExcaliburCombat.perfect(player))ExcaliburPower.gain(player,5);
        // Turn a frontal arrow or trident up and away. Keep its owner, pickup and loyalty behaviour.
        Vec3 outward = incoming.reverse().normalize().add(0, .65, 0).normalize();
        arrow.shoot(outward.x, outward.y, outward.z, (float) Math.min(2, incoming.length()), 0);
        arrow.hurtMarked = true;
        event.setImpactResult(ProjectileImpactEvent.ImpactResult.SKIP_ENTITY);
        ExcaliburEffects.deflect(player, hit.getLocation());
    }

    private static Component modeName(boolean concealed) {
        return Component.translatable(concealed ? "tooltip.starcrowndoll.excalibur.concealed" : "tooltip.starcrowndoll.excalibur.revealed")
                .withStyle(concealed ? ChatFormatting.AQUA : ChatFormatting.GOLD);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(modeName(isConcealed(stack)));
        for (String key : List.of("lake","mana","wind","burst","light","cancel","surge","sweep","blink"))
            lines.add(Component.translatable("tooltip.starcrowndoll.excalibur."+key).withStyle(ChatFormatting.GRAY));
    }
}

package dev.starcrown;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;

/** A single release, bound to the original held stack. No reusable power or target
 * is written to the item. The short phase after a blink belongs to the same cast. */
@Mod.EventBusSubscriber(modid=StarcrownDoll.ID)
public final class ExcaliburSurge {
    static final int LIFE=300, RANGE=16, SWEEP=60;
    private static final Map<UUID,Charge> ACTIVE=new HashMap<>();
    private record Charge(ServerPlayer owner, ItemStack blade, InteractionHand hand,
                          long start, long end, long pursuitEnd) {
        boolean valid() {
            return !owner.isRemoved() && owner.isAlive() && !owner.isSpectator() && !AvalonItem.isSheltered(owner)
                    && owner.getItemInHand(hand)==blade && !ExcaliburItem.isConcealed(blade)
                    && ExcaliburCombat.now(owner)<end;
        }
        Sync packet(boolean remove) {
            return new Sync(owner.getUUID(),owner.level().dimension().location(),hand,
                    (int)(ExcaliburCombat.now(owner)-start),remove?0:(int)(end-ExcaliburCombat.now(owner)),pursuitEnd<0?-1:(int)Math.max(0,pursuitEnd-ExcaliburCombat.now(owner)));
        }
    }
    record Sync(UUID owner, ResourceLocation world, InteractionHand hand, int age, int remaining, int pursuit) {
        static void encode(Sync s,FriendlyByteBuf b) {
            b.writeUUID(s.owner); b.writeResourceLocation(s.world); b.writeEnum(s.hand);
            b.writeInt(s.age); b.writeVarInt(s.remaining); b.writeInt(s.pursuit);
        }
        static Sync decode(FriendlyByteBuf b) {
            return new Sync(b.readUUID(),b.readResourceLocation(),b.readEnum(InteractionHand.class),
                    b.readInt(),b.readVarInt(),b.readInt());
        }
    }
    private ExcaliburSurge() {}

    static void register() {
        SevenNetwork.CHANNEL.registerMessage(18,Sync.class,Sync::encode,Sync::decode,(s,supplier)->{
            var context=supplier.get();
            context.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->ExcaliburGleam.receive(s)));
            context.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    private static void sync(Charge state,boolean remove) {
        if(state.owner.connection!=null && !state.owner.isRemoved())
            SevenNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(state::owner),state.packet(remove));
    }

    static void begin(ServerPlayer p,ItemStack sword) {
        InteractionHand hand=p.getMainHandItem()==sword?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;
        if(p.getItemInHand(hand)!=sword)return;
        // Wait for the actual crater before permitting a blink to its rim.
        long start=ExcaliburCombat.now(p)+ExcaliburEffects.IMPACT_DELAY_TICKS;
        var state=new Charge(p,sword,hand,start,start+LIFE,-1);
        ACTIVE.put(p.getUUID(),state);
        sync(state,false);
    }

    static boolean holds(ServerPlayer p,ItemStack sword) {
        var c=ACTIVE.get(p.getUUID());
        return c!=null && c.owner==p && c.blade==sword && c.valid();
    }

    static boolean bound(ServerPlayer p) {
        var c=ACTIVE.get(p.getUUID());
        return c!=null && c.owner==p && c.valid();
    }
    public static boolean active(ServerPlayer p) {
        return bound(p) && ExcaliburCombat.now(p)>=ACTIVE.get(p.getUUID()).start;
    }
    public static boolean ready(ServerPlayer p) {
        var c=ACTIVE.get(p.getUUID());
        return c!=null && c.owner==p && c.pursuitEnd<0 && c.valid() && ExcaliburCombat.now(p)>=c.start;
    }
    public static boolean sweeping(ServerPlayer p) {
        var c=ACTIVE.get(p.getUUID());
        return c!=null && c.owner==p && c.pursuitEnd>ExcaliburCombat.now(p) && c.valid();
    }

    static void cancel(ServerPlayer p) {
        Charge c=ACTIVE.get(p.getUUID());
        if(c!=null && c.owner==p && ACTIVE.remove(p.getUUID(),c)) {
            if(p.getUseItem()==c.blade && ExcaliburItem.solar(c.blade)) p.stopUsingItem();
            ExcaliburItem.finishGold(p,c.blade);
            ExcaliburPower.combat(p);
            sync(c,true);
        }
    }

    static boolean blink(ServerPlayer p,ItemStack sword) {
        if(!ready(p) || !holds(p,sword) || p.isPassenger() || p.isSleeping() || p.isFallFlying() || p.isUsingItem()
                || ExcaliburCombat.remaining(p,ExcaliburCombat.Skill.BURST)>0)return false;
        LivingEntity target=aim(p);
        if(target==null)return false;
        Vec3 from=p.position(), to=landing(p,target);
        if(to==null)return false;
        var current=ACTIVE.get(p.getUUID());
        var next=new Charge(p,sword,current.hand,current.start,current.end,ExcaliburCombat.now(p)+SWEEP);
        ACTIVE.put(p.getUUID(),next);
        p.connection.teleport(to.x,to.y,to.z,p.getYRot(),p.getXRot());
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance=0;
        p.hurtMarked=true;
        p.setSprinting(false);
        ExcaliburCombat.beginBlink(p);
        sync(next,false);
        ExcaliburEffects.blink(p,from,to);
        return true;
    }

    private static LivingEntity aim(ServerPlayer p) {
        Vec3 start=p.getEyePosition(), dir=p.getLookAngle();
        Vec3 end=ExcaliburItem.trace(p,start,start.add(dir.scale(RANGE))).getLocation();
        LivingEntity best=null;
        double nearest=Double.MAX_VALUE;
        for(var target:p.level().getEntitiesOfClass(LivingEntity.class,new AABB(start,end).inflate(.45))) {
            if(!ExcaliburItem.canStrike(p,target) || !target.isPickable() || !p.hasLineOfSight(target))continue;
            var hit=target.getBoundingBox().inflate(.36).clip(start,end);
            if(hit.isEmpty() || p.distanceToSqr(target)>RANGE*RANGE)continue;
            double d=hit.get().distanceToSqr(start);
            if(d<nearest) { nearest=d;best=target; }
        }
        return best;
    }

    private static Vec3 landing(ServerPlayer p,LivingEntity target) {
        Vec3 away=p.position().subtract(target.position()).multiply(1,0,1);
        if(away.horizontalDistanceSqr()<.05)return null;
        var world=p.serverLevel();
        double clearance=(target.getBbWidth()+p.getBbWidth())*.5+.22;
        // Already in contact: step into the attack without crossing or circling the target.
        double gap=Math.min(away.length(),Math.max(1.9,clearance));
        Vec3 at=target.position().add(away.normalize().scale(gap));
        if(!world.hasChunkAt(BlockPos.containing(at)))return null;
        var from = at.add(0,1.1,0);
        var bottom = at.add(0,-1.6,0);
        var floor = ExcaliburItem.trace(p, from, bottom);
        if (ExcaliburLake.blessed(p)) {
            var wet = world.clip(new ClipContext(from, bottom, ClipContext.Block.COLLIDER, ClipContext.Fluid.WATER, p));
            var pos = wet.getBlockPos();
            if (wet.getType() == HitResult.Type.BLOCK && ExcaliburLake.openWater(world.getBlockState(pos))) {
                if (!Double.isFinite(ExcaliburLake.surface(world, pos, world.getBlockState(pos)))) return null;
                floor = wet;
            }
        }
        if(floor.getType()!=HitResult.Type.BLOCK || floor.isInside() || floor.getDirection()!=net.minecraft.core.Direction.UP)return null;
        Vec3 to=floor.getLocation(), delta=to.subtract(p.position());
        AABB body=p.getBoundingBox().deflate(.0001);
        AABB dest=body.move(delta);
        if(dest.intersects(target.getBoundingBox()) || dest.minY<world.getMinBuildHeight() || dest.maxY>world.getMaxBuildHeight()
                || !world.getWorldBorder().isWithinBounds(dest) || !world.noCollision(p,dest)
                || !world.getEntitiesOfClass(LivingEntity.class,dest,l->l!=p && l.isAlive() && !l.isSpectator()).isEmpty())return null;
        for(BlockPos b:BlockPos.betweenClosed(BlockPos.containing(dest.minX,dest.minY-.05,dest.minZ),
                BlockPos.containing(dest.maxX,dest.maxY,dest.maxZ))) {
            var block=world.getBlockState(b);
            if(block.is(Blocks.MAGMA_BLOCK) || block.is(Blocks.FIRE) || block.is(Blocks.SOUL_FIRE)
                    || block.is(Blocks.CACTUS) || block.is(Blocks.POWDER_SNOW) || block.is(Blocks.CAMPFIRE)
                    || block.is(Blocks.SOUL_CAMPFIRE) || block.getFluidState().is(FluidTags.LAVA))return null;
        }
        // Check the full body path. Slabs and one-block steps are allowed, panes and walls are not.
        int steps=Math.max(1,(int)Math.ceil(delta.length()*4));
        for(int i=1;i<=steps;i++) {
            AABB box=body.move(delta.scale((double)i/steps));
            if(!world.hasChunksAt(BlockPos.containing(box.minX,box.minY,box.minZ),BlockPos.containing(box.maxX,box.maxY,box.maxZ))
                    || world.getBlockCollisions(p,new AABB(box.minX,box.minY+Math.min(1.01,box.getYsize()*.58),box.minZ,
                    box.maxX,box.maxY,box.maxZ)).iterator().hasNext())return null;
        }
        return to;
    }

    // A successful blink grants one instant full right-click. Ordinary attacks never consume it.
    static void release(ServerPlayer p, ItemStack blade,int held,boolean primed) {
        if(!active(p) || !holds(p,blade) || p.isPassenger() || p.isSleeping()
                || ExcaliburCombat.remaining(p,ExcaliburCombat.Skill.WIND)>0)return;
        var c=ACTIVE.get(p.getUUID());
        boolean instant=primed && c.pursuitEnd>0;
        var tier=instant?ExcaliburWave.Tier.FULL:ExcaliburWave.tier(held);
        if(tier==null)return;
        if(instant) {
            var used=new Charge(p,blade,c.hand,c.start,c.end,0);
            ACTIVE.put(p.getUUID(),used);
            sync(used,false);
        }
        ExcaliburCombat.cooldown(p,ExcaliburCombat.Skill.WIND);
        ExcaliburCombat.beginWave(p);
        p.swing(c.hand,true);
        p.resetAttackStrengthTicker();
        ExcaliburWave.launch(p,c.hand,tier,held);
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if(event.phase!=TickEvent.Phase.END || ACTIVE.isEmpty())return;
        for(var c:List.copyOf(ACTIVE.values()))if(!c.valid())cancel(c.owner);
    }
    @SubscribeEvent public static void tracking(PlayerEvent.StartTracking event) {
        if(event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof ServerPlayer owner) {
            var c=ACTIVE.get(owner.getUUID());
            if(c!=null && c.owner==owner && c.valid())SevenNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->viewer),c.packet(false));
        }
    }
    @SubscribeEvent public static void stop(PlayerEvent.StopTracking event) {
        if(event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof ServerPlayer owner) {
            var c=ACTIVE.get(owner.getUUID());
            if(c!=null && c.owner==owner)SevenNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->viewer),c.packet(true));
        }
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if(e.getEntity() instanceof ServerPlayer p)cancel(p);
    }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent e) {
        if(e.getEntity() instanceof ServerPlayer p)cancel(p);
    }
    @SubscribeEvent public static void shutdown(ServerStoppedEvent e) { ACTIVE.clear(); }
}

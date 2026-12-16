package dev.starcrown;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;

/** The bearer owns the action clocks. Changing hands, dropping the sword or using a second copy cannot reset them. */
@Mod.EventBusSubscriber(modid = StarcrownDoll.ID)
public final class ExcaliburCombat {
    public enum Skill { WIND, BURST, LIGHT }
    private static final String WIND = "starcrowndoll_wind_ready";
    private static final String BURST = "starcrowndoll_mana_ready";
    private static final String LIGHT = "starcrowndoll_light_ready";
    private static final String SLASH = "starcrowndoll_arc_ready";
    private static final String FOLLOW = "starcrowndoll_mana_follow";
    private static final String AVALON = "starcrowndoll_avalon_counter";
    private static final String BONUS_TICK = "starcrowndoll_mana_hit_tick";
    private static final String BONUS_TARGET = "starcrowndoll_mana_hit_target";
    static final int WIND_CD = 60, BURST_CD = 80, LIGHT_CD = ExcaliburSurge.LIFE + ExcaliburEffects.IMPACT_DELAY_TICKS, FOLLOW_TICKS = 60;
    private ExcaliburCombat() {}

    static long now(ServerPlayer player) { return player.serverLevel().getServer().overworld().getGameTime(); }
    private static String key(Skill skill) {
        return switch (skill) { case WIND -> WIND; case BURST -> BURST; case LIGHT -> LIGHT; };
    }
    private static int left(ServerPlayer player, String key) {
        return (int)Math.max(0, Math.min(1200, player.getPersistentData().getLong(key) - now(player)));
    }
    public static int remaining(ServerPlayer player, Skill skill) { return left(player, key(skill)); }
    public static boolean counterReady(ServerPlayer player) { return player.getPersistentData().getBoolean(AVALON); }
    public static boolean empowered(ServerPlayer player) { return left(player,FOLLOW)>0; }
    static void cooldown(ServerPlayer player, Skill skill) {
        int ticks = switch(skill) {case WIND -> WIND_CD; case BURST -> BURST_CD; case LIGHT -> LIGHT_CD;};
        player.getPersistentData().putLong(key(skill), now(player) + ticks);
        sync(player);
    }
    static void notice(ServerPlayer p, String key, Object... args) {
        p.displayClientMessage(Component.translatable("message.starcrowndoll.excalibur."+key, args),true);
    }
    static void cooling(ServerPlayer p, Skill skill) {
        notice(p,"cooldown", Component.translatable("skill.starcrowndoll.excalibur."+skill.name().toLowerCase(java.util.Locale.ROOT)),
                (remaining(p,skill)+19)/20);
    }

    static void sanctuaryStart(ServerPlayer player) {
        ExcaliburSurge.cancel(player);
        player.getPersistentData().remove(AVALON);
        player.getPersistentData().remove(FOLLOW);
        sync(player);
    }

    static void sanctuaryEnd(ServerPlayer player) {
        var data = player.getPersistentData();
        data.remove(WIND);
        data.putBoolean(AVALON,true);
        int hands = 0;
        for (int i=0;i<player.getInventory().getContainerSize();i++) {
            var sword = player.getInventory().getItem(i);
            if (!(sword.getItem() instanceof ExcaliburItem)) continue;
            if (!ExcaliburItem.isConcealed(sword)) {
                if (player.getMainHandItem() == sword) hands |= 1;
                if (player.getOffhandItem() == sword) hands |= 2;
            }
            ExcaliburItem.conceal(sword);
        }
        if (player.isHolding(StarcrownDoll.EXCALIBUR.get())) ExcaliburEffects.reseal(player, hands, true);
        notice(player,"counter");
        sync(player);
    }
    static void spendCounter(ServerPlayer player) { player.getPersistentData().remove(AVALON); }

    static boolean guarding(ServerPlayer p) {
        return p.isAlive() && !p.isSpectator() && !AvalonItem.isSheltered(p) && p.isUsingItem()
                && ExcaliburItem.guarding(p.getUseItem()) && ExcaliburChant.activeHand(p)==null;
    }
    static boolean perfect(ServerPlayer p) {
        if (!guarding(p) || p.getTicksUsingItem() >= 5) return false;
        if (!ExcaliburItem.primeParry(p.getUseItem()))return true;
        ExcaliburPower.gain(p,20);
        ExcaliburEffects.parry(p);
        notice(p,"perfect");
        return true;
    }
    private static boolean frontal(ServerPlayer p, DamageSource source) {
        if (!guarding(p) || source.is(DamageTypeTags.BYPASSES_SHIELD)
                || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.getEntity()==p) return false;
        Vec3 origin=source.getSourcePosition();
        if(origin==null)return false;
        Vec3 towards = origin.subtract(p.position());
        if (source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.Projectile shot) {
            towards=shot.getDeltaMovement().reverse();
        } else if (source.getDirectEntity() instanceof LivingEntity other) {
            towards = other.getEyePosition().subtract(p.getEyePosition());
        } else if (source.getDirectEntity()==null) return false;
        return towards.normalize().dot(p.getLookAngle()) >= .5;
    }

    @SubscribeEvent(priority=EventPriority.LOW)
    public static void block(LivingAttackEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && e.getAmount()>0 && frontal(p,e.getSource()) && perfect(p)) e.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.LOW)
    public static void hit(LivingHurtEvent e) {
        if (e.getSource().getDirectEntity() instanceof ServerPlayer p && e.getSource().getEntity()==p) {
            var data=p.getPersistentData();
            if (data.contains(BONUS_TICK) && data.getLong(BONUS_TICK)==now(p)
                    && data.getInt(BONUS_TARGET)==e.getEntity().getId()) {
                data.remove(BONUS_TICK);
                data.remove(BONUS_TARGET);
                e.setAmount(e.getAmount()+6);
            }
        }
        if (e.getEntity() instanceof ServerPlayer p && e.getAmount()>0 && frontal(p,e.getSource())) {
            e.setAmount(e.getAmount()*.4f);
            ExcaliburPower.gain(p,5);
        }
    }

    static void beginBlink(ServerPlayer p) {
        var data=p.getPersistentData();
        data.remove(FOLLOW);
        data.remove(SLASH);
        data.remove(WIND);
        cooldown(p,Skill.BURST);
    }
    static void beginWave(ServerPlayer p) {
        p.getPersistentData().putLong(SLASH,now(p)+12);
    }

    /** Sweep the entire standing box. A thin pane or low ceiling must stop an air dash too. */
    static boolean dash(ServerPlayer p) {
        if (p.isPassenger() || p.isSleeping() || p.isFallFlying()) return false;
        var level=p.serverLevel();
        Vec3 from=p.position(), dir=p.getLookAngle().normalize();
        // A slight downward aim while running is a level dash, not a collision with the floor.
        if(p.onGround() && dir.y<0 && dir.y>-.68) dir=new Vec3(dir.x,0,dir.z).normalize();
        AABB box=p.getBoundingBox().deflate(1e-5);
        Vec3 offset=Vec3.ZERO;
        for(int i=1;i<=56;i++) {
            Vec3 next=dir.scale(i*.125);
            AABB moved=box.move(next);
            if (!level.getWorldBorder().isWithinBounds(moved) || moved.minY<level.getMinBuildHeight()
                    || moved.maxY>level.getMaxBuildHeight() || !level.hasChunksAt(BlockPos.containing(moved.minX,moved.minY,moved.minZ),
                    BlockPos.containing(moved.maxX,moved.maxY,moved.maxZ)) || !level.noCollision(p,box.move(offset).minmax(moved))) break;
            offset=next;
        }
        if(offset.lengthSqr()<.25 || !ExcaliburPower.spend(p,ExcaliburPower.DASH_COST)) return false;
        Vec3 to=from.add(offset);
        p.connection.teleport(to.x,to.y,to.z,p.getYRot(),p.getXRot());
        p.setDeltaMovement(Vec3.ZERO);
        p.hurtMarked=true;
        p.fallDistance=0;
        p.setSprinting(false);
        var data=p.getPersistentData();
        data.remove(SLASH);
        data.putLong(FOLLOW,now(p)+FOLLOW_TICKS);
        cooldown(p,Skill.BURST);
        ExcaliburEffects.dash(p,from,to);
        notice(p,"burst");
        return true;
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void attack(AttackEntityEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !(p.getMainHandItem().getItem() instanceof ExcaliburItem)) return;
        if (ExcaliburChant.activeHand(p)!=null || p.isUsingItem() && ExcaliburItem.invoking(p.getUseItem())) {
            e.setCanceled(true);
            return;
        }
        if (!(e.getTarget() instanceof LivingEntity target) || !ExcaliburItem.canStrike(p,target)) return;
        if (!p.hasLineOfSight(target) || !p.canReach(target,0) || target==p) return;
        slash(p,target);
    }

    // The physical target receives vanilla melee damage exactly once. Others can be caught by the arc.
    static void slash(ServerPlayer p, LivingEntity direct) {
        ItemStack stack=p.getMainHandItem();
        if (!(stack.getItem() instanceof ExcaliburItem) || p.isSpectator() || !p.isAlive()
                || p.isUsingItem() || AvalonItem.isSheltered(p) || ExcaliburChant.activeHand(p)!=null || left(p,SLASH)>0) return;
        boolean surge=ExcaliburSurge.active(p) && ExcaliburSurge.holds(p,stack);
        boolean golden=!ExcaliburItem.isConcealed(stack), strong=empowered(p);
        boolean wave=strong || surge;
        ExcaliburPower.combat(p);
        var data=p.getPersistentData();
        data.putLong(SLASH,now(p)+12);
        if(strong) {
            data.remove(FOLLOW);
            if(direct!=null) {
                data.putLong(BONUS_TICK,now(p));
                data.putInt(BONUS_TARGET,direct.getId());
            }
            sync(p);
        }
        Vec3 start=p.getEyePosition(), dir=p.getLookAngle();
        double reach=(golden?8:4.5)+(wave?2:0);
        Vec3 end=ExcaliburItem.trace(p,start,start.add(dir.scale(reach))).getLocation();
        double width=(golden?1.45:1.04)+(wave?.4:0);
        boolean connected=false;
        for(var victim:p.level().getEntitiesOfClass(LivingEntity.class,new AABB(start,end).inflate(width))){
            if(victim==direct || !ExcaliburItem.canStrike(p,victim)
                    || !ExcaliburItem.withinBeam(p,victim.getBoundingBox(),start,dir,start.distanceTo(end),width))continue;
            connected |= victim.hurt(p.damageSources().playerAttack(p),(golden?8f:4f)+(wave?6f:0f));
        }
        ExcaliburPower.melee(p,direct,strong,golden,connected);
        ExcaliburEffects.slash(p,start,end,golden,wave);
    }

    record Timers(int wind, int burst, int light, int follow, boolean counter, int mana) {
        static void write(Timers t, FriendlyByteBuf b) {
            b.writeVarInt(t.wind).writeVarInt(t.burst).writeVarInt(t.light).writeVarInt(t.follow).writeBoolean(t.counter).writeByte(t.mana);
        }
        static Timers read(FriendlyByteBuf b) {
            return new Timers(b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readUnsignedByte());
        }
    }

    static void sync(ServerPlayer p) {
        if (p.connection==null) return;
        SevenNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),
                new Timers(left(p,WIND),left(p,BURST),left(p,LIGHT),left(p,FOLLOW),counterReady(p),ExcaliburPower.mana(p)));
    }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if(event.getEntity() instanceof ServerPlayer p)sync(p);
    }
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if(event.getEntity() instanceof ServerPlayer p)sync(p);
    }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if(event.getEntity() instanceof ServerPlayer p)sync(p);
    }
    // Use a hand-bound, server-validated request so cancel also works when aiming at a container.
    record Cancel(InteractionHand hand) {}
    record EmptySwing() {}
    static void register() {
        SevenNetwork.CHANNEL.registerMessage(17,Cancel.class,(m,b)->b.writeEnum(m.hand),
                b->new Cancel(b.readEnum(InteractionHand.class)),(msg,supplier)->{
            var ctx=supplier.get();
            ctx.enqueueWork(()->{
                var p=ctx.getSender();
                if(p!=null && ExcaliburChant.activeHand(p)==msg.hand) {
                    ExcaliburChant.cancel(p);
                    notice(p,"cancel");
                }
            });
            ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        SevenNetwork.CHANNEL.registerMessage(15,EmptySwing.class,(e,b)->{},b->new EmptySwing(),(e,supplier)->{
            var ctx=supplier.get();
            ctx.enqueueWork(()->{
                var p=ctx.getSender();
                if(p!=null)slash(p,null);
            });
            ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        SevenNetwork.CHANNEL.registerMessage(16,Timers.class,Timers::write,Timers::read,(s,supplier)->{
            var ctx=supplier.get();
            ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->ExcaliburCombatClient.receive(s)));
            ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
}

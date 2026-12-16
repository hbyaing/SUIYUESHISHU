package dev.starcrown;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.lwjgl.glfw.GLFW;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;

/** The accepted cast belongs to this bearer, hand and physical stack until the last syllable. */
@Mod.EventBusSubscriber(modid = StarcrownDoll.ID)
public final class ExcaliburChant {
    public static final int PREPARE_TICKS = 10;
    public static final int LAST_LINE_TICK = 103;
    // The selection has 282853 samples. The added 83867 samples separate the spoken lines by 2 seconds.
    public static final double NAME_START_TICK = (282853.0 + 83867) * 20 / 48000;
    // The last syllable ends at about 11.55 s. Release on the next server tick.
    public static final int DURATION = 232;
    static final double HIT_PHASE = .628505;
    private static final double SKILL_TICKS = (DURATION - NAME_START_TICK) / HIT_PHASE;
    static final int AFTER_HIT_TICKS = (int)Math.ceil((1 - HIT_PHASE) * SKILL_TICKS);

    /** Skill03 progress anchored to the beginning of the call and the authoritative release tick. */
    public static double skill03Phase(double chantTicks) {
        return (chantTicks - NAME_START_TICK) / SKILL_TICKS;
    }
    private static final UUID WALK_ID=UUID.fromString("592ae333-ba73-4a2f-9592-a741cc180aee");
    private static final Map<UUID, Cast> ACTIVE = new HashMap<>();

    private record Cast(ServerPlayer player, ItemStack sword, Sync sync) {}

    private record Sync(UUID owner, ResourceLocation dimension, InteractionHand hand, long start, boolean active, boolean completed) {
        Sync stopped(boolean success) { return new Sync(owner, dimension, hand, start, false, success); }

        void encode(FriendlyByteBuf buf) {
            buf.writeUUID(owner);
            buf.writeResourceLocation(dimension);
            buf.writeEnum(hand);
            buf.writeLong(start);
            buf.writeBoolean(active);
            buf.writeBoolean(completed);
        }

        static Sync decode(FriendlyByteBuf buf) {
            return new Sync(buf.readUUID(), buf.readResourceLocation(), buf.readEnum(InteractionHand.class),
                    buf.readLong(), buf.readBoolean(), buf.readBoolean());
        }
    }

    public static void registerNetwork() {
        SevenNetwork.CHANNEL.registerMessage(13, Sync.class, Sync::encode, Sync::decode, (state, supplier) -> {
            var ctx = supplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> Client.receive(state)));
            ctx.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    @Nullable
    private static Sync state(Player player) {
        if (player.level().isClientSide) return Client.state(player);
        Cast cast = ACTIVE.get(player.getUUID());
        return cast != null && cast.player == player ? cast.sync : null;
    }

    @Nullable
    public static InteractionHand activeHand(Player player) {
        Sync state = state(player);
        return state == null ? null : state.hand;
    }

    public static int elapsed(Player player) {
        Sync state = state(player);
        return state == null ? -1 : (int)Math.max(0, Math.min(DURATION, player.level().getGameTime() - state.start));
    }

    static void begin(ServerPlayer player, ItemStack sword, InteractionHand hand) {
        if (!player.isAlive() || player.isSpectator() || AvalonItem.isSheltered(player)
                || !ExcaliburPower.full(player) || player.getItemInHand(hand) != sword || ExcaliburCombat.remaining(player,ExcaliburCombat.Skill.LIGHT)>0 || !ExcaliburItem.invoking(sword)) return;
        var sync = new Sync(player.getUUID(), player.level().dimension().location(), hand, player.level().getGameTime(), true, false);
        if (ACTIVE.putIfAbsent(player.getUUID(), new Cast(player, sword, sync)) != null) return;
        var movement=player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        if (movement!=null && movement.getModifier(WALK_ID)==null)
            movement.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(WALK_ID,"True name focus",-.48,
                    net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.MULTIPLY_TOTAL));
        player.setSprinting(false);
        send(player, sync);
        player.displayClientMessage(Component.translatable("message.starcrowndoll.excalibur.chant"), true);
    }

    static void cancel(ServerPlayer player) {
        Cast cast = ACTIVE.get(player.getUUID());
        if (cast != null && cast.player == player) end(cast, false);
    }

    private static void end(Cast cast, boolean completed) {
        ACTIVE.remove(cast.player.getUUID(), cast);
        var movement=cast.player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        if(movement!=null) movement.removeModifier(WALK_ID);
        ExcaliburItem.finishRitual(cast.player,cast.sword,completed);
        if (cast.player.getUseItem()==cast.sword) cast.player.stopUsingItem();
        send(cast.player, cast.sync.stopped(completed));
    }

    private static void send(ServerPlayer owner, Sync sync) {
        SevenNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> owner), sync);
    }

    @SubscribeEvent
    public static void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        for (Cast cast : List.copyOf(ACTIVE.values())) {
            var player = cast.player;
            if (ACTIVE.get(player.getUUID()) != cast) continue;
            if (player.isRemoved() || !player.isAlive() || player.isSpectator() || AvalonItem.isSheltered(player)
                    || !player.level().dimension().location().equals(cast.sync.dimension)
                    || player.getItemInHand(cast.sync.hand) != cast.sword || !ExcaliburItem.invoking(cast.sword)
                    || player.isUsingItem() && player.getUsedItemHand() != cast.sync.hand
                    || !ExcaliburPower.full(player) || ExcaliburCombat.remaining(player,ExcaliburCombat.Skill.LIGHT)>0) {
                end(cast, false);
            } else if (player.level().getGameTime() - cast.sync.start >= DURATION) {
                var path = ExcaliburGroundPath.trace(player);
                end(cast, path != null);
                if (path != null) ExcaliburItem.releaseLight(player, path);
                else ExcaliburCombat.notice(player, "no_ground");
            }
        }
    }

    @SubscribeEvent
    public static void tracking(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer viewer) || !(event.getTarget() instanceof ServerPlayer owner)) return;
        Cast cast = ACTIVE.get(owner.getUUID());
        if (cast != null) SevenNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> viewer), cast.sync);
    }

    @SubscribeEvent
    public static void stopTracking(PlayerEvent.StopTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer viewer) || !(event.getTarget() instanceof ServerPlayer owner)) return;
        Cast cast = ACTIVE.get(owner.getUUID());
        if (cast != null) SevenNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> viewer), cast.sync.stopped(false));
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) cancel(player);
    }

    @SubscribeEvent
    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) cancel(player);
    }

    @SubscribeEvent
    public static void shutdown(ServerStoppedEvent event) { ACTIVE.clear(); }

    @Mod.EventBusSubscriber(modid = StarcrownDoll.ID, value = Dist.CLIENT)
    public static final class Client {
        private static final Map<UUID, Sync> VIEW = new HashMap<>();
        private static final Map<UUID, Long> CONTACT = new HashMap<>();
        private static final Map<UUID, FollowThrough> FINISHING = new HashMap<>();
        static final int RECOVERY_TICKS = 18;
        record SwordStroke(InteractionHand hand, float tick) {}

        // The server replaces the ritual tag with the visible-blade timer after firing.
        // A regular slot sync therefore replaces the ItemStack object even on a local world.
        private record FollowThrough(Player bearer, InteractionHand hand, int slot, long hit, float offset) {
            boolean showing(Player player) {
                if (player != bearer || !player.isAlive() || player.isRemoved() || player.isSpectator()
                        || ExcaliburVisuals.beamClock() - hit >= RECOVERY_TICKS
                        || (hand == InteractionHand.MAIN_HAND && player.getInventory().selected != slot)) return false;
                var held = player.getItemInHand(hand);
                return held.getItem() instanceof ExcaliburItem && !ExcaliburItem.isConcealed(held)
                        && !player.swinging && (!player.isUsingItem() || ExcaliburItem.invoking(player.getUseItem()));
            }

            float tick(float partial) {
                float age = ExcaliburVisuals.beamClock() - hit + partial;
                // Keep the last displayed blade phase through the packet boundary. Ease out
                // small client/server offsets before the sword settles back at the hip.
                return DURATION + age + offset * (1F - ExcaliburSwordStroke.ease(age, 0F, 9F));
            }
        }
        private static InteractionHand waitForKeyUp;

        static boolean hasActiveCasts() { return !VIEW.isEmpty(); }

        // The client clock can lead the server by a few ticks. Keep only the contact
        // glint until the actual release arrives. Never predict a beam or extend use.
        static boolean awaitingRelease(Player player) {
            var sync = VIEW.get(player.getUUID());
            if (sync == null || !sync.dimension.equals(player.level().dimension().location())) return false;
            long age = player.level().getGameTime() - sync.start;
            var held = player.getItemInHand(sync.hand);
            return age > DURATION && age <= DURATION + 8 && player.isAlive()
                    && held.getItem() instanceof ExcaliburItem && !ExcaliburItem.isConcealed(held);
        }

        static void receive(Sync sync) {
            var mc = net.minecraft.client.Minecraft.getInstance();
            var level = mc.level;
            if (level == null || !level.dimension().location().equals(sync.dimension)) return;
            Sync current = VIEW.get(sync.owner);
            if (current != null && current.start > sync.start) return;
            if (sync.active) {
                if (sync.equals(current) || level.getGameTime() - sync.start > DURATION) return;
                CONTACT.remove(sync.owner);
                FINISHING.remove(sync.owner);
                VIEW.put(sync.owner, sync);
            } else {
                if (current == null || current.start != sync.start) return;
                VIEW.remove(sync.owner);
                Long contact = CONTACT.remove(sync.owner);
                var bearer = level.getPlayerByUUID(sync.owner);
                if (sync.completed && bearer != null && bearer.getItemInHand(sync.hand).getItem() instanceof ExcaliburItem) {
                    long now = ExcaliburVisuals.beamClock();
                    float offset = contact == null ? 0F : Math.max(-4L, Math.min(4L, now - contact));
                    FINISHING.put(sync.owner, new FollowThrough(bearer, sync.hand, bearer.getInventory().selected, now, offset));
                }
                if (mc.player != null && sync.owner.equals(mc.player.getUUID())
                        && mc.options.keyUse.isDown() && mc.player.getItemInHand(sync.hand).getItem() instanceof ExcaliburItem) {
                    waitForKeyUp = sync.hand;
                    if (mc.player.isUsingItem() && mc.player.getUsedItemHand() == sync.hand) mc.player.stopUsingItem();
                }
            }
            if (mc.player != null && sync.owner.equals(mc.player.getUUID())) {
                ExcaliburReleaseCamera.chant(mc.player, sync.hand, sync.start, sync.active, sync.completed);
            }
            ExcaliburChantAudio.sync(sync.owner, sync.dimension, sync.start, sync.active, sync.completed);
        }

        private static Sync state(Player player) {
            Sync sync = VIEW.get(player.getUUID());
            if (sync == null || !sync.dimension.equals(player.level().dimension().location())) return null;
            return player.level().getGameTime() - sync.start <= DURATION ? sync : null;
        }

        @Nullable
        static SwordStroke swordStroke(Player player, float partial) {
            var sync = VIEW.get(player.getUUID());
            if (sync != null && sync.dimension.equals(player.level().dimension().location()) && player.isAlive()) {
                var held = player.getItemInHand(sync.hand);
                if (!(held.getItem() instanceof ExcaliburItem) || ExcaliburItem.isConcealed(held)) return null;
                long elapsed = player.level().getGameTime() - sync.start;
                // A world-time correction must not replay or skip part of the cut. Anchor
                // only the last swing to the pause-aware clock that also drives the beam.
                Long contact = CONTACT.get(sync.owner);
                if (contact == null && elapsed >= ExcaliburSwordStroke.COIL_START) {
                    contact = ExcaliburVisuals.beamClock() + DURATION - elapsed;
                    CONTACT.put(sync.owner, contact);
                }
                if (contact != null) {
                    float age = DURATION + (ExcaliburVisuals.beamClock() - contact) + partial;
                    return new SwordStroke(sync.hand, Math.min(DURATION + 4F, age));
                }
                return elapsed >= LAST_LINE_TICK ? new SwordStroke(sync.hand, elapsed + partial) : null;
            }
            var tail = FINISHING.get(player.getUUID());
            return tail != null && tail.showing(player)
                    ? new SwordStroke(tail.hand, tail.tick(partial)) : null;
        }

        // A release and a new press can both occur between client ticks.
        static void blockUntilRelease(InteractionHand hand) { waitForKeyUp=hand; }

        private static void useKeyEdge(int action) {
            if (action == GLFW.GLFW_RELEASE || action == GLFW.GLFW_PRESS) waitForKeyUp = null;
        }

        @SubscribeEvent
        public static void mouse(InputEvent.MouseButton.Pre event) {
            if (waitForKeyUp != null && net.minecraft.client.Minecraft.getInstance().options.keyUse.matchesMouse(event.getButton())) {
                useKeyEdge(event.getAction());
            }
        }

        @SubscribeEvent
        public static void keyboard(InputEvent.Key event) {
            if (waitForKeyUp != null && net.minecraft.client.Minecraft.getInstance().options.keyUse.matches(event.getKey(), event.getScanCode())) {
                useKeyEdge(event.getAction());
            }
        }

        @SubscribeEvent
        public static void input(InputEvent.InteractionKeyMappingTriggered event) {
            if(!event.isUseItem())return;
            var player=net.minecraft.client.Minecraft.getInstance().player;
            if(waitForKeyUp==null && player!=null && !player.isUsingItem() && activeHand(player)!=null){
                waitForKeyUp=activeHand(player);
                SevenNetwork.CHANNEL.sendToServer(new ExcaliburCombat.Cancel(waitForKeyUp));
            }
            if (waitForKeyUp != null) {
                event.setSwingHand(false);
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.START) return;
            var mc = net.minecraft.client.Minecraft.getInstance();
            FINISHING.values().removeIf(tail -> mc.level != tail.bearer.level() || !tail.showing(tail.bearer));
            if (waitForKeyUp == null) return;
            if (mc.player == null || !mc.options.keyUse.isDown()
                    || !(mc.player.getItemInHand(waitForKeyUp).getItem() instanceof ExcaliburItem)) waitForKeyUp = null;
        }

        @SubscribeEvent
        public static void unload(LevelEvent.Unload event) {
            if (event.getLevel().isClientSide()) {
                VIEW.clear();
                CONTACT.clear();
                FINISHING.clear();
                waitForKeyUp = null;
            }
        }
    }
}

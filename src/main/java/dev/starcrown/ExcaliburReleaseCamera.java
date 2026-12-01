package dev.starcrown;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Temporary vanilla rear view for the local cast. The player's own perspective setting stays underneath. */
@Mod.EventBusSubscriber(modid = StarcrownDoll.ID, value = Dist.CLIENT)
public final class ExcaliburReleaseCamera {
    private static Shot shot;

    private static final class Shot {
        final LocalPlayer owner;
        final InteractionHand hand;
        final long start;
        long release = -1;
        Vec3 beamEnd;

        Shot(LocalPlayer owner, InteractionHand hand, long start) {
            this.owner = owner;
            this.hand = hand;
            this.start = start;
        }
    }

    static void chant(LocalPlayer owner, InteractionHand hand, long start, boolean active, boolean completed) {
        if (active) {
            var mc = Minecraft.getInstance();
            if (mc.getCameraEntity() != owner || !VfxClientConfig.EXCALIBUR_RELEASE_CAMERA.get()) return;
            var camera = mc.gameRenderer.getMainCamera();
            if (mc.options.getCameraType().isFirstPerson() && camera.isInitialized()
                    && (camera.isDetached() || camera.getPosition().distanceToSqr(owner.getEyePosition(mc.getFrameTime())) > 6.25)) return;
            shot = new Shot(owner, hand, start);
            mc.levelRenderer.needsUpdate();
        } else if (shot != null && shot.owner == owner && shot.start == start) {
            if (completed) shot.release = owner.level().getGameTime();
            else clear();
        }
    }

    static void beam(ExcaliburEffects.Effect cue) {
        if (cue.kind() == ExcaliburEffects.Kind.BEAM && shot != null && cue.owner() == shot.owner.getId()) {
            shot.release = shot.owner.level().getGameTime();
            shot.beamEnd = cue.end();
        }
    }

    /** Queried by Options.getCameraType, so terrain collision, player rendering and input all use vanilla rear view. */
    public static boolean rearView() {
        if (shot == null) return false;
        var mc = Minecraft.getInstance();
        var owner = shot.owner;
        if (mc.player == owner && mc.level == owner.level() && mc.getCameraEntity() == owner
                && owner.isAlive() && !owner.isRemoved() && !owner.isSleeping() && !owner.isSpectator()
                && VfxClientConfig.EXCALIBUR_RELEASE_CAMERA.get()) {
            long now = owner.level().getGameTime();
            if (shot.release >= 0) {
                if (now - shot.release < ExcaliburVisuals.RELEASE_VISUAL_TICKS) return true;
            } else {
                var stack = owner.getItemInHand(shot.hand);
                if (stack.getItem() instanceof ExcaliburItem && !ExcaliburItem.isConcealed(stack)
                        && now - shot.start <= ExcaliburChant.DURATION + 40) return true;
            }
        }
        clear();
        return false;
    }

    /** F5 or an external camera controller owns any explicit perspective change. */
    public static void clear() {
        if (shot == null) return;
        shot = null;
        var mc = Minecraft.getInstance();
        if (mc.level != null) mc.levelRenderer.needsUpdate();
    }

    static boolean controlsSound(Player owner) {
        return shot != null && shot.owner == owner && rearView();
    }

    static Vec3 soundPosition(Player owner, Vec3 origin, boolean impact) {
        if (!controlsSound(owner)) return origin;
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        if (!camera.isInitialized() || !camera.isDetached() || camera.getEntity() != owner) return origin;
        Vec3 eye = camera.getPosition();
        if (impact) {
            Vec3 delta = (shot.beamEnd == null ? origin : shot.beamEnd).subtract(eye);
            double distance = delta.length();
            // Preserve the real bearing and the first six blocks of depth. Long shots retain an audible tail.
            double beyond = Math.max(0, distance - 6);
            double audible = Math.min(6, distance) + beyond / (1 + beyond / 12);
            return eye.add(delta.normalize().scale(audible));
        }
        // A short forward offset keeps mono cues centered between the mixer's 20 Hz source updates.
        var ahead = camera.getLookVector();
        return eye.add(ahead.x() * 2, ahead.y() * 2, ahead.z() * 2);
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END && shot != null) rearView();
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (shot != null && event.getLevel() == shot.owner.level()) clear();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(); }
}

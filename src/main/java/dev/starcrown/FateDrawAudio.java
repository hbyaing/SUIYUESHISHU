package dev.starcrown;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Sound cues use the same server start tick as the key retrieval animation. */
@Mod.EventBusSubscriber(modid = StarcrownDoll.ID, value = Dist.CLIENT)
public final class FateDrawAudio {
    private record Cue(int tick, Supplier<SoundEvent> event) {}
    private static final List<Cue> CUES = List.of(
            new Cue(0, StarcrownDoll.EA_DRAW_OPEN),
            new Cue(114, StarcrownDoll.EA_DRAW_VOID),
            new Cue(132, StarcrownDoll.EA_DRAW_FLASH),
            new Cue(141, StarcrownDoll.EA_DRAW_BREAK));
    private static final Map<UUID, Playback> PLAYING = new HashMap<>();
    private static ClientLevel lastLevel;

    private static final class Playback {
        final long start;
        final List<HandSound> sounds = new ArrayList<>(CUES.size());
        int next;

        Playback(long start) {
            this.start = start;
        }

        void stop(Minecraft mc) {
            for (HandSound sound : sounds) sound.cancel(mc);
            sounds.clear();
        }
    }

    private static final class HandSound extends EaVoice {
        HandSound(Player owner, SoundEvent event) {
            super(owner,event,1f,24,RandomSource.create());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (lastLevel != mc.level) clear(mc);
        if (mc.level == null || mc.isPaused()) return;
        PLAYING.entrySet().removeIf(entry -> {
            FateNetwork.State cast = FateClient.CASTS.get(entry.getKey());
            Playback playback = entry.getValue();
            if (cast != null && cast.start() == playback.start) return false;
            playback.stop(mc);
            // Keep the cue cursor if a spectator crosses the tracking boundary twice during one draw.
            return cast != null || mc.level.getGameTime() - playback.start > FateItems.DURATION + 2;
        });
        for (FateNetwork.State cast : FateClient.CASTS.values()) {
            if (!(mc.level.getEntity(cast.entity()) instanceof Player owner) || !owner.getUUID().equals(cast.owner())) continue;
            Playback playback = PLAYING.computeIfAbsent(cast.owner(), id -> new Playback(cast.start()));
            long age = mc.level.getGameTime() - cast.start();
            while (playback.next < CUES.size() && CUES.get(playback.next).tick() <= age) {
                Cue cue = CUES.get(playback.next++);
                // A viewer entering tracking range midway hears the upcoming cues on time.
                // The owner's own draw can briefly stall during the very first geometry upload.
                int tolerance=owner==mc.player ? (cue.tick()==0 ? 12 : 7) : 4;
                if (age - cue.tick() > tolerance) continue;
                HandSound sound = new HandSound(owner, cue.event().get());
                playback.sounds.add(sound);
                mc.getSoundManager().play(sound);
            }
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear(Minecraft.getInstance());
    }

    private static void clear(Minecraft mc) {
        PLAYING.values().forEach(playback -> playback.stop(mc));
        PLAYING.clear();
        lastLevel = mc.level;
    }
}

package dev.starcrown;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;

/** A single one-shot sound source. Its playback cursor is preserved as the camera rises and returns. */
final class ExcaliburCameraSound extends AbstractTickableSoundInstance {
    private final LocalPlayer owner;
    private final Vec3 origin;
    private final boolean impact;

    private ExcaliburCameraSound(LocalPlayer owner, SoundEvent sound, SoundSource category, float volume,
                                 float pitch, long seed, Vec3 origin, boolean impact) {
        super(sound, category, RandomSource.create(seed));
        this.owner = owner;
        this.origin = origin;
        this.impact = impact;
        this.volume = volume;
        this.pitch = pitch;
        updatePosition();
    }

    static void receive(ExcaliburCameraSoundNetwork.Owned cue) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !cue.owner().equals(mc.player.getUUID())
                || !cue.dimension().equals(mc.level.dimension().location())) return;
        var sound = cue.sound();
        boolean charge = sound.getSound().value() == ExcaliburEffects.Cue.CHARGE.sound.get();
        boolean controlled = ExcaliburReleaseCamera.controlsSound(mc.player);
        if (!controlled && !cue.inRange()) return;
        // The short charge begins ten ticks before the server accepts the chant. Its tail can join the rise.
        if (!controlled && !(charge && VfxClientConfig.EXCALIBUR_RELEASE_CAMERA.get())) {
            mc.level.playSeededSound(mc.player, sound.getX(), sound.getY(), sound.getZ(), sound.getSound(),
                    sound.getSource(), sound.getVolume(), sound.getPitch(), sound.getSeed());
            return;
        }
        var event = ForgeEventFactory.onPlaySoundAtPosition(mc.level, sound.getX(), sound.getY(), sound.getZ(),
                sound.getSound(), sound.getSource(), sound.getVolume(), sound.getPitch());
        if (event.isCanceled() || event.getSound() == null) return;
        Vec3 origin = new Vec3(sound.getX(), sound.getY(), sound.getZ());
        boolean impact = sound.getSound().value() == ExcaliburEffects.Cue.IMPACT.sound.get()
                || sound.getSound().value() == ExcaliburEffects.Cue.SOLID_IMPACT.sound.get();
        mc.getSoundManager().play(new ExcaliburCameraSound(mc.player, event.getSound().value(), event.getSource(),
                event.getNewVolume(), event.getNewPitch(), sound.getSeed(), origin, impact));
    }

    private void updatePosition() {
        Vec3 source = ExcaliburReleaseCamera.soundPosition(owner, origin, impact);
        x = source.x;
        y = source.y;
        z = source.z;
    }

    @Override public void tick() {
        var mc = Minecraft.getInstance();
        if (mc.player != owner || mc.level != owner.level() || !owner.isAlive()) stop();
        else updatePosition();
    }
}

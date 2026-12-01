package dev.starcrown;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Only the caster needs provenance. Other listeners receive the original positional sound packet. */
final class ExcaliburCameraSoundNetwork {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(StarcrownDoll.ID, "ex_camera_audio"), () -> "1",
            NetworkRegistry.acceptMissingOr("1"), NetworkRegistry.acceptMissingOr("1"));
    private static final RandomSource SOUND_RANDOM = RandomSource.createThreadSafe();

    record Owned(UUID owner, ResourceLocation dimension, boolean inRange, ClientboundSoundPacket sound) {
        void write(FriendlyByteBuf buf) {
            buf.writeUUID(owner);
            buf.writeResourceLocation(dimension);
            buf.writeBoolean(inRange);
            sound.write(buf);
        }

        static Owned read(FriendlyByteBuf buf) {
            return new Owned(buf.readUUID(), buf.readResourceLocation(), buf.readBoolean(), new ClientboundSoundPacket(buf));
        }
    }

    static void register() {
        CHANNEL.registerMessage(0, Owned.class, Owned::write, Owned::read, (cue, supplier) -> {
            var ctx = supplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ExcaliburCameraSound.receive(cue)));
            ctx.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    static boolean play(ServerPlayer caster, Vec3 pos, SoundEvent sound, float volume, float pitch) {
        if (caster.connection == null) return false;
        var connection = caster.connection.connection;
        if (!connection.isMemoryConnection() && !CHANNEL.isRemotePresent(connection)) return false;
        var level = caster.serverLevel();
        long seed = SOUND_RANDOM.nextLong();
        // Keep Forge's positional sound hook, seed, range and packet quantization identical for observers.
        var event = ForgeEventFactory.onPlaySoundAtPosition(level, pos.x, pos.y, pos.z,
                BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), SoundSource.PLAYERS, volume, pitch);
        if (event.isCanceled() || event.getSound() == null) return true;
        var packet = new ClientboundSoundPacket(event.getSound(), event.getSource(), pos.x, pos.y, pos.z,
                event.getNewVolume(), event.getNewPitch(), seed);
        double range = event.getSound().value().getRange(event.getNewVolume());
        var listeners = level.getServer().getPlayerList();
        if (event.getSound().value() != sound) {
            listeners.broadcast(null, pos.x, pos.y, pos.z, range, level.dimension(), packet);
            return true;
        }
        listeners.broadcast(caster, pos.x, pos.y, pos.z, range, level.dimension(), packet);
        var cue = new Owned(caster.getUUID(), level.dimension().location(), caster.distanceToSqr(pos) < range * range, packet);
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> caster), cue);
        return true;
    }
}

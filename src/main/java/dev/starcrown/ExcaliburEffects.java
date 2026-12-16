package dev.starcrown;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.RegistryObject;

import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.function.Supplier;

/** Authoritative audiovisual cues. Only server-supplied paths are sent to observers. */
final class ExcaliburEffects {
    public static final int IMPACT_DELAY_TICKS = 16;

    static final int IMPACT_SHAKE_RANGE = 88;
    enum Kind {
        VEIL(26), REVEAL(15), WIND(24), BEAM(ExcaliburChant.AFTER_HIT_TICKS), WIND_HIT(7), HIT(7), SANCTUARY(AvalonItem.DURATION), HEAL(20),
        DASH(11), AIR_CUT(7), GOLD_CUT(9), PARRY(9), BLINK(13), SUNWAVE(ExcaliburWave.DURATION);

        final int ticks;
        Kind(int ticks) { this.ticks = ticks; }
    }

    enum Cue {
        VEIL, REVEAL, WIND_CHARGE, WIND, SLASH, SANCTUARY, HEAL,
        SOLID_IMPACT(IMPACT_SHAKE_RANGE);

        final RegistryObject<SoundEvent> sound;
        Cue() { this(0); }

        Cue(int fixedRange) {
            String id = "excalibur_" + name().toLowerCase(java.util.Locale.ROOT);
            var key = ResourceLocation.fromNamespaceAndPath(StarcrownDoll.ID, id);
            sound = StarcrownDoll.SOUNDS.register(id, () -> fixedRange > 0
                    ? SoundEvent.createFixedRangeEvent(key, fixedRange) : SoundEvent.createVariableRangeEvent(key));
        }
    }

    // A cut is chosen once on the server, including for observers who joined
    // mid-combo. Positive angles lean the upper tip towards the main hand.
    enum Cut {
        RISE(-48), SWEEP(-90), BACK(48), DROP(0);
        final int degrees;
        Cut(int degrees) { this.degrees=degrees; }
        private static final Cut[] ORDER=values();
        private static final Map<ServerPlayer,Cut> NEXT=new WeakHashMap<>();
        static Cut take(ServerPlayer player) {
            Cut cut=NEXT.getOrDefault(player,RISE);
            NEXT.put(player,ORDER[(cut.ordinal()+1)%ORDER.length]);
            return cut;
        }
    }

    // Bits 2-3 encode a cut direction or a SUNWAVE tier. For SUNWAVE, the
    // low bits identify the hand and the high nibble stores time spent charging.
    record Effect(Kind kind, ResourceLocation dimension, int owner, Vec3 start, Vec3 end, Direction hitFace, int payload, ExcaliburGroundPath path) {
        int strength() { return kind==Kind.AIR_CUT || kind==Kind.GOLD_CUT ? payload & 3 : payload; }
        ExcaliburWave.Tier waveTier() {return ExcaliburWave.Tier.decode((payload>>>2)&3);}
        int waveHand() {return payload&3;}
        int wavePreparation() {return payload>>>4;}
        Cut cut() { return Cut.ORDER[(payload >>> 2) & 3]; }

        static void encode(Effect e, FriendlyByteBuf b) {
            b.writeEnum(e.kind);
            b.writeResourceLocation(e.dimension);
            b.writeVarInt(e.owner);
            b.writeByte(e.payload);
            writePoint(b, e.start);
            writePoint(b, e.end);
            if (e.kind == Kind.BEAM || e.kind == Kind.WIND) b.writeByte(e.hitFace == null ? -1 : e.hitFace.get3DDataValue());
        }

        static Effect decode(FriendlyByteBuf b) {
            var kind = b.readEnum(Kind.class);
            var dimension = b.readResourceLocation();
            int owner=b.readVarInt(),strength=b.readUnsignedByte();
            Vec3 start=readPoint(b),end=readPoint(b);
            var path = kind == Kind.BEAM ? new ExcaliburGroundPath(start, end) : null;
            int face=kind==Kind.BEAM || kind==Kind.WIND?b.readByte():-1;
            return new Effect(kind,dimension,owner,start,end,
                    face>=0 && face<6 ? Direction.from3DDataValue(face):null,strength,path);
        }

        private static void writePoint(FriendlyByteBuf b, Vec3 v) {
            b.writeDouble(v.x);
            b.writeDouble(v.y);
            b.writeDouble(v.z);
        }

        private static Vec3 readPoint(FriendlyByteBuf b) {
            return new Vec3(b.readDouble(), b.readDouble(), b.readDouble());
        }

        static void handle(Effect effect, Supplier<NetworkEvent.Context> supplier) {
            var c = supplier.get();
            c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ExcaliburVisuals.receive(effect)));
            c.setPacketHandled(true);
        }
    }

    static void register() {
        Cue.values(); // Register sound events while the mod's DeferredRegister is still open.
        SevenNetwork.CHANNEL.registerMessage(11, Effect.class, Effect::encode, Effect::decode,
                Effect::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    // The veil uses the existing strength byte as a hand mask. A sword that was
    // hidden before Avalon ended must never flash a second, fully revealed blade.
    static void reseal(ServerPlayer p, int hands, boolean sound) {
        Vec3 center = p.getEyePosition().add(p.getLookAngle().scale(.72)).add(0, -.19, 0);
        emit(p, Kind.VEIL, center, center, null, hands);
        if (sound) play(p, center, Cue.VEIL, .68f);
    }

    static void startCharge(ServerPlayer p, boolean wind) {
        if (wind) play(p, p.position(), Cue.WIND_CHARGE, .48f);
    }

    static Vec3 release(ServerPlayer p, int power, Vec3 start, Vec3 end, Direction hitFace) {
        Vec3 muzzle = start;
        double length = start.distanceTo(end);
        if (length >= 1) {
            muzzle = start.lerp(end, .68 / length);
            double yaw = Math.toRadians(p.getYRot());
            boolean right = (p.getMainArm() == HumanoidArm.RIGHT) == (p.getUsedItemHand() == InteractionHand.MAIN_HAND);
            Vec3 side = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw)).scale(right ? .32 : -.32);
            muzzle = muzzle.add(side).add(0, -.23, 0);
            if (p.level().clip(new ClipContext(start, muzzle, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) muzzle = start;
        }
        emit(p, Kind.WIND, muzzle, end, hitFace, power);
        play(p, start, Cue.WIND, .99f + .11f * power);
        return muzzle;
    }

    static void releaseLight(ServerPlayer p, ExcaliburGroundPath path) {
        emit(p, Kind.BEAM, path.start, path.end, Direction.UP, 0, path);
    }

    static void dash(ServerPlayer p,Vec3 from,Vec3 to) {
        emit(p,Kind.DASH,from,to);
        play(p,from,Cue.WIND,.72f);
    }
    static void blink(ServerPlayer p, Vec3 from, Vec3 to) {
        emit(p,Kind.BLINK,from,to);
        play(p,to,Cue.REVEAL,.58f);
    }
    static void sweep(ServerPlayer p, Vec3 origin, Vec3 axis, InteractionHand hand, ExcaliburWave.Tier tier,int held) {
        int mask=hand==InteractionHand.MAIN_HAND?1:2;
        int preparation=Math.min(15,Math.max(0,(held+1)/2));
        emit(p,Kind.SUNWAVE,origin,origin.add(axis.scale(tier.range)),null,mask|(tier.ordinal()<<2)|(preparation<<4));
    }
    static void windStage(ServerPlayer p,int tier) {
        p.serverLevel().playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_HIT,
                SoundSource.PLAYERS,.33F+.06F*tier,.68F+.31F*tier);
    }
    static void sunCharge(ServerPlayer p,int age) {
        if(age==0)play(p,p.position(),Cue.WIND_CHARGE,.36F);
        else p.serverLevel().playSound(null,p.blockPosition(),age==30?net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME:
                net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_HIT,SoundSource.PLAYERS,age==30?.96F:.46F,age==6?.88F:age==16?1.18F:1.79F);
    }
    static void sweepSound(ServerPlayer p, Vec3 origin) {
        play(p,origin,Cue.SLASH,.92f);
        play(p,origin,Cue.WIND,.62f);
    }
    static void parry(ServerPlayer p) {
        Vec3 point=p.getEyePosition().add(p.getLookAngle().scale(1.12)).add(0,-.18,0);
        emit(p,Kind.PARRY,p.getEyePosition(),point);
        play(p,point,Cue.REVEAL,.56f);
    }
    static void slash(ServerPlayer p,Vec3 from,Vec3 to,boolean gold,boolean strong) {
        int payload=strong ? 2 | (Cut.take(p).ordinal()<<2) : 1;
        emit(p,gold?Kind.GOLD_CUT:Kind.AIR_CUT,from,to,null,payload);
    }

    static void beamHit(ServerPlayer p, Vec3 hit) {
        emit(p, Kind.HIT, hit, hit);
    }

    static void melee(ServerPlayer p, Vec3 hit, boolean wind) {
        // Mark direct contact separately from silent beam sparks and immediate deflections.
        emit(p, wind ? Kind.WIND_HIT : Kind.HIT, hit, hit, null, 1);
    }

    static void deflect(ServerPlayer p, Vec3 hit) {
        emit(p, Kind.WIND_HIT, hit, hit);
        play(p, hit, Cue.SLASH, .62f);
    }

    static void avalon(ServerPlayer p, boolean sanctuary) {
        Vec3 center = p.position().add(0, p.getBbHeight() * .5, 0);
        emit(p, sanctuary ? Kind.SANCTUARY : Kind.HEAL, center, center);
        play(p, center, sanctuary ? Cue.SANCTUARY : Cue.HEAL, sanctuary ? .86f : .19f);
    }

    private static void play(ServerPlayer p, Vec3 pos, Cue cue, float volume) {
        float pitch = .98f + .04f * p.getRandom().nextFloat();
        p.serverLevel().playSound(null, pos.x, pos.y, pos.z, cue.sound.get(), SoundSource.PLAYERS, volume, pitch);
    }

    private static void emit(ServerPlayer p, Kind kind, Vec3 start, Vec3 end) {
        emit(p, kind, start, end, null,0);
    }

    private static void emit(ServerPlayer p, Kind kind, Vec3 start, Vec3 end, Direction hitFace,int strength) {
        emit(p, kind, start, end, hitFace, strength, null);
    }

    private static void emit(ServerPlayer p, Kind kind, Vec3 start, Vec3 end, Direction hitFace, int strength,
                             ExcaliburGroundPath path) {
        var level = p.serverLevel();
        Vec3 middle = start.lerp(end, .5);
        double radius = (kind == Kind.BEAM ? IMPACT_SHAKE_RANGE : 64)
                + start.distanceTo(end) * .5;
        var near = new PacketDistributor.TargetPoint(middle.x, middle.y, middle.z, radius, level.dimension());
        SevenNetwork.CHANNEL.send(PacketDistributor.NEAR.with(() -> near),
                new Effect(kind, level.dimension().location(), p.getId(), start, end, hitFace, strength, path));
    }
}

package dev.starcrown;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Matrix3f;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

@Mod.EventBusSubscriber(modid = StarcrownDoll.ID, value = Dist.CLIENT)
public final class ExcaliburVisuals {
    private static final int BAND = 0, RAY = 1, CRESCENT = 2, STAR = 3, GLOW = 4,
            TWIRL = 5, RING = 6, BURST = 7, SCRATCH = 8, SIGIL = 9, GLINT = 10, SMOKE_RING = 11;
    private static final int GOLD = 0xffb431, IVORY = 0xfff6cb, AMBER = 0xf8851d,
            AIR = 0xc8cdd1, PEARL = 0xf8fafb, MINT = 0xc6ffe0;
    private static final double TAU = Math.PI * 2;
    private static final ResourceLocation ATLAS = new ResourceLocation(StarcrownDoll.ID, "textures/effect/excalibur.png");
    private static final RenderType MATERIAL = RenderType.entityTranslucentEmissive(ATLAS);
    // Native entity translucency keeps the active pack's G-buffer, depth and blend policy.
    private static final RenderType PACK_MATERIAL = RenderType.entityTranslucent(ATLAS, false);
    private static final RenderType WORLD_LIGHT = ExcaliburWorldLight.material(ATLAS);
    static final RenderType GROUND_RIPPLES = ExcaliburWorldLight.ripples(ATLAS);
    private static final MultiBufferSource.BufferSource BUFFERS =
            MultiBufferSource.immediate(new BufferBuilder(32768));
    private static final Deque<Active> ACTIVE = new ArrayDeque<>();
    private static ClientLevel world;

    private record Active(ExcaliburEffects.Effect cue, long born) {}

    static void receive(ExcaliburEffects.Effect cue) {
        var level = Minecraft.getInstance().level;
        bindWorld(level);
        if (level == null || !level.dimension().location().equals(cue.dimension())) return;
        ExcaliburReleaseCamera.beam(cue);
        if (ACTIVE.size() >= 64) ACTIVE.removeFirst();
        ACTIVE.addLast(new Active(cue, level.getGameTime()));
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() == world) bindWorld(null);
    }

    private static void bindWorld(ClientLevel level) {
        if (world != level) {
            ACTIVE.clear();
            ExcaliburGroundSparks.clear();
            world = level;
        }
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES
                && event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        boolean pack = ShaderPackCompat.active();
        if (event.getStage() != (pack ? RenderLevelStageEvent.Stage.AFTER_ENTITIES
                : RenderLevelStageEvent.Stage.AFTER_PARTICLES) || ShaderPackCompat.shadowPass()) return;
        var level = Minecraft.getInstance().level;
        bindWorld(level);
        if (level == null) return;
        long tick = level.getGameTime();
        float partial = event.getPartialTick();
        ACTIVE.removeIf(a -> tick - a.born >= (a.cue.kind() == ExcaliburEffects.Kind.BEAM
                ? RELEASE_VISUAL_TICKS : a.cue.kind().ticks));
        Frame f = ExcaliburGroundSparks.draw(event, level, partial);
        for (var active : ACTIVE) {
            if (active.cue.kind() == ExcaliburEffects.Kind.BEAM) continue;
            if (f == null) f = new Frame(event, false);
            draw(f, level, active, tick - active.born + partial, partial);
        }
        if (!pack && f != null) BUFFERS.endBatch(MATERIAL);
        boolean ripples = ExcaliburGroundSparks.drawRipples(event, partial);
        if (!pack && ripples) BUFFERS.endBatch(GROUND_RIPPLES);
        Frame light = drawSkyCharges(event, level, partial);
        for (var active : ACTIVE) {
            if (active.cue.kind() != ExcaliburEffects.Kind.BEAM) continue;
            if (light == null) light = new Frame(event, true);
            draw(light, level, active, tick - active.born + partial, partial);
        }
        if (!pack && light != null) BUFFERS.endBatch(WORLD_LIGHT);
        // Under a pack all three streams went into the level's own source during its entity phase.
        // Do not endBatch, clear a particles target, or bind Minecraft's main framebuffer here.
    }

    private static void draw(Frame f, ClientLevel level, Active active, double age, float partial) {
        var e = active.cue;
        double t = Mth.clamp(age / e.kind().ticks, 0, 1);
        switch (e.kind()) {
            case BEAM -> {
                if (age < BEAM_END) beam(f, e.start(), e.end(), age);
                impact(f, e, age);
            }
            case WIND -> wind(f, e.start(), e.end(), t);
            case VEIL, REVEAL -> {
                boolean veil = e.kind() == ExcaliburEffects.Kind.VEIL;
                double opacity = Math.sin(Math.PI * t);
                double wind = veil ? opacity : Math.sin(Math.PI * smooth(t / .62));
                f.sprite(TWIRL, e.start(), .4 + t * 1.2, t * (veil ? -3 : 3), AIR, .65 * wind);
                if (veil) {
                    f.sprite(SMOKE_RING, e.start(), .25 + 1.35 * t, -t, PEARL, .74 * opacity);
                } else {
                    double gold = Math.sin(Math.PI * smooth((t - .26) / .74));
                    f.sprite(GLINT, e.start(), .25 + 1.35 * t, -t, IVORY, .74 * gold);
                    f.sprite(RING, e.start(), .44 + 1.52 * t, 0, GOLD, .48 * gold);
                }
            }
            case HIT, WIND_HIT -> {
                boolean wind = e.kind() == ExcaliburEffects.Kind.WIND_HIT;
                double angle = e.owner() * 1.13 + (active.born % 8) * .47;
                f.sprite(wind ? CRESCENT : SCRATCH, e.end(), .46 + t * .95, angle + .6 * t,
                        wind ? AIR : GOLD, 1 - t);
                if (wind) {
                    f.sprite(SCRATCH, e.end(), .40 + t * .52, angle - .18, PEARL, .75 * (1 - t));
                } else {
                    f.sprite(STAR, e.end(), .43 * (1 - t), angle, IVORY, .94 * (1 - t));
                }
            }
            case SANCTUARY, HEAL -> {
                var owner = level.getEntity(e.owner());
                if (owner == null || !owner.isAlive()) return;
                var center = owner.getPosition(partial).add(0, owner.getBbHeight() * .52, 0);
                avalon(f, center, t, e.kind() == ExcaliburEffects.Kind.SANCTUARY);
            }
        }
    }

    // Third-person sockets are camera-relative render coordinates from this world's entity pass.
    private record ChargeSocket(Vec3 foot, double length) {}
    private static final Map<Integer, ChargeSocket> SKY_FEET = new HashMap<>();

    @SubscribeEvent public static void clearSkyFeet(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS
                && !ShaderPackCompat.shadowPass()) SKY_FEET.clear();
    }

    private static double skyPower(double chant) {
        return smooth((chant - ExcaliburChant.LAST_LINE_TICK) / 1.8)
                * (1 - smooth((chant - ExcaliburChant.NAME_START_TICK + 1) / 7));
    }

    private static Frame drawSkyCharges(RenderLevelStageEvent event, ClientLevel level, float partial) {
        if (!ExcaliburChant.Client.hasActiveCasts()) return null;
        Frame f = null;
        Matrix4f inverseView = null;
        for (var caster : level.players()) {
            int elapsed = ExcaliburChant.elapsed(caster);
            if (elapsed < 0 || ExcaliburChargePose.chantHand(caster) == null) continue;
            double chant = elapsed + partial;
            double age = chant - ExcaliburChant.LAST_LINE_TICK;
            double power = skyPower(chant), flash = chargeFlash(age);
            if (Math.max(power, flash) < .003) continue;
            if (f == null) f = new Frame(event, true);
            Vec3 feet = caster.getPosition(partial);
            if (caster == event.getCamera().getEntity() && !event.getCamera().isDetached()) continue;
            ChargeSocket socket = SKY_FEET.get(caster.getId());
            Vec3 foot;
            if (socket == null) {
                // The flame can be visible even when the bearer is outside the entity frustum.
                float yaw = Mth.rotLerp(partial, caster.yBodyRotO, caster.yBodyRot);
                foot = feet.add(Vec3.directionFromRotation(0, yaw).scale(.40)).add(0, caster.getBbHeight() + .12, 0);
            } else {
                if (inverseView == null) inverseView = new Matrix4f(f.pose).invert();
                Vec3 p = socket.foot;
                Vector3f worldOffset = inverseView.transformPosition((float)p.x, (float)p.y, (float)p.z, new Vector3f());
                foot = f.camera.add(worldOffset.x, worldOffset.y, worldOffset.z);
            }
            if (power > .003) skyColumn(f, foot, age, power);
            if (flash > .005) chargeFlashAt(f, foot, socket == null ? 1 : socket.length, flash, false);
        }
        return f;
    }

    // The root stays pinched, then opens at roughly 0.6 blocks per block of rise.
    private static final double[] PLUME_STATIONS = {0, .004, .009, .015, .022, .032, .045, .061, .082, .11,
            .15, .20, .27, .36, .47, .60, .73, .86, 1};
    private static final double[] PLUME_WIDTHS = {.00045, .005, .014, .025, .037, .052, .067, .085, .108, .137,
            .181, .228, .292, .379, .490, .614, .740, .863, 1};
    static final int SKY_COLUMN_HEIGHT = 26;

    private static double plumeGather(double age) {
        return smooth((age - (ExcaliburChant.NAME_START_TICK - ExcaliburChant.LAST_LINE_TICK - 3)) / 8);
    }

    private static void skyColumn(Frame f, Vec3 foot, double age, double power) {
        // The long flanks continue through the upper edge of the reference shot.
        double height = SKY_COLUMN_HEIGHT * 1.68 * smooth(age / 2.4) * (1 - .970 * plumeGather(age));
        solidSkyPlume(f, foot, UP, new Vec3(1, 0, 0), height, height * .54, age, power);
    }

    private static void handSkyColumn(Frame f, Vec3 base, Vec3 tip, Vec3 side, double age, double power) {
        Vec3 blade = tip.subtract(base);
        double length = blade.length();
        double height = length * 5.2 * smooth(age / 2.4) * (1 - .82 * plumeGather(age));
        solidSkyPlume(f, base, blade.scale(1 / length), side, height, height * .49, age, power);
    }

    private record PlumeVertex(Vec3 position, int color, double opacity, float u, float v) {}
    private record PlumeFace(PlumeVertex a, PlumeVertex b, PlumeVertex c, PlumeVertex d, double depth) {}

    private static void solidSkyPlume(Frame f, Vec3 base, Vec3 axis, Vec3 u, double height, double radius,
                                      double age, double power) {
        if (height < .007) return;
        Vec3 v = axis.cross(u).normalize();
        Vec3 side = f.side(base, axis);
        int sides = 64;
        var faces = new java.util.ArrayList<PlumeFace>(PLUME_STATIONS.length * sides / 2);
        double scroll = 1 - fraction(age / 19);
        PlumeVertex[] previous = null;
        Vec3 lastCenter = base;
        double lastWidth = 0;
        for (int k = 0; k < PLUME_STATIONS.length; k++) {
            double s = PLUME_STATIONS[k], width = radius * PLUME_WIDTHS[k];
            Vec3 center = base.add(axis.scale(height * s));
            double opacity = 1 - smooth((s - .73) / .27);
            if (k > 0) {
                f.ribbon(lastCenter, center, side.scale(lastWidth * 1.65), side.scale(width * 1.65),
                        0xff930c, .56 * power * opacity);
            }
            lastCenter = center;
            lastWidth = width;
            Vec3 eye = f.camera.subtract(center);
            Vec3 eyeAcross = eye.subtract(axis.scale(eye.dot(axis))).normalize();
            float texU = (float)((.5 + 128 * (.08 + 2.74 * s + scroll)) / 512);
            double flow = Math.log1p(s * 34);
            PlumeVertex[] ring = new PlumeVertex[sides + 1];
            for (int i = 0; i <= sides; i++) {
                double a = TAU * (i % sides) / sides;
                double angle = a + .105 * Math.sin(2.4 * flow - age * .12) + .18 * s;
                Vec3 radial = u.scale(Math.cos(angle)).add(v.scale(Math.sin(angle)));
                double lobe = 1 + .045 * Math.sin(5 * a - 3.4 * flow + age * .080)
                        + .036 * Math.cos(8 * a + 5.7 * flow - age * .15);
                // Long, advecting folds break up both sides of the funnel into white, gold and orange streams.
                double facing = Math.max(0, radial.dot(eyeAcross));
                double curl = 1.24 * Math.sin(2.9 * flow - age * .11 + 2 * a)
                        + .50 * Math.sin(5.4 * flow - age * .14 - 3 * a);
                double stripe = .39 * Math.sin(9 * a + curl + 1.45 * flow - age * .066)
                        + .17 * Math.cos(15 * a - curl + 1.7 * flow + age * .08);
                double heat = .015 + .73 * facing * facing + stripe * (.40 + .60 * facing);
                int green = 90 + (int)(165 * smooth((heat + .12) / .92));
                int blue = 5 + (int)(246 * smooth((heat - .52) / .48));
                double fringe = .67 + .33 * smooth(facing / .48);
                float texV = (float)((384.5 + 127.0 * i / sides) / 512);
                ring[i] = new PlumeVertex(center.add(radial.scale(width * lobe)),
                        0xff0000 | green << 8 | blue, fringe * opacity, texU, texV);
            }
            if (previous != null) {
                for (int i = 0; i < sides; i++) {
                    addPlumeFace(faces, f.camera, previous[i], previous[i + 1], ring[i + 1], ring[i]);
                }
            }
            previous = ring;
        }
        faces.sort(java.util.Comparator.comparingDouble(PlumeFace::depth).reversed());
        int alpha = (int)(255 * smooth(power / .78));
        for (PlumeFace face : faces) f.solidFace(face, alpha);
    }

    private static void addPlumeFace(java.util.List<PlumeFace> faces, Vec3 eye,
                                     PlumeVertex a, PlumeVertex b, PlumeVertex c, PlumeVertex d) {
        Vec3 normal = c.position.subtract(a.position).cross(d.position.subtract(b.position));
        if (normal.dot(eye.subtract(a.position)) <= 0) return;
        Vec3 mid = a.position.lerp(c.position, .5).lerp(b.position.lerp(d.position, .5), .5);
        faces.add(new PlumeFace(a, b, c, d, eye.distanceToSqr(mid)));
    }

    static void chargeAt(MultiBufferSource buffers, double age, Vec3 root, Vec3 tip, boolean firstPerson, int owner) {
        if (ShaderPackCompat.shadowPass()) return;
        Vec3 blade = tip.subtract(root);
        double length = blade.length();
        if (length < .001) return;
        double chant = age - ExcaliburChant.PREPARE_TICKS;
        double skyAge = chant - ExcaliburChant.LAST_LINE_TICK;
        double flash = chargeFlash(skyAge);
        double sky = skyPower(chant);
        double gathered = smooth((chant - ExcaliburChant.NAME_START_TICK + 5) / 10);
        if (Math.max(gathered, Math.max(sky, flash)) < .003) return;
        Frame f = new Frame(buffers);
        Vec3 axis = blade.scale(1 / length);
        Vec3 side = f.side(root.lerp(tip, .5), axis);
        Vec3 across = axis.cross(side);
        double cut = smooth((chant - ExcaliburChant.DURATION + 14) / 14);
        if (firstPerson) {
            if (sky > .003) handSkyColumn(f, root, tip, side, skyAge, sky);
            if (flash > .005) chargeFlashAt(f, root, length, flash, true);
        } else if (sky > .003 || flash > .003) {
            SKY_FEET.put(owner, new ChargeSocket(root, length));
        }
        double ember = gathered * (1 - .7 * cut);
        if (ember > .006) gatheredBlade(f, root, tip, side, across, age, length, ember);
    }

    private static double chargeFlash(double skyAge) {
        return smooth((skyAge + 5) / 6) * (1 - smooth((skyAge - 1) / 5));
    }

    private static void chargeFlashAt(Frame f, Vec3 foot, double length, double flash, boolean hand) {
        // The reference cross expands from the raised guard. Both axes stay on this socket.
        double radius = length * (.22 + (hand ? 2.1 : 12.5) * flash * flash);
        Vec3 longRay = f.right.scale(.958).add(f.up.scale(.287));
        Vec3 shortRay = f.up.scale(.958).subtract(f.right.scale(.287));
        chargeRay(f, foot, longRay, shortRay, radius, .12 * radius, flash);
        chargeRay(f, foot, shortRay, longRay, .74 * radius, .095 * radius, flash);
    }

    private static final double[] FLASH_STOPS = {-1, -.71, -.46, -.29, 0, .29, .46, .71, 1};
    private static final double[] FLASH_OPACITY = {0, .17, .72, .98, 1, .98, .72, .17, 0};
    private static final int[] FLASH_COLORS = {0xff9110, 0xff9d22, 0xffc15b, 0xfffae4, 0xfffefb,
            0xfffae4, 0xffc15b, 0xff9d22, 0xff9110};

    private static void chargeRay(Frame f, Vec3 center, Vec3 ray, Vec3 side, double radius,
                                  double halfWidth, double power) {
        // A collapsed textured quad skews its UV gradient into a visible triangle at the point.
        // Interpolate the glow across true cross sections and sample a single white texel.
        final float white = 64.5F / 512;
        Vec3[] last = null;
        double lastPower = 0;
        for (int j = -5; j <= 5; j++) {
            double along = j / 5.0;
            Vec3 middle = center.add(ray.scale(radius * along));
            Vec3 width = side.scale(halfWidth * 1.72 * (1 - Math.pow(Math.abs(along), 1.35)));
            double light = power * smooth((1 - Math.abs(along)) / .28);
            Vec3[] section = new Vec3[FLASH_STOPS.length];
            for (int i = 0; i < section.length; i++) {
                section[i] = middle.add(width.scale(FLASH_STOPS[i]));
                if (last == null || i == 0) continue;
                int a = i - 1;
                f.vertex(last[a], white, white, FLASH_COLORS[a], (int)(255 * lastPower * FLASH_OPACITY[a]));
                f.vertex(section[a], white, white, FLASH_COLORS[a], (int)(255 * light * FLASH_OPACITY[a]));
                f.vertex(section[i], white, white, FLASH_COLORS[i], (int)(255 * light * FLASH_OPACITY[i]));
                f.vertex(last[i], white, white, FLASH_COLORS[i], (int)(255 * lastPower * FLASH_OPACITY[i]));
            }
            last = section;
            lastPower = light;
        }
    }

    private static void gatheredBlade(Frame f, Vec3 guard, Vec3 point, Vec3 side, Vec3 across,
                                      double age, double length, double power) {
        // Short folds gather around the steel. Their separated ends and varying lift break the outline.
        for (int j = 0; j < 7; j++) {
            Vec3 previous = guard.lerp(point, .035);
            Vec3 lastHalf = Vec3.ZERO;
            for (int i = 1; i <= 14; i++) {
                double s = i / 14.0;
                double swell = Math.sin(Math.PI * s);
                double angle = j * TAU / 7 + age * .067 + s * 2.05 + .33 * Math.sin(8 * s - age * .17 + j);
                double radius = length * power * Math.sqrt(swell) * (.34 + .078 * Math.sin(8 * s - age * .18 + j));
                Vec3 radial = side.scale(Math.cos(angle)).add(across.scale(Math.sin(angle)));
                double rise = .035 + s * (.90 + .12 * Math.sin(j * 2.4 + age * .13));
                Vec3 p = guard.lerp(point, rise).add(radial.scale(radius));
                Vec3 tangent = side.scale(-Math.sin(angle)).add(across.scale(Math.cos(angle)));
                Vec3 half = tangent.scale(radius * .94);
                int color = j % 3 == 0 ? 0xfff2aa : j % 3 == 1 ? 0xff9b0d : 0xffcb21;
                f.ribbon(previous, p, lastHalf, half, color, .89 * power);
                previous = p;
                lastHalf = half;
            }
        }
    }

    private static final int AIR_FOLD = 0xb9dcdf;

    static void windChargeAt(MultiBufferSource buffers, double age, Vec3 root, Vec3 tip) {
        if (ShaderPackCompat.shadowPass()) return;
        Vec3 blade = tip.subtract(root);
        double length = blade.length();
        if (length < .001) return;
        Frame f = new Frame(buffers);
        Vec3 axis = blade.scale(1 / length);
        Vec3 u = perpendicular(axis), v = axis.cross(u);
        double power = smooth(age / ExcaliburItem.WIND_CHARGE);
        // Sliding packets follow the winding surface toward the actual blade tip in either projection.
        for (int strand = 0; strand < 3; strand++) {
            double flight = fraction(age / (21 + strand * 3) + strand * .39);
            double span = .60 - strand * .09;
            double head = flight * (1 + span);
            double from = Math.max(0, head - span), to = Math.min(1, head);
            Vec3 last = null, lastHalf = Vec3.ZERO, lastFold = Vec3.ZERO;
            for (int i = 0; i <= 8; i++) {
                double h = from + (to - from) * i / 8;
                double packet = Mth.clamp((h - head + span) / span, 0, 1);
                double taper = Math.sin(Math.PI * packet) * Math.sin(Math.PI * h);
                double angle = strand * 2.36 + age * .085 + h * (3.6 + power);
                Vec3 radial = u.scale(Math.cos(angle)).add(v.scale(Math.sin(angle)));
                double radius = length * ((.11 + .14 * power) * (1 - h) + .13 * Math.sin(Math.PI * h));
                Vec3 p = root.lerp(tip, .07 + .93 * h).add(radial.scale(radius));
                Vec3 half = f.side(p, axis).scale(length * (.027 - strand * .005) * taper);
                Vec3 fold = p.subtract(axis.scale(length * .088 * taper))
                        .add(radial.scale(length * .033 * taper));
                if (last != null) {
                    if (strand == 0) f.quad(BAND, last, p, fold, lastFold, AIR_FOLD, .28 * power);
                    f.ribbon(last, p, lastHalf, half, strand == 1 ? AIR : PEARL, .35 + .44 * power);
                }
                last = p;
                lastHalf = half;
                lastFold = fold;
            }
        }
    }

    // Display samples from the native guide, frames 159, 210 and 240.
    private static final Vec3 UP = new Vec3(0, 1, 0);
    static final double IMPACT_COLUMN_HEIGHT = ExcaliburImpact.HEIGHT;
    static final int IMPACT_COLUMN_START = 19, IMPACT_COLUMN_FULL = 24, RELEASE_VISUAL_TICKS = 84;
    private static final int HIT_CROWN_START = ExcaliburEffects.IMPACT_DELAY_TICKS, BEAM_END = 24;
    private static final int BEAM_SIDES = 24;
    private static final int SHAFT_GOLD = 0xffcc2a, SHAFT_HOT = 0xffed70, COIL_AMBER = 0xffa32e;
    private static final double[] SHAFT_STATIONS = {0, .043, .12, .35, .78, .95, 1};
    private static final double[] SHAFT_RADII = {2.22, 1.54, 1.05, .94, .90, .83, .50};
    private static final double[] SHAFT_BANDS = {-1.60, -1.02, -.72, -.41, .05, .50, .78, 1.05, 1.60};
    private static final double[] SHAFT_DENSITY = {0, .23, .71, .95, .99, .94, .68, .19, 0};
    private static final int[] SHAFT_COLOR = {0xe28a14, 0xf9aa19, 0xfcc52b, 0xffdc3a, 0xffe653,
            0xffd832, 0xfcc52b, 0xf5ad26, 0xe79315};

    private static double smooth(double x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    static Vec3 impactColumnAxis(Direction face) {
        if (face == null) return UP;
        return ExcaliburImpact.axis(face);
    }

    @SubscribeEvent
    public static void impactShake(ViewportEvent.ComputeCameraAngles event) {
        if (ACTIVE.isEmpty() || world == null || Minecraft.getInstance().level != world) return;
        double setting = VfxClientConfig.EXCALIBUR_IMPACT_SHAKE.get();
        if (setting <= 0) return;
        Vec3 eye = event.getCamera().getPosition();
        double yaw = 0, pitch = 0, roll = 0;
        for (Active active : ACTIVE) {
            var cue = active.cue;
            if (cue.kind() != ExcaliburEffects.Kind.BEAM || cue.hitFace() == null) continue;
            double age = world.getGameTime() - active.born + event.getPartialTick() - HIT_CROWN_START;
            double lifetime = RELEASE_VISUAL_TICKS - HIT_CROWN_START;
            if (age < 0 || age >= lifetime) continue;
            double distance = eye.distanceTo(cue.end());
            if (distance >= ExcaliburEffects.IMPACT_SHAKE_RANGE) continue;
            double strength = (1 - smooth(distance / ExcaliburEffects.IMPACT_SHAKE_RANGE))
                    * smooth((age + .15) / 1.15);
            double strike = strength * Math.exp(-age * .16);
            double rumble = strength * smooth(age / 5) * (1 - smooth((age - lifetime + 6) / 6));
            double side = (cue.owner() & 1) == 0 ? 1 : -1;
            pitch += strike * (2.65 * Math.cos(age * 1.15) + .72 * Math.sin(age * 1.83))
                    + rumble * (.76 * Math.sin(age * .64) + .27 * Math.sin(age * 1.03));
            yaw += side * (strike * 1.35 * Math.sin(age * 1.62) + rumble * .53 * Math.sin(age * .72));
            roll += side * (strike * .78 * Math.sin(age * 1.28) + rumble * .25 * Math.cos(age * .58));
        }
        // These offsets affect the rendered view only. Multiple nearby strikes share an upper limit.
        event.setPitch(event.getPitch() + (float)(setting * Mth.clamp(pitch, -4, 4)));
        event.setYaw(event.getYaw() + (float)(setting * Mth.clamp(yaw, -2.5, 2.5)));
        event.setRoll(event.getRoll() + (float)(setting * Mth.clamp(roll, -1.4, 1.4)));
    }

    private static void beam(Frame f, Vec3 start, Vec3 end, double age) {
        Vec3 line = end.subtract(start);
        double length = line.length();
        if (length < .01) return;
        Vec3 axis = line.scale(1 / length);
        Vec3 lateral = perpendicular(axis), vertical = lateral.cross(axis);
        if (vertical.y < 0) vertical = vertical.reverse();
        Vec3 forward = f.up.cross(f.right);
        double eyeDepth = start.subtract(f.camera).dot(forward), depthSpan = line.dot(forward);
        // Keep the lower and upper clipping bounds in server-ray coordinates as its tip advances.
        double reach = .05 + .95 * smooth(age / HIT_CROWN_START);
        // Let the pulse leave the sword instead of keeping a solid shaft in front of the camera.
        double tail = smooth((age - 5) / (BEAM_END - 5.0));
        double near = tail, far = reach;
        if (Math.abs(depthSpan) > .00001) {
            double crossing = (.36 - eyeDepth) / depthSpan;
            if (depthSpan > 0) near = Math.max(near, crossing);
            else far = Math.min(far, crossing);
        } else if (eyeDepth < .36) return;
        if (far <= near) return;

        double fade = 1 - smooth((age - HIT_CROWN_START) / (BEAM_END - HIT_CROWN_START));
        Vec3 broadside = f.side(start.lerp(end, (near + far) * .5), axis);
        double bulb = Math.min(3.0 / length, reach * .60);
        if (bulb >= near && bulb <= far) {
            double size = Math.min(5.5, .60 * (eyeDepth + bulb * depthSpan));
            f.sprite(GLOW, start.add(line.scale(bulb)), size, 0, 0xffb022, .77 * fade);
        }
        Vec3[] previous = null;
        Vec3 previousCenter = null;
        double previousWidth = 0, previousS = 0;
        int sections = 16;
        for (int j = 0; j <= sections; j++) {
            // More stations close to the sword retain the bulb and the two pointed peripheral highlights.
            double station = depthSpan >= 0 ? 1 - j / (double) sections : j / (double) sections;
            double s = near + (far - near) * Math.pow(station, 1.6);
            Vec3 center = start.add(line.scale(s));
            double distance = s * length;
            double root = .075 + .925 * smooth(distance / Math.min(3.1, length * .45));
            if (tail > 0) root *= smooth((s - tail) * length / Math.min(2, length * .18));
            double tip = .05 + .95 * smooth((reach - s) * length / Math.min(3.2, reach * length * .4));
            double radius = (.90 + .13 * Math.exp(-Math.pow((distance - 3.7) / 1.8, 2))) * root * tip;
            radius = Math.min(radius, (eyeDepth + depthSpan * s) * .19) * (.86 + .14 * fade);
            Vec3[] next = new Vec3[BEAM_SIDES];
            for (int i = 0; i < next.length; i++) {
                double a = i * TAU / next.length;
                double angle = a + .125 * Math.sin(s * 13 - age * .17);
                double lobe = 1 + .10 * Math.sin(3 * a + s * 11 - age * .12)
                        + .048 * Math.cos(5 * a - s * 9 + age * .08);
                next[i] = center.add(lateral.scale(Math.cos(angle) * radius * lobe))
                        .add(vertical.scale(Math.sin(angle) * radius * lobe * 1.45));
            }
            if (previous != null) {
                f.ribbon(previousCenter, center, broadside.scale(previousWidth * 1.85),
                        broadside.scale(radius * 1.85), 0xffb82a, .39 * fade);
                for (int i = 0; i < next.length; i++) {
                    int k = (i + 1) % next.length;
                    Vec3 a = previous[i], b = next[i], c = next[k], d = previous[k];
                    Vec3 outward = b.subtract(a).cross(d.subtract(a));
                    if (outward.dot(a.subtract(previousCenter)) < 0) outward = outward.reverse();
                    double facing = outward.normalize().dot(f.camera.subtract(a).normalize());
                    if (facing <= 0) continue;
                    int alpha = (int)(255 * fade * (.26 + .73 * smooth(facing / .31)));
                    beamFluteVertex(f, a, previousS, i, age, alpha);
                    beamFluteVertex(f, b, s, i, age, alpha);
                    beamFluteVertex(f, c, s, i + 1, age, alpha);
                    beamFluteVertex(f, d, previousS, i + 1, age, alpha);
                }
            }
            previous = next;
            previousCenter = center;
            previousWidth = radius;
            previousS = s;
        }
        // Three shorter folds peel from the root and return into the stream. They read edge-on in the rear shot.
        for (int fold = 0; fold < 3; fold++) {
            double extent = Math.min(5.4 + .72 * fold, length * .80);
            Vec3 last = null, lastHalf = null;
            for (int j = 0; j <= 9; j++) {
                double u = j / 9.0, s = (.14 + .86 * u) * extent / length;
                if (s < near || s > far) continue;
                double swell = Math.sin(Math.PI * u);
                double angle = fold * TAU / 3 + .30 * Math.sin(age * .13 + fold) + .90 * u;
                double r = Math.min((.42 + 1.03 * swell) * (.74 + .26 * u), (eyeDepth + depthSpan * s) * .16);
                Vec3 p = start.add(line.scale(s)).add(lateral.scale(Math.cos(angle) * r))
                        .add(vertical.scale(Math.sin(angle) * r * 1.38 + .13 * swell));
                Vec3 half = f.side(p, axis).scale((.08 + fold * .025) * swell);
                if (last != null) {
                    f.ribbon(last, p, lastHalf.scale(2.3), half.scale(2.3), COIL_AMBER, .70 * fade);
                    f.ribbon(last, p, lastHalf, half, 0xfff4a3, .96 * fade);
                }
                last = p;
                lastHalf = half;
            }
        }
        // In the rear view this small tilted glint hangs over the advancing end just before contact.
        double glint = Math.sin(Math.PI * smooth((age - HIT_CROWN_START + 6) / 6));
        if (glint > .01 && far == reach) {
            Vec3 head = start.lerp(end, reach);
            f.sprite(STAR, head.add(vertical.scale(.35)), Math.min(6.5, (eyeDepth + depthSpan * reach) * .36),
                    .27, 0xfff9df, glint);
        }
    }

    private static void beamFluteVertex(Frame f, Vec3 p, double s, int flute, double age, int alpha) {
        double a = TAU * flute / BEAM_SIDES;
        double heat = .65 + .17 * Math.sin(3 * a + 8 * s - age * .09)
                + .19 * Math.cos(5 * a - 11 * s + age * .07) + .12 * Math.cos(a - .9);
        int green = 132 + (int)(123 * smooth((heat - .17) / .63));
        int blue = 7 + (int)(233 * smooth((heat - .43) / .54));
        float u = (float)((.5 + 128 * (.16 + 2.55 * s + 1 - fraction(age / 19))) / 512);
        float v = (float)((384.5 + 127.0 * flute / BEAM_SIDES) / 512);
        f.vertex(p, u, v, 0xff0000 | green << 8 | blue, alpha);
    }

    private static void impact(Frame f, ExcaliburEffects.Effect event, double age) {
        if (age < HIT_CROWN_START) return;
        Direction face = event.hitFace();
        Vec3 axis = impactColumnAxis(face);
        Vec3 normal = face == null ? axis : new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
        Vec3 foot = event.end().add(normal.scale(ExcaliburImpact.FOOT_OFFSET));
        double light = .14 + .86 * smooth(f.camera.distanceTo(foot) / 6);
        double flashAge = age - HIT_CROWN_START;
        if (flashAge < 4.6) {
            double size = (.45 + .55 * smooth(flashAge / .85)) * 12;
            double alpha = (1 - smooth((flashAge - 2.5) / 2.1)) * light;
            impactCrown(f, foot, axis, size, alpha);
        }
        if (age <= IMPACT_COLUMN_START) return;
        double rise = smooth((age - IMPACT_COLUMN_START) / (IMPACT_COLUMN_FULL - IMPACT_COLUMN_START));
        double fade = (1 - smooth((age - 78) / (RELEASE_VISUAL_TICKS - 78))) * light;
        double height = IMPACT_COLUMN_HEIGHT * rise;
        if (height < .02 || fade < .003) return;
        // In both rear shots the far shaft stands in place for ~2.3 s and fades at full height.
        Vec3 a = perpendicular(axis), b = axis.cross(a);
        Vec3 top = foot.add(axis.scale(height)), side = f.side(foot.lerp(top, .5), axis);
        double width = (ExcaliburImpact.CORE_WIDTH + .14 * Math.sin(age * .44)) * (.6 + .4 * rise);
        impactFoot(f, foot, normal, age, rise, fade, face != null);
        impactCoil(f, foot, axis, a, b, height, width, age, fade, false);
        Vec3 last = foot;
        for (int i = 1; i < SHAFT_STATIONS.length; i++) {
            Vec3 here = foot.lerp(top, SHAFT_STATIONS[i]);
            double w0 = width * SHAFT_RADII[i - 1] * 1.20, w1 = width * SHAFT_RADII[i] * 1.20;
            double opacity = fade * (i == SHAFT_STATIONS.length - 1 ? .74 : 1);
            for (int band = 1; band < SHAFT_BANDS.length; band++) {
                int low = band - 1;
                int alpha0 = (int)(255 * opacity * SHAFT_DENSITY[low]);
                int alpha1 = (int)(255 * opacity * SHAFT_DENSITY[band]);
                f.vertex(last.add(side.scale(w0 * SHAFT_BANDS[low])), .125f, .125f, SHAFT_COLOR[low], alpha0);
                f.vertex(here.add(side.scale(w1 * SHAFT_BANDS[low])), .125f, .125f, SHAFT_COLOR[low], alpha0);
                f.vertex(here.add(side.scale(w1 * SHAFT_BANDS[band])), .125f, .125f, SHAFT_COLOR[band], alpha1);
                f.vertex(last.add(side.scale(w0 * SHAFT_BANDS[band])), .125f, .125f, SHAFT_COLOR[band], alpha1);
            }
            for (int thread = 0; thread < 3; thread++) {
                double x0 = .56 * Math.sin(SHAFT_STATIONS[i - 1] * 4.6 + thread * 2.1 - age * .06);
                double x1 = .56 * Math.sin(SHAFT_STATIONS[i] * 4.6 + thread * 2.1 - age * .06);
                f.ribbon(last.add(side.scale(x0 * w0)), here.add(side.scale(x1 * w1)),
                        side.scale(w0 * .07), side.scale(w1 * .07), 0xffed85, .87 * opacity);
            }
            last = here;
        }
        impactCoil(f, foot, axis, a, b, height, width, age, fade, true);
    }

    private static void impactCrown(Frame f, Vec3 foot, Vec3 axis, double radius, double opacity) {
        Vec3 across = f.side(foot, axis);
        Vec3 peak = foot.add(axis.scale(radius * .34));
        Vec3 depth = axis.cross(across);
        Vec3 view = f.camera.subtract(foot).normalize();
        if (depth.dot(view) < 0) depth = depth.reverse();
        double overhead = Math.abs(axis.dot(view));
        f.sprite(GLOW, peak, radius * 2.8, 0, SHAFT_GOLD, .7 * opacity);
        // Light scatters beyond each uneven blade of the crown, brightest at its shared base.
        Vec3 bottom = foot.add(depth.scale(radius * .78 * overhead));
        Vec3 last = null;
        for (int j = 0; j <= 22; j++) {
            double angle = Math.PI * j / 22;
            double tooth = j % 2 == 0 ? .83 : 1.03 + .11 * Math.sin(j * 1.37);
            Vec3 outline = foot.add(across.scale(radius * tooth * Math.cos(angle)))
                    .add(axis.scale(radius * tooth * Math.sin(angle)));
            if (last != null) {
                Vec3 inner0 = bottom.lerp(last, .67), inner1 = bottom.lerp(outline, .67);
                int hot = (int)(255 * opacity), rim = (int)(208 * opacity);
                f.vertex(bottom, .125f, .125f, 0xfffde9, hot);
                f.vertex(inner0, .125f, .125f, 0xfff9ba, hot);
                f.vertex(inner1, .125f, .125f, 0xfff9ba, hot);
                f.vertex(bottom, .125f, .125f, 0xfffde9, hot);
                Vec3 lip0 = bottom.lerp(last, .92), lip1 = bottom.lerp(outline, .92);
                f.vertex(inner0, .125f, .125f, 0xfff9ba, hot);
                f.vertex(lip0, .125f, .125f, 0xffef8b, rim);
                f.vertex(lip1, .125f, .125f, 0xffef8b, rim);
                f.vertex(inner1, .125f, .125f, 0xfff9ba, hot);
                f.vertex(lip0, .125f, .125f, 0xffef8b, rim);
                f.vertex(last, .125f, .125f, 0xffdf5d, 0);
                f.vertex(outline, .125f, .125f, 0xffdf5d, 0);
                f.vertex(lip1, .125f, .125f, 0xffef8b, rim);
            }
            last = outline;
        }
    }

    private static void impactFoot(Frame f, Vec3 foot, Vec3 normal, double age,
                                   double rise, double fade, boolean surface) {
        Vec3 u = perpendicular(normal), v = normal.cross(u);
        f.plane(GLOW, foot, u, v, 8.5 * rise, SHAFT_GOLD, .71 * fade);
        for (int wave = 0; wave < 2; wave++) {
            boolean outerFront = surface && wave == 0;
            double t = outerFront
                    ? Mth.clamp((age - IMPACT_COLUMN_START) / (RELEASE_VISUAL_TICKS - IMPACT_COLUMN_START), 0, 1)
                    : fraction((age - IMPACT_COLUMN_START) / 24.0 + wave * .5);
            double opacity = Math.sin(Math.PI * t) * fade * rise;
            double outerRadius = outerFront ? ExcaliburImpact.CRATER_RADIUS : surface ? 15 : 11 * .76;
            double radius = Mth.lerp(t, surface ? 2.3 : 2.3 * .76, outerRadius);
            for (int arc = 0; arc < 3; arc++) {
                Vec3 last = null, lastHalf = null;
                for (int j = 0; j <= 8; j++) {
                    double s = j / 8.0, angle = (arc + .08) * TAU / 3 + wave * .72 + s * 1.9;
                    Vec3 radial = u.scale(Math.cos(angle)).add(v.scale(Math.sin(angle)));
                    double waviness = 1 + .035 * Math.sin(5 * angle + age * .15);
                    Vec3 point = foot.add(radial.scale(radius * waviness)).add(normal.scale(.035 + .11 * Math.sin(s * Math.PI)));
                    Vec3 half = radial.scale(.21 + .26 * (1 - t)).add(normal.scale(.090))
                            .scale(Math.sin(s * Math.PI));
                    if (last != null) f.ribbon(last, point, lastHalf, half, wave == 0 ? SHAFT_HOT : COIL_AMBER, opacity);
                    last = point;
                    lastHalf = half;
                }
            }
        }
    }

    private static void impactCoil(Frame f, Vec3 base, Vec3 axis, Vec3 a, Vec3 b, double height,
                                   double width, double age, double fade, boolean front) {
        Vec3 toEye = f.camera.subtract(base);
        double coilLight = fade * (1 - smooth((age - 75) / 6));
        if (coilLight < .003) return;
        Vec3 last = null, lastHalf = null, previousRadial = null;
        for (int j = 0; j <= 52; j++) {
            double y = j / 52.0;
            double angle = y * TAU * 2.85 + .42 - .022 * (age - IMPACT_COLUMN_START);
            double r = width * (1.30 + .98 * smooth(y / .16) + .28 * y);
            Vec3 radial = a.scale(Math.cos(angle)).add(b.scale(Math.sin(angle)));
            Vec3 here = base.add(axis.scale(height * y)).add(radial.scale(r));
            double taper = smooth(y / .11) * (1 - smooth((y - .78) / .22));
            Vec3 half = axis.scale(.40 * taper);
            if (last != null && (radial.add(previousRadial).dot(toEye) >= 0) == front) {
                f.ribbon(last, here, lastHalf, half, COIL_AMBER, .98 * coilLight);
            }
            last = here;
            lastHalf = half;
            previousRadial = radial;
        }
    }

    private static void wind(Frame f, Vec3 start, Vec3 end, double t) {
        Vec3 line = end.subtract(start);
        double length = line.length();
        if (length < .01) return;
        Vec3 dir = line.scale(1 / length), u = perpendicular(dir), v = dir.cross(u);
        double head = Math.min(1, .055 + 1.50 * t);
        double peel = smooth((t - .56) / .40);
        double fade = 1 - smooth((t - .59) / .41);
        double radius = Math.min(length * .44, .25 + .85 * head + .58 * peel);
        Vec3 front = start.lerp(end, head);
        double arch = smooth((t - .12) / .20) * (1 - smooth((t - .61) / .24));

        // The wind flares outward behind the broken bow. Each wake reaches a different distance downstream.
        for (int j = 0; j < 3; j++) {
            double span = Math.min(head * length, (6.1 - j * 1.2) * (1 - .86 * peel));
            Vec3 last = null, lastHalf = Vec3.ZERO;
            for (int i = 0; i <= 9; i++) {
                double s = i / 9.0;
                double a = 2.8 * t + j * 2.26 - (1 - s) * (2.8 + .44 * j);
                Vec3 radial = u.scale(Math.cos(a)).add(v.scale(Math.sin(a)));
                double r = radius * (.18 + s * s * (.70 + .065 * j));
                Vec3 p = front.subtract(dir.scale(span * (1 - s) + .16 * radius)).add(radial.scale(r));
                double taper = Math.sin(Math.PI * s);
                Vec3 half = f.side(p, dir).scale(radius * (.042 + .02 * j) * taper);
                if (last != null) f.ribbon(last, p, lastHalf, half, j == 2 ? AIR_FOLD : PEARL,
                        (.35 + .33 * s) * fade);
                last = p;
                lastHalf = half;
            }
        }
        // Unequal arcs leave a hole through the center. The rolled lip is white against the thin backfold.
        for (int j = 0; j < 3; j++) {
            Vec3 last = null, lastFold = null, lastHalf = Vec3.ZERO;
            for (int i = 0; i <= 8; i++) {
                double s = i / 8.0, taper = Math.sin(Math.PI * s);
                double a = 2.8 * t + j * 2.26 + s * (2.14 - .46 * j);
                Vec3 radial = u.scale(Math.cos(a)).add(v.scale(Math.sin(a)));
                Vec3 tangent = v.scale(Math.cos(a)).subtract(u.scale(Math.sin(a)));
                Vec3 rim = front.add(radial.scale(radius * (.70 + .27 * taper + .05 * j)))
                        .subtract(dir.scale(radius * (.12 + .46 * (1 - taper) + .12 * j)));
                Vec3 fold = rim.add(radial.scale(radius * .20 * taper))
                        .subtract(dir.scale(radius * (.45 + .32 * peel) * taper));
                Vec3 half = f.side(rim, tangent).scale(radius * (.088 - .015 * j) * taper);
                if (last != null) {
                    f.quad(BAND, last, rim, fold, lastFold, j == 0 ? AIR_FOLD : AIR, .32 * fade);
                    f.ribbon(last, rim, lastHalf, half, PEARL, .92 * fade * (1 - .47 * arch));
                }
                last = rim;
                lastHalf = half;
                lastFold = fold;
            }
        }
        // The front of the compressed air briefly rolls upward in two offset, open bows.
        if (arch > .008) {
            Vec3 up = v.y < 0 ? v.reverse() : v;
            for (int j = 0; j < 2; j++) {
                double skew = j == 0 ? -.41 : .49;
                Vec3 across = u.scale(Math.cos(skew)).add(dir.scale(Math.sin(skew)));
                double reach = radius * (.91 + .56 * arch) * (1 - .24 * j);
                double height = radius * (1.06 + 1.01 * arch) * (1 - .17 * j);
                Vec3 base = front.subtract(dir.scale(radius * (.20 + .57 * j)))
                        .add(u.scale(radius * (.12 - .33 * j))).subtract(up.scale(radius * .21));
                Vec3 last = null, lastHalf = Vec3.ZERO;
                for (int i = 0; i <= 12; i++) {
                    double s = i / 12.0, angle = .03 + s * (3.03 - .14 * j) + .09 * j;
                    double x = Math.cos(angle), y = Math.sin(angle);
                    Vec3 p = base.add(across.scale(reach * x)).add(up.scale(height * y))
                            .subtract(dir.scale(radius * .26 * y * y));
                    Vec3 tangent = across.scale(-reach * y).add(up.scale(height * x))
                            .subtract(dir.scale(radius * .52 * x * y));
                    Vec3 half = f.side(p, tangent).scale(radius * (.118 - .033 * j) * Math.sin(Math.PI * s));
                    if (last != null) f.ribbon(last, p, lastHalf, half, j == 0 ? 0xf2fcff : 0xd4ebfa, .97 * arch * fade);
                    last = p;
                    lastHalf = half;
                }
            }
        }
    }

    private static void avalon(Frame f, Vec3 center, double t, boolean ward) {
        double fade = Math.min(1, t * (ward ? 13 : 7)) * Math.min(1, (1 - t) * (ward ? 10 : 4));
        if (ward) {
            double r = 1.42 * (.44 + .56 * Math.min(1, 13 * t));
            Vec3 x = new Vec3(1, 0, 0), z = new Vec3(0, 0, 1);
            f.ring(center.add(0, -.8, 0), x, z, r * .80, .054, GOLD, .82 * fade);
            f.ring(center.add(0, .85, 0), x, z, r * .68, .025, IVORY, .55 * fade);
            for (int j = 0; j < 3; j++) {
                double a = t * 2.5 + j * Math.PI / 3;
                Vec3 horizontal = new Vec3(Math.cos(a), 0, Math.sin(a));
                Vec3 tilted = new Vec3(-.30 * Math.sin(a), .954, .30 * Math.cos(a));
                f.ring(center, horizontal, tilted, r, .037, j == 1 ? IVORY : GOLD, .63 * fade);
            }
            f.sprite(SIGIL, center, r * 1.65, .22 + t * .64, GOLD, .18 * fade);
        }
        for (int i = 0; i < (ward ? 15 : 9); i++) {
            double flight = fraction(t * (ward ? 3 : .8) + i * .618034);
            double a = i * 2.39996 + flight * .68, radius = ward ? 1.04 : .46;
            Vec3 p = center.add(Math.cos(a) * radius, (flight - .5) * 2.2, Math.sin(a) * radius);
            f.sprite(GLINT, p, .08 + Math.sin(Math.PI * flight) * .18, a, ward ? IVORY : MINT,
                    Math.sin(Math.PI * flight) * fade);
        }
    }

    private static double fraction(double value) { return value - Math.floor(value); }

    private static Vec3 perpendicular(Vec3 direction) {
        Vec3 axis = Math.abs(direction.y) < .91 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        return direction.cross(axis).normalize();
    }

    static final class Frame {
        final Vec3 camera, right, up;
        final Matrix4f pose;
        final VertexConsumer out;
        final boolean pack;
        final Matrix3f normals;
        final NativeQuad nativeQuad;

        Frame(MultiBufferSource buffers) {
            camera = Vec3.ZERO;
            right = new Vec3(1, 0, 0);
            up = new Vec3(0, 1, 0);
            pose = new Matrix4f();
            pack = ShaderPackCompat.active();
            normals = pack ? new Matrix3f() : null;
            nativeQuad = pack ? new NativeQuad() : null;
            out = buffers.getBuffer(pack ? PACK_MATERIAL : MATERIAL);
        }

        Frame(RenderLevelStageEvent event, boolean worldLight) {
            this(event, worldLight ? WORLD_LIGHT : MATERIAL);
        }

        Frame(RenderLevelStageEvent event, RenderType material) {
            Camera c = event.getCamera();
            camera = c.getPosition();
            Vector3f left = c.getLeftVector(), top = c.getUpVector();
            right = new Vec3(-left.x(), -left.y(), -left.z());
            up = new Vec3(top.x(), top.y(), top.z());
            pose = event.getPoseStack().last().pose();
            pack = ShaderPackCompat.active();
            normals = pack ? event.getPoseStack().last().normal() : null;
            nativeQuad = pack ? new NativeQuad() : null;
            out = pack ? Minecraft.getInstance().renderBuffers().bufferSource().getBuffer(PACK_MATERIAL)
                    : BUFFERS.getBuffer(material);
        }

        Vec3 side(Vec3 midpoint, Vec3 direction) {
            Vec3 cross = direction.cross(midpoint.subtract(camera));
            return cross.lengthSqr() < 1.0e-7 ? perpendicular(direction) : cross.normalize();
        }

        void stroke(Vec3 a, Vec3 b, double width, int color, double opacity) {
            Vec3 d = b.subtract(a);
            if (d.lengthSqr() < .0000001) return;
            Vec3 half = side(a.lerp(b, .5), d.normalize()).scale(width);
            ribbon(a, b, half, half, color, opacity);
        }

        void ribbon(Vec3 a, Vec3 b, Vec3 halfA, Vec3 halfB, int color, double opacity) {
            quad(BAND, a.subtract(halfA), b.subtract(halfB), b.add(halfB), a.add(halfA), color, opacity);
        }

        void ring(Vec3 center, Vec3 u, Vec3 v, double radius, double width, int color, double opacity) {
            Vec3 last = u;
            for (int i = 1; i <= 32; i++) {
                double a = (TAU / 32) * i;
                Vec3 radial = u.scale(Math.cos(a)).add(v.scale(Math.sin(a)));
                ribbon(center.add(last.scale(radius)), center.add(radial.scale(radius)),
                        last.scale(width), radial.scale(width), color, opacity);
                last = radial;
            }
        }

        void chargeSpark(Vec3 point, double size, double rotation, boolean pale, double opacity) {
            sprite(GLINT, point, size, rotation, pale ? IVORY : GOLD, opacity);
        }

        void sprite(int tile, Vec3 p, double size, double rotation, int color, double opacity) {
            if (size < .01 || opacity < .01) return;
            double x = .5 * size * Math.cos(rotation), y = .5 * size * Math.sin(rotation);
            Vec3 h = right.scale(x).add(up.scale(y)), v = up.scale(x).subtract(right.scale(y));
            quad(tile, p.subtract(h).subtract(v), p.add(h).subtract(v), p.add(h).add(v), p.subtract(h).add(v),
                    color, opacity);
        }

        void plane(int tile, Vec3 center, Vec3 u, Vec3 v, double radius, int color, double opacity) {
            Vec3 h = u.scale(radius), w = v.scale(radius);
            quad(tile, center.subtract(h).subtract(w), center.add(h).subtract(w),
                    center.add(h).add(w), center.subtract(h).add(w), color, opacity);
        }

        void quad(int tile, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color, double opacity) {
            if (opacity < .003) return;
            // Half-texel inset prevents filtering from bleeding between the atlas cells.
            float u = (tile % 4 * 128 + .5f) / 512, v = (tile / 4 * 128 + .5f) / 512, span = 127f / 512;
            int alpha = Mth.clamp((int)(opacity * 255), 0, 255);
            vertex(a, u, v + span, color, alpha);
            vertex(b, u + span, v + span, color, alpha);
            vertex(c, u + span, v, color, alpha);
            vertex(d, u, v, color, alpha);
        }

        void solidFace(PlumeFace face, int alpha) {
            plumeVertex(face.a, alpha);
            plumeVertex(face.b, alpha);
            plumeVertex(face.c, alpha);
            plumeVertex(face.d, alpha);
        }

        void plumeVertex(PlumeVertex p, int alpha) {
            vertex(p.position, p.u, p.v, p.color, (int)(alpha * p.opacity));
        }

        void vertex(Vec3 p, float u, float v, int color, int alpha) {
            if (pack) {
                nativeQuad.vertex(p, u, v, color, alpha);
                return;
            }
            out.vertex(pose, (float)(p.x - camera.x), (float)(p.y - camera.y), (float)(p.z - camera.z))
                    .color(color >> 16 & 255, color >> 8 & 255, color & 255, alpha)
                    .uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                    .normal(0, 1, 0).endVertex();
        }

        // An authored light pass didn't need face normals; normal-aware shader packs do. This also
        // handles the degenerate four-vertex triangles in the plume without emitting NaNs.
        private final class NativeQuad {
            final Vec3[] positions = new Vec3[4];
            final float[] us = new float[4], vs = new float[4];
            final int[] colors = new int[4], alphas = new int[4];
            int size;
            void vertex(Vec3 p, float u, float v, int color, int alpha) {
                positions[size] = p; us[size] = u; vs[size] = v; colors[size] = color; alphas[size++] = alpha;
                if (size < 4) return;
                size = 0;
                Vec3 a = positions[0], b = positions[1], c = positions[2], d = positions[3];
                double ax = c.x-a.x, ay = c.y-a.y, az = c.z-a.z, bx = d.x-b.x, by = d.y-b.y, bz = d.z-b.z;
                double x = ay*bz-az*by, y = az*bx-ax*bz, z = ax*by-ay*bx;
                double length = Math.sqrt(x*x+y*y+z*z);
                if (length < 1e-10) { x = 0; y = 1; z = 0; }
                else {
                    // Ribbons and plumes are two-sided. Shade the face visible to this camera.
                    double scale = ((camera.x-a.x)*x+(camera.y-a.y)*y+(camera.z-a.z)*z < 0 ? -1 : 1) / length;
                    x *= scale; y *= scale; z *= scale;
                }
                for (int i = 0; i < 4; i++) {
                    Vec3 point = positions[i]; int rgb = colors[i];
                    out.vertex(pose, (float)(point.x-camera.x), (float)(point.y-camera.y), (float)(point.z-camera.z))
                            .color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, alphas[i]).uv(us[i], vs[i])
                            .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                            .normal(normals, (float)x, (float)y, (float)z).endVertex();
                }
            }
        }
    }
}

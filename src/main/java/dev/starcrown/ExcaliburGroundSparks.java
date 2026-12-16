package dev.starcrown;

import java.util.Arrays;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;

/** Each invocation raises the sword's own glints from the terrain around its bearer. */
final class ExcaliburGroundSparks {
    private static final int COUNT = 48;
    private static final int LIFE = 38;
    private static final double RADIUS = 7;
    private static final double GOLDEN_ANGLE = Math.PI * (3 - Math.sqrt(5));
    private static final Map<Player, ExcaliburGroundSparks> ACTIVE = new IdentityHashMap<>();

    private final int[] cycles = new int[COUNT];
    private final Vec3[] feet = new Vec3[COUNT];
    private Vec3 lastCenter;
    private float lastAge;
    private ExcaliburGroundRipples terrain;

    private ExcaliburGroundSparks() {
        Arrays.fill(cycles, -1);
    }

    static void clear() {
        ACTIVE.clear();
    }

    static boolean drawRipples(RenderLevelStageEvent event, float partial) {
        if (ACTIVE.isEmpty()) return false;
        Vec3 eye = event.getCamera().getPosition();
        var casters = ACTIVE.keySet().stream().filter(p -> p.onGround() && p.distanceToSqr(eye) <= 48 * 48)
                .sorted(Comparator.comparingDouble(p -> p.distanceToSqr(eye))).limit(4).toList();
        ExcaliburVisuals.Frame frame = null;
        for (Player caster : casters) {
            float age = ExcaliburChargePose.chargeAge(caster, partial);
            if (age >= ExcaliburChant.PREPARE_TICKS + ExcaliburChant.DURATION) continue;
            var field = ACTIVE.get(caster);
            if (field.terrain == null) field.terrain = new ExcaliburGroundRipples();
            if (frame == null) frame = new ExcaliburVisuals.Frame(event, ExcaliburVisuals.GROUND_RIPPLES);
            field.terrain.draw(frame, caster, caster.getPosition(partial), age);
        }
        return frame != null;
    }

    static ExcaliburVisuals.Frame draw(RenderLevelStageEvent event, ClientLevel level, float partial) {
        Vec3 eye = event.getCamera().getPosition();
        ACTIVE.keySet().removeIf(player -> player.isRemoved() || ExcaliburChargePose.chantHand(player) == null);
        ExcaliburVisuals.Frame frame = null;
        for (Player player : level.players()) {
            if (player.distanceToSqr(eye) > 80 * 80 || ExcaliburChargePose.chantHand(player) == null) continue;
            float age = ExcaliburChargePose.chargeAge(player, partial);
            if (age >= ExcaliburChant.PREPARE_TICKS + ExcaliburChant.DURATION) continue;
            if (frame == null) frame = new ExcaliburVisuals.Frame(event, ShaderPackCompat.active());
            ACTIVE.computeIfAbsent(player, unused -> new ExcaliburGroundSparks())
                    .drawField(frame, player, player.getPosition(partial), age);
        }
        return frame;
    }

    private void drawField(ExcaliburVisuals.Frame frame, Player player, Vec3 center, float age) {
        if (lastCenter != null && (age + 2 < lastAge || lastCenter.distanceToSqr(center) > RADIUS * RADIUS)) {
            Arrays.fill(cycles, -1);
        }
        lastCenter = center;
        lastAge = age;
        double rotation = (player.getUUID().getLeastSignificantBits() & 0xffff) * (Math.PI * 2 / 65536);
        double strength = Math.min(1, age / 4) * (.78 + .22 * Math.min(1, age / 90));
        for (int i = 0; i < COUNT; i++) {
            double time = age / LIFE + (i * 17 % COUNT) / (double) COUNT;
            int cycle = (int) time;
            double flight = time - cycle;
            double angle = rotation + i * GOLDEN_ANGLE + cycle * 1.71;
            if (cycles[i] != cycle) {
                // Equal-area annuli give the rim and the center the same number of glints per block.
                double radius = RADIUS * Math.sqrt((i + .5) / COUNT);
                feet[i] = ground(player, center.add(radius * Math.cos(angle), 0, radius * Math.sin(angle)));
                cycles[i] = cycle;
            }
            Vec3 foot = feet[i];
            if (foot == null) continue;
            double dx = foot.x - center.x, dz = foot.z - center.z;
            if (dx * dx + dz * dz > RADIUS * RADIUS) continue;
            double height = .06 + flight * (.74 + .42 * ((i + cycle) % 5));
            double size = .105 + .04 * ((i + cycle) % 4) + .07 * flight;
            Vec3 point = foot.add(0, height, 0);
            double opacity = Math.sin(Math.PI * flight) * strength
                    * Math.min(1, Math.max(0, (frame.camera.distanceToSqr(point) - .5) / 2.6));
            if (i % 4 == 3 && age > ExcaliburChant.PREPARE_TICKS) {
                double wake = Math.min(1, (age - ExcaliburChant.PREPARE_TICKS) / 18.0);
                Vec3 head = gatheringPoint(foot, center, flight);
                point = point.lerp(head, wake);
                if (wake > .95 && opacity > .08) {
                    Vec3 tail = gatheringPoint(foot, center, Math.max(0, flight - .15));
                    Vec3 mid = gatheringPoint(foot, center, Math.max(0, flight - .06));
                    frame.stroke(tail, mid, .012, 0xffca5c, .24 * opacity);
                    frame.stroke(mid, head, .018, 0xffec9e, .38 * opacity);
                }
            }
            double twinkle = .72 + .28 * Math.cos(2 * angle + age * .23);
            frame.chargeSpark(point, size, angle + .6 * flight, i % 3 == 0, opacity * twinkle);
            // The guide's little ivory flecks float above the darker floor with no long tails.
            double offset = .36 * (1 - flight);
            Vec3 fleck = point.lerp(center.add(0, 2.40, 0), .17 + .19 * flight)
                    .add(offset * Math.sin(angle), .14, offset * Math.cos(angle));
            frame.chargeSpark(fleck, size * .66, -angle, (i & 1) == 0, opacity * (.94 - .42 * twinkle));
        }
    }

    /** A short arc leaves its own patch of terrain, then curls upward towards the raised weapon. */
    private static Vec3 gatheringPoint(Vec3 foot, Vec3 center, double t) {
        double x = foot.x - center.x, z = foot.z - center.z;
        double a = t * t * 1.45, c = Math.cos(a), s = Math.sin(a);
        double pull = t * t * (3 - 2 * t);
        return new Vec3(center.x + (x * c - z * s) * (1 - pull),
                foot.y + .07 + (center.y + 1.92 - foot.y) * pull + .30 * Math.sin(Math.PI * t),
                center.z + (x * s + z * c) * (1 - pull));
    }

    private Vec3 ground(Player player, Vec3 position) {
        if (terrain != null) {
            double y = terrain.heightAt(position);
            if (y <= position.y + 1.05 && y >= position.y - 12) return new Vec3(position.x, y, position.z);
        }
        var hit = player.level().clip(new ClipContext(position.add(0, 1.05, 0), position.add(0, -12, 0),
                ClipContext.Block.COLLIDER, ExcaliburLake.supported(player) ? ClipContext.Fluid.WATER : ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.BLOCK && !hit.isInside() ? hit.getLocation() : null;
    }
}

package dev.starcrown;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** A horizontal ray at launch grade. Hills intersect the core, never steer it. */
final class ExcaliburGroundPath {
    static final int RANGE = 64;
    static final double STEP = .5, CORE_HEIGHT = .96;
    // A narrow launch at the caster opens into a 15-block wave. The terrain
    // sweep and the luminous banks share the same horizontal envelope.
    static final double HALF_WIDTH = 7.5;
    static final int SHOULDER_HEIGHT = 6, CREST_HEIGHT = 9;

    static double expansion(double distance) {
        double u = Mth.clamp((distance - 1) / 8, 0., 1.);
        return u * u * (3 - 2 * u);
    }

    static double halfWidth(double distance) {
        return Mth.lerp(expansion(distance), 1.1, HALF_WIDTH);
    }

    final Vec3 start, end, forward;
    final double length;

    ExcaliburGroundPath(Vec3 start, Vec3 end) {
        this.start = start;
        this.end = end;
        length = end.subtract(start).horizontalDistance();
        forward = new Vec3(end.x - start.x, 0, end.z - start.z).normalize();
    }

    @Nullable static ExcaliburGroundPath trace(ServerPlayer p) {
        var level = p.serverLevel();
        Vec3 feet = p.position();
        if (!level.isAreaLoaded(p.blockPosition(), 1) || !level.getWorldBorder().isWithinBounds(p.blockPosition())) return null;
        var floor = level.clip(new ClipContext(feet.add(0, .22, 0), feet.add(0, -8.01, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, p));
        if (floor.getType() != HitResult.Type.BLOCK || floor.isInside() || floor.getDirection() != Direction.UP) return null;
        double yaw = Math.toRadians(p.getYRot());
        Vec3 start = floor.getLocation(), dir = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        Vec3 end = start;
        for (double distance = STEP; distance <= RANGE; distance += STEP) {
            Vec3 at = start.add(dir.scale(distance));
            BlockPos cell = BlockPos.containing(at);
            if (!level.getWorldBorder().isWithinBounds(cell) || !level.isAreaLoaded(cell, 1)) break;
            // An inside hit is valid. The lower edge can still touch a one-block step down.
            var support = level.clip(new ClipContext(at.add(0, CORE_HEIGHT, 0), at.add(0, -1.01, 0),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, p));
            if (support.getType() != HitResult.Type.BLOCK) break;
            end = at;
        }
        return end == start ? null : new ExcaliburGroundPath(start, end);
    }

    static double reach(double age) {
        double x = Mth.clamp(age / ExcaliburEffects.IMPACT_DELAY_TICKS, 0., 1.);
        return .05 + .95 * x * x * (3 - 2 * x);
    }

    Vec3 core(double s) {
        return start.lerp(end, s).add(0, CORE_HEIGHT, 0);
    }

    BlockHitResult impact() {
        return new BlockHitResult(end, Direction.UP, BlockPos.containing(end.x, end.y - .0001, end.z), false);
    }
}

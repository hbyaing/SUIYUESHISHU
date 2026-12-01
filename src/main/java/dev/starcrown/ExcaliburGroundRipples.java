package dev.starcrown;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;

/** Cache horizontal collision surfaces beneath a cast and merge coplanar half-blocks for one shader pass. */
final class ExcaliburGroundRipples {
    private static final int RANGE = 7, WIDTH = 2 * (2 * RANGE + 1), PROBES_PER_TICK = 24, MAX_PATCHES = 256;
    private static final double NONE = Double.NEGATIVE_INFINITY;
    private static final List<Offset> OFFSETS = offsets();
    private final Cell[] cells = new Cell[256];
    private final double[] surface = new double[WIDTH * WIDTH];
    private final List<Patch> mesh = new ArrayList<>();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private long lastTick = Long.MIN_VALUE;
    private int originX, originZ, layer;

    private record Offset(int x, int z) {}
    private record Patch(double x0, double z0, double x1, double z1, double y) {}

    private static final class Cell {
        final double[] height = new double[4];
        int x, z, layer;
        long checked = Long.MIN_VALUE;
    }

    private static List<Offset> offsets() {
        var out = new ArrayList<Offset>();
        for (int z = -RANGE; z <= RANGE; z++) {
            for (int x = -RANGE; x <= RANGE; x++) {
                // Keep every column the radius-6.8 disk can touch anywhere inside the central block.
                int dx = Math.max(0, Math.abs(x) - 1), dz = Math.max(0, Math.abs(z) - 1);
                if (dx * dx + dz * dz <= 47) out.add(new Offset(x, z));
            }
        }
        out.sort(Comparator.comparingInt(o -> o.x * o.x + o.z * o.z));
        return List.copyOf(out);
    }

    void draw(ExcaliburVisuals.Frame f, Player player, Vec3 center, float age) {
        long now = player.level().getGameTime();
        if (now != lastTick) update(player, center, now);
        int phase = Mth.clamp(Math.round(age * 64), 0, 65535);
        // R/G encode fractional cast ticks, B the early spiral and A the later sky-column footprint.
        double chant = age - ExcaliburChant.PREPARE_TICKS;
        double spiral = rise(chant / 44) * (1 - rise((chant - ExcaliburChant.LAST_LINE_TICK) / 15));
        double sky = rise((chant - ExcaliburChant.LAST_LINE_TICK) / 1.8)
                * (1 - rise((chant - ExcaliburChant.NAME_START_TICK) / 5));
        int color = (phase << 8) | (int)(255 * spiral);
        int glow = (int)(255 * sky);
        for (Patch patch : mesh) {
            vertex(f, center, patch.x0, patch.z0, patch.y, color, glow);
            vertex(f, center, patch.x0, patch.z1, patch.y, color, glow);
            vertex(f, center, patch.x1, patch.z1, patch.y, color, glow);
            vertex(f, center, patch.x1, patch.z0, patch.y, color, glow);
        }
    }

    private static double rise(double t) {
        return Mth.smoothstep(Mth.clamp(t, 0, 1));
    }

    private static void vertex(ExcaliburVisuals.Frame f, Vec3 center, double x, double z, double y, int color, int glow) {
        f.vertex(new Vec3(x, y + .018, z), (float)(x - center.x), (float)(z - center.z), color, glow);
    }

    private static int slot(int x, int z) { return (x & 15) | (z & 15) << 4; }

    double heightAt(Vec3 point) {
        int x = Mth.floor(point.x), z = Mth.floor(point.z);
        Cell c = cells[slot(x, z)];
        if (c == null || c.x != x || c.z != z || c.layer != layer) return NONE;
        return c.height[(point.x - x >= .5 ? 1 : 0) + (point.z - z >= .5 ? 2 : 0)];
    }

    private void update(Player player, Vec3 center, long now) {
        int x = Mth.floor(center.x), z = Mth.floor(center.z), y = Mth.floor(center.y + .15);
        boolean changed = lastTick == Long.MIN_VALUE || originX != x || originZ != z || layer != y;
        originX = x;
        originZ = z;
        layer = y;
        lastTick = now;
        int probes = 0;
        var context = CollisionContext.of(player);
        for (Offset o : OFFSETS) {
            int wx = x + o.x, wz = z + o.z, slot = slot(wx, wz);
            Cell c = cells[slot];
            if (c == null) cells[slot] = c = new Cell();
            boolean known = c.checked != Long.MIN_VALUE && c.x == wx && c.z == wz && c.layer == y;
            if (known && now - c.checked < 12) continue;
            double a = c.height[0], b = c.height[1], d = c.height[2], e = c.height[3];
            c.x = wx;
            c.z = wz;
            c.layer = y;
            c.checked = now;
            sample(player, context, c);
            changed |= !known || a != c.height[0] || b != c.height[1] || d != c.height[2] || e != c.height[3];
            if (++probes == PROBES_PER_TICK) break;
        }
        if (changed) rebuild();
    }

    private void sample(Player player, CollisionContext context, Cell c) {
        Arrays.fill(c.height, NONE);
        var level = player.level();
        if (!level.hasChunkAt(pos.set(c.x, layer, c.z))) return;
        for (int y = layer + 1; y >= layer - 3; y--) {
            pos.set(c.x, y, c.z);
            var shape = level.getBlockState(pos).getCollisionShape(level, pos, context);
            if (shape.isEmpty()) continue;
            if (shape == Shapes.block()) {
                for (int i = 0; i < 4; i++) if (c.height[i] == NONE) c.height[i] = y + 1;
                break;
            }
            for (AABB box : shape.toAabbs()) {
                // Only paint a complete half-cell supported by this tread. Rails and thin fences leave gaps.
                for (int i = 0; i < 4; i++) {
                    double x = .5 * (i & 1), z = .5 * (i >> 1);
                    if (box.minX <= x && box.maxX >= x + .5 && box.minZ <= z && box.maxZ >= z + .5) {
                        c.height[i] = Math.max(c.height[i], y + box.maxY);
                    }
                }
            }
        }
        for (int i = 0; i < 4; i++) {
            if (c.height[i] > layer + 1.51 || c.height[i] < layer - 1.51) c.height[i] = NONE;
        }
    }

    private void rebuild() {
        Arrays.fill(surface, NONE);
        int left = originX - RANGE, top = originZ - RANGE;
        for (Offset o : OFFSETS) {
            int x = originX + o.x, z = originZ + o.z;
            Cell c = cells[slot(x, z)];
            if (c == null || c.checked == Long.MIN_VALUE || c.x != x || c.z != z || c.layer != layer) continue;
            int at = 2 * (x - left) + 2 * (z - top) * WIDTH;
            for (int i = 0; i < 4; i++) surface[at + (i & 1) + (i >> 1) * WIDTH] = c.height[i];
        }
        mesh.clear();
        for (int z = 0; z < WIDTH; z++) {
            for (int x = 0; x < WIDTH; x++) {
                int at = z * WIDTH + x;
                double y = surface[at];
                if (y == NONE) continue;
                int right = x + 1, bottom = z + 1;
                while (right < WIDTH && surface[z * WIDTH + right] == y) right++;
                while (bottom < WIDTH) {
                    int run = x;
                    while (run < right && surface[bottom * WIDTH + run] == y) run++;
                    if (run != right) break;
                    bottom++;
                }
                for (int row = z; row < bottom; row++) Arrays.fill(surface, row * WIDTH + x, row * WIDTH + right, NONE);
                mesh.add(new Patch(left + .5*x, top + .5*z, left + .5*right, top + .5*bottom, y));
            }
        }
        if (mesh.size() > MAX_PATCHES) {
            mesh.sort(Comparator.comparingDouble(p -> Math.hypot((p.x0 + p.x1) * .5 - originX - .5,
                    (p.z0 + p.z1) * .5 - originZ - .5)));
            mesh.subList(MAX_PATCHES, mesh.size()).clear();
        }
    }
}

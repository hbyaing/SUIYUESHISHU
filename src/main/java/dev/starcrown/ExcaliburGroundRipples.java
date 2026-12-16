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
        if (f.pack) {
            nativeRipples(f, center, age, spiral, sky);
            return;
        }
        int color = (phase << 8) | (int)(255 * spiral);
        int glow = (int)(255 * sky);
        for (Patch patch : mesh) {
            vertex(f, center, patch.x0, patch.z0, patch.y, color, glow);
            vertex(f, center, patch.x0, patch.z1, patch.y, color, glow);
            vertex(f, center, patch.x1, patch.z1, patch.y, color, glow);
            vertex(f, center, patch.x1, patch.z0, patch.y, color, glow);
        }
    }

    // Native materials need genuine color, opacity and atlas UV, not the old shader's
    // R/G tick counter and world-space UVs. Retain its 2.35-block spacing, travelling fronts,
    // rotating invocation tile and eight sky-column spokes on the same cached ground surfaces.
    private static final int SEGMENTS = 72;
    private static final double TAU = 2 * Math.PI;
    private final Clip clip = new Clip();
    private void nativeRipples(ExcaliburVisuals.Frame f, Vec3 center, float age, double spiral, double sky) {
        double wake = rise(age / 7), front = .52 + .125 * age;
        if (wake < .006) return;
        if (spiral > .01) {
            double turn = age * .023, c = Math.cos(turn), s = Math.sin(turn);
            double span = 6.7 - 2.4 * rise((age - 10) / 103);
            for (var patch : mesh) {
                clip.rect(patch.x0-center.x, patch.z0-center.z, patch.x1-center.x, patch.z1-center.z);
                clip.plane(c,s,span); clip.plane(-c,-s,span);
                clip.plane(-s,c,span); clip.plane(s,-c,span);
                for (int i = 0; i < 12 && clip.n != 0; i++) clip.plane(DISK_X[i],DISK_Z[i],6.6);
                // Clip before assigning UVs or the rotating decal will sample adjacent atlas artwork.
                int alpha = (int)(83 * spiral * wake);
                for (int i = 1; i + 1 < clip.n; i++) {
                    spiralVertex(f, center, patch.y, 0, c,s,span,alpha);
                    spiralVertex(f, center, patch.y, i, c,s,span,alpha);
                    spiralVertex(f, center, patch.y, i+1, c,s,span,alpha);
                    spiralVertex(f, center, patch.y, i+1, c,s,span,alpha);
                }
            }
        }

        for (int wave = Math.max(0, (int)Math.floor((front - 7.1) / 2.35)); ; wave++) {
            double r = front - wave * 2.35;
            if (r < .14) break;
            if (r > 7.1) continue;
            double width = .22 - .09 * r / 6.8;
            double h = crestRadius(r,0,age);
            for (int i=1; i<=SEGMENTS; i++) {
                double a = (i-1)*TAU/SEGMENTS, b = i*TAU/SEGMENTS, next = crestRadius(r,b,age);
                double mid = (h+next)*.5, fade = rise((mid-.36)/.34)*(1-rise((mid-5.45)/1.35))*wake;
                if (fade > .006) {
                    double pulse = .62 + .38*Math.sin(a*2 - mid*.43 + age*.030);
                    double ca = Math.cos(a), sa = Math.sin(a), cb = Math.cos(b), sb = Math.sin(b);
                    band(f,center,ca*(h-width),sa*(h-width),cb*(next-width),sb*(next-width),
                            cb*(next+width),sb*(next+width),ca*(h+width),sa*(h+width),
                            0xffbb48, fade*(.36+.47*pulse));
                }
                h = next;
            }
        }
        if (sky > .006) {
            for (int i=0; i<8; i++) {
                double a=i*TAU/8, tip=3.7+2.7*Math.sin(5*a+.63);
                for(int j=0;j<12;j++) {
                    double t=j/12.0,e=(j+1)/12.0,r0=.38+(tip-.38)*t,r1=.38+(tip-.38)*e;
                    double aa=a+.09*Math.sin(3*a+.27*r0),bb=a+.09*Math.sin(3*a+.27*r1);
                    double w=.06+.10*t;
                    band(f,center,r0*Math.cos(aa-w),r0*Math.sin(aa-w),r1*Math.cos(bb-w),r1*Math.sin(bb-w),
                            r1*Math.cos(bb+w),r1*Math.sin(bb+w),r0*Math.cos(aa+w),r0*Math.sin(aa+w),
                            0xffdb71, sky*(1-t)*(.62+.32*Math.cos(r0*2.9-age*.32)));
                }
            }
        }
    }

    private static double crestRadius(double r,double a,double age) {
        return r-(.11+.028*r)*Math.sin(3*a+.72*r-.039*age)-.12*Math.sin(5*a-.43*r+.021*age);
    }

    private void band(ExcaliburVisuals.Frame f, Vec3 center,double ax,double az,double bx,double bz,
                      double cx,double cz,double dx,double dz,int color,double alpha) {
        ax+=center.x; bx+=center.x; cx+=center.x; dx+=center.x;
        az+=center.z; bz+=center.z; cz+=center.z; dz+=center.z;
        double y=heightAt(ax,az);
        // Never span a void, wall or stair riser, even when two corner samples are coplanar.
        if (!Double.isFinite(y) || y!=heightAt(bx,bz) || y!=heightAt(cx,cz) || y!=heightAt(dx,dz)
                || y!=heightAt((ax+bx+cx+dx)*.25,(az+bz+cz+dz)*.25)) return;
        y+=.023;
        f.quad(0,new Vec3(ax,y,az),new Vec3(bx,y,bz),new Vec3(cx,y,cz),new Vec3(dx,y,dz),color,alpha);
    }

    private void spiralVertex(ExcaliburVisuals.Frame f,Vec3 center,double y,int index,double c,double s,
                              double span,int alpha) {
        double x=clip.x[index],z=clip.z[index];
        float u=(float)((128.5+127*(.5+(c*x+s*z)/(2*span)))/512);
        float v=(float)((128.5+127*(.5+(-s*x+c*z)/(2*span)))/512);
        f.vertex(new Vec3(center.x+x,y+.019,center.z+z),u,v,0xeaa94a,alpha);
    }

    private static final double[] DISK_X = new double[12], DISK_Z = new double[12];
    static {
        for(int i=0;i<12;i++) { DISK_X[i]=Math.cos(i*TAU/12); DISK_Z[i]=Math.sin(i*TAU/12); }
    }
    /** Per-caster scratch for a rectangle clipped by four UV edges and a twelve-sided radius. */
    private static final class Clip {
        double[] x=new double[24], z=new double[24], u=new double[24], v=new double[24];
        int n;
        void rect(double x0,double z0,double x1,double z1) {
            n=4; x[0]=x[1]=x0; x[2]=x[3]=x1; z[0]=z[3]=z0; z[1]=z[2]=z1;
        }
        void plane(double a,double b,double cap) {
            if(n==0) return;
            int count=0; double px=x[n-1],pz=z[n-1],dp=px*a+pz*b-cap;
            for(int i=0;i<n;i++) {
                double qx=x[i],qz=z[i],dq=qx*a+qz*b-cap;
                if ((dp<=0)!=(dq<=0)) {
                    double t=dp/(dp-dq); u[count]=px+(qx-px)*t; v[count++]=pz+(qz-pz)*t;
                }
                if(dq<=0) { u[count]=qx; v[count++]=qz; }
                px=qx; pz=qz; dp=dq;
            }
            double[] swap=x; x=u; u=swap; swap=z; z=v; v=swap; n=count;
        }
    }

    private static double rise(double t) {
        return Mth.smoothstep(Mth.clamp(t, 0, 1));
    }

    private static void vertex(ExcaliburVisuals.Frame f, Vec3 center, double x, double z, double y, int color, int glow) {
        // This layer uses neither vanilla overlays nor a light map. Carry the
        // camera in the local patch frame at 1/256 block precision. The four
        // nearest casters can share one batch without swapping uniforms.
        f.out.vertex(f.pose, (float)(x - f.camera.x), (float)(y + .023 - f.camera.y), (float)(z - f.camera.z))
                .color(color >> 16 & 255, color >> 8 & 255, color & 255, glow)
                .uv((float)(x - center.x), (float)(z - center.z))
                .overlayCoords((int)Math.round((f.camera.x-center.x)*256), (int)Math.round((f.camera.z-center.z)*256))
                .uv2((int)Math.round((f.camera.y-y-.023)*256), 0).normal(0, 1, 0).endVertex();
    }

    private static int slot(int x, int z) { return (x & 15) | (z & 15) << 4; }

    double heightAt(Vec3 point) {
        return heightAt(point.x, point.z);
    }

    private double heightAt(double px, double pz) {
        int x = Mth.floor(px), z = Mth.floor(pz);
        Cell c = cells[slot(x, z)];
        if (c == null || c.x != x || c.z != z || c.layer != layer) return NONE;
        return c.height[(px - x >= .5 ? 1 : 0) + (pz - z >= .5 ? 2 : 0)];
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
            var shape = ExcaliburLake.tread(level.getBlockState(pos), level, pos, context);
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

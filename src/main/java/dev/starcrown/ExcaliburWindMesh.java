package dev.starcrown;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;

/** Shared air ribbons. Positions are in exactly one space per batch, hand-local or world. */
final class ExcaliburWindMesh {
    static final double TAU = Math.PI * 2.0;
    static final int THREAD=0, BRUSH=1, SAIL=2, WISP=3, PUFF=4, DASH=5, HAZE=6, FLAKE=7;
    // Rows above the atlas select procedural materials in the wind pass only.
    static final int CREST=8, AURA=9, CHIP=10, FLUX=11;
    static final int WHITE=0xf9ffff, FOAM=0xd6f7ff, ICE=0x97e4f4, CYAN=0x5ac3d9,
            DEEP=0x367e9c, HONEY=0xffda8c;
    private static final ResourceLocation ATLAS = new ResourceLocation(StarcrownDoll.ID, "textures/effect/excalibur_wind.png");
    static final RenderType AIR = ExcaliburWorldLight.wind(ATLAS);
    private static final RenderType NATIVE = RenderType.entityTranslucent(ATLAS, false);
    final ExcaliburVisuals.Frame f;
    final Vec3 eye;

    ExcaliburWindMesh(MultiBufferSource buffers,boolean resolved) {
        f = new ExcaliburVisuals.Frame(buffers, AIR, resolved ? AIR : NATIVE);
        eye = Vec3.ZERO;
    }

    ExcaliburWindMesh(RenderLevelStageEvent event) {
        f = new ExcaliburVisuals.Frame(event, AIR);
        eye = f.camera;
    }

    static double sat(double x) { return Math.max(0, Math.min(1, x)); }
    static double ease(double x) { x = sat(x); return x*x*(3 - 2*x); }
    static double wave(double x) { return Math.sin(Math.PI * sat(x)); }
    static double frac(double x) { return x - Math.floor(x); }
    static double seed(int n) {
        int z = n * 0x9e3779b9 + 0x72ca1f33;
        z = (z ^ (z >>> 16)) * 0x7feb352d;
        z = (z ^ (z >>> 15)) * 0x846ca68b;
        return ((z ^ (z >>> 16)) & 0x7fffffff) / 2147483648.0;
    }
    static Vec3 perpendicular(Vec3 d) {
        return d.cross(Math.abs(d.y) < .92 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
    }
    static Vec3 radial(Vec3 u, Vec3 v, double a) { return u.scale(Math.cos(a)).add(v.scale(Math.sin(a))); }

    private int opacity(double a) { return Mth.clamp((int)(a * 255 + .5), 0, 255); }
    private static float u(int tile,double s) { return (float)(((tile & 3) * 256 + 1.5 + 253 * s) / 1024.0); }
    private static float v(int tile,int side) { return (float)(((tile >> 2) * 256 + 1.5 + 253 * side) / 512.0); }

    /** The two rails may fold around a cylinder independently. UVs run continuously across all segments. */
    final class Strip {
        final int tile, color;
        Vec3 a,b;
        float lastU;
        int alpha;
        Strip(int tile, int color) { this.tile=tile; this.color=color; }
        void push(Vec3 mid, Vec3 half, double s, double density) {
            edge(mid.subtract(half),mid.add(half),s,density);
        }
        void edge(Vec3 left, Vec3 right, double s, double density) {
            float at=u(tile,s);
            // Collapse the rails before the last sample. The shader then softens
            // the remaining coverage even when the strip crosses the near plane.
            double edge = ease(Math.min(s, 1-s) * 7.);
            if (edge < 1) {
                Vec3 center = left.lerp(right,.5);
                double radius = .16 + .84 * Math.sqrt(edge);
                left = center.lerp(left,radius);
                right = center.lerp(right,radius);
            }
            int next=opacity(density*(.1+.9*edge));
            if (a!=null && (alpha!=0 || next!=0)) {
                f.vertex(a,lastU,v(tile,0),color,alpha);
                f.vertex(left,at,v(tile,0),color,next);
                f.vertex(right,at,v(tile,1),color,next);
                f.vertex(b,lastU,v(tile,1),color,alpha);
            }
            a=left;b=right;alpha=next;lastU=at;
        }
    }
    Strip strip(int tile, int color) { return new Strip(tile,color); }

    void patch(int tile, Vec3 p, Vec3 x, Vec3 y, int color, double alpha) {
        int a = opacity(alpha);
        if(a==0)return;
        f.vertex(p.subtract(x).subtract(y),u(tile,0),v(tile,0),color,a);
        f.vertex(p.add(x).subtract(y),u(tile,1),v(tile,0),color,a);
        f.vertex(p.add(x).add(y),u(tile,1),v(tile,1),color,a);
        f.vertex(p.subtract(x).add(y),u(tile,0),v(tile,1),color,a);
    }
    void cloud(int tile, Vec3 p, double length, double width, double a, int color, double density) {
        double c=Math.cos(a), s=Math.sin(a);
        patch(tile,p,f.right.scale(c*length).add(f.up.scale(s*length)),
                f.up.scale(c*width).subtract(f.right.scale(s*width)),color,density);
    }
    void fleck(Vec3 p, Vec3 move, double width, int color, double density) {
        if(move.lengthSqr()<1e-10 || density<.002)return;
        Vec3 edge=f.side(p,move);
        patch(DASH,p,move,edge.scale(width),color,density);
    }
}

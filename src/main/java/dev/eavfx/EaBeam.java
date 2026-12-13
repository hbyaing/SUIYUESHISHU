package dev.eavfx;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.IOException;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RegisterShadersEvent;

/** Two depth-tested, colour-only batches. Both render paths use the same open strips and atlas. */
public final class EaBeam extends RenderType {
    private static final ResourceLocation ATLAS = new ResourceLocation("starcrown_ea", "textures/effect/ea_release.png");
    private static ShaderInstance paint, glow;
    private static final RenderType PAINT = layer(false), GLOW = layer(true);
    private static final RenderType PACK = RenderType.entityTranslucentEmissive(ATLAS);
    private static final RenderType PACK_INK = RenderType.entityTranslucent(ATLAS);
    private static final MultiBufferSource.BufferSource INK = MultiBufferSource.immediate(new BufferBuilder(262144));
    private static final MultiBufferSource.BufferSource LIGHT = MultiBufferSource.immediate(new BufferBuilder(131072));

    private EaBeam() {
        super("ea_release_unused", DefaultVertexFormat.POSITION_COLOR_TEX, VertexFormat.Mode.QUADS,
                256, false, false, ()->{}, ()->{});
    }

    private static RenderType layer(boolean additive) {
        return create(additive ? "ea_release_light" : "ea_release_ink", DefaultVertexFormat.POSITION_COLOR_TEX,
                VertexFormat.Mode.QUADS, 262144, false, false,
                CompositeState.builder().setShaderState(new ShaderStateShard(() -> additive ? glow : paint))
                        .setTextureState(new TextureStateShard(ATLAS, true, false))
                        .setTransparencyState(additive ? ADDITIVE_TRANSPARENCY : TRANSLUCENT_TRANSPARENCY)
                        .setCullState(NO_CULL).setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(COLOR_WRITE).createCompositeState(false));
    }

    public static void registerShader(RegisterShadersEvent event) throws IOException {
        paint = glow = null;
        event.registerShader(new ShaderInstance(event.getResourceProvider(), new ResourceLocation("starcrown_ea", "beam"),
                DefaultVertexFormat.POSITION_COLOR_TEX), s -> paint=s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), new ResourceLocation("starcrown_ea", "beam_glow"),
                DefaultVertexFormat.POSITION_COLOR_TEX), s -> glow=s);
    }

    static boolean available() { return paint != null && glow != null; }

    static void draw(PoseStack pose, Vec3 origin, Vec3 axis, Vec3 side, Vec3 up, EaFrame frame, boolean pack) {
        paint(pose,frame.blastAge(),pack,(ink,light)->
                new EaRelease(pose, origin, axis, side, up, frame, pack, ink, light).draw());
    }

    static void paint(PoseStack pose,float age,boolean pack,java.util.function.BiConsumer<Brush,Brush> painter) {
        RenderType body = pack ? PACK_INK : PAINT, emission = pack ? PACK : GLOW;
        if (!pack) {
            paint.safeGetUniform("Time").set(age * .05f);
            glow.safeGetUniform("Time").set(age * .05f);
        }
        var ink = new Brush(INK.getBuffer(body), pose.last(), pack);
        var light = new Brush(LIGHT.getBuffer(emission), pose.last(), pack);
        painter.accept(ink,light);
        INK.endBatch(body);
        LIGHT.endBatch(emission);
    }

    // The V values are the row order in tools/fate/ea_release_atlas.py.
    static final int FIRE=0, WIND=1, RIFT=2, EDGE=3, SPARK=4, STAR=5, SHARD=6, HAZE=7;

    /** One pair of joined edges per station. Never connect the last station to the first. */
    static final class Brush {
        private final VertexConsumer out;
        private final PoseStack.Pose transform;
        private final boolean pack;
        private Vec3 lo, hi;
        private float s, opacity;
        private int color;

        Brush(VertexConsumer out, PoseStack.Pose transform, boolean pack) {
            this.out=out;
            this.transform=transform;
            this.pack=pack;
        }

        void start(Vec3 p, Vec3 w, double u, int rgb, double a) {
            lo=p.subtract(w); hi=p.add(w); s=(float)u; color=rgb; opacity=(float)a;
        }

        void to(int material, Vec3 p, Vec3 w, double u, int rgb, double a) {
            Vec3 l=p.subtract(w), h=p.add(w);
            if (opacity>.002f || a>.002) {
                Vec3 n=pack ? l.subtract(lo).cross(w).normalize() : Vec3.ZERO;
                float bottom=(material+.002f)/8, top=(material+.998f)/8;
                vertex(lo,n,s,bottom,color,opacity);
                vertex(l,n,(float)u,bottom,rgb,(float)a);
                vertex(h,n,(float)u,top,rgb,(float)a);
                vertex(hi,n,s,top,color,opacity);
            }
            lo=l; hi=h; s=(float)u; color=rgb; opacity=(float)a;
        }

        void quad(int material, Vec3 p, Vec3 x, Vec3 y, int rgb, double a) {
            if (a<.003) return;
            start(p.subtract(x),y,.0005,rgb,a);
            to(material,p.add(x),y,.9995,rgb,a);
        }

        private void vertex(Vec3 p, Vec3 n, float u, float v, int rgb, float a) {
            int r=rgb>>16 & 255, g=rgb>>8 & 255, b=rgb & 255;
            a=Math.max(0,Math.min(1,a));
            if (pack) {
                WeaponPackGeometry.put(out,transform,p,n,u,v,r/255f,g/255f,b/255f,a);
            } else {
                out.vertex(transform.pose(),(float)p.x,(float)p.y,(float)p.z)
                        .color(r,g,b,(int)(a*255+.5f)).uv(u,v).endVertex();
            }
        }
    }
}

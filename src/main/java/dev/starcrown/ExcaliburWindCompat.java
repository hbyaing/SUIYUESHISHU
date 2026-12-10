package dev.starcrown;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.ForgeRenderTypes;

/** Invisible Air retains its baked, animated contours but not a solid-white silhouette. */
public final class ExcaliburWindCompat {
    private ExcaliburWindCompat() {}

    private static final RenderType ORIGINAL = ForgeRenderTypes.ITEM_LAYERED_TRANSLUCENT.get();
    private static final RenderType WIND = RenderType.entityTranslucent(TextureAtlas.LOCATION_BLOCKS, false);

    public static boolean translucentHand(ItemStack stack) {
        return stack.getItem() instanceof ExcaliburItem && ExcaliburItem.isConcealed(stack)
                && ShaderPackCompat.active();
    }

    private static boolean held(ItemDisplayContext display) {
        return display.firstPerson() || display == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                || display == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
    }

    public static boolean skipShadow(ItemStack stack, ItemDisplayContext display) {
        return held(display) && translucentHand(stack) && ShaderPackCompat.shadowPass();
    }

    public static RenderType material(RenderType type, ItemStack stack, ItemDisplayContext display) {
        // Forge's name in the wind OBJ resolves to ITEM_LAYERED_TRANSLUCENT. No other items,
        // actual sword blades, inventory icons or the no-pack render path are changed.
        return type == ORIGINAL && held(display) && translucentHand(stack) ? WIND : type;
    }

    public static MultiBufferSource buffers(MultiBufferSource source, ItemStack stack, ItemDisplayContext display,
                                            int packedLight) {
        if (!held(display) || !translucentHand(stack)) return source;
        boolean nearHand = display.firstPerson();
        return type -> type == WIND ? new Contour(source.getBuffer(type), nearHand, packedLight)
                : source.getBuffer(type);
    }

    // The pack still handles blending, depth and fog. Even when the optional late-hand routing
    // is unavailable, broad head-on polys have almost no fill, with only a cool grazing edge.
    static float coverage(float facing, float distance, boolean nearHand) {
        float rim = 1 - (float)Mth.smoothstep(Mth.clamp(facing, 0, 1));
        float fade = nearHand ? .22f + .78f * (float)Mth.smoothstep(Mth.clamp((distance - .10f) / .30f, 0, 1)) : 1;
        return (.08f + (.30f * rim * rim)) * fade;
    }

    private static final class Contour implements VertexConsumer {
        final VertexConsumer out;
        final boolean nearHand;
        final int sceneBlock, sceneSky;
        double x, y, z;
        int r, g, b, a, block, sky, overlayU, overlayV;
        float u, v, nx, ny, nz;

        Contour(VertexConsumer out, boolean nearHand, int packedLight) {
            this.out = out;
            this.nearHand = nearHand;
            sceneBlock = packedLight & 65535;
            sceneSky = packedLight >>> 16;
        }

        @Override public VertexConsumer vertex(double x, double y, double z) {
            this.x = x; this.y = y; this.z = z; return this;
        }
        @Override public VertexConsumer color(int r, int g, int b, int a) {
            this.r = r; this.g = g; this.b = b; this.a = a; return this;
        }
        @Override public VertexConsumer uv(float u, float v) {
            this.u = u; this.v = v; return this;
        }
        @Override public VertexConsumer overlayCoords(int u, int v) {
            overlayU = u; overlayV = v; return this;
        }
        @Override public VertexConsumer uv2(int u, int v) {
            block = Math.min(u, sceneBlock); sky = Math.min(v, sceneSky); return this;
        }
        @Override public VertexConsumer normal(float x, float y, float z) {
            nx = x; ny = y; nz = z; return this;
        }
        @Override public void endVertex() {
            float distance = (float)Math.sqrt(x*x + y*y + z*z);
            float normal = (float)Math.sqrt(nx*nx + ny*ny + nz*nz);
            float facing = distance * normal > 1e-5f
                    ? Math.abs((float)(nx*x + ny*y + nz*z) / (distance*normal)) : 1;
            int opacity = Math.round(a * coverage(facing, distance, nearHand));
            // Dim the full-bright RGB source as well as limiting the vertex alpha for shader
            // programs which alpha-test before blending. Keep the original atlas UV and normal.
            out.vertex(x, y, z).color(Math.round(r*.68f), Math.round(g*.79f), Math.round(b*.86f), opacity)
                    .uv(u, v).overlayCoords(overlayU, overlayV).uv2(block, sky)
                    .normal(nx, ny, nz).endVertex();
        }
        @Override public void defaultColor(int r, int g, int b, int a) { color(r,g,b,a); }
        @Override public void unsetDefaultColor() { a = 255; }
    }
}

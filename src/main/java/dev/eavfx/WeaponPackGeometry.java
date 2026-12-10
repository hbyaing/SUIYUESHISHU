package dev.eavfx;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.starcrown.StarcrownDoll;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Only stock entity layers and real NEW_ENTITY attributes in the shader-pack paths. */
public final class WeaponPackGeometry {
    public static final ResourceLocation WHITE = new ResourceLocation(StarcrownDoll.ID, "textures/block/white.png");
    public static final RenderType EMISSIVE = RenderType.entityTranslucentEmissive(WHITE);
    public static final RenderType SOLID = RenderType.entityCutoutNoCull(WHITE);
    public static final Vec3 FRONT = new Vec3(0, 0, 1);
    private WeaponPackGeometry() {}

    public static void put(VertexConsumer out, PoseStack.Pose pose, Vec3 p, Vec3 normal,
                           float u, float v, float r, float g, float b, float a) {
        put(out, pose.pose(), (float)p.x, (float)p.y, (float)p.z, u, v, r, g, b, a);
        out.normal(pose.normal(), (float)normal.x, (float)normal.y, (float)normal.z).endVertex();
    }

    public static void put(VertexConsumer out, Matrix4f matrix, Vec3 p, Vec3 normal,
                           float u, float v, float r, float g, float b, float a) {
        put(out, matrix, (float)p.x, (float)p.y, (float)p.z, u, v, r, g, b, a);
        out.normal((float)normal.x, (float)normal.y, (float)normal.z).endVertex();
    }

    public static VertexConsumer put(VertexConsumer out, Matrix4f matrix, float x, float y, float z,
                                     float u, float v, float r, float g, float b, float a) {
        return out.vertex(matrix, x, y, z)
                  .color(Mth.clamp(r, 0, 1), Mth.clamp(g, 0, 1), Mth.clamp(b, 0, 1), Mth.clamp(a, 0, 1))
                  .uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT);
    }

    public static void quad(VertexConsumer out, PoseStack.Pose pose, Vec3 center, Vec3 x, Vec3 y,
                            float u0, float v0, float u1, float v1, int rgb, float alpha) {
        Vec3 normal = x.cross(y).normalize();
        float r=(rgb >> 16 & 255)/255f,g=(rgb >> 8 & 255)/255f,b=(rgb & 255)/255f;
        put(out, pose, center.subtract(x).subtract(y), normal, u0, v1, r,g,b,alpha);
        put(out, pose, center.add(x).subtract(y), normal, u1, v1, r,g,b,alpha);
        put(out, pose, center.add(x).add(y), normal, u1, v0, r,g,b,alpha);
        put(out, pose, center.subtract(x).add(y), normal, u0, v0, r,g,b,alpha);
    }

    public static void stroke(VertexConsumer out, PoseStack.Pose pose, Vec3 a, Vec3 b,
                              Vec3 wa, Vec3 wb, int rgb, float alphaA, float alphaB) {
        Vec3 normal = b.subtract(a).cross(wa).normalize();
        float r=(rgb >> 16 & 255)/255f,g=(rgb >> 8 & 255)/255f,blue=(rgb & 255)/255f;
        put(out, pose, a.subtract(wa), normal, 0, 0, r,g,blue,alphaA);
        put(out, pose, b.subtract(wb), normal, 1, 0, r,g,blue,alphaB);
        put(out, pose, b.add(wb), normal, 1, 1, r,g,blue,alphaB);
        put(out, pose, a.add(wa), normal, 0, 1, r,g,blue,alphaA);
    }

    /** Axes of the current camera in the effect's own pose. Caller can apply view-unit thickness. */
    public static Matrix4f inverseView(PoseStack.Pose pose) {
        Matrix4f view = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose.pose());
        return Math.abs(view.determinant()) > 1e-12f ? view.invert() : new Matrix4f();
    }

    public static Vec3 direction(Matrix4f inverse, float x, float y, float z) {
        var v = inverse.transformDirection(x, y, z, new Vector3f());
        return new Vec3(v.x, v.y, v.z);
    }

    public static Vec3 eye(Matrix4f inverse) {
        var v = inverse.transformPosition(new Vector3f());
        return new Vec3(v.x, v.y, v.z);
    }

    public static float smooth(float t) {
        t=Mth.clamp(t,0,1);
        return t*t*(3-2*t);
    }
}

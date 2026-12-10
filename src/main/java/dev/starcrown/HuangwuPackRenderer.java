package dev.starcrown;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * Huangwu's world geometry for shader packs. It rides the same entity batches and scene
 * depth as any other model, instead of sampling or replacing the pack's framebuffer.
 */
final class HuangwuPackRenderer {
    private static final ResourceLocation WHITE = id("textures/block/white.png");
    private static final ResourceLocation PLASMA = vfx("plasma_sphere_2k");
    private static final ResourceLocation CRIMSON = vfx("crimson_spherical_flow_4k");
    private static final ResourceLocation GLINT = vfx("horizontal_glint_2k");
    private static final ResourceLocation FLASH = vfx("impact_flash_2k");
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 RIGHT = new Vec3(1, 0, 0);
    private static final Vec3 FORWARD = new Vec3(0, 0, 1);
    private static final float TAU = 2 * Mth.PI;
    private static final int CYAN = 0x70E6FF, PALE = 0xE4F7FF, RED = 0xFD194D, ROSE = 0xFFA2CE;
    static final float CHARGE_END = 36f;
    static final float PULL_END = 200f;
    static final float BURST_TICK = 213f;
    static final float VORTEX_END = 239f;

    private HuangwuPackRenderer() {}

    static boolean enabled() {
        return ShaderPackCompat.active() && !ShaderPackCompat.shadowPass()
                && VfxClientConfig.HUANGWU_MODE.get() != VfxClientConfig.HuangwuMode.OFF;
    }

    static boolean charging(MingGuLongEntity dragon, float partial) {
        return dragon.getAnimationKey() == 13 && dragon.getHuangwuAge(partial) < CHARGE_END;
    }

    static Vec3 chargeOffset(MingGuLongEntity dragon, float partial) {
        // Use the exact authored release point; interpolate only the visual body rotation.
        float yaw = Mth.rotLerp(partial, dragon.yBodyRotO, dragon.yBodyRot);
        return dragon.getHuangwuChargePosition().subtract(dragon.position())
                .yRot((dragon.yBodyRot - yaw) * Mth.DEG_TO_RAD);
    }

    static void charge(MingGuLongEntity dragon, float partial, PoseStack pose, MultiBufferSource buffers) {
        float ticks = dragon.getHuangwuAge(partial);
        float fade = smooth(ticks / 3f);
        if (fade <= .001f) return;
        float time = ticks / 20f;
        float scale = (.20f + .95f * smooth(ticks / 30f)) * (1 + .035f * Mth.sin(time * 4f));
        Vec3 anchor = chargeOffset(dragon, partial);
        pose.pushPose();
        try {
            pose.translate(anchor.x, anchor.y, anchor.z);
            pose.mulPose(Axis.YP.rotation(time * 1.7f));
            var matrix = pose.last();
            sphere(buffers.getBuffer(RenderType.entitySolid(PLASMA)), matrix, .49f * scale, PALE, 1, LightTexture.FULL_BRIGHT);
            var glow = glow(buffers, WHITE);
            float phase = time * 4.25f;
            spiral(glow, matrix, phase, 4.55f, .51f * scale, .94f * scale, .22f, .11f * scale, CYAN, .88f * fade);
            spiral(glow, matrix, phase + Mth.PI, -3.75f, .56f * scale, 1.24f * scale, -.36f, .075f * scale, 0x4A7DFF, .72f * fade);
            spiral(glow, matrix, phase + 1.3f, 2.1f, .64f * scale, .93f * scale, .8f, .035f * scale, PALE, .69f * fade);
        } finally {
            pose.popPose();
        }
    }

    static void projectile(MingGuLongProjectile entity, float partial, PoseStack pose, MultiBufferSource buffers) {
        float time = (entity.getVisualAge() + partial) / 20f;
        var matrix = pose.last();
        var solid = buffers.getBuffer(RenderType.entitySolid(WHITE));
        sphere(solid, matrix, .43f, 0x30101C, 1, LightTexture.FULL_BRIGHT);
        pose.pushPose();
        try {
            pose.mulPose(Axis.YP.rotation(time * 5));
            sphere(glow(buffers, CRIMSON), pose.last(), .47f, 0xFFB5CA, .99f, LightTexture.FULL_BRIGHT);
        } finally {
            pose.popPose();
        }

        Vec3 velocity = new Vec3(entity.getX() - entity.xo, entity.getY() - entity.yo, entity.getZ() - entity.zo);
        if (velocity.lengthSqr() < .001) velocity = entity.getDeltaMovement();
        Vec3 axis = velocity.lengthSqr() < .001 ? Vec3.directionFromRotation(0, entity.getYRot()) : velocity.normalize();
        Vec3 side = axis.cross(Math.abs(axis.y) < .96 ? UP : RIGHT).normalize();
        Vec3 above = axis.cross(side).normalize();
        var out = glow(buffers, WHITE);
        trail(out, matrix, axis, side, above, time * 8.5, RED, 2.4f, .24f);
        trail(out, matrix, axis, above, side.scale(-1), time * 8.5 + Mth.PI, ROSE, 1.8f, .16f);
    }

    record VortexFrame(float radiusScale, float landing, float burst) {}

    static VortexFrame vortexFrame(float age) {
        if (age < 0 || age >= VORTEX_END) return new VortexFrame(0, 0, 0);
        if (age >= BURST_TICK) return new VortexFrame(0, 0, 1 - smooth((age - BURST_TICK) / (VORTEX_END - BURST_TICK)));
        float radius = smooth(age / 12f) * (1 - smooth((age - PULL_END) / (BURST_TICK - PULL_END)));
        return new VortexFrame(radius, 1 - smooth(age / 12f), 0);
    }

    static void vortex(MingGuLongVortex entity, float partial, PoseStack pose, MultiBufferSource buffers,
                       Quaternionf camera, int light) {
        float age = entity.getVisualAge() + partial;
        float time = age / 20f;
        VortexFrame frame = vortexFrame(age);
        if (frame.landing > .001f) {
            pose.pushPose();
            try {
                pose.translate(0, .16, 0);
                flash(pose, buffers, camera, .56f + 1.7f * smooth(age / 12f), ROSE, frame.landing);
                ripple(glow(buffers, WHITE), pose.last(), .22f + 2.4f * smooth(age / 12f), .10f, RED, frame.landing * .85f);
            } finally {
                pose.popPose();
            }
        }
        if (frame.radiusScale > 0) {
            pose.pushPose();
            try {
                pose.translate(0, 1.54, 0);
                pose.mulPose(Axis.YP.rotationDegrees(180 - entity.getYRot()));
                // A pinpoint survives the final sub-tick of the collapse, right until the burst.
                float s = Math.max(.025f, frame.radiusScale);
                var matrix = pose.last();
                sphere(buffers.getBuffer(RenderType.entitySolid(WHITE)), matrix, .78f * s, 0x100918, 1, light);
                var out = glow(buffers, WHITE);
                float phase = -time * 2.35f;
                spiral(out, matrix, phase, 5.15f, .79f * s, 2.56f * s, .96f, .30f * s, RED, .88f);
                spiral(out, matrix, phase + 2.08f, 4.55f, .83f * s, 2.40f * s, .91f, .19f * s, 0xB82264, .78f);
                spiral(out, matrix, phase + 4.16f, 4.8f, .79f * s, 2.55f * s, 1.0f, .145f * s, ROSE, .74f);
                spiral(out, matrix, time * 2.6f, Mth.PI * 1.42f, .80f * s, .92f * s, -.52f, .045f * s, CYAN, .97f);
                out = glow(buffers, GLINT);
                plane(out, matrix, RIGHT.scale(3.05f * s), UP.scale(.32f * s), CYAN, .96f);
                plane(out, matrix, RIGHT.scale(3.05f * s), FORWARD.scale(.25f * s), PALE, .90f);
            } finally {
                pose.popPose();
            }
        }
        if (frame.burst > .001f) {
            float spread = smooth((age - BURST_TICK) / (VORTEX_END - BURST_TICK));
            pose.pushPose();
            try {
                pose.translate(0, 1.54, 0);
                flash(pose, buffers, camera, .85f + 2.4f * spread, 0xFFD8EC, frame.burst);
                var out = glow(buffers, WHITE);
                var matrix = pose.last();
                ripple(out, matrix, .26f + spread * 2.9f, .075f, ROSE, frame.burst * .78f);
                for (int i = 0; i < 8; i++) {
                    float a = i * TAU / 8f + entity.getYRot() * Mth.DEG_TO_RAD;
                    Vec3 axis = new Vec3(Mth.cos(a), .12 + .27 * Mth.sin(a * 3), Mth.sin(a));
                    Vec3 side = axis.cross(UP).normalize().scale(.075f * frame.burst);
                    Vec3 start = axis.scale(.40f + spread * (1.8f + .35f * Mth.sin(a * 5)));
                    Vec3 end = start.add(axis.scale(.62f * frame.burst));
                    quad(out, matrix, start, start.lerp(end, .45).add(side), end, start.lerp(end, .45).subtract(side),
                            i % 3 == 0 ? CYAN : ROSE, frame.burst, frame.burst, frame.burst * .25f, frame.burst);
                }
            } finally {
                pose.popPose();
            }
        }
    }

    private static ResourceLocation vfx(String filename) { return id("textures/vfx/huangwu/" + filename + ".png"); }
    private static ResourceLocation id(String path) { return new ResourceLocation(StarcrownDoll.ID, path); }
    private static VertexConsumer glow(MultiBufferSource buffers, ResourceLocation texture) {
        return buffers.getBuffer(RenderType.entityTranslucentEmissive(texture, false));
    }
    private static float smooth(float x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static void flash(PoseStack pose, MultiBufferSource buffers, Quaternionf camera, float size, int rgb, float alpha) {
        pose.pushPose();
        try {
            pose.mulPose(camera);
            plane(glow(buffers, FLASH), pose.last(), RIGHT.scale(size), UP.scale(size), rgb, alpha);
        } finally {
            pose.popPose();
        }
    }

    private static void plane(VertexConsumer out, PoseStack.Pose m, Vec3 right, Vec3 up, int rgb, float alpha) {
        quad(out, m, right.scale(-1).add(up), right.scale(-1).subtract(up), right.subtract(up), right.add(up),
                rgb, alpha, alpha, alpha, alpha);
    }

    private static void spiral(VertexConsumer out, PoseStack.Pose m, float start, float sweep,
                               float inner, float outer, float tilt, float width, int rgb, float alpha) {
        final int segments = 24;
        for (int i = 0; i < segments; i++) {
            float a = i / (float) segments, b = (i + 1) / (float) segments;
            float angleA = start + sweep * a, angleB = start + sweep * b;
            float rA = Mth.lerp(a, inner, outer), rB = Mth.lerp(b, inner, outer);
            float wa = width * Math.max(.04f, Mth.sin(a * Mth.PI));
            float wb = width * Math.max(.04f, Mth.sin(b * Mth.PI));
            float aa = Mth.sin(a * Mth.PI) * alpha, ab = Mth.sin(b * Mth.PI) * alpha;
            quad(out, m, orbit(angleA, rA - wa * .5f, tilt), orbit(angleB, rB - wb * .5f, tilt),
                    orbit(angleB, rB + wb * .5f, tilt), orbit(angleA, rA + wa * .5f, tilt), rgb, aa, ab, ab, aa);
        }
    }

    private static void ripple(VertexConsumer out, PoseStack.Pose m, float r, float width, int rgb, float alpha) {
        for (int i = 0; i < 36; i++) {
            float a = TAU * i / 36f, b = TAU * (i + 1) / 36f;
            quad(out, m, orbit(a, r, 0), orbit(b, r, 0), orbit(b, r + width, 0), orbit(a, r + width, 0),
                    rgb, alpha, alpha, alpha * .14f, alpha * .14f);
        }
    }

    private static Vec3 orbit(float angle, float radius, float tilt) {
        float z = Mth.sin(angle) * radius;
        return new Vec3(Mth.cos(angle) * radius, -z * Mth.sin(tilt), z * Mth.cos(tilt));
    }

    private static void trail(VertexConsumer out, PoseStack.Pose m, Vec3 axis, Vec3 side, Vec3 up,
                              double phase, int rgb, float length, float width) {
        for (int i = 0; i < 10; i++) {
            float a = i / 10f, b = (i + 1) / 10f;
            Vec3 p = axis.scale(-a * length).add(up.scale(.22 * Math.sin(phase - a * 5) * (1 - a)));
            Vec3 q = axis.scale(-b * length).add(up.scale(.22 * Math.sin(phase - b * 5) * (1 - b)));
            Vec3 w = side.scale(width * (1 - a) + .002);
            Vec3 x = side.scale(width * (1 - b) + .002);
            quad(out, m, p.subtract(w), q.subtract(x), q.add(x), p.add(w), rgb, .92f * (1 - a), .92f * (1 - b),
                    .92f * (1 - b), .92f * (1 - a));
        }
    }

    private static void sphere(VertexConsumer out, PoseStack.Pose m, float radius, int rgb, float alpha, int light) {
        final int rows = 10, cols = 18;
        for (int j = 0; j < rows; j++) {
            float v0 = j / (float) rows, v1 = (j + 1) / (float) rows;
            for (int i = 0; i < cols; i++) {
                float u0 = i / (float) cols, u1 = (i + 1) / (float) cols;
                shellVertex(out, m, radius, u0, v0, rgb, alpha, light);
                shellVertex(out, m, radius, u0, v1, rgb, alpha, light);
                shellVertex(out, m, radius, u1, v1, rgb, alpha, light);
                shellVertex(out, m, radius, u1, v0, rgb, alpha, light);
            }
        }
    }

    private static void shellVertex(VertexConsumer out, PoseStack.Pose m, float radius, float u, float v,
                                    int rgb, float alpha, int light) {
        float elevation = (v - .5f) * Mth.PI;
        var normal = new Vec3(Mth.cos(elevation) * Mth.cos(u * TAU), Mth.sin(elevation), Mth.cos(elevation) * Mth.sin(u * TAU));
        vertex(out, m, normal.scale(radius), normal, u, 1 - v, rgb, alpha, light);
    }

    private static void quad(VertexConsumer out, PoseStack.Pose m, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                             int rgb, float alphaA, float alphaB, float alphaC, float alphaD) {
        Vec3 normal = b.subtract(a).cross(c.subtract(a)).normalize();
        if (normal.lengthSqr() < .01) normal = UP;
        vertex(out, m, a, normal, 0, 0, rgb, alphaA, LightTexture.FULL_BRIGHT);
        vertex(out, m, b, normal, 0, 1, rgb, alphaB, LightTexture.FULL_BRIGHT);
        vertex(out, m, c, normal, 1, 1, rgb, alphaC, LightTexture.FULL_BRIGHT);
        vertex(out, m, d, normal, 1, 0, rgb, alphaD, LightTexture.FULL_BRIGHT);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose m, Vec3 position, Vec3 normal,
                               float u, float v, int rgb, float alpha, int light) {
        out.vertex(m.pose(), (float) position.x, (float) position.y, (float) position.z)
                .color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, Math.round(Mth.clamp(alpha, 0, 1) * 255))
                .uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                .normal(m.normal(), (float) normal.x, (float) normal.y, (float) normal.z).endVertex();
    }
}

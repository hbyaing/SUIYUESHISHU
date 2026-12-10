package dev.starcrown;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

/** The level-stage volume pass handles effects without a pack; packs use these world-geometry draws. */
public final class MingGuLongEffectRenderer<T extends Entity> extends EntityRenderer<T> {
    private static final ResourceLocation TEXTURE = new ResourceLocation(StarcrownDoll.ID, "textures/block/white.png");

    public MingGuLongEffectRenderer(EntityRendererProvider.Context context) { super(context); }
    @Override public ResourceLocation getTextureLocation(T entity) { return TEXTURE; }

    @Override
    public boolean shouldRender(T entity, Frustum frustum, double x, double y, double z) {
        if (!ShaderPackCompat.active()) return super.shouldRender(entity, frustum, x, y, z);
        // The invisible entity's hit box is not its visual envelope (e.g. a trail beyond the screen edge).
        return HuangwuPackRenderer.enabled() && entity.distanceToSqr(x, y, z) <= 128 * 128
                && frustum.isVisible(entity.getBoundingBox().inflate(entity instanceof MingGuLongVortex ? 4.0 : 2.6));
    }

    @Override
    public void render(T entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        super.render(entity, yaw, partial, pose, buffers, light);
        if (!HuangwuPackRenderer.enabled()) return;
        if (entity instanceof MingGuLongProjectile projectile) {
            HuangwuPackRenderer.projectile(projectile, partial, pose, buffers);
        } else if (entity instanceof MingGuLongVortex vortex) {
            // The server spawns this at impact before discarding the projectile. Keep both bursts
            // here so they outlive the projectile and share the remaining synchronized timeline.
            HuangwuPackRenderer.vortex(vortex, partial, pose, buffers, entityRenderDispatcher.cameraOrientation(), light);
        }
    }
}

package dev.starcrown;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.phys.AABB;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class MingGuLongRenderer extends GeoEntityRenderer<MingGuLongEntity> {
    public MingGuLongRenderer(EntityRendererProvider.Context context) {
        super(context, new MingGuLongModel());
        this.shadowRadius = 2.2F;
    }

    @Override protected float getDeathMaxRotation(MingGuLongEntity entity) {
        // Fight_Die already contains the authored collapse; do not add vanilla roll.
        return 0.0F;
    }

    @Override
    public boolean shouldRender(MingGuLongEntity dragon, Frustum frustum, double x, double y, double z) {
        if (super.shouldRender(dragon, frustum, x, y, z)) return true;
        if (!HuangwuPackRenderer.charging(dragon, 0) || !HuangwuPackRenderer.enabled()
                || dragon.distanceToSqr(x, y, z) > 128 * 128) return false;
        var anchor = dragon.getHuangwuChargePosition();
        return frustum.isVisible(new AABB(anchor, anchor).inflate(1.7));
    }

    @Override
    public void render(MingGuLongEntity dragon, float yaw, float partial, PoseStack pose,
                       MultiBufferSource buffers, int light) {
        super.render(dragon, yaw, partial, pose, buffers, light);
        if (HuangwuPackRenderer.charging(dragon, partial) && HuangwuPackRenderer.enabled()) {
            HuangwuPackRenderer.charge(dragon, partial, pose, buffers);
        }
    }
}

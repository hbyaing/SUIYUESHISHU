package dev.eavfx;

import dev.starcrown.ShaderPackCompat;
import java.io.IOException;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;

/** Render only phase-one snapshots. No particles, world queries or attachments survive the cast. */
public final class EaWorldEffects {
    private EaWorldEffects() {}

    public static void registerShader(RegisterShadersEvent event) throws IOException {
        EaBeam.registerShader(event);
    }

    public static void render(RenderLevelStageEvent event, List<EaFrame> frames) {
        Vec3 camera = event.getCamera().getPosition();
        var pose = event.getStage()==RenderLevelStageEvent.Stage.AFTER_WEATHER
                ? new com.mojang.blaze3d.vertex.PoseStack() : event.getPoseStack();
        boolean pack = ShaderPackCompat.active() || !EaBeam.available();
        for (int i = Math.min(12, frames.size()) - 1; i >= 0; i--) {
            EaFrame frame = frames.get(i);
            if (frame.length() <= .03 || frame.fade() <= 0 || frame.direction().lengthSqr() < 1e-8) continue;
            Vec3 axis = frame.direction().normalize();
            Vec3 helper = Math.abs(axis.y) > .92 ? new Vec3(1,0,0) : new Vec3(0,1,0);
            Vec3 side = axis.cross(helper).normalize();
            Vec3 origin = frame.origin().subtract(camera);
            EaBeam.draw(pose, origin, axis, side, side.cross(axis), frame, pack);
        }
        EaRibbon.flush(pack);
    }
}

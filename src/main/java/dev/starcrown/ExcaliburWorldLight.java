package dev.starcrown;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.IOException;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = StarcrownDoll.ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public abstract class ExcaliburWorldLight extends RenderType {
    private static final ResourceLocation PROGRAM = new ResourceLocation(StarcrownDoll.ID, "excalibur_world_light");
    private static final TransparencyStateShard WORLD_LIGHT_BLEND = new TransparencyStateShard("excalibur_world_light",
            () -> {
                RenderSystem.enableBlend();
                RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            },
            () -> {
                RenderSystem.disableBlend();
                RenderSystem.defaultBlendFunc();
            });
    private static ShaderInstance shader, rippleShader, windShader;

    private ExcaliburWorldLight(String name, VertexFormat format, VertexFormat.Mode mode, int size,
                                boolean crumbling, boolean sort, Runnable begin, Runnable end) {
        super(name, format, mode, size, crumbling, sort, begin, end);
    }

    static RenderType material(ResourceLocation atlas) {
        return material(atlas, "excalibur_world_light", () -> shader);
    }

    // The air material runs both inside the active hand target and after the world has resolved.
    // Keep its current framebuffer, blend premultiplied colour and never stamp the depth buffer.
    static void windProjection(org.joml.Matrix4f transform, boolean hand) {
        if (windShader == null) return;
        if (transform != null) windShader.safeGetUniform("WindClip").set(transform);
        windShader.safeGetUniform("WindSpace").set(transform == null ? 0 : hand ? 2 : 1);
    }

    static RenderType wind(ResourceLocation atlas) {
        return create("excalibur_wind", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
                131072, false, false, CompositeState.builder()
                         .setShaderState(new ShaderStateShard(() -> {
                            if (windShader != null) {
                                double ticks = ExcaliburVisuals.beamClock() + net.minecraft.client.Minecraft.getInstance().getFrameTime();
                                windShader.safeGetUniform("WindPhase").set((float)((ticks / 60.) % (2*Math.PI)));
                            }
                            return windShader;
                        }))
                        .setTextureState(new TextureStateShard(atlas, true, false))
                        .setTransparencyState(WORLD_LIGHT_BLEND)
                        .setDepthTestState(LEQUAL_DEPTH_TEST).setWriteMaskState(COLOR_WRITE)
                        .setCullState(NO_CULL).createCompositeState(false));
    }

    static RenderType ripples(ResourceLocation atlas) {
        return material(atlas, "excalibur_ground_ripples", () -> rippleShader);
    }

    private static RenderType material(ResourceLocation atlas, String name, java.util.function.Supplier<ShaderInstance> program) {
        // AFTER_PARTICLES runs inside the Fabulous particles target. Add directly to the lit scene,
        // then restore the enclosing target before Forge resumes the particles pass.
        var scene = new OutputStateShard("excalibur_scene", PARTICLES_TARGET::clearRenderState,
                PARTICLES_TARGET::setupRenderState);
        return create(name, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
                32768, false, false, CompositeState.builder()
                        .setShaderState(new ShaderStateShard(program))
                        .setTextureState(new TextureStateShard(atlas, true, false))
                        .setTransparencyState(WORLD_LIGHT_BLEND)
                        .setDepthTestState(LEQUAL_DEPTH_TEST).setWriteMaskState(COLOR_WRITE)
                        .setCullState(NO_CULL).setOutputState(scene).createCompositeState(false));
    }

    @SubscribeEvent
    public static void registerShader(RegisterShadersEvent event) throws IOException {
        ExcaliburDawn.register(event);
        var windId = new ResourceLocation(StarcrownDoll.ID, "excalibur_wind");
        event.registerShader(new ShaderInstance(event.getResourceProvider(), windId, DefaultVertexFormat.NEW_ENTITY),
                loaded -> windShader = loaded);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), PROGRAM, DefaultVertexFormat.NEW_ENTITY),
                loaded -> shader = loaded);
        var rippleId = new ResourceLocation(StarcrownDoll.ID, "excalibur_ground_ripples");
        event.registerShader(new ShaderInstance(event.getResourceProvider(), rippleId, DefaultVertexFormat.NEW_ENTITY),
                loaded -> rippleShader = loaded);
    }
}

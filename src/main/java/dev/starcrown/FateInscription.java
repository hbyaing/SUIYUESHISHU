package dev.starcrown;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A single local flash on the fracture cue, after the hands and before the HUD. */
@Mod.EventBusSubscriber(modid=StarcrownDoll.ID,value=Dist.CLIENT)
public final class FateInscription {
    private static final ResourceLocation INK=FateItemRenderer.id("textures/effect/ea_inscription.png");
    private static ShaderInstance title;
    private static float pending=-1;

    private FateInscription(){}
    public static void register(RegisterShadersEvent e){
        title=null;pending=-1;
        try{
            e.registerShader(new ShaderInstance(e.getResourceProvider(),FateItemRenderer.id("ea_inscription"),
                    DefaultVertexFormat.POSITION_TEX),s->title=s);
        }catch(IOException|RuntimeException err){
            LogUtils.getLogger().warn("Ea inscription unavailable. Keeping the fracture only.",err);
        }
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void frame(TickEvent.RenderTickEvent event){
        if(event.phase==TickEvent.Phase.START)pending=-1;
        else if(pending>=0)paint(); // No RenderGuiEvent when the HUD is hidden.
    }

    @SubscribeEvent
    public static void level(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL || title==null || FateClient.CASTS.isEmpty()
                || ShaderPackCompat.shadowPass())return;
        var mc=Minecraft.getInstance();
        if(mc.player==null || !mc.player.isAlive() || mc.getCameraEntity()!=mc.player)return;
        float age=FateClient.localAge(event.getPartialTick());
        if(age>=139.5f && age<148.5f)pending=age;
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void gui(RenderGuiEvent.Pre event){
        if(pending>=0 && paint())event.setCanceled(true);
    }

    private static boolean paint(){
        var mc=Minecraft.getInstance();
        float age=pending;pending=-1;
        if(title==null || mc.level==null || mc.screen!=null || mc.getOverlay()!=null || !EaAtmosphere.mainTarget())return false;
        var main=mc.getMainRenderTarget();
        try(VfxRenderState state=new VfxRenderState()){
            RenderSystem.disableScissor();RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
            RenderSystem.disableCull();RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            RenderSystem.colorMask(true,true,true,false);
            RenderSystem.setShader(()->title);
            RenderSystem.setShaderTexture(0,INK);
            title.safeGetUniform("Age").set(age);
            title.safeGetUniform("Aspect").set((float)main.width/main.height);
            var b=Tesselator.getInstance().getBuilder();
            b.begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_TEX);
            b.vertex(-1,-1,0).uv(0,0).endVertex();b.vertex(3,-1,0).uv(2,0).endVertex();b.vertex(-1,3,0).uv(0,2).endVertex();
            BufferUploader.drawWithShader(b.end());
            return true;
        }catch(RuntimeException error){
            title=null;
            LogUtils.getLogger().warn("Skipping Ea inscription until resource reload",error);
            return false;
        }
    }
}

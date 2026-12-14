package dev.starcrown;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import dev.eavfx.EaClient;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** One depth-aware eclipse for the dominant cast. All world weather, blocks and time stay intact. */
@Mod.EventBusSubscriber(modid=StarcrownDoll.ID,value=Dist.CLIENT)
public final class EaAtmosphere {
    private static final ResourceLocation CLOUDS=new ResourceLocation("starcrown_ea","textures/effect/ea_tempest.png");
    private static ShaderInstance program;
    private static TextureTarget copy;
    private static ClientLevel world;
    private static Field previous;
    private static double seen;
    private static java.util.UUID reveal;
    private static double revealTime;
    private static boolean failed,hideClouds;
    private static Pending pending;
    private record Field(Vec3 position,float weight,float age,float clock,float turn,java.util.UUID owner,boolean key) {}
    private record Pending(Field effect,Vec3 camera,Matrix4f inverse) {}

    private EaAtmosphere(){}
    public static void register(RegisterShadersEvent event){
        clear();program=null;failed=false;
        EaSkyArc.register(event);
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    new ResourceLocation("starcrown_ea","ea_tempest"),DefaultVertexFormat.POSITION_TEX),s->program=s);
        }catch(IOException|RuntimeException e){
            LogUtils.getLogger().warn("Ea atmosphere unavailable; keeping the local wind and key",e);
        }
    }
    private static void clear(){
        previous=null;pending=null;world=null;hideClouds=false;reveal=null;
        EaSkyArc.clear();
        if(copy!=null){copy.destroyBuffers();copy=null;}
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){
        if(RenderSystem.isOnRenderThread())clear();else RenderSystem.recordRenderCall(EaAtmosphere::clear);
    }
    @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e){
        if(e.phase==TickEvent.Phase.START){
            hideClouds=false;pending=null;
            if(world!=null && Minecraft.getInstance().level!=world)clear();
        }
    }
    public static boolean replacesClouds(){return hideClouds && !ShaderPackCompat.shadowPass();}
    /** Custom foreground programs may run only once the main game target owns the frame again. */
    public static boolean mainTarget(){
        var main=Minecraft.getInstance().getMainRenderTarget();
        return main.getDepthTextureId()>=0 && GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)==main.frameBufferId;
    }
    private static float ramp(float t,float a,float b){return FateClient.step(t,a,b);}
    static void completed(FateNetwork.State key){
        // Trust the stack conversion, not whether the client rendered tick 159.
        if(world==null || world!=Minecraft.getInstance().level || previous==null ||
                !previous.key || !key.owner().equals(previous.owner))return;
        reveal=key.owner();revealTime=world.getGameTime();
    }
    private static Field select(Vec3 eye,float partial){
        double now=world.getGameTime()+partial;
        // Bridge the equip animation after a successful draw. A quick follow-up
        // charge inherits the night instead of flashing daylight for one second.
        if(reveal!=null && (now<revealTime || now-revealTime>56))reveal=null;
        var storm=EaClient.storm(eye,partial);
        Field active=null;
        if(storm!=null){
            float carry=storm.owner().equals(reveal)
                    ? 1-ramp((float)(now-revealTime)-storm.clock(),30,56) : 0;
            float power=storm.influence()*(carry+(1-carry)*ramp(storm.age(),0,26));
            active=new Field(storm.center(),power,storm.age(),storm.clock(),EaTempestFlash.turn(storm.seed()),storm.owner(),false);
        }
        for(var cast:FateClient.CASTS.values()){
            float t=FateClient.age(cast,partial);
            if(t<0 || t>=160 || !(world.getEntity(cast.entity()) instanceof net.minecraft.world.entity.player.Player p)
                    || !p.isAlive() || !p.getUUID().equals(cast.owner()))continue;
            Vec3 center=p.getPosition(partial);
            float power=ramp(t,0,19)*(1-ramp((float)eye.distanceTo(center),38,128));
            if(power<=0 || active!=null && active.weight>=power)continue;
            active=new Field(center,power,t,t,(cast.owner().hashCode()&1023)*.006135923f,cast.owner(),true);
        }
        if(active!=null && active.weight>.001f){
            previous=active;seen=now;return active;
        }
        if(previous==null)return null;
        float tail=(float)(now-seen);
        if(tail<0 || tail>56 || eye.distanceToSqr(previous.position)>144*144){previous=null;return null;}
        float fade=previous.key && previous.owner.equals(reveal) ? 1-ramp(tail,30,56)
                : 1-ramp(tail,0,previous.key?24:16);
        if(fade<.002f){previous=null;return null;}
        return new Field(previous.position,previous.weight*fade,previous.age,previous.clock+tail,previous.turn,previous.owner,previous.key);
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void render(RenderLevelStageEvent event){
        var stage=event.getStage();
        if(stage!=RenderLevelStageEvent.Stage.AFTER_PARTICLES && stage!=RenderLevelStageEvent.Stage.AFTER_LEVEL)return;
        if(program==null || failed || ShaderPackCompat.shadowPass())return;
        var mc=Minecraft.getInstance();
        if(mc.level==null)return;
        if(world!=mc.level){clear();world=mc.level;}
        if(stage==RenderLevelStageEvent.Stage.AFTER_PARTICLES){
            pending=null;
            if(event.getCamera().getFluidInCamera()!=FogType.NONE || VfxClientConfig.EA_ATMOSPHERE.get()<=0)return;
            Vec3 eye=event.getCamera().getPosition();
            Field effect=select(eye,event.getPartialTick());
            if(effect==null)return;
            var matrix=new Matrix4f(event.getProjectionMatrix()).mul(event.getPoseStack().last().pose());
            if(Math.abs(matrix.determinant())<1e-10f)return;
            pending=new Pending(effect,eye,matrix.invert());
            // Let an external pipeline complete before reading the game's own colour/depth.
            if(ShaderPackCompat.active() || Minecraft.useShaderTransparency())return;
        }
        if(pending==null)return;
        RenderTarget main=mc.getMainRenderTarget();
        if(!mainTarget())return;
        var data=pending;pending=null;
        try(VfxRenderState state=new VfxRenderState()){
            composite(main,data);
            hideClouds=stage==RenderLevelStageEvent.Stage.AFTER_PARTICLES
                    && data.effect.weight*VfxClientConfig.EA_ATMOSPHERE.get()>.28;
        }catch(RuntimeException e){
            failed=true;clear();
            LogUtils.getLogger().warn("Ea eclipse disabled until resource reload",e);
        }
    }

    private static void composite(RenderTarget target,Pending view){
        if(copy==null)copy=new TextureTarget(target.width,target.height,true,Minecraft.ON_OSX);
        if(copy.width!=target.width || copy.height!=target.height)copy.resize(target.width,target.height,Minecraft.ON_OSX);
        if(target.isStencilEnabled() && !copy.isStencilEnabled())copy.enableStencil();
        RenderSystem.disableScissor();
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,target.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,copy.frameBufferId);
        GL30.glBlitFramebuffer(0,0,target.width,target.height,0,0,target.width,target.height,
                GL11.GL_COLOR_BUFFER_BIT|GL11.GL_DEPTH_BUFFER_BIT,GL11.GL_NEAREST);
        target.bindWrite(true);
        RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
        RenderSystem.disableBlend();RenderSystem.disableCull();RenderSystem.colorMask(true,true,true,false);
        RenderSystem.setShader(()->program);
        RenderSystem.setShaderTexture(0,copy.getColorTextureId());
        RenderSystem.setShaderTexture(1,copy.getDepthTextureId());
        RenderSystem.setShaderTexture(2,CLOUDS);
        var f=view.effect;
        Vec3 p=f.position.subtract(view.camera);
        float t=f.age;
        float heat=f.key ? ramp(t,8,33)*(1-ramp(t,95,114)) :
                .19f*ramp(t,44,106)+.35f*ramp(t,142,270)+.46f*ramp(t,291,522);
        float gold=f.key?ramp(t,65,87)*(1-ramp(t,107,127)):0;
        float pulse=f.key?0:EaTempestFlash.value(f.clock,t,f.turn);
        float weight=(float)(f.weight*VfxClientConfig.EA_ATMOSPHERE.get());
        program.safeGetUniform("InverseVP").set(view.inverse);
        program.safeGetUniform("Source").set((float)p.x,(float)p.y,(float)p.z,weight);
        program.safeGetUniform("Phase").set(t,f.clock*.05f,f.turn,f.key?1:0);
        program.safeGetUniform("Cycle").set(heat,gold,pulse,ShaderPackCompat.active()?1:0);
        var b=Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_TEX);
        b.vertex(-1,-1,0).uv(0,0).endVertex();b.vertex(3,-1,0).uv(2,0).endVertex();b.vertex(-1,3,0).uv(0,2).endVertex();
        BufferUploader.drawWithShader(b.end());
    }
}

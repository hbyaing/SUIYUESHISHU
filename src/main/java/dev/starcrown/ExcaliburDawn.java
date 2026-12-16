package dev.starcrown;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.logging.LogUtils;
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

/** Local, depth-clipped night and reflected gold. Follows the server chant clock, never changes the world's time. */
@Mod.EventBusSubscriber(modid=StarcrownDoll.ID,value=Dist.CLIENT)
public final class ExcaliburDawn {
    private static final ResourceLocation STARS=new ResourceLocation("starcrown_ea","textures/effect/ea_tempest.png");
    private static ShaderInstance program;
    private static TextureTarget copy;
    private static boolean failed,replaceClouds;
    private static ClientLevel level;
    private static Scene pending;
    private static Light last;
    private static double seen;
    private record Light(Vec3 source,Vec3 end,Vec3 normal,float age,float intensity,boolean beam,Vec3 front){}
    private record Scene(Matrix4f view,Matrix4f projection,Vec3 eye,float partial,Light light){}
    private ExcaliburDawn(){}

    static void register(RegisterShadersEvent event){
        reset();failed=false;program=null;
        try{
            event.registerShader(new ShaderInstance(event.getResourceProvider(),FateItemRenderer.id("excalibur_dawn"),
                    DefaultVertexFormat.POSITION_TEX),s->program=s);
        }catch(IOException|RuntimeException e){LogUtils.getLogger().warn("Excalibur lighting unavailable, keeping the blade and beam",e);}
    }

    private static void reset(){
        if(copy!=null){copy.destroyBuffers();copy=null;}
        pending=null;level=null;last=null;replaceClouds=false;
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){
        if(RenderSystem.isOnRenderThread())reset();else RenderSystem.recordRenderCall(ExcaliburDawn::reset);
    }
    @SubscribeEvent public static void start(TickEvent.RenderTickEvent e){
        if(e.phase!=TickEvent.Phase.START)return;
        ExcaliburRadiance.beginFrame();
        ExcaliburWindBlade.beginFrame();
        pending=null;replaceClouds=false;
        if(level!=null && level!=Minecraft.getInstance().level)reset();
    }
    public static boolean replacesClouds(){return replaceClouds && !ShaderPackCompat.shadowPass();}

    private static float step(float x,float a,float b){return FateClient.step(x,a,b);}
    private static Light light(Vec3 eye,float partial){
        double tick=level.getGameTime()+partial;
        Light best=null;
        for(var active:ExcaliburVisuals.activeEffects()){
            var cast=active.cue();
            if(cast.kind()!=ExcaliburEffects.Kind.BEAM)continue;
            float age=active.age(level.getGameTime())+partial;
            if(age<0 || age>=ExcaliburVisuals.RELEASE_VISUAL_TICKS)continue;
            float r=(float)Math.min(eye.distanceTo(cast.start()),eye.distanceTo(cast.end()));
            float strength=(1-step(r,49,103))*(1-step(age,47,83));
            if(strength>.001 && (best==null||best.intensity<strength))
                best=new Light(cast.start(),cast.end(),
                        cast.hitFace()==null?Vec3.ZERO:Vec3.atLowerCornerOf(cast.hitFace().getNormal()),age,strength,true,cast.path().core(ExcaliburGroundPath.reach(age)));
        }
        if(ExcaliburChant.Client.hasActiveCasts())for(var p:level.players()){
            int t=ExcaliburChant.elapsed(p);
            if(t<0 || ExcaliburChargePose.chantHand(p)==null)continue;
            Vec3 here=p.getPosition(partial);
            float strength=step(t+partial,0,38)*(1-step((float)here.distanceTo(eye),25,69));
            if(strength>.001 && (best==null||best.intensity<strength))
                best=new Light(here,here,Vec3.ZERO,t+partial,strength,false,here);
        }
        if(best!=null){seen=tick;last=best;return best;}
        if(last==null)return null;
        float gap=(float)(tick-seen);
        if(last.beam||gap<0||gap>=10||last.source.distanceToSqr(eye)>80*80){last=null;return null;}
        return new Light(last.source,last.end,Vec3.ZERO,last.age,last.intensity*(1-step(gap,0,10)),false,last.source);
    }

    @SubscribeEvent(priority=EventPriority.LOW)
    public static void render(RenderLevelStageEvent event){
        var stage=event.getStage();
        if(stage!=RenderLevelStageEvent.Stage.AFTER_PARTICLES && stage!=RenderLevelStageEvent.Stage.AFTER_LEVEL)return;
        var mc=Minecraft.getInstance();
        if(mc.level==null || ShaderPackCompat.shadowPass())return;
        if(level!=mc.level){reset();level=mc.level;}
        if(stage==RenderLevelStageEvent.Stage.AFTER_PARTICLES){
            pending=null;
            if(!ExcaliburChant.Client.hasActiveCasts() && last==null){
                boolean hasBeam=false;
                for(var v:ExcaliburVisuals.activeEffects())if(v.cue().kind()==ExcaliburEffects.Kind.BEAM){hasBeam=true;break;}
                if(!hasBeam && !ExcaliburVisuals.windActive() && !(ShaderPackCompat.active() && ExcaliburLakeWake.active()))return;
            }
            var eye=event.getCamera().getPosition();
            float partial=event.getPartialTick();
            Light field=light(eye,partial);
            if(event.getCamera().getFluidInCamera()!=FogType.NONE || failed || program==null ||
                    VfxClientConfig.EXCALIBUR_LIGHT.get()<=0 || EaAtmosphere.replacesClouds())field=null;
            pending=new Scene(new Matrix4f(event.getPoseStack().last().pose()),new Matrix4f(event.getProjectionMatrix()),eye,partial,field);
            replaceClouds=field!=null && field.intensity*VfxClientConfig.EXCALIBUR_LIGHT.get()>.33
                    && !ShaderPackCompat.active() && !Minecraft.useShaderTransparency() && EaAtmosphere.mainTarget();
            return;
        }
        Scene s=pending;pending=null;
        if(!EaAtmosphere.mainTarget())return;
        if(s==null){ExcaliburWindBlade.finishFrame();return;}
        var main=mc.getMainRenderTarget();
        if(s.light!=null){
            try(VfxRenderState state=new VfxRenderState()){illuminate(s,main);}
            catch(RuntimeException error){
                failed=true;LogUtils.getLogger().warn("Excalibur dawn disabled until reload",error);
            }
        }
        var pose=event.getPoseStack();
        pose.pushPose();
        try(VfxRenderState state=new VfxRenderState()){
            pose.last().pose().set(RenderSystem.getModelViewMatrix()).invert().mul(s.view);
            pose.last().normal().set(pose.last().pose()).invert().transpose();
            RenderSystem.setShaderColor(1,1,1,1);
            ExcaliburVisuals.radiance(event,level,s.partial);
        }finally{pose.popPose();}
        ExcaliburWindBlade.finishFrame();
    }

    private static void illuminate(Scene data,RenderTarget target){
        var vp=new Matrix4f(data.projection).mul(data.view);
        if(Math.abs(vp.determinant())<1e-9)return;
        if(copy==null)copy=new TextureTarget(target.width,target.height,true,Minecraft.ON_OSX);
        if(copy.width!=target.width || copy.height!=target.height)copy.resize(target.width,target.height,Minecraft.ON_OSX);
        if(target.isStencilEnabled()&&!copy.isStencilEnabled())copy.enableStencil();
        RenderSystem.disableScissor();
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,target.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,copy.frameBufferId);
        GL30.glBlitFramebuffer(0,0,target.width,target.height,0,0,target.width,target.height,
                GL11.GL_COLOR_BUFFER_BIT|GL11.GL_DEPTH_BUFFER_BIT,GL11.GL_NEAREST);
        target.bindWrite(true);
        RenderSystem.disableCull();RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
        RenderSystem.disableBlend();RenderSystem.colorMask(true,true,true,false);
        RenderSystem.setShader(()->program);
        RenderSystem.setShaderTexture(0,copy.getColorTextureId());
        RenderSystem.setShaderTexture(1,copy.getDepthTextureId());
        RenderSystem.setShaderTexture(2,STARS);
        Light l=data.light;
        Vec3 origin=l.source.subtract(data.eye),hit=l.end.subtract(data.eye);
        program.safeGetUniform("InverseVP").set(vp.invert());
        program.safeGetUniform("Lamp").set((float)origin.x,(float)origin.y,(float)origin.z,l.age);
        program.safeGetUniform("Target").set((float)hit.x,(float)hit.y,(float)hit.z,l.beam?1:0);
        Vec3 front=l.front.subtract(data.eye);
        program.safeGetUniform("Front").set((float)front.x,(float)front.y,(float)front.z);
        program.safeGetUniform("HitNormal").set((float)l.normal.x,(float)l.normal.y,(float)l.normal.z);
        program.safeGetUniform("Strength").set((float)(l.intensity*VfxClientConfig.EXCALIBUR_LIGHT.get()));
        var b=Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_TEX);
        b.vertex(-1,-1,0).uv(0,0).endVertex();b.vertex(3,-1,0).uv(2,0).endVertex();b.vertex(-1,3,0).uv(0,2).endVertex();
        BufferUploader.drawWithShader(b.end());
    }
}

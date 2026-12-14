package dev.starcrown;

import java.io.*;
import com.mojang.blaze3d.shaders.BlendMode;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Cached authored sheets, procedural wind, golden aperture and a genuinely breaking black mask. */
@Mod.EventBusSubscriber(modid=StarcrownDoll.ID,value=Dist.CLIENT)
public final class FateVfx {
    private static ShaderInstance shader;
    private static final BlendMode DEFAULT_PROGRAM_BLEND=new BlendMode();
    private static VertexBuffer gate,shards;
    private record Hand(float age,float side,float apertureX,float apertureY,float fistX,float fistY){}
    private static Hand pendingHand;
    static void captureHand(float age,float side,Vector3f aperture,Vector3f fist){
        if(!ShaderPackCompat.shadowPass() && age>=80 && age<158)
            pendingHand=new Hand(age,side,aperture.x,aperture.y,fist.x,fist.y);
    }
    private static final VertexFormat FORMAT=DefaultVertexFormat.POSITION_TEX_COLOR;
    /** Resource apply runs on the render executor; this listener owns and closes its program. */
    public static void reload(net.minecraft.server.packs.resources.ResourceManager resources){
        if(shader!=null)shader.close();shader=null;release();FateOrbBloom.reload(resources);
        try(VfxRenderState ignored=new VfxRenderState()){
            load(resources);shader=new ShaderInstance(resources,FateItemRenderer.id("fate_retrieval"),FORMAT);
            com.mojang.logging.LogUtils.getLogger().info("Fate retrieval shader and geometry loaded");
        }catch(IOException|RuntimeException error){release();com.mojang.logging.LogUtils.getLogger().error("Fate shader unavailable; item use remains functional",error);}
    }
    private static void release(){for(var b:new VertexBuffer[]{gate,shards})if(b!=null)b.close();gate=shards=null;}
    private static VertexBuffer upload(BufferBuilder b){var v=new VertexBuffer(VertexBuffer.Usage.STATIC);v.bind();try{v.upload(b.end());}finally{VertexBuffer.unbind();}return v;}
    private static BufferBuilder builder(){var b=new BufferBuilder(2*1024*1024);b.begin(VertexFormat.Mode.TRIANGLES,FORMAT);return b;}
    private static void vertex(BufferBuilder b,Vector3f p,float u,float v,float r,float g,float blue){b.vertex(p.x,p.y,p.z).uv(u,v).color(r,g,blue,1).endVertex();}
    private static void load(ResourceProvider resources)throws IOException{
        var b=builder();
        Vector3f[] quad={new Vector3f(-1,-1,0),new Vector3f(1,-1,0),new Vector3f(1,1,0),new Vector3f(-1,1,0)};
        for(int i:new int[]{0,1,2,0,2,3})vertex(b,quad[i],(quad[i].x+1)/2,(quad[i].y+1)/2,1,1,1);
        gate=upload(b);b=builder();
        // Shared ring vertices completely tile the black surface before separation.
        java.util.Random random=new java.util.Random(81742);int sectors=20;
        Vector3f[][] rings=new Vector3f[5][sectors];
        for(int r=0;r<5;r++)for(int i=0;i<sectors;i++){
            double angle=(i+(r%2)*.38+(random.nextDouble()-.5)*.32)*Math.PI*2/sectors;
            float radius=r==0?0:r==4?5:(float)(r*.45*(.78+random.nextDouble()*.44));
            rings[r][i]=new Vector3f((float)Math.cos(angle)*radius,(float)Math.sin(angle)*radius,0);
        }
        for(int r=0;r<4;r++)for(int i=0;i<sectors;i++){
            int j=(i+1)%sectors;
            shard(b,rings[r][i],rings[r+1][i],rings[r+1][j]);
            if(r>0)shard(b,rings[r][i],rings[r+1][j],rings[r][j]);
        }
        shards=upload(b);
    }
    private static void shard(BufferBuilder b,Vector3f a,Vector3f c,Vector3f d){
        Vector3f center=new Vector3f(a).add(c).add(d).div(3);
        vertex(b,a,center.x,center.y,1,0,0);vertex(b,c,center.x,center.y,0,1,0);vertex(b,d,center.x,center.y,0,0,1);
    }
    private static void uniform(String name,float value){var u=shader.getUniform(name);if(u!=null)u.set(value);}
    static void draw(VertexBuffer buffer,Matrix4f model,Matrix4f projection,int mode,float age){
        uniform("Mode",mode);uniform("Age",age);
        buffer.bind();
        try{buffer.drawWithShader(model,projection,shader);}
        finally{
            VertexBuffer.unbind();
            // VfxRenderState restores GL state, but the next vanilla shader also checks
            // BlendMode.lastApplied. Leaving our translucent program there disables
            // blending mid-vignette and replaces the entire first-person scene with black.
            DEFAULT_PROGRAM_BLEND.apply();
        }
    }
    /** Use the projected fist from the actual hand camera, including bob, hand FOV and handedness. */
    static void handSurface(float age,float side,float targetX,float targetY,float fistX,float fistY,boolean foreground){
        if(shader==null||age<80||age>=158)return;
        if(foreground&&age<111)return;
        var mc=Minecraft.getInstance();
        try(VfxRenderState ignored=new VfxRenderState()){
            // Oculus can draw the first-person arm before AFTER_LEVEL. It occupies
            // the near depth range and must stay in front of the aperture and void.
            boolean behindArm=ShaderPackCompat.active()&&!foreground;
            if(behindArm)RenderSystem.enableDepthTest();
            else RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);RenderSystem.disableCull();RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            float aspect=(float)mc.getWindow().getWidth()/mc.getWindow().getHeight();
            uniform("Aspect",aspect);uniform("HandSide",side);
            shader.safeGetUniform("MaskCenter").set(fistX,fistY);
            Matrix4f identity=new Matrix4f();
            Matrix4f background=behindArm?new Matrix4f().translation(0,0,.94f):identity;
            if(!foreground&&age<114){
                draw(gate,new Matrix4f().translate(targetX,targetY,0).scale(.89f/aspect,.89f,1),background,2,age);
            }else if((!foreground&&age>=114&&age<141)||(foreground&&age>=141)){
                draw(shards,identity,background,3,age);
            }
            if(foreground&&age>=114&&age<144)draw(gate,identity,identity,5,age);
        }
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        var stage=event.getStage();
        boolean capture=stage==RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS;
        boolean worldPass=stage==RenderLevelStageEvent.Stage.AFTER_PARTICLES;
        boolean maskPass=stage==RenderLevelStageEvent.Stage.AFTER_LEVEL;
        if((!capture&&!worldPass&&!maskPass)||ShaderPackCompat.shadowPass())return;
        if(capture){pendingHand=null;FateAnalysisPlacement.begin(event.getPoseStack().last().pose(),event.getCamera().getPosition());return;}
        boolean pack=ShaderPackCompat.active();
        if(worldPass){
            if(pack)FatePackRetrieval.world(event,shader!=null);
            return;
        }
        if(pack){
            // Keep the solid key in the pack's lighting pass. Draw luminous geometry
            // over the resolved eclipse, using the original world view and main depth.
            if(shader==null || !EaAtmosphere.mainTarget()){
                if(shader!=null)FatePackRetrieval.world(event,false);
                FateAnalysisPlacement.end();
                return;
            }
        }
        if(shader==null||FateClient.CASTS.isEmpty()){if(maskPass)FateAnalysisPlacement.end();return;}
        var mc=Minecraft.getInstance();if(mc.level==null)return;
        Vec3 camera=event.getCamera().getPosition();float partial=event.getPartialTick();
        try(VfxRenderState ignored=new VfxRenderState()){
            RenderSystem.disableCull();RenderSystem.enableDepthTest();RenderSystem.depthMask(false);RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.setShaderColor(1,1,1,1);
            uniform("Aspect",(float)mc.getWindow().getWidth()/mc.getWindow().getHeight());
            for(var cast:FateClient.CASTS.values()){
                float age=FateClient.age(cast,partial);if(age<0||age>=160)continue;
                var entity=mc.level.getEntity(cast.entity());if(!(entity instanceof Player player)||player.position().distanceToSqr(camera)>128*128)continue;
                boolean local=player==mc.player&&mc.options.getCameraType().isFirstPerson();
                if(local&&age<FateCircuit.END){
                    FateAnalysisPlacement.local(player,partial,age);
                    if(!pack)drawLocalKey(player,partial,age);
                }
                Vec3 tip=FateAnalysisPlacement.tip(cast.owner());
                if(age<FateCircuit.END&&tip!=null){
                    var basis=FateAnalysisPlacement.view().translate((float)(tip.x-camera.x),(float)(tip.y-camera.y),(float)(tip.z-camera.z))
                            .rotateY(FateAnalysisPlacement.rotation(player.getViewYRot(partial)));
                    RenderSystem.enableDepthTest();RenderSystem.disableCull();RenderSystem.enableBlend();RenderSystem.depthMask(false);
                    FateCircuit.draw(basis,event.getProjectionMatrix(),age);
                    Matrix4f orb=FateAnalysisPlacement.view().translate((float)(tip.x-camera.x),(float)(tip.y-camera.y),(float)(tip.z-camera.z)).rotate(event.getCamera().rotation()).scale(.19f);
                    FateOrbBloom.draw(orb,event.getProjectionMatrix(),age);
                }
                Vec3 forward=player.getLookAngle();Vec3 right=new Vec3(-forward.z,0,forward.x).normalize();
                boolean left=(player.getMainArm()==net.minecraft.world.entity.HumanoidArm.LEFT)^cast.offhand();
                Vec3 hand=FateAnalysisPlacement.grip(cast.owner());
                if(hand==null)hand=player.getEyePosition(partial).add(forward.scale(.85)).add(right.scale(left?-.28:.28)).add(0,-.25,0);
                uniform("HandSide",left?-1:1);
                if(maskPass&&!local&&age>=80&&age<114){
                    Vec3 target=hand.add(forward.scale(.16*(1-FateClient.step(age,80,100))));
                    Matrix4f billboard=FateAnalysisPlacement.view().translate((float)(target.x-camera.x),(float)(target.y-camera.y),(float)(target.z-camera.z))
                            .rotate(event.getCamera().rotation()).scale(.48f);
                    draw(gate,billboard,event.getProjectionMatrix(),2,age);
                }
                // Other players see the same black surface break locally around the active hand.
                if(maskPass&&age>=114&&!local){
                    Vec3 surface=hand.add(hand.subtract(camera).normalize().scale(.105));
                    Matrix4f billboard=FateAnalysisPlacement.view().translate((float)(surface.x-camera.x),(float)(surface.y-camera.y),(float)(surface.z-camera.z))
                            .rotate(event.getCamera().rotation()).scale(.65f);
                    var center=shader.getUniform("MaskCenter");if(center!=null)center.set(0f,0f);
                    draw(shards,billboard,event.getProjectionMatrix(),4,age);
                    if(age>=125&&age<144){
                        // The black plane sits behind the grip. Put the flash on its camera-facing skin surface.
                        Vec3 knuckles=hand.add(camera.subtract(hand).normalize().scale(.24));
                        Matrix4f flare=FateAnalysisPlacement.view()
                                .translate((float)(knuckles.x-camera.x),(float)(knuckles.y-camera.y),(float)(knuckles.z-camera.z))
                                .rotate(event.getCamera().rotation()).scale(.98f);
                        draw(gate,flare,event.getProjectionMatrix(),6,age);
                    }
                }
            }
            if(maskPass){
                FateOrbBloom.finish();FateAnalysisPlacement.end();
                if(pack && pendingHand!=null){
                    var h=pendingHand;pendingHand=null;
                    handSurface(h.age,h.side,h.apertureX,h.apertureY,h.fistX,h.fistY,false);
                    handSurface(h.age,h.side,h.apertureX,h.apertureY,h.fistX,h.fistY,true);
                }
            }
        }
    }
    private static void drawLocalKey(Player player,float partial,float age){
        var mc=Minecraft.getInstance();var buffers=mc.renderBuffers().bufferSource();
        Vec3 grip=FateAnalysisPlacement.localGrip(player,partial,age);
        var pose=new PoseStack();pose.last().pose().set(FateAnalysisPlacement.model(grip,player.getViewYRot(partial)));
        pose.last().normal().set(new org.joml.Matrix3f(pose.last().pose()).invert().transpose());
        RenderSystem.depthMask(true);
        FateItemRenderer.draw(false,pose,buffers,net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
        boolean left=(player.getMainArm()==net.minecraft.world.entity.HumanoidArm.LEFT)^FateClient.CASTS.get(player.getUUID()).offhand();
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-90));
        pose.translate((left?-1:1)*.3125,-.68,0);
        var renderer=(net.minecraft.client.renderer.entity.player.PlayerRenderer)mc.getEntityRenderDispatcher().getRenderer((net.minecraft.client.player.AbstractClientPlayer)player);
        if(left)renderer.renderLeftHand(pose,buffers,net.minecraft.client.renderer.LightTexture.FULL_BRIGHT,(net.minecraft.client.player.AbstractClientPlayer)player);
        else renderer.renderRightHand(pose,buffers,net.minecraft.client.renderer.LightTexture.FULL_BRIGHT,(net.minecraft.client.player.AbstractClientPlayer)player);
        buffers.endBatch();RenderSystem.depthMask(false);
    }
}

package dev.starcrown;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.*;

/** Resolve one discharge field with MAX so overlapping round ends don't build up bright knots. */
public final class EaSkyArc {
    private static final BufferBuilder mesh=new BufferBuilder(256*1024);
    private static ShaderInstance profile,add;
    private static TextureTarget layer;
    private static boolean failed;

    private EaSkyArc(){}
    static void register(RegisterShadersEvent event){
        profile=add=null;failed=false;
        try{
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    new ResourceLocation("starcrown_ea","ea_discharge"),DefaultVertexFormat.POSITION_COLOR_TEX),p->profile=p);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    new ResourceLocation("starcrown_ea","ea_discharge_add"),DefaultVertexFormat.POSITION_TEX),p->add=p);
        }catch(IOException|RuntimeException ex){
            LogUtils.getLogger().warn("Ea discharge using textured strokes",ex);
        }
    }

    static void clear(){
        if(layer!=null){layer.destroyBuffers();layer=null;}
    }

    public static boolean begin(){
        if(failed || profile==null || add==null || !EaAtmosphere.mainTarget())return false;
        mesh.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR_TEX);
        return true;
    }

    private static void put(Matrix4f pose,Vec3 p,int c,int alpha,float u,float v){
        mesh.vertex(pose,(float)p.x,(float)p.y,(float)p.z).color(c>>16&255,c>>8&255,c&255,alpha).uv(u,v).endVertex();
    }

    public static void segment(Matrix4f pose,Vec3 a,Vec3 b,Vec3 half,Vec3 right,Vec3 up,int rgb,double strength){
        int alpha=(int)(.5+255*Math.min(1,strength));
        if(alpha<1)return;
        put(pose,a.subtract(half),rgb,alpha,0,-1);
        put(pose,b.subtract(half),rgb,alpha,0,-1);
        put(pose,b.add(half),rgb,alpha,0,1);
        put(pose,a.add(half),rgb,alpha,0,1);
        // Face the viewer at the joint, independent of either tangent.
        put(pose,a.subtract(right).subtract(up),rgb,alpha,-1,-1);
        put(pose,a.add(right).subtract(up),rgb,alpha,1,-1);
        put(pose,a.add(right).add(up),rgb,alpha,1,1);
        put(pose,a.subtract(right).add(up),rgb,alpha,-1,1);
    }

    public static void finish(){
        var data=mesh.endOrDiscardIfEmpty();
        if(data==null)return;
        var main=Minecraft.getInstance().getMainRenderTarget();
        try(VfxRenderState saved=new VfxRenderState()){
            if(layer==null || layer.width!=main.width || layer.height!=main.height
                    || main.isStencilEnabled()!=layer.isStencilEnabled()){
                clear();
                layer=new TextureTarget(main.width,main.height,true,Minecraft.ON_OSX);
                if(main.isStencilEnabled())layer.enableStencil();
            }
            layer.bindWrite(true);
            RenderSystem.disableScissor();RenderSystem.colorMask(true,true,true,true);
            RenderSystem.clearColor(0,0,0,0);GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,main.frameBufferId);
            GL30.glBlitFramebuffer(0,0,main.width,main.height,0,0,main.width,main.height,GL11.GL_DEPTH_BUFFER_BIT,GL11.GL_NEAREST);
            RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(false);RenderSystem.disableCull();
            RenderSystem.setShader(()->profile);profile.apply();
            RenderSystem.enableBlend();RenderSystem.blendFunc(GL11.GL_ONE,GL11.GL_ONE);
            GL20.glBlendEquationSeparate(GL14.GL_MAX,GL14.GL_MAX);
            BufferUploader.drawWithShader(data);
            main.bindWrite(true);
            RenderSystem.disableDepthTest();RenderSystem.colorMask(true,true,true,false);
            RenderSystem.setShaderTexture(0,layer.getColorTextureId());
            RenderSystem.setShader(()->add);add.apply();
            RenderSystem.enableBlend();RenderSystem.blendFunc(GL11.GL_ONE,GL11.GL_ONE);
            GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD,GL14.GL_FUNC_ADD);
            var b=Tesselator.getInstance().getBuilder();
            b.begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_TEX);
            b.vertex(-1,-1,0).uv(0,0).endVertex();b.vertex(3,-1,0).uv(2,0).endVertex();b.vertex(-1,3,0).uv(0,2).endVertex();
            BufferUploader.drawWithShader(b.end());
        }catch(RuntimeException ex){
            failed=true;clear();
            LogUtils.getLogger().warn("Ea discharge returning to textured strokes until reload",ex);
        }
    }
}

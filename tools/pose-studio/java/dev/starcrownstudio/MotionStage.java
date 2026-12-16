package dev.starcrownstudio;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.starcrown.StarcrownDoll;
import dev.starcrown.StudioClips;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;

/** Local, scissored 3-D stage. Picking and drawing use the same projection. */
final class MotionStage {
    private final LocalPlayer actor;
    private final ItemStack sword=new ItemStack(StarcrownDoll.EXCALIBUR.get());
    private final ItemStack ea=new ItemStack(StarcrownDoll.EA.get());
    private final Matrix4f screen=new Matrix4f(),inverse=new Matrix4f();
    float yaw=-32,pitch=5,zoom=1,panX,panY;
    private float width,height;
    boolean left,side;
    MotionStage(LocalPlayer player){
        actor=player;sword.getOrCreateTag().putLong("ExcaliburLightUntil",Long.MAX_VALUE);
        left=player.getMainArm()==net.minecraft.world.entity.HumanoidArm.LEFT;
    }
    void home(){yaw=-32;pitch=5;zoom=1;panX=panY=0;side=false;}
    Vector3f project(Vector3f point){
        var p=new Vector4f(left?-point.x:point.x,point.y,point.z,1).mul(screen);
        float k=1F/Math.max(.1F,p.w);
        return new Vector3f((1+p.x*k)*width/2,(1-p.y*k)*height/2,p.z*k);
    }
    Vector3f move(Vector3f handle,float dx,float dy){
        var clip=project(handle);float z=Mth.clamp(clip.z,-.999F,.999F);
        var a=inverse.transformProject(clip.x*2/width-1,1-clip.y*2/height,z,new Vector3f());
        var b=inverse.transformProject((clip.x+dx)*2/width-1,1-(clip.y+dy)*2/height,z,new Vector3f());
        b.sub(a);if(left)b.x=-b.x;
        return b;
    }
    void draw(GuiGraphics g,MotionRig rig,MotionBook.Action action,boolean hands,int w,int h,float scale,int x0,int y0,int x1,int y1){
        width=g.guiWidth()/scale;height=g.guiHeight()/scale;
        float sw=x1-x0,sh=y1-y0,cx=(x0+x1)*.5F+panX,cy=(y0+y1)*.5F+panY;
        var camera=new Matrix4f();boolean pov=hands&&!side;
        if(pov){
            float aspect=sw/sh;
            camera.setPerspective(2*(float)Math.atan(Math.tan(Math.toRadians(35))/zoom),aspect,.8F,220F);
            var p=rig.pos[17];var r=new org.joml.Quaternionf(rig.rot[17]);
            if(left){r.y=-r.y;r.z=-r.z;}
            camera.translate(left?-p.x:p.x,p.y,p.z).rotate(r);
        }else{
            boolean high=switch(action.key){case "excalibur","drop","sunwave","rise","back","draw","return" -> true;default -> false;};
            float range=hands?32:high?56:action.ea()?50:41;
            float half=range/(zoom*2);float halfX=half*sw/sh;
            float pivot=hands?1:high?0:action.ea()?3:8.2F;
            camera.setOrtho(-halfX,halfX,-half,half,.1F,260F).translate(0,0,-110)
                    .rotateX(pitch*Mth.DEG_TO_RAD).rotateY(yaw*Mth.DEG_TO_RAD).scale(1,-1,-1).translate(0,-pivot,0);
        }
        screen.identity().translate(2*cx/width-1,1-2*cy/height,0).scale(sw/width,sh/height,1).mul(camera);
        screen.invert(inverse);
        g.flush();g.enableScissor(Math.round(x0*scale),Math.round(y0*scale),Math.round(x1*scale),Math.round(y1*scale));
        var previous=new Matrix4f(RenderSystem.getProjectionMatrix());var sorting=RenderSystem.getVertexSorting();
        var model=RenderSystem.getModelViewStack();model.pushPose();
        try {
            model.setIdentity();RenderSystem.applyModelViewMatrix();RenderSystem.setProjectionMatrix(new Matrix4f(screen),pov?VertexSorting.DISTANCE_TO_ORIGIN:VertexSorting.ORTHOGRAPHIC_Z);
            RenderSystem.depthMask(true);RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT,Minecraft.ON_OSX);RenderSystem.enableDepthTest();
            Lighting.setupForEntityInInventory();var pose=new PoseStack();pose.scale(16,16,16);
            StudioClips.preview(actor,pose,g.bufferSource(),rig.ea?ea:sword,rig.sample,hands,left);
            g.flush();
        } finally {
            RenderSystem.depthMask(true);RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT,Minecraft.ON_OSX);
            model.popPose();RenderSystem.applyModelViewMatrix();RenderSystem.setProjectionMatrix(previous,sorting);
            Lighting.setupFor3DItems();RenderSystem.enableDepthTest();g.disableScissor();
        }
    }
}

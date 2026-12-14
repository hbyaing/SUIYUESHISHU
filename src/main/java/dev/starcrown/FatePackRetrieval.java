package dev.starcrown;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.eavfx.WeaponPackGeometry;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** The retrieval ceremony in real geometry. Nothing composites over a shader pack's framebuffers. */
final class FatePackRetrieval {
    private static final RenderType APERTURE=effect("fate_aperture"), ORB=effect("fate_orb");
    private static final MultiBufferSource.BufferSource KEY=buffers(4096), WIND=buffers(16384),
            APERTURES=buffers(8192), ORBS=buffers(4096);
    private static final int SECTORS=20;
    private static final Piece[] PIECES=makePieces();

    private FatePackRetrieval(){}
    private static float ease(float age,float start,float end) {return WeaponPackGeometry.smooth((age-start)/(end-start));}
    private record Piece(double x0,double y0,double x1,double y1,double x2,double y2,double seed){}
    private static MultiBufferSource.BufferSource buffers(int bytes){return MultiBufferSource.immediate(new BufferBuilder(bytes));}
    private static RenderType effect(String name) {
        return RenderType.entityTranslucentEmissive(new ResourceLocation(StarcrownDoll.ID,"textures/weapon_pack/"+name+".png"));
    }

    static void world(RenderLevelStageEvent event,boolean keyOnly) {
        var mc=Minecraft.getInstance();
        if (mc.level==null || FateClient.CASTS.isEmpty()) return;
        var pose=event.getPoseStack();
        float partial=event.getPartialTick();
        Vec3 eye=event.getCamera().getPosition();
        var camera=event.getCamera();
        Vec3 x=new Vec3(camera.getLeftVector().x,camera.getLeftVector().y,camera.getLeftVector().z).scale(-1);
        Vec3 y=new Vec3(camera.getUpVector().x,camera.getUpVector().y,camera.getUpVector().z);
        for(var cast:FateClient.CASTS.values()) {
            float age=FateClient.age(cast,partial);
            if(age<0||age>=160||!(mc.level.getEntity(cast.entity()) instanceof Player player))continue;
            double distance=player.position().distanceToSqr(eye);
            if(distance>128*128)continue;
            boolean local=player==mc.player&&mc.options.getCameraType().isFirstPerson();
            boolean left=(player.getMainArm()==HumanoidArm.LEFT)^cast.offhand();
            if(local&&age<FateCircuit.END) {
                FateAnalysisPlacement.local(player,partial,age);
                if(player instanceof AbstractClientPlayer viewer)
                    key(pose,viewer,eye,partial,age,left);
            }
            if(keyOnly)continue;
            if(age<FateCircuit.END) {
                Vec3 tip=FateAnalysisPlacement.tip(cast.owner());
                if(tip==null) {
                    Vec3 forward=Vec3.directionFromRotation(0,player.getViewYRot(partial));
                    Vec3 right=new Vec3(-forward.z,0,forward.x);
                    tip=player.getEyePosition(partial).add(forward.scale(.65)).add(right.scale(left?-.32:.32))
                            .add(0,FateAnalysisPlacement.TIP-.20,0);
                }
                if(tip!=null) {
                    Vec3 at=tip.subtract(eye);
                    double yaw=FateAnalysisPlacement.rotation(player.getViewYRot(partial));
                    pose.pushPose();
                    try {
                        pose.translate(at.x,at.y,at.z);
                        pose.mulPose(Axis.YP.rotation((float)yaw));
                        FateCircuit.pack(pose.last(),event.getProjectionMatrix(),age);
                    }finally{pose.popPose();}
                    float glow=ease(age,0,6)*FateCircuit.remaining(age);
                    if(glow>.01f) {
                        double size=.19*(.82+.18*Math.sin(age*.23));
                        WeaponPackGeometry.quad(ORBS.getBuffer(ORB),pose.last(),at,x.scale(size),y.scale(size),
                                0,0,1,1,0xFFFFFF,glow);
                    }
                }
            }
            if(!local&&age>=80) {
                Vec3 hand=FateAnalysisPlacement.grip(cast.owner()), forward=player.getLookAngle();
                if (hand==null) {
                    Vec3 right=new Vec3(-forward.z,0,forward.x).normalize();
                    hand=player.getEyePosition(partial).add(forward.scale(.85)).add(right.scale(left?-.28:.28)).add(0,-.25,0);
                }
                Vec3 at=hand.subtract(eye);
                if(age<114)aperture(pose.last(),APERTURES,at.add(forward.scale(.16*(1-ease(age,80,100)))),
                        x,y,.48,age);
                if(age>=110)fracture(pose.last(),WIND,at.add(at.normalize().scale(.095)),x,y,.66,age,left);
            }
        }
        KEY.endBatch();
        APERTURES.endBatch(APERTURE);
        WIND.endBatch(WeaponPackGeometry.EMISSIVE);
        WIND.endBatch(ORB);
        ORBS.endBatch(ORB);
    }

    private static void key(PoseStack pose,AbstractClientPlayer player,Vec3 eye,float partial,float age,boolean left) {
        Vec3 at=FateAnalysisPlacement.localGrip(player,partial,age).subtract(eye);
        pose.pushPose();
        try{
            pose.translate(at.x,at.y,at.z);
            pose.mulPose(Axis.YP.rotationDegrees(90-player.getViewYRot(partial)));
            FateItemRenderer.draw(false,pose,KEY,LightTexture.FULL_BRIGHT);
            pose.mulPose(Axis.YP.rotationDegrees(-90));
            pose.translate((left?-1:1)*.3125,-.68,0);
            var renderer=(PlayerRenderer)Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player);
            if(left)renderer.renderLeftHand(pose,KEY,LightTexture.FULL_BRIGHT,player);
            else renderer.renderRightHand(pose,KEY,LightTexture.FULL_BRIGHT,player);
        }finally{pose.popPose();}
    }

    static void handAperture(PoseStack pose,MultiBufferSource buffers,float side,float age) {
        if(age<80||age>=114)return;
        Matrix4f inv=WeaponPackGeometry.inverseView(pose.last());
        aperture(pose.last(),buffers,new Vec3(-side*.10,0,-1.03),
                WeaponPackGeometry.direction(inv,1,0,0),WeaponPackGeometry.direction(inv,0,1,0),.38,age);
    }

    static void handFracture(PoseStack pose,MultiBufferSource buffers,float side,float age) {
        if(age<110||age>=158)return;
        Matrix4f inv=WeaponPackGeometry.inverseView(pose.last());
        fracture(pose.last(),buffers,new Vec3(-side*6.15/16,10.6/16,-1.1/16),
                WeaponPackGeometry.direction(inv,1,0,0),WeaponPackGeometry.direction(inv,0,1,0),.45,age,side<0);
    }

    private static void aperture(PoseStack.Pose pose,MultiBufferSource buffers,Vec3 at,Vec3 x,Vec3 y,double size,float age) {
        float open=ease(age,80,87)*(1-.17f*ease(age,110,114));
        if(open<.01f)return;
        double theta=.13*Math.sin(age*.19),pulse=1+.033*Math.sin(age*.46);
        Vec3 right=x.scale(Math.cos(theta)).add(y.scale(Math.sin(theta))).scale(size*open*pulse);
        Vec3 up=x.scale(-Math.sin(theta)).add(y.scale(Math.cos(theta))).scale(size*open*pulse);
        WeaponPackGeometry.quad(buffers.getBuffer(APERTURE),pose,at,right,up,0,0,1,1,0xFFFFFF,open);
    }

    private static void fracture(PoseStack.Pose pose,MultiBufferSource buffers,Vec3 at,Vec3 right,Vec3 up,
                                 double size,float age,boolean left) {
        var x=right.scale(left?-size:size);var y=up.scale(size);
        Vec3 normal=right.cross(up).normalize();
        var ink=buffers.getBuffer(WeaponPackGeometry.EMISSIVE);
        if(age>=114&&age<158){
            float black=ease(age,113.6f,115)*(1-ease(age,151,158));
            for(Piece piece:PIECES){
                double t=Mth.clamp((age-140-piece.seed*1.5)/15,0,1),c=Math.cos((piece.seed-.5)*t*3.2),s=Math.sin((piece.seed-.5)*t*3.2);
                double px=(piece.x0+piece.x1+piece.x2)/3,py=(piece.y0+piece.y1+piece.y2)/3;
                double spread=.42*t+2.9*t*t;
                double len=Math.max(.001,Math.hypot(px,py)), dx=px/len*spread,dy=py/len*spread;
                double flip=Math.cos(t*(2.6+3*piece.seed));
                float shine=(float)(t*Math.max(0,Math.sin(age*.61+piece.seed*16))*(.11+.47*Math.pow(piece.seed,6)));
                Vec3 a=shard(at,x,y,piece.x0,piece.y0,px,py,dx,dy,c,s,flip);
                Vec3 b=shard(at,x,y,piece.x1,piece.y1,px,py,dx,dy,c,s,flip);
                Vec3 d=shard(at,x,y,piece.x2,piece.y2,px,py,dx,dy,c,s,flip);
                WeaponPackGeometry.put(ink,pose,a,normal,.5f,.5f,.006f+shine,.004f+shine,.013f+shine,black*.92f);
                WeaponPackGeometry.put(ink,pose,b,normal,.5f,.5f,.017f+shine,.011f+shine,.034f+shine,black*.95f);
                WeaponPackGeometry.put(ink,pose,d,normal,.5f,.5f,.026f+shine,.018f+shine,.042f+shine,black*.93f);
                WeaponPackGeometry.put(ink,pose,d,normal,.5f,.5f,.026f+shine,.018f+shine,.042f+shine,black*.93f);
            }
        }
        float flash=ease(age,111,113.5f)*(1-ease(age,116,119));
        if(flash>.01f) {
            double r=.35+.29*Math.max(0,age-112);
            ring(ink,pose,at.add(normal.scale(.006)),x,y,r,.10,0xF71031,flash*.78f);
            ring(ink,pose,at.add(normal.scale(.007)),x,y,r+.095,.031,0x6CFFF1,flash*.95f);
            ring(ink,pose,at.add(normal.scale(.007)),x,y,r-.061,.022,0xBF48FF,flash*.86f);
        }
        float star=ease(age,125,130)*(1-ease(age,141,144));
        if(star>.01f) {
            Vec3 hot=at.add(normal.scale(.032));
            WeaponPackGeometry.quad(buffers.getBuffer(ORB),pose,hot,x.scale(.75),y.scale(.75),
                    0,0,1,1,0xFFF5FF,star*.8f);
            VertexConsumer rays=buffers.getBuffer(WeaponPackGeometry.EMISSIVE);
            for(int i=0;i<4;i++){
                double angle=i*1.54+1.87;
                Vec3 along=x.scale(Math.cos(angle)).add(y.scale(Math.sin(angle)));
                Vec3 cross=x.scale(-Math.sin(angle)).add(y.scale(Math.cos(angle))).scale(.033);
                WeaponPackGeometry.stroke(rays,pose,hot,hot.add(along.scale(1.48+.21*i)),cross,cross.scale(.01),
                        0xF4F7FF,star*.95f,0);
            }
        }
    }

    private static Vec3 shard(Vec3 at,Vec3 x,Vec3 y,double vx,double vy,double cx,double cy,
                              double dx,double dy,double c,double s,double flip){
        double a=(vx-cx)*flip,b=vy-cy;
        return at.add(x.scale(cx+dx+a*c-b*s)).add(y.scale(cy+dy+a*s+b*c));
    }

    private static void ring(VertexConsumer out,PoseStack.Pose pose,Vec3 at,Vec3 x,Vec3 y,double r,double w,int rgb,float a){
        Vec3 p=at.add(x.scale(r)),n=x.normalize();
        for(int i=1;i<=SECTORS;i++){
            double theta=Math.PI*2*i/SECTORS;
            Vec3 radial=x.scale(Math.cos(theta)).add(y.scale(Math.sin(theta)));
            Vec3 q=at.add(radial.scale(r));
            WeaponPackGeometry.stroke(out,pose,p,q,n.scale(w*x.length()),radial.scale(w),rgb,a,a);
            p=q;n=radial.normalize();
        }
    }

    private static Piece[] makePieces(){
        java.util.Random random=new java.util.Random(81742);
        var list=new ArrayList<Piece>();
        double[][] xx=new double[3][SECTORS],yy=new double[3][SECTORS];
        for(int lane=1;lane<3;lane++)for(int i=0;i<SECTORS;i++){
            double a=2*Math.PI*(i+.34*(lane%2)+(random.nextDouble()-.5)*.30)/SECTORS;
            double r=lane==1?( .47+.18*random.nextDouble() ):.96+.10*random.nextDouble();
            xx[lane][i]=r*Math.cos(a); yy[lane][i]=r*Math.sin(a);
        }
        for(int i=0;i<SECTORS;i++){
            int j=(i+1)%SECTORS;
            list.add(new Piece(0,0,xx[1][i],yy[1][i],xx[1][j],yy[1][j],random.nextDouble()));
            list.add(new Piece(xx[1][i],yy[1][i],xx[2][i],yy[2][i],xx[2][j],yy[2][j],random.nextDouble()));
            list.add(new Piece(xx[1][i],yy[1][i],xx[2][j],yy[2][j],xx[1][j],yy[1][j],random.nextDouble()));
        }
        return list.toArray(Piece[]::new);
    }
}

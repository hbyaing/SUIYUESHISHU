package dev.starcrown;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.eavfx.WeaponPackGeometry;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** The retrieval ceremony in real geometry. Nothing composites over a shader pack's framebuffers. */
final class FatePackRetrieval {
    private static final RenderType APERTURE=effect("fate_aperture"), ORB=effect("fate_orb");
    private static final MultiBufferSource.BufferSource CONDUITS=buffers(65536), KEY=buffers(4096), WIND=buffers(16384),
            APERTURES=buffers(8192), ORBS=buffers(4096);
    private static final Vec3 Y=new Vec3(0,1,0);
    private static final int SECTORS=20;
    private static final Piece[] PIECES=makePieces();
    private static List<Segment> paths=List.of();

    private FatePackRetrieval(){}
    private static float ease(float age,float start,float end) {return WeaponPackGeometry.smooth((age-start)/(end-start));}
    private record Segment(Vec3 a,Vec3 b,Vec3 edge1,Vec3 edge2,double radius,int color){}
    private record Piece(double x0,double y0,double x1,double y1,double x2,double y2,double seed){}
    private static MultiBufferSource.BufferSource buffers(int bytes){return MultiBufferSource.immediate(new BufferBuilder(bytes));}
    private static RenderType effect(String name) {
        return RenderType.entityTranslucentEmissive(new ResourceLocation(StarcrownDoll.ID,"textures/weapon_pack/"+name+".png"));
    }

    static void reload(ResourceProvider resources) {
        try(var reader=resources.openAsReader(FateItemRenderer.id("models/fate/analysis.json"))) {
            var list=new ArrayList<Segment>();
            for(var value:JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("paths")){
                var path=value.getAsJsonObject();
                double radius=path.get("radius").getAsDouble();
                var color=path.getAsJsonArray("color");
                int rgb=(int)(color.get(0).getAsFloat()*255)<<16|(int)(color.get(1).getAsFloat()*255)<<8|(int)(color.get(2).getAsFloat()*255);
                var points=path.getAsJsonArray("points");
                for(int i=1;i<points.size();i++){
                    Vec3 a=point(points.get(i-1)),b=point(points.get(i)),axis=b.subtract(a).normalize();
                    if(axis.lengthSqr()<.5||radius<=0)continue;
                    Vec3 edge=axis.cross(Math.abs(axis.y)<.9?Y:new Vec3(1,0,0)).normalize().scale(radius);
                    list.add(new Segment(a,b,edge,axis.cross(edge),radius,rgb));
                }
            }
            paths=List.copyOf(list);
        } catch(IOException | RuntimeException failure) {
            paths=List.of();
            com.mojang.logging.LogUtils.getLogger().warn("Could not load the shader-pack Fate analysis paths",failure);
        }
    }

    private static Vec3 point(JsonElement value) {
        var a=value.getAsJsonArray();
        return new Vec3(a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble());
    }

    static void world(RenderLevelStageEvent event) {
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
            if(local&&age<114) {
                FateAnalysisPlacement.local(player,partial,age);
                if(age<80&&player instanceof AbstractClientPlayer viewer)
                    key(pose,viewer,eye,partial,age,left);
            }
            if(age<114) {
                Vec3 tip=FateAnalysisPlacement.tip(cast.owner());
                if(tip==null&&age<86) {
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
                        pose.translate(at.x,at.y-FateAnalysisPlacement.COLUMN_BOTTOM*FateAnalysisPlacement.SCALE,at.z);
                        pose.mulPose(Axis.YP.rotation((float)yaw));
                        pose.scale(FateAnalysisPlacement.SCALE,FateAnalysisPlacement.SCALE,FateAnalysisPlacement.SCALE);
                        conduits(pose.last(),age,distance);
                        pressure(pose.last(),age);
                    }finally{pose.popPose();}
                    float glow=ease(age,12,36)*(1-ease(age,93,114));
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
        CONDUITS.endBatch(WeaponPackGeometry.SOLID);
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

    private static void conduits(PoseStack.Pose pose,float age,double distanceSquared) {
        float fade=1-ease(age,96,114);
        if(fade<.012f||paths.isEmpty())return;
        double height=1.8+32*ease(age,6,66);
        VertexConsumer out=CONDUITS.getBuffer(WeaponPackGeometry.SOLID);
        for(var path:paths) {
            Vec3 a=path.a(),b=path.b();
            if(Math.min(a.y,b.y)>height || distanceSquared>32*32 && path.radius()<.009
                    || distanceSquared>15*15 && path.radius()<.005)continue;
            if(a.y>height)a=a.lerp(b,(a.y-height)/(a.y-b.y));
            if(b.y>height)b=b.lerp(a,(b.y-height)/(b.y-a.y));
            if(a.distanceToSqr(b)<1e-9)continue;
            float bright=(float)Math.exp(-Math.pow((Math.max(a.y,b.y)-height)/.4,2));
            float r=Math.min(1,(path.color()>>16&255)/255f+bright)*fade;
            float g=Math.min(1,(path.color()>>8&255)/255f+.22f*bright)*fade;
            float bl=Math.min(1,(path.color()&255)/255f+.06f*bright)*fade;
            Vec3 n=path.edge1(),m=path.edge2();
            // Tiny inner filaments need only two crossing quads; thicker structural paths retain tube faces.
            if(path.radius()<.012) {
                face(out,pose,a,b,n,n.scale(-1),r,g,bl);
                face(out,pose,a,b,m,m.scale(-1),r,g,bl);
            } else {
                face(out,pose,a,b,n,m,r,g,bl);face(out,pose,a,b,m,n.scale(-1),r,g,bl);
                face(out,pose,a,b,n.scale(-1),m.scale(-1),r,g,bl);
                face(out,pose,a,b,m.scale(-1),n,r,g,bl);
            }
        }
    }

    private static void face(VertexConsumer out,PoseStack.Pose pose,Vec3 a,Vec3 b,Vec3 n,Vec3 m,float r,float g,float bl) {
        Vec3 normal=b.subtract(a).cross(n.subtract(m)).normalize();
        WeaponPackGeometry.put(out,pose,a.add(n),normal,.5f,.5f,r,g,bl,1);
        WeaponPackGeometry.put(out,pose,b.add(n),normal,.5f,.5f,r,g,bl,1);
        WeaponPackGeometry.put(out,pose,b.add(m),normal,.5f,.5f,r,g,bl,1);
        WeaponPackGeometry.put(out,pose,a.add(m),normal,.5f,.5f,r,g,bl,1);
    }

    /** Four red pressure filaments, oscillating radially like the original ray-marched shell. */
    private static void pressure(PoseStack.Pose pose,float age) {
        float opacity=ease(age,30,60)*(1-ease(age,95,114));
        if(opacity<.01f)return;
        VertexConsumer out=WIND.getBuffer(WeaponPackGeometry.EMISSIVE);
        for(int w=0;w<4;w++) {
            Vec3 a=null,sa=null;
            for(int i=0;i<=48;i++){
                double u=i/48., theta=6.2831853*(u*(w<2?1.83:-1.23)+w*.247)+(w<2?-1:1)*age*.034;
                double ry=4.4+29*u, rad=6.96+.55*Math.sin(ry*.44+age*.085+w*.3);
                Vec3 p=new Vec3(Math.cos(theta)*rad,ry,Math.sin(theta)*rad);
                Vec3 size=new Vec3(.018*Math.cos(theta),.078,.018*Math.sin(theta));
                if(a!=null){
                    float envelope=(float)(Math.sin(Math.PI*u)*(.2+.8*Math.pow(.5+.5*Math.sin(theta*3+ry*.39),2)));
                    float alpha=opacity*envelope*(w<2?.65f:.33f);
                    WeaponPackGeometry.stroke(out,pose,a,p,sa,size,0xFD1021,alpha,alpha);
                }
                a=p;sa=size;
            }
        }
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

package dev.eavfx;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import dev.starcrown.ShaderPackCompat;
import java.io.IOException;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;

/** A six-second world-space burst. The shell, ejecta and shock rings have independent clocks. */
final class EaNova extends RenderType {
    private static final double TAU=2*Math.PI;
    private static final int WHITE=0xffffff;
    private static final ResourceLocation PLASMA=new ResourceLocation("starcrown_ea","textures/effect/ea_nova.png");
    private static final MultiBufferSource.BufferSource BUFFER=MultiBufferSource.immediate(new BufferBuilder(196608));
    private static ShaderInstance shell;
    private static final RenderType SPHERE=create("ea_nova", DefaultVertexFormat.POSITION_COLOR_TEX,
            VertexFormat.Mode.QUADS,196608,false,false,CompositeState.builder()
                    .setTextureState(new TextureStateShard(PLASMA,true,false))
                    .setShaderState(new ShaderStateShard(()->shell)).setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setCullState(CULL).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE).createCompositeState(false));
    private static final RenderType PACK=RenderType.entityTranslucentCull(PLASMA);

    private EaNova(){super("ea_nova_unused",DefaultVertexFormat.POSITION_COLOR_TEX,
            VertexFormat.Mode.QUADS,256,false,false,()->{},()->{});}

    static void register(RegisterShadersEvent event){
        shell=null;
        try{
            event.registerShader(new ShaderInstance(event.getResourceProvider(),new ResourceLocation("starcrown_ea","ea_nova"),
                    DefaultVertexFormat.POSITION_COLOR_TEX),s->shell=s);
        }catch(IOException|RuntimeException failure){
            LogUtils.getLogger().warn("Ea burst shader unavailable, using the emissive mesh",failure);
        }
    }

    static void render(RenderLevelStageEvent event,EaNetwork.Impact cue,float age){
        Vec3 center=cue.center().subtract(event.getCamera().getPosition());
        var pose=event.getStage()==RenderLevelStageEvent.Stage.AFTER_WEATHER?new PoseStack():event.getPoseStack();
        boolean pack=ShaderPackCompat.active() || shell==null || !EaBeam.available();
        var inverse=WeaponPackGeometry.inverseView(pose.last());
        var right=WeaponPackGeometry.direction(inverse,1,0,0).normalize();
        var vertical=WeaponPackGeometry.direction(inverse,0,1,0).normalize();
        var burst=new Burst(center,right,vertical,new EaSpiral(cue.axis(),cue.seed()),age);
        pose.pushPose();
        try{
            // Preserve apparent size for a caster beyond the far clip plane. Rendering still
            // tests the depth of nearer terrain. Gameplay and the packet stay in world units.
            float far=RenderSystem.getProjectionMatrix().perspectiveFar();
            if(Float.isFinite(far) && far>1 && center.length()+80>far){
                float scale=(float)(.97*far/(center.length()+80));
                pose.scale(scale,scale,scale);
            }
            burst.shell(pose,pack);
            EaBeam.paint(pose,age,pack,burst::trails);
        }finally{pose.popPose();}
    }

    private static double ease(double x){
        x=Math.min(1,Math.max(0,x));
        return x*x*(3-2*x);
    }
    private static double random(double seed,int i,int j){
        double h=Math.sin(seed+i*83.78+j*9.867)*25991.12;
        return h-Math.floor(h);
    }
    private static Vec3 radial(Vec3 a,Vec3 b,double angle){
        return a.scale(Math.cos(angle)).add(b.scale(Math.sin(angle)));
    }

    private static final class Burst {
        final Vec3 center,right,up;
        final EaSpiral basis;
        final float t;
        final double radius,fade,cooling;
        Burst(Vec3 center,Vec3 right,Vec3 up,EaSpiral basis,float t){
            this.center=center;
            this.right=right;
            this.up=up;
            this.basis=basis;
            this.t=t;
            double swell=1-Math.pow(1-Math.min(1,t/10.),3);
            cooling=ease((t-(EaServer.BLAST_TICKS-30))/30.);
            double pulse=ease((t-10)/8.)*(.033*Math.sin(.36*t)+.017*Math.sin(.64*t));
            radius=EaServer.BLAST_RADIUS*(.09+.91*swell+pulse+.095*cooling);
            fade=1-cooling;
        }

        void shell(PoseStack pose,boolean pack){
            double alpha=fade*ease((center.length()-radius+.4)/3);
            if(alpha<.003)return;
            if(!pack)shell.safeGetUniform("Age").set(t);
            var type=pack?PACK:SPHERE;
            VertexConsumer out=BUFFER.getBuffer(type);
            int around=center.length()>160?32:64,rows=around/2;
            Vec3[] prev=new Vec3[around],next=new Vec3[around];
            Vec3[] ring=new Vec3[around];
            for(int i=0;i<around;i++)ring[i]=radial(basis.side,basis.up,TAU*i/around+basis.phase+t*.041);
            for(int j=0;j<=rows;j++){
                float v=j/(float)rows,previous=(j-1)/(float)rows;
                double latitude=(v-.5)*Math.PI;
                Vec3 pole=basis.axis.scale(Math.sin(latitude));
                for(int i=0;i<around;i++)next[i]=ring[i].scale(Math.cos(latitude)).add(pole);
                if(j>0)for(int i=0;i<around;i++){
                    int adjacent=(i+1)%around;
                    float u=i/(float)around,after=(i+1)/(float)around;
                    // side x up = -axis, so latitude precedes longitude on the outside.
                    vertex(out,pose.last(),prev[i],u,previous,alpha,pack);
                    vertex(out,pose.last(),next[i],u,v,alpha,pack);
                    vertex(out,pose.last(),next[adjacent],after,v,alpha,pack);
                    vertex(out,pose.last(),prev[adjacent],after,previous,alpha,pack);
                }
                Vec3[] tmp=prev;prev=next;next=tmp;
            }
            BUFFER.endBatch(type);
        }

        private void vertex(VertexConsumer out,PoseStack.Pose pose,Vec3 n,float u,float v,double alpha,boolean pack){
            double ripple=Math.sin(n.x*13+t*.26)*Math.cos(n.y*9-t*.23)*Math.sin(n.z*11+t*.18);
            Vec3 p=center.add(n.scale(radius*(1+(.019+.077*cooling)*ripple)));
            if(pack){
                WeaponPackGeometry.put(out,pose,p,n,u,v,1,1,1,(float)alpha);
            }else{
                Vector3f normal=pose.normal().transform(new Vector3f((float)n.x,(float)n.y,(float)n.z)).normalize();
                out.vertex(pose.pose(),(float)p.x,(float)p.y,(float)p.z)
                        .color(normal.x*.5f+.5f,normal.y*.5f+.5f,normal.z*.5f+.5f,(float)alpha).uv(u,v).endVertex();
            }
        }

        void trails(EaBeam.Brush ink,EaBeam.Brush light){
            double d=center.length(), vis=fade*ease(d/12), flash=1-ease(t/10);
            Vec3 front=center.scale(Math.max(.04,1-radius/Math.max(.1,d)));
            double flare=1-ease((t-4)/17.);
            light.quad(EaBeam.STAR,front,right.scale(76+46*flash),up.scale(36+31*flash),0xffac68,vis*(.21+.79*flare));
            light.quad(EaBeam.STAR,front,right.scale(55),up.scale(55),WHITE,vis*(.13+.87*flare));
            // Centred great circles, tilted pressure discs and the outward shock front.
            for(int i=0;i<6;i++){
                Vec3 a,b;
                if(i==0){a=right;b=up;}
                else if(i==1){a=basis.side;b=basis.up;}
                else {
                    a=radial(basis.side,basis.up,basis.phase+i*1.9);
                    b=radial(a.cross(basis.axis),basis.axis,.34+i*.46);
                }
                double spread=i<2?radius+(.22+i*.19)*t:radius*(1.01+.10*Math.sin(i*4.53+t*.12));
                double live=i<2?1-ease((t-5)/29.):fade;
                circle(ink,light,a,b,spread,live,i);
            }
            for(int i=0;i<118;i++){
                double flight=random(basis.phase,i,0),delay=flight*6;
                double age=(t-delay)/(17+23*random(basis.phase,i,1));
                if(t>=30 && i%3==1){
                    // Smaller flecks peel away from the shell throughout the rolling afterglow.
                    double drift=t-30-63*flight;
                    age=drift/(17+10*random(basis.phase,i,6));
                }
                if(age<=0 || age>=1)continue;
                double z=random(basis.phase,i,2)*2-1,az=random(basis.phase,i,3)*TAU;
                Vec3 dir=radial(basis.side,basis.up,az).scale(Math.sqrt(1-z*z)).add(basis.axis.scale(z));
                double speed=18+33*random(basis.phase,i,4);
                boolean ember=t>=30 && i%3==1;
                double travel=ember?radius+speed*.45*age:speed*age*(2-age);
                Vec3 p=center.add(dir.scale(travel)).add(0,-11*age*age,0);
                double strength=(1-ease((age-.37)/.63))*ease(p.length()/3.5)*fade*(ember?ease(age/.16):1);
                double size=.23+random(basis.phase,i,5)*1.05;
                if(i%4!=0){
                    Vec3 w=dir.cross(p).normalize().scale(size*.47);
                    light.quad(EaBeam.SPARK,p,dir.scale((1-age)*size*5),w,WHITE,strength);
                }else{
                    double spin=i+t*.24;
                    ink.quad(EaBeam.SHARD,p,radial(right,up,spin).scale(size*1.73),
                            radial(right,up,spin+Math.PI*.5).scale(size),WHITE,strength);
                }
            }
        }

        void circle(EaBeam.Brush ink,EaBeam.Brush light,Vec3 a,Vec3 b,double r,double live,int layer){
            if(live<.005)return;
            for(int j=0;j<=80;j++){
                double q=j/80.,angle=TAU*q+layer*1.89;
                double w=.5+.5*Math.sin(3*angle-t*.24+layer);
                Vec3 outward=radial(a,b,angle);
                Vec3 p=center.add(outward.scale(r*(1+.032*Math.sin(5*angle+t*.45))));
                Vec3 width=outward.add(a.cross(b).scale(layer<2?.11:.57)).scale(r*(layer<2?.076:.137)*(.6+.54*w));
                double strength=live*(layer<2?.85:.48)*(.45+.55*w)*ease(p.length()/3.);
                double u=q*4-t*.037;
                if(j==0){
                    ink.start(p,width,u,WHITE,strength);
                    light.start(p,width.scale(.52),u,WHITE,strength);
                }else{
                    ink.to(layer==3||layer==5?EaBeam.RIFT:EaBeam.WIND,p,width,u,WHITE,strength);
                    light.to(EaBeam.EDGE,p,width.scale(.52),u,WHITE,strength);
                }
            }
        }
    }
}

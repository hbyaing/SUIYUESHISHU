package dev.eavfx;

import com.mojang.blaze3d.vertex.*;
import com.mojang.logging.LogUtils;
import dev.starcrown.EaTempestFlash;
import dev.starcrown.EaAtmosphere;
import dev.starcrown.EaSkyArc;
import java.io.IOException;
import net.minecraft.client.renderer.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;

/** Wind at three scales, airborne stone, and rooted multi-generation thunder strokes. */
final class EaGale extends RenderType {
    private static final ResourceLocation TEXTURE=new ResourceLocation("starcrown_ea","textures/effect/ea_gale.png");
    private static final MultiBufferSource.BufferSource PAINT=MultiBufferSource.immediate(new BufferBuilder(524288));
    private static final MultiBufferSource.BufferSource LIGHT=MultiBufferSource.immediate(new BufferBuilder(262144));
    private static final RenderType WIND=type(false), ARC=type(true);
    private static final RenderType PACK_PAINT=RenderType.entityTranslucent(TEXTURE);
    private static final RenderType PACK_LIGHT=RenderType.entityTranslucentEmissive(TEXTURE);
    private static ShaderInstance paint,light;
    private EaGale(){super("ea_gale_unused",DefaultVertexFormat.POSITION_COLOR_TEX,
            VertexFormat.Mode.QUADS,256,false,false,()->{},()->{});}
    private static RenderType type(boolean add){
        return create(add?"ea_sky_arc":"ea_pressure_front",DefaultVertexFormat.POSITION_COLOR_TEX,
                VertexFormat.Mode.QUADS,262144,false,!add,CompositeState.builder()
                        .setTextureState(new TextureStateShard(TEXTURE,true,false))
                        .setShaderState(new ShaderStateShard(()->add?light:paint))
                        .setCullState(NO_CULL).setDepthTestState(LEQUAL_DEPTH_TEST).setWriteMaskState(COLOR_WRITE)
                        .setTransparencyState(add?ADDITIVE_TRANSPARENCY:TRANSLUCENT_TRANSPARENCY)
                        .createCompositeState(false));
    }
    static void register(RegisterShadersEvent event){
        paint=light=null;
        try{
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    new ResourceLocation("starcrown_ea","ea_gale"),DefaultVertexFormat.POSITION_COLOR_TEX),s->paint=s);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    new ResourceLocation("starcrown_ea","ea_gale_add"),DefaultVertexFormat.POSITION_COLOR_TEX),s->light=s);
        }catch(IOException|RuntimeException e){LogUtils.getLogger().warn("Using stock Ea wind materials",e);}
    }
    static void draw(RenderLevelStageEvent event,Vec3 base,float tick,float age,long seed){
        boolean pack=paint==null || light==null || !EaAtmosphere.mainTarget();
        var ink=pack?PACK_PAINT:WIND;
        var glint=pack?PACK_LIGHT:ARC;
        var pose=event.getPoseStack();
        Vec3 eye=event.getCamera().getPosition().subtract(base);
        pose.pushPose();
        try{
            pose.translate(-eye.x,-eye.y,-eye.z);
            var a=new EaBeam.Brush(PAINT.getBuffer(ink),pose.last(),pack);
            var b=new EaBeam.Brush(LIGHT.getBuffer(glint),pose.last(),pack);
            var inverse=WeaponPackGeometry.inverseView(pose.last());
            var field=new Field(a,b,eye,WeaponPackGeometry.direction(inverse,1,0,0).normalize(),
                    WeaponPackGeometry.direction(inverse,0,1,0).normalize(),tick,age,seed);
            field.render();
            boolean resolve=field.strength>.003 && age>68 && EaSkyArc.begin();
            if(resolve)field.arcPose=pose.last().pose();
            field.discharges();
            PAINT.endBatch(ink);LIGHT.endBatch(glint);
            if(resolve)EaSkyArc.finish();
        }finally{pose.popPose();}
    }

    private static final Vec3 Y=new Vec3(0,1,0);
    private static final double TAU=Math.PI*2;
    private static final int HALO=0,CORE=1,MIST=2,BRUSH=3,DASH=4,STAR=5,DUST=6,ROCK=7;
    private static double ramp(double t,double a,double b){
        t=Math.max(0,Math.min(1,(t-a)/(b-a)));return t*t*(3-2*t);
    }
    private static double unit(long x){
        x=(x^(x>>>30))*0xbf58476d1ce4e5b9L;
        x=(x^(x>>>27))*0x94d049bb133111ebL;
        return ((x^(x>>>31))>>>11)*0x1.0p-53;
    }
    private static Vec3 radial(double a){return new Vec3(Math.cos(a),0,Math.sin(a));}
    private static int mix(int a,int b,double p){
        p=Math.max(0,Math.min(1,p));
        int r=(int)((a>>16&255)*(1-p)+(b>>16&255)*p);
        int g=(int)((a>>8&255)*(1-p)+(b>>8&255)*p);
        return r<<16|g<<8|(int)((a&255)*(1-p)+(b&255)*p);
    }

    private static final class Field {
        org.joml.Matrix4f arcPose;
        final EaBeam.Brush body,glow;
        final Vec3 eye,right,up;
        final float t,age,turn;
        final long seed;
        final double strength,rise,heat,finale,local;
        Field(EaBeam.Brush body,EaBeam.Brush glow,Vec3 eye,Vec3 right,Vec3 up,float t,float age,long seed){
            this.body=body;this.glow=glow;this.eye=eye;this.right=right;this.up=up;
            this.t=t;this.age=age;this.seed=seed;turn=EaTempestFlash.turn(seed);
            strength=ramp(age,46,119)*(1-ramp(eye.length(),93,157));
            rise=ramp(age,65,237);heat=ramp(age,139,472);finale=ramp(age,457,544);
            local=1-ramp(eye.length(),2.2,6.4);
        }
        void render(){
            if(strength<.003)return;
            for(int i=0;i<12;i++)curl(i);
            debris();
            // A separate red glint in the sky and an answering flash near the blade.
            double scale=rise*(.79+.11*Math.sin(t*.21)+heat*.35);
            Vec3 focus=new Vec3(0,20.9,0);
            glow.quad(STAR,focus,right.scale(16*scale),up.scale(6.8*scale),0xff0833,strength*.98);
            glow.quad(STAR,focus,right.scale(7.7*scale),up.scale(4*scale),0xffb0cb,strength*.97);
            Vec3 point=new Vec3(0,3.76,0);
            double head=strength*(1-local)*(.54+.43*heat)*(1-ramp(age,552,560));
            glow.quad(STAR,point,right.scale(6+heat*3.3),up.scale(1.64+heat*1.32),0xff054f,head);
            glow.quad(STAR,point,right.scale(2.9),up.scale(1.42),0xffddfb,head);
        }
        void curl(int i){
            boolean dust=i<4;
            double band=dust?i/3.:(i-4)/7.;
            double arc=dust?3.7:2.72+unit(seed+i*302)*1.38;
            double R=(dust?5.1+band*12:6.2+band*23)*(.32+.68*rise);
            double H=dust?.35+1.34*band:2.4+band*17;
            double thickness=(dust?.48+band*1.26:.82+3.68*band)*(.52+.48*rise);
            double spin=turn+i*2.399963+t*(.034+.042*(1-band))*(dust?1.34:1);
            double weight=strength*(dust?.55:.68)*(.53+.47*rise)*(1-local*.37);
            double sweep=t*.053+i*3.18;
            int tint=dust?mix(0x607dc7,0xf5739d,heat):mix(0x587edc,0xeb7ec1,heat*(.78+.22*Math.sin(sweep)));
            int fleck=mix(0xa8caff,0xff417a,heat);
            int samples=eye.lengthSqr()>60*60?26:48;
            for(int j=0;j<=samples;j++){
                double u=(double)j/samples,fade=Math.sin(Math.PI*u);
                double a=spin+u*arc;
                Vec3 direction=radial(a);
                double r=R*(1+.12*Math.sin(a*2+sweep)+.08*Math.sin(a*3.1+i)-.23*u);
                double y=H+(dust?.33:1.38+1.15*band)*Math.sin(a+.4*i)+u*u*(dust?.58:1.7+band*3.);
                Vec3 p=direction.scale(r).add(0,y,0);
                double alpha=weight*fade*ramp(p.distanceToSqr(eye),1.4,13);
                Vec3 w=direction.scale(.55).add(0,.93,0).scale(thickness*Math.sqrt(Math.max(0,fade)));
                double s=u*.76+.233*i-t*(dust?.012:.007);
                int color=mix(tint,0x252464,.42+.30*Math.sin(u*10+sweep));
                Vec3 lip=p.add(w.scale(.45));
                if(j==0){
                    body.start(p,w,s,color,0);glow.start(lip,w.scale(.12),s,fleck,0);
                }else{
                    body.to(dust?DUST:BRUSH,p,w,s,color,alpha);
                    glow.to(BRUSH,lip,w.scale(.12),s,fleck,alpha*(.49+.44*finale));
                }
            }
        }
        void debris(){
            int count=eye.lengthSqr()>56*56?91:204;
            for(int i=0;i<count;i++){
                long h=seed+i*7907L;
                double v=unit(h)+t*(.006+.008*unit(h+1));
                double f=v-Math.floor(v);
                double r=(3.3+12.9*unit(h+2))*(.38+.62*rise)*(1+.34*f);
                double a=turn+TAU*unit(h+3)+t*(.035+.057*unit(h+4))+f*f*.93;
                double y=.04+f*f*(5.1+17*unit(h+5))*(.35+.65*rise);
                Vec3 dir=radial(a);
                Vec3 p=dir.scale(r).add(0,y,0);
                double fade=strength*ramp(f,0,.09)*(1-ramp(f,.58,1))*ramp(p.distanceToSqr(eye),2,14);
                if(fade<.016)continue;
                if(i%3==0){
                    double size=(.035+.219*Math.pow(unit(h+6),1.9))*(.53+.65*rise);
                    double rot=unit(h+7)*TAU+t*.091;
                    Vec3 x=radial(rot).scale(size),z=radial(rot+Math.PI*.5);
                    Vec3 b=Y.scale(Math.cos(a)).add(z.scale(Math.sin(a))).scale(size*.62);
                    Vec3 c=x.cross(b).normalize().scale(size*.84);
                    face(p,x,b,c,0x151020,fade);
                    face(p,b,c,x,mix(0x313864,0x762439,heat),fade);
                    face(p,c,x,b,mix(0x5a639a,0xe74c65,heat),fade);
                }else{
                    Vec3 vdir=radial(a+Math.PI*.5).add(0,.36+.56*f,0).normalize();
                    Vec3 normal=vdir.cross(p.subtract(eye)).normalize();
                    double w=.011+.055*unit(h+8);
                    glow.quad(DASH,p,vdir.scale(.23+unit(h+9)*1.28),normal.scale(w*2.6),
                            i%4==1?0xb8d5ff:mix(0x759dfe,0xff6284,heat),fade*(.51+.39*unit(h+9)));
                }
            }
        }
        void face(Vec3 p,Vec3 u,Vec3 v,Vec3 normal,int rgb,double alpha){
            Vec3 shift=eye.subtract(p).dot(normal)>0?normal:normal.scale(-1);
            body.quad(ROCK,p.add(shift),u,v,rgb,alpha);
        }

        void discharges(){
            float active=(float)(strength*ramp(age,68,137));
            if(active<.003)return;
            for(int lane=0;lane<3;lane++){
                float clock=EaTempestFlash.clock(t,turn,lane);
                int event=(int)(clock/EaTempestFlash.PERIOD);
                float q=clock-event*EaTempestFlash.PERIOD;
                long h=seed+lane*9871L+event*3679L;
                double power=active*(.23*(1-ramp(q,7,13.7))+.86*EaTempestFlash.strike(q));
                if(power<.008)continue;
                double angle=turn+TAU*(lane+.45*unit(h))/3+event*1.79;
                for(int bank=0;bank<3;bank++){
                    double a=angle+bank*TAU/3;
                    Vec3 radial=radial(a);
                    Vec3 top=radial.scale(6.5+unit(h+bank+1)*9.).add(0,18+6.4*unit(h+11+bank),0);
                    Vec3 foot=radial(a+.63*unit(h+bank+25)-.22).scale(16+unit(h+38+bank)*21)
                            .add(0,-4-19*unit(h+bank+44),0);
                    // An upper channel runs across the roof, visible from within the gale.
                    if(bank==2){
                        foot=radial(a+2.1).scale(23).add(0,11+3*unit(h+29),0);
                        top=top.add(0,-5,0);
                    }
                    discharge(top,foot,h+bank*307,bank==1?0x779dff:0xff0237,power*(bank==1?.78:1),
                            .63+.26*unit(h+149+bank),q);
                }
            }
        }

        void discharge(Vec3 from,Vec3 to,long key,int halo,double power,double width,double q){
            Vec3 across=to.subtract(from).cross(Y).normalize();
            Vec3 other=across.cross(to.subtract(from)).normalize();
            if(across.lengthSqr()<.1)return;
            Vec3[] points=new Vec3[33];
            points[0]=from;points[32]=to;
            double amp=Math.min(7.,from.distanceTo(to)*.206);
            for(int jump=16;jump>0;jump>>=1){
                for(int i=jump;i<32;i+=jump*2){
                    points[i]=points[i-jump].lerp(points[i+jump],.5)
                            .add(across.scale((unit(key+i*31)-.5)*amp))
                            .add(other.scale((unit(key+i*57)-.5)*amp));
                }
                amp*=.57;
            }
            double growth=.26+.74*ramp(q,0,1.2);
            for(int i=1;i<=32;i++){
                if((i-1)/32.>=growth)break;
                Vec3 a=points[i-1],b=points[i];
                if(i/32.>growth)b=a.lerp(b,growth*32-i+1);
                double w=width*(1-.55*i/32.);
                stroke(a,b,w,halo,power);
                if(i%7==3 && i<=26 && i/32.<=growth){
                    Vec3 root=b;
                    double sign=(i%2==1?1:-1);
                    for(int j=1;j<=6;j++){
                        Vec3 branch=b.add(to.subtract(from).scale(.022*j))
                                .add(across.scale(sign*(.49*j+unit(key+i*79+j)*1.09)))
                                .add(other.scale(unit(key+j*13+i)-.5));
                        stroke(root,branch,w*(.78-j*.108),halo,power*(1-j*.115));
                        root=branch;
                    }
                }
            }
        }
        void stroke(Vec3 a,Vec3 b,double width,int rgb,double alpha){
            Vec3 mid=a.lerp(b,.5),path=b.subtract(a).scale(.5);
            Vec3 n=path.cross(mid.subtract(eye)).normalize();
            if(n.lengthSqr()<.1)return;
            Vec3 w=n.scale(width);
            double f=alpha*ramp(mid.distanceToSqr(eye),2,13);
            if(arcPose!=null){
                double radius=width*2.05;
                EaSkyArc.segment(arcPose,a,b,n.scale(radius),right.scale(radius),up.scale(radius),rgb,f);
                return;
            }
            glow.quad(HALO,mid,path,w.scale(2.05),rgb,f*.61);
            glow.quad(HALO,mid,path,w,rgb,f*.82);
            glow.quad(CORE,mid,path,w,0xffe9fd,f);
        }
    }
}

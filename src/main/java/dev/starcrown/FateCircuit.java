package dev.starcrown;

import com.mojang.blaze3d.vertex.*;
import dev.eavfx.WeaponPackGeometry;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** An analysis lattice rooted at the actual key. A node can light only after the
 * parent front has reached it. Timestamps are in server ticks, distances in blocks. */
final class FateCircuit {
    static final int END=80;
    static float remaining(float age){return 1-FateClient.step(age,68,END);}
    private record Wire(Vec3 a,Vec3 b,float from,float to,double thickness,double rank) {}
    private record Replay(VertexBuffer buffer,Matrix4f transform,Matrix4f projection,float time){}
    private static final Vec3 Y=new Vec3(0,1,0);
    private static final double TAU=2*Math.PI;
    private static final List<Wire> TREE=grow();
    private static final List<VertexBuffer> streams=new ArrayList<>();
    private static final List<Replay> bright=new ArrayList<>();
    private static final BufferBuilder builder=new BufferBuilder(256*1024);
    private static final RenderType PACK=RenderType.entityTranslucentEmissive(FateItemRenderer.id("textures/weapon_pack/analysis_rays.png"));
    private static final MultiBufferSource.BufferSource PACK_BUFFER=MultiBufferSource.immediate(new BufferBuilder(256*1024));
    private final PoseStack.Pose packPose;
    private final VertexConsumer out;
    private final Vec3 eye,right,up;
    private final double px;
    private final float t;
    private final double life,returning,warm;

    static void begin(){bright.clear();}
    static void release(){
        for(var v:streams)v.close();
        streams.clear();bright.clear();
    }
    static void emission(){
        for(var r:bright)FateVfx.draw(r.buffer,r.transform,r.projection,1,r.time);
    }

    static void draw(Matrix4f model,Matrix4f projection,float age){
        if(age<4 || age>=END || bright.size()>=12)return;
        builder.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
        new FateCircuit(builder,null,model,projection,age).paint();
        var data=builder.endOrDiscardIfEmpty();
        if(data==null)return;
        if(streams.size()==bright.size())streams.add(new VertexBuffer(VertexBuffer.Usage.DYNAMIC));
        var stream=streams.get(bright.size());
        stream.bind();try{stream.upload(data);}finally{VertexBuffer.unbind();}
        var replay=new Replay(stream,new Matrix4f(model),new Matrix4f(projection),age);
        bright.add(replay);
        FateVfx.draw(stream,model,projection,0,age);
    }

    static void pack(PoseStack.Pose pose,Matrix4f projection,float age){
        if(age<4 || age>=END)return;
        var mv=new Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix()).mul(pose.pose());
        new FateCircuit(PACK_BUFFER.getBuffer(PACK),pose,mv,projection,age).paint();
        PACK_BUFFER.endBatch(PACK);
    }

    private FateCircuit(VertexConsumer out,PoseStack.Pose pose,Matrix4f view,Matrix4f projection,float age){
        this.out=out;
        packPose=pose;
        t=age;
        life=step(t,4,12)*remaining(age);
        returning=step(t,66,END);
        warm=step(t,55,70);
        Matrix4f inv=new Matrix4f(view).invert();
        eye=WeaponPackGeometry.eye(inv);
        right=WeaponPackGeometry.direction(inv,1,0,0).normalize();
        up=WeaponPackGeometry.direction(inv,0,1,0).normalize();
        px=2./(Math.max(.2,Math.abs(projection.m11()))*Math.max(180,Minecraft.getInstance().getMainRenderTarget().height));
    }

    private static double step(double t,double a,double b){
        t=Math.max(0,Math.min(1,(t-a)/(b-a)));
        return t*t*(3-2*t);
    }
    private static Vec3 spoke(double a){return new Vec3(Math.cos(a),0,Math.sin(a));}

    /** The bottom converges to a needle. Four tilted families of traces unfold into
     * an open square crown. The long unbroken uprights are intentionally sparse. */
    private static List<Wire> grow(){
        var lines=new ArrayList<Wire>();
        var rng=new Random(171073L);
        Path spine=new Path(lines,Vec3.ZERO,4,.034,1);
        spine.put(Y.scale(1.12),5);
        spine.put(Y.scale(42),46);
        for(int wing=0;wing<4;wing++){
            Vec3 d=spoke(Math.PI*.25+wing*TAU/4),side=Y.cross(d);
            for(int lane=0;lane<13;lane++){
                double q=(lane+.7)/13, depth=(rng.nextDouble()-.5)*2;
                double tip=1.12+q*.80;
                double reach=1.05+q*5.77;
                double width=lane%4==0?.036:lane%3==0?.021:.013;
                Vec3 root=Y.scale(tip);
                double birth=9+(tip-1.12)*46/40.88+q*8+wing*.69;
                var p=new Path(lines,root,birth,width,lane%4==0?.98:.59);
                Vec3 split=root.add(d.scale(reach)).add(side.scale(depth*q*1.55))
                        .add(0,reach*(.92+.27*rng.nextDouble()),0);
                p.put(split,reach*1.55);
                Vec3 stem=split.add(0,3.2+rng.nextDouble()*5,0);
                p.put(stem,5);
                var child=p.branch(.62);
                double span=.52+rng.nextDouble()*1.33;
                double sign=lane%2==0?-1:1;
                Vec3 fork=stem.add(side.scale(sign*span)).add(0,span,0);
                child.put(fork,2.3);
                Vec3 end=fork.add(0,1.4+rng.nextDouble()*8.6,0);
                child.put(end,5);
                child.put(end.subtract(d.scale(.45)),1);
                if(lane%2==0){
                    var trace=child.branch(.8);
                    trace.put(trace.point.add(0,4.1,0),4);
                    trace.put(trace.point.add(side.scale(-sign*.73)).add(0,.73,0),1.7);
                }
                Vec3 jog=stem.add(d.scale(sign*.38)).add(0,.38,0);
                p.put(jog,1.35);
                Vec3 high=jog.add(0,6+rng.nextDouble()*6,0);
                p.put(high,6.0);
                Vec3 shoulder=high.add(d.scale(-.28-.54*q)).add(0,.81,0);
                p.put(shoulder,1.7);
                p.put(new Vec3(shoulder.x,29+rng.nextDouble()*13,shoulder.z),9+rng.nextDouble()*4);
                if(lane%3==0){
                    // Nested right-angle bridges suggest a network rather than natural wood.
                    var bridge=new Path(lines,split,birth+reach*1.55,width*.67,.58);
                    bridge.put(split.add(side.scale(.47*sign)).add(0,.47,0),1.5);
                    bridge.put(bridge.point.add(0,2.48,0),3);
                    bridge.put(bridge.point.subtract(side.scale(.47*sign)).add(0,.47,0),1.5);
                }
            }
        }
        return List.copyOf(lines);
    }

    private static final class Path {
        final List<Wire> wires;
        Vec3 point;
        float tick;
        final double thickness,rank;
        Path(List<Wire> wires,Vec3 a,double t,double width,double level){
            this.wires=wires;point=a;tick=(float)t;thickness=width;rank=level;
        }
        void put(Vec3 next,double span){
            float end=tick+(float)span;
            wires.add(new Wire(point,next,tick,end,thickness,rank));point=next;tick=end;
        }
        Path branch(double ratio){return new Path(wires,point,tick,thickness*ratio,rank*.83);}
    }

    private static int tint(double heat,double gold,double rank){
        int red=(int)(170+85*Math.min(1,rank*.7+heat));
        int green=(int)Math.min(255,7+heat*191+gold*118);
        int blue=(int)Math.min(255,26+(1-rank)*49+heat*136+gold*17);
        return red<<16 | green<<8 | blue;
    }
    private Vec3 fold(Vec3 p) {
        return new Vec3(p.x*(1-.74*returning),p.y*(1-.92*returning),p.z*(1-.74*returning));
    }
    private void paint(){
        if(life<.002)return;
        double scan=1.15+31*step(t,23,66);
        for(var line:TREE){
            if(t<=line.from)continue;
            double progress=Math.min(1,(t-line.from)/(line.to-line.from));
            Vec3 a=fold(line.a),b=fold(line.a.lerp(line.b,progress));
            if(a.distanceToSqr(b)<1.e-7)continue;
            double head=1-step(t,line.to,line.to+6.7);
            double flash=Math.exp(-Math.abs(line.b.y-scan)*.66);
            double heat=.76*head+.46*flash+.12*Math.sin(t*.27+line.b.y*.41)*line.rank;
            double pulse=.84+.16*Math.sin(t*.18-line.a.y*.54+line.b.z*.71);
            line(a,b,line.thickness,tint(Math.max(0.,heat),warm*.56,line.rank),life*pulse*(.44+.56*line.rank));
            if(head>.05){
                Vec3 f=b.lerp(a,Math.min(1,.56/Math.max(.01,a.distanceTo(b))));
                line(f,b,line.thickness*1.23,0xffe5ba,head*life*.92);
            }
        }
        // Thin gold and violet scanning fronts, moving independently from the stationary rails.
        double density=life*step(t,14,40);
        for(int i=0;i<96 && density>.005;i++){
            double f=(i*.618033989+t*(.012+.004*(i%4)))%1.;
            double y=1.6+f*37*step(t,8,58);
            double r=(1+i%17*.31)*step(y,1.3,8);
            Vec3 p=spoke(i*2.39996).scale(r).add(0,y,0);
            line(fold(p),fold(p.add(0,.32+i%7*.42,0)),.014,i%6==0?0xff9083:0xff0528,
                    density*Math.sin(Math.PI*f)*.49);
        }
        for(int arm=0;arm<4;arm++){
            double v=(t*.018+arm*.25)%1;
            double rise=step(t,12,57);
            double h=1.3+v*rise*27;
            double r=(1.7+5.78*step(h,1.8,10))*(.9+.12*Math.sin(v*4.7));
            Vec3 last=null;
            for(int j=0;j<=32;j++){
                double u=j/32.,a=arm*2.4+t*.065+u*3.65;
                Vec3 pt=fold(spoke(a).scale(r).add(0,h+u*3.9,0));
                if(last!=null)line(last,pt,.10+.12*Math.sin(u*Math.PI),0xfb1028,
                        density*.61*Math.sin(Math.PI*u)*Math.sin(Math.PI*v));
                last=pt;
            }
        }
        double flare=step(t,31,44)*remaining(t);
        if(flare>0){
            Vec3 pivot=fold(Y.scale(9+8*step(t,28,62)));
            double reach=(9+11*step(t,37,63))*(1-.48*returning);
            star(pivot,reach,.32*reach,tint(.62,warm,1),flare);
            star(pivot,reach*.40,reach*.27,0xff7dbb,flare*.76);
        }
        star(Vec3.ZERO,.44,.29,0xff4267,life);
    }

    private void star(Vec3 origin,double w,double h,int rgb,double alpha){
        if(alpha<=.003)return;
        Vec3 dx=right.scale(w),dy=up.scale(h);
        quad(origin.subtract(dx),origin.add(dx),dy,dy,rgb,alpha,1);
    }
    private void line(Vec3 a,Vec3 b,double width,int rgb,double alpha){
        if(alpha<.012)return;
        Vec3 normal=b.subtract(a).cross(eye.subtract(a));
        double d2=normal.lengthSqr();
        if(d2<1.e-11)return;
        normal=normal.scale(1/Math.sqrt(d2));
        double wa=Math.max(width,px*eye.distanceTo(a)*.64);
        double wb=Math.max(width,px*eye.distanceTo(b)*.64);
        quad(a,b,normal.scale(wa*2.60),normal.scale(wb*2.60),rgb,alpha,0);
    }
    private void quad(Vec3 a,Vec3 b,Vec3 wa,Vec3 wb,int rgb,double alpha,int tile){
        put(a.subtract(wa),0,0,rgb,alpha,tile);put(b.subtract(wb),1,0,rgb,alpha,tile);
        put(b.add(wb),1,1,rgb,alpha,tile);put(a.add(wa),0,1,rgb,alpha,tile);
    }
    private void put(Vec3 p,float u,float v,int rgb,double alpha,int tile){
        int red=rgb>>16&255,g=rgb>>8&255,b=rgb&255;
        float opacity=(float)Math.max(0,Math.min(1,alpha));
        if(packPose==null){
            out.vertex(p.x,p.y,p.z).uv(u+tile*2,v).color(red,g,b,(int)(opacity*255+.5)).endVertex();
        }else {
            WeaponPackGeometry.put(out,packPose,p,WeaponPackGeometry.FRONT,u,(tile+.002f+.996f*v)*.5f,
                    red/255f,g/255f,b/255f,opacity);
        }
    }
}

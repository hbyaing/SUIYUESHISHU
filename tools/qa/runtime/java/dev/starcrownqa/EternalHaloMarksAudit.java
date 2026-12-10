package dev.starcrownqa;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.starcrown.EternalHaloRenderer;
import java.io.DataInputStream;
import java.lang.reflect.Proxy;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** CPU audit of the actual worn render path and emitted marker vertices; no client window or world needed. */
public final class EternalHaloMarksAudit {
    private record Stage(float heat,boolean active,boolean wings,boolean resonant) {}
    private record Point(String material,float x,float y,float z,int color,float u,float v,int light) {}
    private static final class Capture {
        final List<Point> points=new ArrayList<>();
        String name;
        float x,y,z,u,v;
        int color,light;
        VertexConsumer at(String material){
            name=material;
            return (VertexConsumer)proxy(VertexConsumer.class,(self,m,a)->{
                switch(m.getName()){
                    case "vertex" -> {if(a.length==4){x=(float)a[1];y=(float)a[2];z=(float)a[3];}}
                    case "color" -> color=((int)a[0]<<16)|((int)a[1]<<8)|(int)a[2];
                    case "uv" -> {u=(float)a[0];v=(float)a[1];}
                    case "uv2" -> light=(int)a[0];
                    case "endVertex" -> points.add(new Point(name,x,y,z,color,u,v,light));
                    default -> {}
                }
                return m.getReturnType()==VertexConsumer.class?self:null;
            });
        }
    }
    private static Object proxy(Class<?> type, java.lang.reflect.InvocationHandler handler) {
        return Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},handler);
    }
    private static void assertThat(boolean ok,String issue) {
        if(!ok)throw new AssertionError(issue);
    }
    public static void main(String[] args) throws Exception {
        Path assets=Path.of(args[0]);
        ResourceManager resources=(ResourceManager)proxy(ResourceManager.class,(self,method,a)->{
            if(!method.getName().equals("open"))throw new UnsupportedOperationException(method.getName());
            ResourceLocation path=(ResourceLocation)a[0];return Files.newInputStream(assets.resolve(path.getPath()));
        });
        EternalHaloRenderer.reload(resources);
        Class<?> stageClass=Class.forName("dev.starcrown.EternalHaloStages$Stage");
        var constructor=stageClass.getDeclaredConstructor(float.class,boolean.class,boolean.class,boolean.class);
        var draw=EternalHaloRenderer.class.getDeclaredMethod("emitWorn",PoseStack.class,Function.class,int.class,float.class,stageClass);
        constructor.setAccessible(true);draw.setAccessible(true);
        int markPoints;
        try(var in=new DataInputStream(Files.newInputStream(assets.resolve("models/accessory/eternal_halo_marks.mesh")))){
            assertThat(in.readInt()==0x45524831,"mesh header");markPoints=4*in.readInt()/3;
        }
        List<Point> reference=null;
        for(Stage s:List.of(new Stage(0,false,false,false),new Stage(.55f,false,false,false),
                new Stage(1,false,true,false),new Stage(0,true,true,false),new Stage(1,true,true,false))){
            Capture unpaired=new Capture(), pearlLow=new Capture(),pearlHigh=new Capture();
            Function<ResourceLocation,VertexConsumer> gold=id->unpaired.at(id.getPath()),
                pale=id->pearlLow.at(id.getPath()), blush=id->pearlHigh.at(id.getPath());
            var none=constructor.newInstance(s.heat,s.active,s.wings,false);
            var book=constructor.newInstance(s.heat,s.active,s.wings,true);
            draw.invoke(null,new PoseStack(),gold,15,0f,none);
            draw.invoke(null,new PoseStack(),pale,15,0f,book);
            draw.invoke(null,new PoseStack(),blush,15,35f,book);
            assertThat(unpaired.points.size()==markPoints+1700*4,"not precise marker + thorn count");
            assertThat(pearlLow.points.size()==unpaired.points.size() && pearlHigh.points.size()==unpaired.points.size(),
                    "resonance added extra geometry");
            var marks=unpaired.points.subList(0,markPoints);
            if(reference==null)reference=List.copyOf(marks);
            assertThat(reference.equals(marks),"nonresonant markers vary across stages");
            var thorns=unpaired.points.subList(markPoints,unpaired.points.size());
            assertThat(thorns.equals(pearlLow.points.subList(markPoints,pearlLow.points.size()))
                    &&thorns.equals(pearlHigh.points.subList(markPoints,pearlHigh.points.size())),
                    "book must leave the original gold thorns unchanged");
            for(int i=0;i<markPoints;i++){
                Point src=marks.get(i),a=pearlLow.points.get(i),b=pearlHigh.points.get(i);
                assertThat(a.material.endsWith("pearl.png")&&b.material.equals(a.material),"wrong resonance material");
                assertThat(a.x==src.x && a.y==src.y && a.z==src.z && b.x==src.x && b.y==src.y && b.z==src.z,
                    "resonance moved an existing star");
                assertThat(Math.abs(a.u*512+16-src.u*4096)<1e-4f && Math.abs(a.v*912+512-src.v*2048)<1e-4f,"wrong UV crop");
                assertThat(src.color==0xffffff && src.material.endsWith("eternal_halo.png"),"ordinary star unexpectedly recolored");
                assertThat(i<176*4 ? a.color==0xfff8fc&&b.color==a.color : a.color==0xfff2f7&&b.color==0xffdaeb,
                        "pearl crest or subtle rose pulse differs");
            }
            System.out.println("PASS only the same static stars change to pearl-pink with book in stage "+s);
        }
        // At full power the supplementary pass emits only eight two-segment veins, not the
        // former two rotating circles or orbiting pink plates. Age may pulse alpha, never move the paths.
        var veins=Class.forName("dev.starcrown.EternalHaloStages").getDeclaredMethod("emitVeins",
                PoseStack.Pose.class,VertexConsumer.class,float.class,float.class,boolean.class);
        veins.setAccessible(true);
        List<Point> baseline=null;
        for(float age:new float[]{0,55,220}){
            var cap=new Capture();
            veins.invoke(null,new PoseStack().last(),cap.at("veins"),age,1,true);
            assertThat(cap.points.size()==8*2*4,"unexpected outer embellishments");
            if(baseline==null)baseline=List.copyOf(cap.points);
            assertThat(baseline.equals(cap.points),"orbiting geometry remains");
            System.out.println("PASS only stationary thorn veins emitted at age "+age);
        }
    }
    private EternalHaloMarksAudit(){}
}

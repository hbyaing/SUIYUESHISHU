package dev.starcrown;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Local skin-pixel transforms for one player render. The original cube supplies
 * the UVs, mirror direction and inflation for skin, jacket, sleeves and armour. */
public final class JointMesh {
    private JointMesh() {}
    private static final Map<ModelPart, Surface> SURFACES = new WeakHashMap<>();
    // ModelPart is shared between players. Keep nested entity and first-person
    // draws isolated. Reuse the small identity tables after their first frame.
    private static final List<Map<ModelPart,Bend>> SCOPES=new ArrayList<>();
    private static final List<Runnable> RESTORE=new ArrayList<>();
    private static int depth;
    // Head attachments read ModelPart directly. Undo authored neck transforms at render exit.
    static void saveHead(ModelPart head,ModelPart hat) {
        if (depth==0 || RESTORE.get(depth-1)!=null) return;
        var before=head.storePose();var layer=hat.storePose();
        RESTORE.set(depth-1,()->{head.loadPose(before);hat.loadPose(layer);});
    }
    private static Map<ModelPart,Bend> ACTIVE=Map.of();
    static void push() {
        if (depth==SCOPES.size()) SCOPES.add(new IdentityHashMap<>());
        if (depth==RESTORE.size()) RESTORE.add(null);
        ACTIVE=SCOPES.get(depth++);
    }
    static void pop() {
        if (depth==0) return;
        var restore=RESTORE.set(depth-1,null);
        if (restore!=null) restore.run();
        ACTIVE.clear();
        ACTIVE=--depth==0?Map.of():SCOPES.get(depth-1);
    }

    static void bind(ModelPart part, Bend bend) { ACTIVE.put(part,bend); }
    static void clear() { while(depth>0) pop(); }
    // HumanoidArmorLayer copies the animated model before submitting its own cubes.
    public static void copy(ModelPart source, ModelPart target) {
        if (ACTIVE.isEmpty()) return;
        Bend bend=ACTIVE.get(source);
        if (bend!=null) bind(target,bend);
        else ACTIVE.remove(target);
    }

    /** Rest coordinates use +Y from the shoulder to the palm or hip to ankle.
     * Both adjacent pieces share exactly the same ring at the joint. */
    static final class Bend {
        final float centre, hinge, end;
        final Vector3f start, middle, goal;
        final Quaternionf upper, lower, distal;
        final Matrix4f[] rows=new Matrix4f[15];
        // The only fractional coordinates are the inflated caps of the skin layers.
        final float[] caps=new float[8];
        final Matrix4f[] capRows=new Matrix4f[8];
        int capCount;
        private java.util.function.DoubleFunction<Matrix4f> clip;
        Bend(java.util.function.DoubleFunction<Matrix4f> clip) {
            this(0,0,0,null,null,null,null,null,null);
            this.clip=clip;
        }

        Bend(float centre, float hinge, float end, Vector3f start, Vector3f middle, Vector3f goal,
             Quaternionf upper, Quaternionf lower, Quaternionf distal) {
            this.centre=centre; this.hinge=hinge; this.end=end;
            this.start=start; this.middle=middle; this.goal=goal;
            this.upper=upper; this.lower=lower; this.distal=distal;
        }

        // The pole fixes the side of the two possible solutions. Projecting it
        // onto the reach plane keeps both bone lengths constant through a turn.
        static Bend solve(float centre, float len, Vector3f start, Vector3f goal, Vector3f pole, float wrist) {
            Vector3f line=new Vector3f(goal).sub(start);
            float dist=Math.max(.0001F,line.length());
            line.div(dist);
            pole.fma(-line.dot(pole),line);
            if (pole.lengthSquared()<1e-6F) pole.set(1,0,0).fma(-line.x,line);
            if (pole.lengthSquared()<1e-6F || !pole.isFinite()) pole.set(0,0,-1);
            float height=.5F*Mth.sqrt(Math.max(0,len*len-dist*dist));
            Vector3f mid=new Vector3f(start).lerp(goal,.5F).fma(height,pole.normalize());
            var a=along(new Vector3f(mid).sub(start));
            var b=along(new Vector3f(goal).sub(mid));
            var hand=new Quaternionf(b).slerp(new Quaternionf(),.38F).rotateY(wrist);
            return new Bend(centre,len*.5F,len,start,mid,goal,a,b,len>9?b:hand);
        }
        private static Quaternionf along(Vector3f v) {
            return new Quaternionf().rotationTo(0,1,0,v.x,v.y,v.z);
        }
        Matrix4f row(float y) {
            int index=(int)y;
            if (index<0 || index>=rows.length || y!=index) {
                for (int i=0;i<capCount;i++) if (caps[i]==y) return capRows[i];
                if (capCount==caps.length) return section(y);
                caps[capCount]=y;
                return capRows[capCount++]=section(y);
            }
            if (rows[index]==null) rows[index]=section(y);
            return rows[index];
        }
        private Matrix4f section(float y) {
            if(clip!=null)return clip.apply(y);
            // Place end caps rigidly. Blend the cross section about its own
            // centre so the inside and outside of the elbow meet without gaps.
            float band=Math.min(3F,hinge*.75F);
            float f=Mth.clamp(.5F+.5F*(y-hinge)/band,0,1);
            var pos=y<hinge?new Vector3f(start).lerp(middle,y/hinge)
                    :new Vector3f(middle).lerp(goal,(y-hinge)/(end-hinge));
            var q=new Quaternionf(upper).slerp(lower,f);
            if (y>end-1.5F) q.slerp(distal,Mth.clamp((y-end+1.5F)/2F,0,1));
            if (y>end) pos.set(0,y-end,0).rotate(distal).add(goal);
            return new Matrix4f().translation(pos.x+centre,pos.y,pos.z).rotate(q).translate(-centre,-y,0);
        }
    }

    private record Point(float x,float y,float z,float u,float v) {
        Point at(Point b,float h) {
            float t=(h-y)/(b.y-y);
            return new Point(Mth.lerp(t,x,b.x),h,Mth.lerp(t,z,b.z),Mth.lerp(t,u,b.u),Mth.lerp(t,v,b.v));
        }
    }
    private record Face(Point a,Point b,Point c,Point d,float nx,float ny,float nz) {}
    private static final class Surface implements VertexConsumer {
        final List<Face> faces=new ArrayList<>();
        private final Point[] quad=new Point[4];
        private int count;
        Surface(ModelPart part) {
            var identity=new PoseStack().last();
            part.visit(new PoseStack(),(pose,path,index,cube)->{
                if (path.isEmpty()) cube.compile(identity,this,0,0,1,1,1,1);
            });
        }
        @Override public void vertex(float x,float y,float z,float r,float g,float b,float a,float u,float v,
                                     int overlay,int light,float nx,float ny,float nz) {
            quad[count++]=new Point(x*16,y*16,z*16,u,v);
            if (count<4) return;
            count=0;
            int k=0;
            while (k<4 && quad[k].y>=quad[(k+1)&3].y) k++;
            Point p=quad[k&3], q=quad[(k+1)&3], s=quad[(k+2)&3], t=quad[(k+3)&3];
            Point a0=p, b0=t;
            if (k<4 && p.y==t.y && q.y==s.y) {
                for (int h=1;h<=11;h++) {
                    if (h<=p.y || h>=q.y) continue;
                    Point a1=p.at(q,h), b1=t.at(s,h);
                    faces.add(new Face(a0,a1,b1,b0,nx,ny,nz));
                    a0=a1; b0=b1;
                }
            }
            faces.add(new Face(a0,q,s,b0,nx,ny,nz));
        }
        // ModelPart.Cube submits complete vertices. If a renderer substitutes a
        // different format, leave its draw alone instead of partially consuming it.
        @Override public VertexConsumer vertex(double x,double y,double z){return this;}
        @Override public VertexConsumer color(int r,int g,int b,int a){return this;}
        @Override public VertexConsumer uv(float u,float v){return this;}
        @Override public VertexConsumer overlayCoords(int u,int v){return this;}
        @Override public VertexConsumer uv2(int u,int v){return this;}
        @Override public VertexConsumer normal(float x,float y,float z){return this;}
        @Override public void endVertex(){}
        @Override public void defaultColor(int r,int g,int b,int a){}
        @Override public void unsetDefaultColor(){}
    }
    public static boolean draw(ModelPart part, PoseStack.Pose pose, VertexConsumer out, int light, int overlay,
                               float r,float g,float b,float a) {
        if (ACTIVE.isEmpty()) return false;
        var bend=ACTIVE.get(part);
        if (bend==null) return false;
        var surface=SURFACES.computeIfAbsent(part,Surface::new);
        if (surface.faces.isEmpty()) return false;
        var pos=new Vector3f(); var normal=new Vector3f();
        for (var f:surface.faces) {
            for (int i=0;i<4;i++) {
                Point v=switch(i){case 0->f.a;case 1->f.b;case 2->f.c;default->f.d;};
                var mat=bend.row(v.y);
                mat.transformPosition(v.x,v.y,v.z,pos).mul(.0625F);
                pose.pose().transformPosition(pos);
                mat.transformDirection(f.nx,f.ny,f.nz,normal);
                pose.normal().transform(normal).normalize();
                out.vertex(pos.x,pos.y,pos.z,r,g,b,a,v.u,v.v,overlay,light,normal.x,normal.y,normal.z);
            }
        }
        return true;
    }
}

package dev.starcrown;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Clips the original baked quads at the same moving plane as the wind. No duplicate sword or
 * depth-writing transparent faces. Works with an opaque shader-pack material too. */
final class ExcaliburUnseal implements VertexConsumer {
    static final float END = 43;
    private static final float CLOSED=9.5F, OPEN=31F;
    static boolean hiddenModel(net.minecraft.world.entity.LivingEntity owner,ItemStack stack) {
        return ExcaliburItem.isConcealed(stack) && closing(owner,stack)<=CLOSED;
    }
    /** Reverse the opening sweep on the same hand. The authoritative item is already
     * concealed, so this affects only the held model and never grants extra attack time. */
    static float closing(net.minecraft.world.entity.LivingEntity owner, ItemStack stack) {
        if (!(owner instanceof Player player) || !player.isAlive() || !ExcaliburItem.isConcealed(stack)) return -1F;
        int hand = player.getMainHandItem() == stack ? 1 : player.getOffhandItem() == stack ? 2 : 0;
        if (hand == 0) return -1F;
        // Resting changes the pose only. A real VEIL packet is the sole reason
        // to render any of the blade once the item has become concealed.
        float age = -1F;
        for (var effect : ExcaliburVisuals.activeEffects()) {
            var cue = effect.cue();
            if (cue.kind() != ExcaliburEffects.Kind.VEIL || cue.owner() != player.getId()
                    || (cue.strength() & hand) == 0 || !effect.sameGrip(player, hand)) continue;
            float elapsed=effect.age(player.level().getGameTime())+Minecraft.getInstance().getFrameTime();
            if (elapsed>=0 && elapsed<cue.kind().ticks) {
                // Let the seam travel all the way to the socket, then hand the
                // last four ticks to the air alone, without a stationary stump.
                float travel=cue.kind().ticks-4F;
                age=elapsed<travel ? OPEN-(OPEN-CLOSED)*elapsed/travel : CLOSED*(cue.kind().ticks-elapsed)/4F;
            }
        }
        return age;
    }
    static float front(double age) {
        float x=(float)ExcaliburWindMesh.sat((age-CLOSED)/(OPEN-CLOSED));
        return x*x*(3-2*x);
    }
    record Plane(float x,float y,float z,float d,Matrix4f local) {
        float at(float a,float b,float c){return x*a+y*b+z*c-d;}
        // The upturned guard overlaps the first 4.42% of the blade. The two
        // blade groups fit inside |x|=.04657, |z|=.01196 in the centred OBJ.
        // Test whole faces so that a curved guard cannot acquire a cut edge.
        boolean guard(V v) {
            float a=local.m00()*v.x+local.m10()*v.y+local.m20()*v.z+local.m30();
            float b=local.m02()*v.x+local.m12()*v.y+local.m22()*v.z+local.m32();
            return Math.abs(a)>.050F || Math.abs(b)>.013F;
        }
    }
    static Plane plane(PoseStack pose,Player player,ItemStack stack,ItemDisplayContext context,boolean left,float age){
        float position=front(age);
        if(position>=1)return null;
        var model=Minecraft.getInstance().getItemRenderer().getModel(stack,player.level(),player,player.getId()+context.ordinal());
        pose.pushPose();
        try {
            model.applyTransform(context,pose,left);
            var transform=pose.last().pose();
            Vector3f a=transform.transformPosition(0,.167382f,0,new Vector3f());
            Vector3f b=transform.transformPosition(0,1.210300f,0,new Vector3f());
            Vector3f n=new Vector3f(b).sub(a);
            if(n.lengthSquared()<1e-10f)return null;
            float limit=n.dot(a.lerp(b,position));
            return new Plane(n.x,n.y,n.z,limit,position<.045F ? new Matrix4f(transform).invert() : null);
        }finally{pose.popPose();}
    }
    private static final class V {
        float x,y,z,nx,ny,nz,u,v,h;
        int r,g,b,a,ol,oh,bl,sky;
        void write(VertexConsumer out) {
            out.vertex(x,y,z).color(r,g,b,a).uv(u,v).overlayCoords(ol,oh).uv2(bl,sky).normal(nx,ny,nz).endVertex();
        }
        void cut(V a,V b) {
            float t=a.h/(a.h-b.h);
            x=a.x+t*(b.x-a.x); y=a.y+t*(b.y-a.y); z=a.z+t*(b.z-a.z);
            u=a.u+t*(b.u-a.u); v=a.v+t*(b.v-a.v);
            nx=a.nx+t*(b.nx-a.nx); ny=a.ny+t*(b.ny-a.ny); nz=a.nz+t*(b.nz-a.nz);
            this.r=Math.round(a.r+t*(b.r-a.r));this.g=Math.round(a.g+t*(b.g-a.g));
            this.b=Math.round(a.b+t*(b.b-a.b));this.a=Math.round(a.a+t*(b.a-a.a));
            ol=a.ol;oh=a.oh;bl=a.bl;sky=a.sky;h=0;
        }
    }
    private final Plane plane;
    private final VertexConsumer out;
    private final V[] src={new V(),new V(),new V(),new V()};
    private final V[] cuts={new V(),new V(),new V(),new V()};
    private final V[] ring=new V[8];
    private int n;
    ExcaliburUnseal(VertexConsumer out,Plane plane) {this.plane=plane;this.out=out;}
    @Override public VertexConsumer vertex(double x,double y,double z) {
        var v=src[n];v.x=(float)x;v.y=(float)y;v.z=(float)z;v.h=plane.at(v.x,v.y,v.z);return this;
    }
    @Override public VertexConsumer color(int r,int g,int b,int a) {
        var v=src[n];v.r=r;v.g=g;v.b=b;v.a=a;return this;
    }
    @Override public VertexConsumer uv(float x,float y) {src[n].u=x;src[n].v=y;return this;}
    @Override public VertexConsumer overlayCoords(int x,int y) {src[n].ol=x;src[n].oh=y;return this;}
    @Override public VertexConsumer uv2(int x,int y) {src[n].bl=x;src[n].sky=y;return this;}
    @Override public VertexConsumer normal(float x,float y,float z) {var v=src[n];v.nx=x;v.ny=y;v.nz=z;return this;}
    @Override public void defaultColor(int r,int g,int b,int a) {out.defaultColor(r,g,b,a);}
    @Override public void unsetDefaultColor() {out.unsetDefaultColor();}
    @Override public void endVertex() {
        if(++n<4)return;
        n=0;
        if ((src[0].h<=0 && src[1].h<=0 && src[2].h<=0 && src[3].h<=0) ||
                (plane.local!=null && (plane.guard(src[0]) || plane.guard(src[1]) || plane.guard(src[2]) || plane.guard(src[3])))) {
            for (V vertex:src) vertex.write(out);
            return;
        }
        if (src[0].h>0 && src[1].h>0 && src[2].h>0 && src[3].h>0) return;
        int count=0;
        for(int i=0;i<4;i++){
            V a=src[(i+3)&3],b=src[i];
            if((a.h<=0)!=(b.h<=0)){cuts[i].cut(a,b);ring[count++]=cuts[i];}
            if(b.h<=0)ring[count++]=b;
        }
        if(count<3)return;
        if(count==4) {
            for(int i=0;i<4;i++)ring[i].write(out);
            return;
        }
        for(int i=2;i<count;i++){
            ring[0].write(out);ring[i-1].write(out);ring[i].write(out);ring[i].write(out);
        }
    }
}

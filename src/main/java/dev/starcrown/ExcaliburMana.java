package dev.starcrown;

import com.lowdragmc.lowdraglib.utils.Range;
import com.lowdragmc.photon.client.fx.IEffect;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.Constant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Dot;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector4f;

import static dev.starcrown.ExcaliburWindMesh.*;

/** Only the detached crescent uses a Photon sheet. The live blade draws its own
 * trail up to contact. All distances here are visual. The packet owns the path. */
final class ExcaliburMana implements IEffect {
    private static final Vec3 UP = new Vec3(0,1,0);
    private static final ResourceLocation AIR = sheet("mana_air"), GOLD = sheet("mana_gold");
    private static ResourceLocation sheet(String id) {
        return ResourceLocation.fromNamespaceAndPath(StarcrownDoll.ID,"textures/effect/excalibur_"+id+".png");
    }

    static void prepare() {
        var textures = Minecraft.getInstance().getTextureManager();
        for (var id : new ResourceLocation[]{AIR,GOLD})
            textures.preload(id, net.minecraft.Util.backgroundExecutor());
    }

    static boolean empowered(ExcaliburEffects.Effect cue) {
        return cue.strength()==2 && (cue.kind()==ExcaliburEffects.Kind.GOLD_CUT
                || cue.kind()==ExcaliburEffects.Kind.AIR_CUT);
    }

    private static final class Launch {
        final Vec3 start;
        Vec3 move=Vec3.ZERO, transfer=Vec3.ZERO;
        boolean released;

        Launch(Entity owner) { start=owner==null?null:owner.position(); }

        void follow(Entity actor,float partial,double age,double length) {
            if (released || start==null || actor==null) return;
            // Carry the launch point during wind-up, then freeze it at contact.
            // Discard teleports. The endpoint always stays at the packet hit.
            var d=actor.getPosition(partial).subtract(start);
            if (d.lengthSqr()<16) move=d.scale(Math.min(1.,length*.52/Math.max(.01,d.length())));
            if (age>=0) released=true;
        }
    }

    /** The curved front, the spine and the Photon flank share a fixed world-space plane. */
    record Path(Vec3 origin, Vec3 direction, Vec3 axis, Vec3 lateral, Vec3 right, double length,
                float height, float width, boolean gold, Vec3 clearance, double[] floor, Launch launch) {
        private double reach(double t) {
            double start=Math.min(1.66,length*.38);
            double end=length-width*.74;
            start=Math.max(.03,Math.min(end,start+launch.move.dot(direction)));
            return start+(end-start)*t*(1.34-.34*t);
        }
        private Vec3 point(double distance,double t) {
            var across=launch.move.subtract(direction.scale(launch.move.dot(direction)));
            // Only the local, aligned F5 view needs shoulder clearance. The
            // slice still faces forward, merging at the packet endpoint.
            return origin.add(direction.scale(distance)).add(across.scale((1-t)*(1-.34*t)))
                    .add(clearance.scale(offset(t)));
        }
        double floorAt(double distance) {
            double index=sat(distance/length)*(floor.length-1);
            int i=Math.min(floor.length-2,(int)index);
            double a=floor[i],b=floor[i+1];
            if (!Double.isFinite(a) || !Double.isFinite(b) || Math.abs(a-b)>.55)
                return index-i<.5?a:b;
            return a+(b-a)*(index-i);
        }
        // Use the same envelope for the handoff, Photon art and geometric ridge.
        double opening(double t) { return .105+.895*ease(t/.181); }
        Vec3 center(double t) {
            Vec3 p=unfolded(t);
            return t>=.21?p:p.add(launch.transfer.scale(1-ease(t/.21)));
        }
        private Vec3 unfolded(double t) {
            double distance=reach(t);
            Vec3 c=point(distance,t).add(0,.16,0);
            double ground=floorAt(distance);
            // Keep the tapered lower point above a flat floor on a shallow
            // cast. Steep casts and drops still follow the supplied trajectory.
            if (!Double.isFinite(ground)) return c;
            double lift=Math.min(.52,Math.max(0,ground+.91*height*opening(t)*Math.abs(axis.y)-c.y));
            return c.add(0,lift*(1-ease((Math.abs(direction.y)-.06)/.22)),0);
        }
        Vec3 foot(double t) {
            double d=reach(t);
            var p=point(d,t);
            double y=floorAt(d);
            return Double.isFinite(y)?new Vec3(p.x,y+.022,p.z):null;
        }
    }

    private static double offset(double t) {
        return 1-ease((t-.57)/.43);
    }

    // A short cast spans at most ten blocks. Cache loaded surfaces once for
    // the lower tip and its reflected light, never forcing a chunk load.
    private static double[] floor(ClientLevel level,Vec3 origin,Vec3 dir,double length,Vec3 clearance,double width) {
        int n=Math.min(20,Math.max(1,(int)Math.ceil(length*2)));
        double[] y=new double[n+1];
        for(int i=0;i<=n;i++) {
            double distance=length*i/n;
            double start=Math.min(1.66,length*.38), end=length-width*.74;
            double u=sat((distance-start)/Math.max(.01,end-start));
            double t=(1.34-Math.sqrt(1.34*1.34-1.36*u))/.68;
            Vec3 p=origin.add(dir.scale(distance)).add(clearance.scale(offset(t)));
            y[i]=Double.NaN;
            if(!level.hasChunkAt(BlockPos.containing(p)))continue;
            var hit=level.clip(new ClipContext(p,p.add(0,-2.6,0),
                    ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,null));
            if(hit.getType()==HitResult.Type.BLOCK && hit.getDirection()==Direction.UP
                    && p.y-hit.getLocation().y>.48)y[i]=hit.getLocation().y;
        }
        return y;
    }

    static Path emit(ClientLevel level, ExcaliburEffects.Effect cue,long contact) {
        if (!empowered(cue)) return null;
        Vec3 delta=cue.end().subtract(cue.start());
        double length=delta.length();
        if (length<.03) return null;
        var actor=level.getEntity(cue.owner());
        int side=actor instanceof Player p && p.getMainArm()==HumanoidArm.LEFT?-1:1;
        var cut=cue.cut();
        Vec3 dir=delta.scale(1./length);
        Vec3 forward=dir.multiply(1,0,1);
        if (forward.lengthSqr()<1.e-6) {
            double yaw=Math.toRadians(actor==null?0:actor.getYRot());
            forward=new Vec3(-Math.sin(yaw),0,Math.cos(yaw));
        } else forward=forward.normalize();
        // Roll about the actual ray, even at high pitch. Keep the horizontal
        // shoulder clearance separate from the normal of the cutting plane.
        Vec3 right=forward.cross(UP).normalize();
        Vec3 vertical=right.cross(dir).normalize();
        Vec3 across=dir.cross(vertical).normalize();
        double angle=Math.toRadians(cut.degrees*side);
        Vec3 axis=vertical.scale(Math.cos(angle)).add(across.scale(Math.sin(angle)));
        Vec3 normal=dir.cross(axis).normalize();
        if(cut==ExcaliburEffects.Cut.BACK) side=-side;
        boolean gold=cue.kind()==ExcaliburEffects.Kind.GOLD_CUT;
        Vec3 origin=cue.start().add(0,-.10,0);
        // One world-space cut for every observer. Looking along the path
        // exposes only the thin cross section. From the side the 24-frame
        // art becomes visible through ordinary perspective foreshortening.
        var mc=Minecraft.getInstance();
        Vec3 eye=mc.gameRenderer.getMainCamera().getPosition();
        double acrossEye=Math.abs(eye.subtract(origin).dot(right));
        double rear=actor!=null && actor==mc.getCameraEntity() && !mc.options.getCameraType().isFirstPerson()
                ? ease((origin.subtract(eye).dot(forward)-.35)/2.7)*(1-ease((acrossEye-.12)/1.10)) : 0;
        // A horizontal crescent viewed exactly from behind would disappear
        // into the head. Pass just above the outside shoulder in that view.
        // The whole offset is fixed at launch and fades out before impact.
        boolean flat=cut==ExcaliburEffects.Cut.SWEEP;
        double lift=flat?.99:cut==ExcaliburEffects.Cut.DROP?0:.16;
        Vec3 clearance=right.scale(side*(flat?.96:1.01)).add(vertical.scale(lift))
                .scale(rear*Math.min(1.,.39*length));
        double distance=clearance.length();
        if (distance>.001) {
            Vec3 target=origin.add(clearance);
            var barrier=level.clip(new ClipContext(origin,target,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,null));
            if (barrier.getType()==HitResult.Type.BLOCK)
                clearance=clearance.scale(Math.max(0,origin.distanceTo(barrier.getLocation())-.15)/distance);
        }
        float height=(float)Math.min(gold?2.04:1.89,Math.max(.74,length*.75));
        float width=(float)Math.min(height*.745,length*.56);
        Path path=new Path(origin,dir,axis,normal,right,length,height,width,gold,clearance,
                floor(level,origin,dir,length,clearance,width),new Launch(actor));
        // At contact the trail is still visible on the hand. Only the released
        // flank has a flipbook. Photon maps local -X to the leading edge.
        if (length>.42) new ExcaliburMana(level,path,contact,cue).launch();
        return path;
    }

    private final ClientLevel level;
    private final Path path;
    private final int owner,ticks;
    private final long contact;
    private final Constant frame=new Constant(0);
    private final Vector4f color=new Vector4f(1);

    private ExcaliburMana(ClientLevel level,Path path,long contact,ExcaliburEffects.Effect cue) {
        this.level=level;
        this.path=path;
        this.owner=cue.owner();
        this.ticks=cue.kind().ticks;
        this.contact=contact;
    }

    private void launch() {
        // Photon rotates XYZ. The columns of the sheet basis are -ray, axis,
        // -normal. At a cardinal singularity fold Z into X to keep the roll.
        Vec3 n=path.lateral, y=path.axis, d=path.direction;
        double yz=Math.hypot(n.y,n.z);
        float xRot=(float)Math.toDegrees(yz<1.e-7?Math.atan2(y.z,y.y):Math.atan2(n.y,-n.z));
        float yRot=(float)Math.toDegrees(Math.atan2(-n.x,yz));
        float zRot=yz<1.e-7?0:(float)Math.toDegrees(Math.atan2(-y.x,-d.x));
        var emitter=new ParticleEmitter();
        var c=emitter.config;
        c.setLooping(false);
        c.setDuration(2);
        c.setMaxParticles(1);
        c.emission.setEmissionRate(new Constant(1));
        c.shape.setShape(new Dot());
        c.setStartSpeed(new Constant(0));
        int remaining=(int)Math.max(0,contact-ExcaliburVisuals.beamClock());
        c.setStartLifetime(new Constant(remaining+ticks+2));
        c.setStartSize(new NumberFunction3(path.width,path.height,1F));
        c.setStartRotation(new NumberFunction3(xRot,yRot,zRot));
        c.renderer.setRenderMode(RendererSetting.Particle.Mode.Vertical);
        c.material.setCull(false);
        c.material.setDepthMask(false);
        var texture=new TextureMaterial(path.gold?GOLD:AIR);
        texture.discardThreshold=.002F;
        c.material.setMaterial(texture);
        c.lights.setEnable(true);
        c.uvAnimation.setEnable(true);
        c.uvAnimation.setTiles(new Range(4,6));
        c.uvAnimation.setFrameOverTime(frame);
        emitter.emmit(this,path.origin.toVector3f(),null,null);
        emitter.update();
    }

    @Override public ClientLevel getLevel() { return level; }

    @Override public void updateFXObjectFrame(IFXObject object,float partial) {
        double age=ExcaliburVisuals.beamClock()-contact+partial;
        if(!path.launch.released) {
            Entity actor=level.getEntity(owner);
            path.launch.follow(actor,partial,age,path.length);
            if(path.launch.released && age<1.5 && path.length>2.8 && actor instanceof Player p) {
                Vec3 aim=path.unfolded(0);
                Vec3 source=ExcaliburWindBlade.releasePoint(owner,p.getMainArm()==HumanoidArm.LEFT,contact,aim);
                if(source!=null && level.clip(new ClipContext(aim,source,ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE,null)).getType()==HitResult.Type.MISS)
                    path.launch.transfer=source.subtract(aim);
            }
        }
        double t=age/ticks;
        var emitter=(ParticleEmitter)object;
        if (t<0 || t>=1) {
            emitter.setRGBAColor(color.set(1,1,1,0));
            return;
        }
        frame.setNumber((int)(t*24));
        float opening=(float)path.opening(t);
        object.updateScale(new Vector3f(opening));
        double opacity=ease(t*14)*ease((1.-t)*6.);
        emitter.setRGBAColor(color.set(1,1,1,(float)opacity));
        object.updatePos(path.center(t).toVector3f());
    }
}

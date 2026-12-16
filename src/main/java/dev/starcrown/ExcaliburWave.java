package dev.starcrown;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Travelling arc, aligned to the floor under each spoke. Neither a rectangular hitbox
 * nor a single damage tick. Both sides use the same contact clock and ground sampler. */
@Mod.EventBusSubscriber(modid=StarcrownDoll.ID)
final class ExcaliburWave {
    static final int WINDUP=7, TAIL=10, DURATION=WINDUP+20+TAIL, SPOKES=96;
    enum Tier {
        SHORT(6,90,10,1.5,14,10), WIDE(16,120,18,2.5,24,16), FULL(30,150,24,4,32,20);
        private static final Tier[] ORDER=values();
        static Tier decode(int id) {return ORDER[Math.min(ORDER.length-1,id)];}
        final int ticks,range,damage,travel;
        final double half,height;
        Tier(int ticks,int arc,int range,double height,int damage,int travel) {
            this.ticks=ticks; half=Math.toRadians(arc*.5); this.range=range;
            this.height=height; this.damage=damage; this.travel=travel;
        }
        double distance(double age) {
            double t=Mth.clamp((age-WINDUP)/travel,0.,1.);
            return range*t*(1.22-.22*t);
        }
    }
    static Tier tier(int ticks) {
        return ticks>=Tier.FULL.ticks?Tier.FULL:ticks>=Tier.WIDE.ticks?Tier.WIDE:ticks>=Tier.SHORT.ticks?Tier.SHORT:null;
    }
    // A wave released on the final tick may land after the gold window has closed.
    private static DamageSource currentSource;
    static boolean fromWave(DamageSource source) {return source==currentSource;}
    private static final List<ExcaliburWave> FLIGHTS=new ArrayList<>();

    private final ServerLevel world;
    private final ServerPlayer owner;
    private final long born;
    private final Surface surface;
    private final Set<Integer> hits=new HashSet<>();
    private double last;
    private boolean sounded;

    private ExcaliburWave(ServerPlayer p, Vec3 origin, Vec3 axis,Tier tier) {
        owner=p;
        world=p.serverLevel();
        born=world.getGameTime();
        surface=new Surface(world,origin,axis,tier);
    }

    static void launch(ServerPlayer p, InteractionHand hand,Tier tier,int held) {
        double yaw=Math.toRadians(p.getYRot());
        Vec3 axis=new Vec3(-Math.sin(yaw),0,Math.cos(yaw));
        Vec3 origin=p.position();
        var down=ExcaliburItem.trace(p,origin.add(0,.55,0),origin.add(0,-2.75,0));
        if(down.getType()==HitResult.Type.BLOCK && down.getDirection()==Direction.UP)origin=down.getLocation();
        FLIGHTS.add(new ExcaliburWave(p,origin,axis,tier));
        ExcaliburEffects.sweep(p,origin,axis,hand,tier,held);
    }

    /** Half-block radial samples are cached once the wave reaches them. A deep drop,
     * an unloaded column or a solid wall terminates that spoke without bridging it. */
    static final class Surface {
        final Level world;
        final Tier tier;
        final Vec3 origin,axis,side;
        final Vec3[] dir=new Vec3[SPOKES+1];
        private final double[][] y;
        private int built;

        Surface(Level level,Vec3 start,Vec3 direction,Tier tier) {
            this.tier=tier;
            y=new double[SPOKES+1][2*tier.range+1];
            world=level;
            origin=start;
            axis=direction.normalize();
            side=new Vec3(axis.z,0,-axis.x);
            for(int i=0;i<=SPOKES;i++) {
                double theta=tier.half*(2.*i/SPOKES-1.);
                dir[i]=axis.scale(Math.cos(theta)).add(side.scale(Math.sin(theta)));
                y[i][0]=origin.y;
            }
        }

        void advance(double radius) {
            int end=Math.min(2*tier.range,(int)Math.ceil(2*radius));
            while(built<end) {
                int k=++built;
                for(int i=0;i<=SPOKES;i++) {
                    double previous=y[i][k-1];
                    y[i][k]=Double.isFinite(previous) ? sample(dir[i],k*.5,previous) : Double.NaN;
                }
            }
        }

        private double sample(Vec3 d,double r,double h) {
            double x=origin.x+d.x*r, z=origin.z+d.z*r;
            if(!world.hasChunkAt(BlockPos.containing(x,h,z)))return Double.NaN;
            Vec3 start=new Vec3(x,h+1.035,z);
            var floor=world.clip(new ClipContext(start,new Vec3(x,h-1.18,z),
                    ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,null));
            if(floor.getType()!=HitResult.Type.BLOCK || floor.getDirection()!=Direction.UP || floor.isInside())return Double.NaN;
            double next=floor.getLocation().y;
            if(next>h+1.01 || next<h-1.15)return Double.NaN;
            // Trace across each step as well: a thin pane can stand between two floor samples.
            Vec3 top=new Vec3(x,Math.max(next,h)+.32,z);
            if(world.clip(new ClipContext(top.subtract(d.scale(.5)),top,ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,null)).getType()==HitResult.Type.BLOCK)return Double.NaN;
            return next;
        }

        double height(int i,double r) {
            double t=Mth.clamp(2*r,0,built);
            int k=(int)t;
            double floor=y[i][k];
            return k==built || t==k?floor:Mth.lerp(t-k,floor,y[i][k+1]);
        }

        Vec3 point(int i,double r,double up) {
            double h=height(i,r);
            if(!Double.isFinite(h))return null;
            return new Vec3(origin.x+dir[i].x*r,h+up,origin.z+dir[i].z*r);
        }
    }

    private boolean step() {
        if(!owner.isAlive() || owner.isRemoved() || owner.serverLevel()!=world || owner.isSpectator()
                || AvalonItem.isSheltered(owner))return true;
        long age=world.getGameTime()-born;
        if(age<WINDUP)return false;
        if(!sounded) {
            sounded=true;
            ExcaliburEffects.sweepSound(owner,surface.origin);
        }
        Tier tier=surface.tier;
        double radius=tier.distance(age);
        if(radius<=last)return false;
        surface.advance(radius);
        Vec3 origin=surface.origin;
        AABB bounds=new AABB(origin,origin).inflate(radius+1,Math.min(radius+tier.height+1,2*tier.range),radius+1);
        for(var target:world.getEntitiesOfClass(LivingEntity.class,bounds)) {
            if(hits.contains(target.getId()) || !ExcaliburItem.canStrike(owner,target))continue;
            AABB box=target.getBoundingBox();
            Vec3 rel=box.getCenter().subtract(origin).multiply(1,0,1);
            double range=rel.length(), width=target.getBbWidth()*.5;
            if(range-width>radius || range+width<last || range<1e-4)continue;
            double angle=Math.atan2(rel.dot(surface.side),rel.dot(surface.axis));
            if(Math.abs(angle)>tier.half)continue;
            int i=Mth.clamp((int)Math.round((angle/tier.half+1)*.5*SPOKES),0,SPOKES);
            double h=surface.height(i,Math.min(radius,Math.max(0,range-width)));
            if(!Double.isFinite(h) || box.minY>h+tier.height || box.maxY<h+.02)continue;
            // A neighbouring spoke cannot hit through a narrow post or a corner.
            Vec3 probe=origin.add(rel.normalize().scale(Math.max(0,range-width-.55))).add(0,h-origin.y+.62,0);
            if(ExcaliburItem.trace(owner,probe,box.getCenter()).getType()!=HitResult.Type.MISS)continue;
            hits.add(target.getId());
            boolean accepted;
            var previousSource=currentSource;
            currentSource=owner.damageSources().playerAttack(owner);
            try {accepted=target.hurt(currentSource,tier.damage);}
            finally {currentSource=previousSource;}
            if(accepted) {
                target.knockback(.58,-rel.x,-rel.z);
                ExcaliburEffects.beamHit(owner,box.getCenter());
            }
        }
        last=radius;
        return age>=WINDUP+tier.travel;
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e) {
        if(e.phase==TickEvent.Phase.END)
            for(int i=FLIGHTS.size()-1;i>=0;i--)if(FLIGHTS.get(i).step())FLIGHTS.remove(i);
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent e) { FLIGHTS.clear(); }
}

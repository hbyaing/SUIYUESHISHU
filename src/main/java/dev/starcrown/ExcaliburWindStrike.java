package dev.starcrown;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Flight time, world-space origin and the tier are shared by the visual and the hurt wave. */
@Mod.EventBusSubscriber(modid=StarcrownDoll.ID)
final class ExcaliburWindStrike {
    private static final List<ExcaliburWindStrike> FLIGHTS = new ArrayList<>();
    private final ServerPlayer caster;
    private final ServerLevel level;
    private final long born;
    private final Vec3 from, direction;
    private final double length, travel, radius;
    private final int power;
    private final Set<Integer> touched = new HashSet<>();
    private double previous;
    private boolean rewarded;

    static double duration(double distance) { return Math.min(10,1.6+.36*distance); }
    static double scale(int power) { return switch(power){case 3 -> 1.72; case 2 -> 1.33; default -> 1;}; }

    private ExcaliburWindStrike(ServerPlayer p, Vec3 start, Vec3 end, int tier) {
        caster=p;
        level=p.serverLevel();
        born=level.getGameTime();
        from=start;
        Vec3 path=end.subtract(start);
        length=path.length();
        travel=duration(length);
        direction=path.normalize();
        power=tier;
        radius=switch(tier){case 3 -> 3.15; case 2 -> 2.25; default -> 1.4;};
    }

    static void launch(ServerPlayer p, int power) {
        Vec3 eye=p.getEyePosition();
        var hit=ExcaliburItem.trace(p,eye,eye.add(p.getLookAngle().scale(24)));
        Vec3 end=hit.getLocation();
        Vec3 muzzle=ExcaliburEffects.release(p,power,eye,end,hit.getType()==HitResult.Type.BLOCK?hit.getDirection():null);
        if(muzzle.distanceToSqr(end)>1e-6)FLIGHTS.add(new ExcaliburWindStrike(p,muzzle,end,power));
    }

    private boolean step() {
        if(!caster.isAlive() || caster.isRemoved() || caster.isSpectator() || caster.serverLevel()!=level
                || AvalonItem.isSheltered(caster))return true;
        long elapsed=level.getGameTime()-born;
        if(elapsed<=0)return false;
        double offset=length*Math.min(1,elapsed/travel);
        Vec3 a=from.add(direction.scale(previous)), b=from.add(direction.scale(offset));
        var obstacle=ExcaliburItem.trace(caster,from,b);
        boolean stopped=obstacle.getType()==HitResult.Type.BLOCK;
        if(stopped){
            b=obstacle.getLocation();
            offset=from.distanceTo(b);
            if(offset<=previous)return true;
        }
        for(var target:level.getEntitiesOfClass(LivingEntity.class,new AABB(a,b).inflate(radius))) {
            if(touched.contains(target.getId()) || !ExcaliburItem.canStrike(caster,target))continue;
            AABB box=target.getBoundingBox();
            if(!ExcaliburItem.withinBeam(caster,box,a,direction,offset-previous,radius))continue;
            touched.add(target.getId());
            float damage=power==3?22:power==2?16:12;
            if(!target.hurt(caster.damageSources().playerAttack(caster),damage))continue;
            if(!rewarded) {
                rewarded=true;
                ExcaliburPower.gain(caster,ExcaliburPower.windReward(power));
            }
            target.knockback(power==3?2.05:power==2?1.68:1.5,-direction.x,-direction.z);
            if(power>1) {
                double resistance=target.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE);
                target.push(0,(power==3?.74:.46)*Math.max(0,1-resistance),0);
                target.hurtMarked=true;
            }
        }
        previous=offset;
        return stopped || elapsed>=travel;
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if(event.phase!=TickEvent.Phase.END)return;
        for(int i=FLIGHTS.size()-1;i>=0;i--)if(FLIGHTS.get(i).step())FLIGHTS.remove(i);
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        FLIGHTS.removeIf(f->f.caster==event.getEntity());
    }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        FLIGHTS.removeIf(f->f.caster==event.getEntity());
    }
    @SubscribeEvent public static void shutdown(ServerStoppedEvent event) { FLIGHTS.clear(); }
}

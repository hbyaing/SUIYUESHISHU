package dev.starcrown;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.CriticalHitEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** One gauge per bearer. The light on an item is visual, never a source of mana. */
@Mod.EventBusSubscriber(modid=StarcrownDoll.ID)
public final class ExcaliburPower {
    private ExcaliburPower() {}
    static final int MAX=100, REFUND=20, REST_CAP=30, DASH_COST=10;
    private static final String MP="starcrowndoll_excalibur_mana", REST="starcrowndoll_excalibur_rest";
    private static final Map<ServerPlayer,Strike> DIRECT=new WeakHashMap<>();
    private static final class Strike {
        final int id;
        final long tick;
        final boolean follow, revealed;
        boolean critical;
        int awarded;
        Strike(ServerPlayer p,LivingEntity target,boolean follow,boolean revealed) {
            id=target.getId(); tick=ExcaliburCombat.now(p); this.follow=follow; this.revealed=revealed;
        }
    }
    public static int mana(ServerPlayer p) { return Math.max(0,Math.min(MAX,p.getPersistentData().getInt(MP))); }
    static boolean full(ServerPlayer p) { return mana(p)==MAX; }
    private static void change(ServerPlayer p,int value) {
        int before=mana(p), after=Math.min(MAX,Math.max(0,value));
        if(before==after)return;
        p.getPersistentData().putInt(MP,after);
        ExcaliburCombat.sync(p);
        if(after==MAX && p.connection!=null)
            p.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.PLAYERS,.88F,1.45F);
    }
    static void combat(ServerPlayer p) { p.getPersistentData().putLong(REST,ExcaliburCombat.now(p)+100); }
    static void gain(ServerPlayer p,int amount) {
        combat(p);
        if(!ExcaliburSurge.bound(p)) change(p,mana(p)+amount);
    }
    static boolean afford(ServerPlayer p,int cost) {
        if(mana(p)>=cost || ExcaliburSurge.active(p))return true;
        ExcaliburCombat.notice(p,"insufficient",cost);
        return false;
    }
    static boolean spend(ServerPlayer p,int cost) {
        if(!afford(p,cost))return false;
        combat(p);
        if(!full(p) && !ExcaliburSurge.active(p))change(p,mana(p)-cost);
        return true;
    }
    // The full gauge is reserved through the whole chant. Settle only after a legal beam path exists.
    static void release(ServerPlayer p) { combat(p); change(p,REFUND); }
    static int windCost(int tier) { return (tier-1)*5; }
    static int windReward(int tier) { return tier==3?30:tier==2?15:5; }
    // A secondary target can accept damage before vanilla decides whether the
    // primary target was hit critically. Credit only the difference on contact.
    static void melee(ServerPlayer p,LivingEntity target,boolean follow,boolean revealed,boolean connected) {
        DIRECT.remove(p);
        int awarded=connected?(follow?20:revealed?15:10):0;
        if(awarded>0)gain(p,awarded);
        if(target!=null) {
            Strike strike=new Strike(p,target,follow,revealed);
            strike.awarded=awarded;
            DIRECT.put(p,strike);
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void critical(CriticalHitEvent e) {
        if(!(e.getEntity() instanceof ServerPlayer p))return;
        Strike s=DIRECT.get(p);
        if(s!=null && s.tick==ExcaliburCombat.now(p) && s.id==e.getTarget().getId())
            s.critical=e.getResult()==Event.Result.ALLOW || e.isVanillaCritical() && e.getResult()!=Event.Result.DENY;
    }
    // The damage hook also covers creative mode. hurtEnemy covers absorbed hits.
    static void contact(ServerPlayer p,LivingEntity target) {
        Strike s=DIRECT.get(p);
        if(s!=null && s.tick==ExcaliburCombat.now(p) && s.id==target.getId()) {
            DIRECT.remove(p);
            int amount=s.follow?20:s.critical || s.revealed?15:10;
            if(amount>s.awarded)gain(p,amount-s.awarded);
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damaged(LivingDamageEvent e) {
        if(e.getAmount()<=0)return;
        if(e.getEntity() instanceof ServerPlayer p)combat(p);
        if(e.getSource().getEntity() instanceof ServerPlayer p) {
            combat(p);
            if(e.getSource().getDirectEntity()==p && e.getSource().is(net.minecraft.world.damagesource.DamageTypes.PLAYER_ATTACK)
                    && !ExcaliburWave.fromWave(e.getSource()))contact(p,e.getEntity());
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void kill(LivingDeathEvent e) {
        if(e.getSource().getEntity() instanceof ServerPlayer p && e.getSource().getDirectEntity()==p
                && p.getMainHandItem().getItem() instanceof ExcaliburItem && !ExcaliburSurge.bound(p)
                && e.getSource().is(net.minecraft.world.damagesource.DamageTypes.PLAYER_ATTACK)
                && !ExcaliburWave.fromWave(e.getSource()) && !DivineSeven.ally(p,e.getEntity()))gain(p,5);
    }
    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent e) {
        if(e.phase!=TickEvent.Phase.END || !(e.player instanceof ServerPlayer p) || p.isSpectator() || !p.isAlive()
                || !p.isHolding(StarcrownDoll.EXCALIBUR.get()) || mana(p)>=REST_CAP || ExcaliburSurge.bound(p))return;
        long now=ExcaliburCombat.now(p);
        var data=p.getPersistentData();
        if(!data.contains(REST)){combat(p);return;}
        if(now<data.getLong(REST))return;
        data.putLong(REST,now+20);
        change(p,Math.min(REST_CAP,mana(p)+2));
    }
}

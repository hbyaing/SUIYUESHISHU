package dev.starcrown;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static dev.starcrown.ExcaliburSwordStroke.ease;

/** Independent projection of the gold and blink clocks for the bearer and observers. */
@Mod.EventBusSubscriber(modid=StarcrownDoll.ID,value=Dist.CLIENT)
final class ExcaliburGleam {
    private record Window(ExcaliburSurge.Sync state,long received) {
        long elapsed() { return ExcaliburVisuals.beamClock()-received; }
    }
    private static final Map<UUID,Window> WINDOWS=new HashMap<>();
    private ExcaliburGleam() {}

    static void receive(ExcaliburSurge.Sync s) {
        var mc=Minecraft.getInstance();
        if(s.remaining()<=0) {
            if(WINDOWS.remove(s.owner())!=null)finish(s);
        }
        else if(mc.level!=null && mc.level.dimension().location().equals(s.world()))
            WINDOWS.put(s.owner(),new Window(s,ExcaliburVisuals.beamClock()));
    }
    // Vanilla retries use while a key is held. A held solar charge may not
    // turn into a wind cast when the server closes the gold window.
    private static void finish(ExcaliburSurge.Sync s) {
        var mc=Minecraft.getInstance();
        if(mc.player!=null && s.owner().equals(mc.player.getUUID()) && mc.options.keyUse.isDown()
                && mc.player.getItemInHand(s.hand()).getItem() instanceof ExcaliburItem)
            ExcaliburChant.Client.blockUntilRelease(s.hand());
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
        WINDOWS.clear();
    }
    @SubscribeEvent public static void advance(TickEvent.ClientTickEvent e) {
        if(e.phase!=TickEvent.Phase.END)return;
        var level=Minecraft.getInstance().level;
        WINDOWS.values().removeIf(w->{
            if(level==null || !level.dimension().location().equals(w.state.world()))return true;
            if(w.elapsed()<w.state.remaining())return false;
            finish(w.state);
            return true;
        });
    }
    static int remaining(Player p) {
        var w=WINDOWS.get(p.getUUID());
        return w==null || w.state.age()+w.elapsed()<0?0:(int)Math.max(0,w.state.remaining()-w.elapsed());
    }
    static boolean instant(Player p) {
        var w=WINDOWS.get(p.getUUID());
        if(w==null || remaining(p)<=0)return false;
        return w.state.pursuit()>w.elapsed()
                || charging(p,w.state.hand()) && ExcaliburItem.instantSweep(p.getUseItem());
    }
    static boolean charging(Player p,InteractionHand hand) {
        return p.isUsingItem() && p.getUsedItemHand()==hand && reserved(p,hand) && remaining(p)>0
                && p.getUseItem().getItem() instanceof ExcaliburItem && !ExcaliburItem.invoking(p.getUseItem());
    }
    static float charge(Player p,InteractionHand hand,float partial) {
        if(!charging(p,hand))return -1;
        float held=p.getTicksUsingItem()+partial;
        return instant(p)?30+held:held;
    }
    static int tier(Player p,InteractionHand hand) {
        var cue=wave(p,hand);
        return cue==null?0:cue.cue().waveTier().ordinal()+1;
    }
    static float preparation(Player p,InteractionHand hand) {
        var cue=wave(p,hand);
        return cue==null?0:cue.cue().wavePreparation()*2;
    }
    static boolean reserved(Player p,InteractionHand hand) {
        Window w=WINDOWS.get(p.getUUID());
        return w!=null && w.state.hand()==hand;
    }
    private static ExcaliburVisuals.Active wave(Player p,InteractionHand hand) {
        ExcaliburVisuals.Active latest=null;
        for(var event:ExcaliburVisuals.activeEffects()) {
            var cue=event.cue();
            if(cue.kind()==ExcaliburEffects.Kind.SUNWAVE && cue.owner()==p.getId()
                    && cue.waveHand()==(hand==InteractionHand.MAIN_HAND?1:2))latest=event;
        }
        return latest;
    }
    static float cutAge(Player p, InteractionHand hand, float partial) {
        var event=wave(p,hand);
        if(event==null)return -1;
        float age=event.age(p.level().getGameTime())+partial;
        if(age>=12 && (p.isUsingItem() || p.swinging || ExcaliburMotion.manaAge(p,hand,partial)>=0))return -1;
        return age;
    }
    static float previousBlink(Player p,float partial) {
        for(var event:ExcaliburVisuals.activeEffects()) {
            if(event.cue().kind()==ExcaliburEffects.Kind.BLINK && event.cue().owner()==p.getId())
                return event.age(p.level().getGameTime())+partial;
        }
        return -1;
    }
    static float blinkAge(Player p, InteractionHand hand,float partial) {
        Window w=WINDOWS.get(p.getUUID());
        return w==null || w.state.pursuit()<=0 || w.state.hand()!=hand?-1:
                ExcaliburSurge.SWEEP-w.state.pursuit()+w.elapsed()+partial;
    }

    /** 0..1 lights the sword guard to point, 1..2 drains it from point to guard. */
    static float phase(Player p, InteractionHand hand,float partial) {
        Window w=WINDOWS.get(p.getUUID());
        if(w!=null && w.state.hand()==hand) {
            float age=w.state.age()+w.elapsed()+partial;
            float remaining=w.state.remaining()-w.elapsed()-partial;
            return ease(age,0,8)+ease(40-remaining,0,40);
        }
        return 0;
    }
    static float pulse(Player p,InteractionHand hand,float partial) {
        Window w=WINDOWS.get(p.getUUID());
        if(w==null || w.state.hand()!=hand)return 1;
        double t=w.elapsed()+partial;
        double remaining=w.state.remaining()-t;
        if(w.state.pursuit()>t)return 1.15f+.18f*(float)Math.cos(t*.78);
        if(remaining<100)return .70f+.27f*(float)Math.cos(remaining*.37);
        return .96f+.06f*(float)Math.cos(t*.23);
    }
}

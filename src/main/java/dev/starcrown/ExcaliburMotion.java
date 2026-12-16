package dev.starcrown;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** One client clock per visible player. Switching cameras never restarts a pose.
 * These samples change only the render pose and never write to the held item. */
@Mod.EventBusSubscriber(modid=StarcrownDoll.ID, value=Dist.CLIENT)
final class ExcaliburMotion {
    private static final int IDLE_TICKS=160, LOWER_TICKS=23;
    private static final Map<Player, Track> TRACKS = new WeakHashMap<>();
    private ExcaliburMotion() {}

    private static final class Track {
        final InteractionHand hand;
        final int slot;
        Vec3 last;
        int still, drawAge;
        float lastSprint, sprint;
        float lastBrace, brace;
        int guardTicks, guardEnd = -100;
        float trailingAge=32F;
        boolean trailingReturn;
        float previous, progress;
        // -1 is a real value on the tick when vanilla starts a swing.
        int lastSwing=Integer.MIN_VALUE;
        InteractionHand cutting;
        ExcaliburEffects.Cut cut=ExcaliburEffects.Cut.RISE, previousCut=cut;
        long manaContact=Long.MIN_VALUE, previousMana=Long.MIN_VALUE;
        final ExcaliburSwing arc=new ExcaliburSwing();
        Track(Player player, InteractionHand held) {
            last=player.position();
            hand=held;
            slot=player.getInventory().selected;
        }

        void update(AbstractClientPlayer player) {
            // The first-person hand rig is sampled separately for the item and
            // the sleeves. Advance these transitions only once per client tick.
            if(drawAge<ExcaliburSwing.DRAW_TICKS+1)drawAge++;
            lastSprint=sprint;
            boolean running=player.isSprinting() && !player.isPassenger() && !player.isSwimming()
                    && !player.isFallFlying() && !player.isUsingItem();
            sprint=Mth.approach(sprint,running?1F:0F,running?.125F:.10F);
            float lunge=ExcaliburGleam.blinkAge(player,hand,0);
            float wave=ExcaliburGleam.cutAge(player,hand,0);
            // Do not let vanilla's right-click hand swing start a hidden ordinary
            // attack that takes over when the shorter lunge returns to rest.
            boolean casting=ExcaliburChargePose.twoHanded(player)!=null
                    || (lunge>=0 && lunge<13 && manaContact==Long.MIN_VALUE) || (wave>=0 && wave<12)
                    || ExcaliburGleam.charging(player,hand);
            boolean bracing=!casting && hand==InteractionHand.MAIN_HAND && player.getOffhandItem().isEmpty()
                    && player.isUsingItem() && player.getUsedItemHand()==hand
                    && ExcaliburItem.guarding(player.getUseItem());
            if(bracing) {
                guardTicks=player.getTicksUsingItem()+1;
                guardEnd=player.tickCount+1;
            } else if(casting || player.swinging || player.isUsingItem())guardTicks=0;
            lastBrace=brace;
            brace=Mth.approach(brace,bracing?1F:0F,bracing?.14F:.18F);
            if (bracing && lastBrace==0 && cutting==hand) {
                trailingAge=arc.age(0);
                trailingReturn=arc.returning();
            }
            if (trailingAge<32) trailingAge++;
            if (casting || !bracing && brace==0) trailingAge=32;
            boolean attacking=player.swinging && player.swingingArm!=null
                    && player.getItemInHand(player.swingingArm).getItem() instanceof ExcaliburItem
                    && !casting && !player.isUsingItem();
            // An action takes over immediately. Never replay a half-finished
            // draw when a very short guard or invocation is cancelled.
            if(casting || attacking || player.isUsingItem())drawAge=ExcaliburSwing.DRAW_TICKS+1;
            boolean start=attacking && (lastSwing==Integer.MIN_VALUE || lastSwing>player.swingTime || cutting!=player.swingingArm);
            if(start && manaContact!=Long.MIN_VALUE && ExcaliburVisuals.beamClock()-manaContact>3) {
                // A follow-up may interrupt the high finish of a mana stroke.
                // Retain its own contact clock for the four-tick blend.
                previousMana=manaContact;
                previousCut=cut;
                manaContact=Long.MIN_VALUE;
            }
            if(start && cutting!=player.swingingArm) {
                arc.reset();
                cutting=player.swingingArm;
            }
            lastSwing=attacking ? player.swingTime : Integer.MIN_VALUE;
            if(casting || player.isUsingItem() || (cutting!=null &&
                    !(player.getItemInHand(cutting).getItem() instanceof ExcaliburItem))) {
                arc.reset();
                manaContact=previousMana=Long.MIN_VALUE;
                cutting=null;
            } else arc.advance(start);

            boolean free=player.getItemInHand(hand==InteractionHand.MAIN_HAND?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND).isEmpty();
            boolean standing=free && player.onGround() && !player.isPassenger() && !player.isCrouching()
                    && !player.isSwimming() && !player.isInWaterOrBubble() && !player.isSleeping()
                    && !player.isFallFlying() && !player.isAutoSpinAttack() && !player.isSprinting()
                    && !player.isUsingItem() && !casting && !player.swinging && player.hurtTime==0
                    && last.distanceToSqr(player.position())<1.0e-6;
            last=player.position();
            still=standing ? Math.min(still+1,IDLE_TICKS+LOWER_TICKS+1) : 0;
            previous=progress;
            if(still>IDLE_TICKS) progress=Math.min(1F,progress+1F/LOWER_TICKS);
            else if(progress>0F) progress=Math.max(0F,progress-(casting||attacking||player.isUsingItem()?.32F:.125F));
        }
    }

    @SubscribeEvent
    public static void advance(TickEvent.ClientTickEvent event) {
        if(event.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        if(mc.level==null) { TRACKS.clear(); StudioClips.resetRuns(); WeaponRig.reset(); return; }
        if(mc.isPaused()) return;
        TRACKS.keySet().removeIf(p->p.level()!=mc.level || p.isRemoved());
        for(var player:mc.level.players()) {
            WeaponRig.tick(player);
            var hand=hand(player);
            if(hand==null) { TRACKS.remove(player); StudioClips.stopRun(player); continue; }
            var track=TRACKS.get(player);
            if(track==null || hand!=track.hand || track.slot!=player.getInventory().selected) {
                // Scrolling the main hotbar must not draw an unchanged off-hand sword again.
                int priorDraw=track!=null && hand==InteractionHand.OFF_HAND && track.hand==hand ? track.drawAge : 0;
                track=new Track(player,hand);
                track.drawAge=priorDraw;
                TRACKS.put(player,track);
            }
            track.update(player);
            StudioClips.advanceRun(player);
        }
    }

    private static InteractionHand hand(Player p) {
        if(!p.isAlive() || p.isSpectator() || p.isRemoved()) return null;
        if(p.getMainHandItem().getItem() instanceof ExcaliburItem) return InteractionHand.MAIN_HAND;
        return p.getOffhandItem().getItem() instanceof ExcaliburItem ? InteractionHand.OFF_HAND : null;
    }

    static InteractionHand restingHand(Player p) {
        var track=TRACKS.get(p);
        if(track==null || !p.getItemInHand(track.hand==InteractionHand.MAIN_HAND?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND).isEmpty()
                || (track.progress<=0 && track.previous<=0) || track.slot!=p.getInventory().selected
                || hand(p)!=track.hand || (p.isUsingItem() && p.getUsedItemHand()!=track.hand)) return null;
        return track.hand;
    }

    static float rest(Player p, InteractionHand h, float partial) {
        if (p instanceof GripProfile.Preview preview) return preview.slot()==GripProfile.Slot.REST ? 1 : 0;
        if(h==null || h!=restingHand(p)) return 0;
        var track=TRACKS.get(p);
        return Mth.lerp(partial,track.previous,track.progress);
    }

    static boolean returning(Player player) {
        var track=TRACKS.get(player);
        return track!=null && track.cutting!=null && track.arc.returning();
    }

    static float drawAge(Player p,float t) {
        var track=TRACKS.get(p);
        return track!=null && track.drawAge<=ExcaliburSwing.DRAW_TICKS && !p.isUsingItem()?Math.max(0,track.drawAge-1+t):-1;
    }

    static float strokeAge(Player p, InteractionHand h,float partial) {
        var track=TRACKS.get(p);
        if(track==null || track.hand!=h) return 32;
        return track.cutting==h ? track.arc.age(partial) : track.trailingAge+partial;
    }

    static boolean reversingPose(Player p) {
        var track=TRACKS.get(p);
        return track!=null && (track.cutting!=null?track.arc.returning():track.trailingReturn);
    }

    // Keep the last sample across the release packet gap. A cancelled guard
    // retraces the lift, without inventing a WIND event or restarting a swing.
    static float guardReturn(Player p,float partial) {
        var h=TRACKS.get(p);
        if(h==null || h.hand!=InteractionHand.MAIN_HAND || h.slot!=p.getInventory().selected
                || h.guardTicks==0 || p.isUsingItem() || p.swinging)return -1;
        float elapsed=Math.max(0,p.tickCount-h.guardEnd+partial);
        float wait=h.guardTicks>=ExcaliburItem.WIND_CHARGE?2F:0F;
        if(elapsed<wait)return h.guardTicks;
        float span=Math.min(9.5F,h.guardTicks);
        float u=(elapsed-wait)/Math.min(7F,span+1F);
        if(u>=1)return -1;
        // Come out of the final coil before lowering the hands.
        float settle=(h.guardTicks-span)*(1-ExcaliburSwordStroke.ease(u,0,.25F));
        return settle+span*(1-ExcaliburSwordStroke.ease(u,0,1));
    }

    static float brace(Player p, float partial) {
        if (p instanceof GripProfile.Preview preview) return preview.slot()==GripProfile.Slot.GUARD ? 1 : 0;
        var track=TRACKS.get(p);
        return track==null?0:ExcaliburSwordStroke.ease(Mth.lerp(partial,track.lastBrace,track.brace),0,1);
    }

    static float previousAge(Player p, InteractionHand h,float partial) {
        var track=TRACKS.get(p);
        return track==null || track.cutting!=h ? -1F : track.arc.previousAge(partial);
    }

    static ExcaliburEffects.Cut cut(Player p,boolean previous) {
        var track=TRACKS.get(p);
        if(track==null)return ExcaliburEffects.Cut.RISE;
        return previous ? track.previousCut : track.cut;
    }

    static float previousManaAge(Player p, float partial) {
        var track=TRACKS.get(p);
        if(track==null || track.previousMana==Long.MIN_VALUE) return -1;
        float age=ExcaliburVisuals.beamClock()-track.previousMana+7+partial;
        return age>=0 && age<21 ? age : -1;
    }

    // Only suppress the tail of the same stroke, never a newly queued basic attack.
    static boolean manaRecovery(Player p,InteractionHand hand,float partial,float swing) {
        var track=TRACKS.get(p);
        if (track==null || track.hand!=hand || track.slot!=p.getInventory().selected || track.manaContact==Long.MIN_VALUE) return false;
        float age=ExcaliburVisuals.beamClock()-track.manaContact+7+partial;
        return age>=22 && age<32 && swing>=age-2;
    }

    static float manaAge(Player p, InteractionHand h,float partial) {
        var track=TRACKS.get(p);
        if(track==null || h!=InteractionHand.MAIN_HAND || track.hand!=h
                || track.slot!=p.getInventory().selected || track.manaContact==Long.MIN_VALUE) return -1;
        float age=ExcaliburVisuals.beamClock()-track.manaContact+7+partial;
        return age>=0 && age<22?age:-1;
    }

    static int localCutDelay(ExcaliburEffects.Effect cue) {
        if (ExcaliburMana.empowered(cue)) {
            var level=Minecraft.getInstance().level;
            if (level==null || !(level.getEntity(cue.owner()) instanceof Player p)
                    || hand(p)!=InteractionHand.MAIN_HAND) return 0;
            var track=TRACKS.get(p);
            if(track==null || track.hand!=InteractionHand.MAIN_HAND || track.slot!=p.getInventory().selected) {
                track=new Track(p,InteractionHand.MAIN_HAND);
                TRACKS.put(p,track);
            }
            // A remote swing may be delivered either side of its cue. A new
            // stroke starts at age zero, while a late cue joins an existing one.
            int lead=track.cutting==track.hand && track.arc.age(0)<12 ? track.arc.ticksUntilContact():7;
            track.cut=cue.cut();
            track.manaContact=ExcaliburVisuals.beamClock()+lead;
            return lead;
        }
        if(cue.strength()!=1 || (cue.kind()!=ExcaliburEffects.Kind.GOLD_CUT &&
                cue.kind()!=ExcaliburEffects.Kind.AIR_CUT))return 0;
        var mc=Minecraft.getInstance();
        if(mc.level==null || !(mc.level.getEntity(cue.owner()) instanceof AbstractClientPlayer player)) return 0;
        var track=TRACKS.get(player);
        boolean first=mc.getCameraEntity()==player && mc.options.getCameraType().isFirstPerson();
        if(!first && ExcaliburGreatswordPose.weight(player,InteractionHand.MAIN_HAND,0)<=0) return 0;
        return track!=null && track.cutting==InteractionHand.MAIN_HAND
                && track.slot==player.getInventory().selected ? track.arc.ticksUntilContact() : 0;
    }

    static float sprint(Player p, InteractionHand h, float partial) {
        if (p instanceof GripProfile.Preview preview) return preview.slot()==GripProfile.Slot.SPRINT ? 1 : 0;
        var track=TRACKS.get(p);
        if(track==null || track.hand!=h)return 0F;
        return ExcaliburSwordStroke.ease(Mth.lerp(partial,track.lastSprint,track.sprint),0F,1F);
    }

    static ExcaliburSwing.Pose swing(Player p, InteractionHand h, float partial) {
        var track=TRACKS.get(p);
        if(track==null || track.slot!=p.getInventory().selected)return ExcaliburSwing.REST;
        if(track.hand==h && track.manaContact!=Long.MIN_VALUE) {
            float age=ExcaliburVisuals.beamClock()-track.manaContact+7+partial;
            if(age>=0 && age<32) return ExcaliburSwing.mana(track.cut,age);
        }
        if(track.cutting==h)return track.arc.sample(partial);
        if(track.hand==h && track.drawAge<=ExcaliburSwing.DRAW_TICKS && !p.isUsingItem())
            return ExcaliburSwing.draw(Math.max(0F,track.drawAge-1F+partial));
        return ExcaliburSwing.REST;
    }
}

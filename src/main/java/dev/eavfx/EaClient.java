package dev.eavfx;

import com.mojang.logging.LogUtils;
import dev.starcrown.EaSkill;
import dev.starcrown.EaVoice;
import dev.starcrown.EaTempestFlash;
import dev.starcrown.VfxClientConfig;
import dev.starcrown.StarcrownDoll;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=StarcrownDoll.ID,value=Dist.CLIENT)
public final class EaClient {
    private static final Map<Long,Visual> CASTS=new LinkedHashMap<>();
    private static final Map<Long,EaNetwork.Impact> IMPACTS=new LinkedHashMap<>();
    private static final List<EaNetwork.Impact> WAITING_AUDIO=new ArrayList<>();
    private static final Map<Long,Long> CHANT_CUES=new LinkedHashMap<>();
    private static ClientLevel lastLevel;
    private static final org.joml.Matrix4f stormView=new org.joml.Matrix4f();
    private static boolean capturedView;

    private static final class Visual {
        final EaNetwork.CastPacket packet;
        final long receivedTick;
        LivingEntity trackedOwner;
        boolean chantStarted;
        boolean gripEnded;
        final int mainSlot;
        FollowingSound chant,spin,blast;
        Thunder thunder;
        int lastThunder=-1;
        Visual(EaNetwork.CastPacket packet,ClientLevel level){
            this.packet=packet;
            receivedTick=level.getGameTime();
            trackedOwner=level.getEntity(packet.entityId()) instanceof LivingEntity owner?owner:null;
            mainSlot=trackedOwner instanceof net.minecraft.client.player.LocalPlayer p ? p.getInventory().selected : -1;
        }
        void startSpin(Minecraft mc){
            if(spin!=null||trackedOwner==null||!trackedOwner.isAlive())return;
            spin=new FollowingSound(trackedOwner,packet,StarcrownDoll.EA_SPIN.get(),true);
            mc.getSoundManager().play(spin);
        }
        void lightning(Minecraft mc,long age){
            if(age<0 || !usingEnuma(trackedOwner) || VfxClientConfig.EA_THUNDER_VOLUME.get()<=0)return;
            float shown=EaChargeStorm.sequenceAge(age,packet.chantTicks());
            if(shown<103 || age>=EaServer.CHARGE_TICKS+packet.chantTicks()-12)return;
            int cycle=EaTempestFlash.thunder(age,packet.seed());
            if(cycle<=lastThunder)return;
            lastThunder=cycle;
            if(thunder!=null)thunder.cancel(mc);
            thunder=new Thunder(trackedOwner,packet,age,cycle);
            mc.getSoundManager().play(thunder);
        }
        void stop(Minecraft mc){
            if(chant!=null)chant.cancel(mc);
            if(blast!=null)blast.cancel(mc);
            if(thunder!=null)thunder.cancel(mc);
            stopSpin(mc);
        }
        void stopSpin(Minecraft mc){
            if(spin!=null){spin.cancel(mc);spin=null;}
        }
    }
    private static final class FollowingSound extends EaVoice {
        private final EaNetwork.CastPacket packet;
        FollowingSound(LivingEntity owner,EaNetwork.CastPacket packet,SoundEvent event,boolean loop){
            super(owner,event,loop?.90f:packet.phase()==1?.60f:1f,packet.phase()==1?64:32,RandomSource.create());
            this.packet=packet;
            looping=loop;
            delay=0;
            pitch=1.0f;
        }
        @Override protected boolean advance(){
            long age=caster.level().getGameTime()-packet.startTick();
            int limit=packet.phase()==1?EaAudioConfig.RELEASE_SOUND_TICKS:
                    EaServer.CHARGE_TICKS+packet.chantTicks()+EaServer.PREPARE_TIMEOUT+10;
            if(age>=limit)return false;
            if(looping){
                float duck=Mth.clamp((age-EaServer.CHARGE_TICKS+3)/7f,0,1);
                gain=.90f-.62f*duck;
            }else if(packet.phase()==1){
                float duck=Mth.clamp((age-EaServer.DETONATION_TICK+5)/5f,0,1);
                gain=.60f-.50f*duck;
            }
            return true;
        }
    }

    /** Use the installed game's weather recordings. No world lightning or server sound is spawned. */
    private static final class Thunder extends EaVoice {
        private final EaNetwork.CastPacket packet;
        private final long onset;
        private static float level(long age,EaNetwork.CastPacket packet){
            long remaining=EaServer.CHARGE_TICKS+packet.chantTicks()-age;
            // Reduce thunder alone during the chant, then fade it into the release.
            float duck=age>=EaServer.CHARGE_TICKS && remaining>0 ? .45f : 1;
            return (float)(VfxClientConfig.EA_THUNDER_VOLUME.get()*duck*smooth(remaining/14.));
        }
        Thunder(LivingEntity caster,EaNetwork.CastPacket packet,long age,int cycle){
            super(caster,SoundEvents.LIGHTNING_BOLT_THUNDER,level(age,packet),32,
                    RandomSource.create(packet.seed()^((long)cycle*0x9e3779b97f4a7c15L)));
            this.packet=packet;
            onset=age;
            pitch=.91f+.035f*((packet.seed()+cycle)&3);
        }
        @Override protected boolean advance(){
            long age=caster.level().getGameTime()-packet.startTick();
            long elapsed=age-onset;
            if(elapsed>=2*EaTempestFlash.PERIOD || !usingEnuma(caster))return false;
            gain=(float)(level(age,packet)*(1-smooth((elapsed-53)/30.)));
            return gain>.0001;
        }
    }

    /** Not tied to the casting item's lifetime. The six-second tail outlives the beam. */
    private static final class DetonationSound extends EaVoice {
        private final EaNetwork.Impact cue;
        DetonationSound(LivingEntity owner,EaNetwork.Impact cue){
            super(owner,StarcrownDoll.EA_DETONATION.get(),.93f,96,RandomSource.create());
            this.cue=cue;
        }
        @Override protected boolean advance(){
            return IMPACTS.get(cue.id())==cue;
        }
    }

    public static void accept(EaNetwork.CastPacket packet){
        var mc=Minecraft.getInstance();
        if(mc.level==null||!mc.level.dimension().location().equals(packet.dimension()))return;
        if(lastLevel!=mc.level)reset(mc);
        Visual previous=CASTS.get(packet.castId());
        boolean retracked=previous!=null&&packet.phase()==0&&previous.packet.phase()==0
                &&previous.trackedOwner!=null&&previous.trackedOwner!=mc.level.getEntity(packet.entityId());
        if(previous!=null&&!retracked
                &&(packet.phase()<=previous.packet.phase()||packet.startTick()<previous.packet.startTick()))return;
        if(previous!=null)previous.stop(mc);
        if(packet.phase()==0){
            var older=CASTS.values().iterator();
            while(older.hasNext()){
                Visual entry=older.next();
                if(entry.packet.phase()!=0||entry.packet.entityId()!=packet.entityId())continue;
                if(entry.packet.castId()>packet.castId())return;
                entry.stop(mc);
                older.remove();
            }
        }
        Visual current=new Visual(packet,mc.level);
        CASTS.put(packet.castId(),current);
        while(CASTS.size()>32)CASTS.remove(CASTS.keySet().iterator().next()).stop(mc);
        if(packet.phase()==0)current.startSpin(mc);
        if(packet.phase()==1&&current.trackedOwner!=null&&mc.level.getGameTime()-packet.startTick()<10){
            current.blast=new FollowingSound(current.trackedOwner,packet,StarcrownDoll.EA_BLAST.get(),false);
            mc.getSoundManager().play(current.blast);
        }
    }

    static void impact(EaNetwork.Impact cue){
        var mc=Minecraft.getInstance();
        if(mc.level==null || !mc.level.dimension().location().equals(cue.dimension()))return;
        if(lastLevel!=mc.level)reset(mc);
        if(mc.level.getGameTime()-cue.start()>=EaServer.BLAST_TICKS)return;
        if(IMPACTS.putIfAbsent(cue.id(),cue)!=null)return;
        while(IMPACTS.size()>12)IMPACTS.remove(IMPACTS.keySet().iterator().next());
        // A server packet can arrive slightly ahead of the interpolated client clock.
        // Do not let its sound precede the first visible shell or the initial camera kick.
        if(mc.level.getGameTime()<cue.start())WAITING_AUDIO.add(cue);
        else playDetonation(mc,cue);
    }

    private static void playDetonation(Minecraft mc,EaNetwork.Impact cue){
        if(IMPACTS.get(cue.id())!=cue)return;
        if(mc.level.getGameTime()-cue.start()<10 && mc.level.getEntity(cue.ownerId()) instanceof LivingEntity owner
                && owner.isAlive())mc.getSoundManager().play(new DetonationSound(owner,cue));
    }

    private static double smooth(double x){
        x=Mth.clamp(x,0.,1.);
        return x*x*(3-2*x);
    }

    /** Render-only offsets. Never feed vibration back into the player's aim or hit tests. */
    @SubscribeEvent(priority=EventPriority.LOW)
    public static void shake(ViewportEvent.ComputeCameraAngles e){
        var mc=Minecraft.getInstance();
        if(mc.player==null || lastLevel==null || mc.level!=lastLevel || (CASTS.isEmpty() && IMPACTS.isEmpty())
                || dev.starcrown.ShaderPackCompat.shadowPass())return;
        double setting=dev.starcrown.VfxClientConfig.EA_RELEASE_SHAKE.get();
        if(setting<=0)return;
        double time=lastLevel.getGameTime()+e.getPartialTick(),pitch=0,yaw=0,roll=0;
        var eye=e.getCamera().getPosition();
        for(var visual:CASTS.values()){
            var p=visual.packet;
            if(p.phase()!=1)continue;
            double t=time-p.startTick();
            if(t<0 || t>=EaServer.RELEASE_TICKS)continue;
            double amount=p.entityId()==mc.player.getId()?1:1-smooth(eye.distanceTo(p.origin())/34);
            double kick=amount*Math.exp(-t*.25);
            double pressure=amount*smooth(t/4)*(1-smooth((t-EaServer.DETONATION_TICK+6)/14.));
            double phase=(p.seed()&255)*.02454;
            pitch+=kick*(-2.3*Math.cos(t*1.02)+.54*Math.sin(t*1.83))
                    +pressure*(.15*Math.sin(t*1.48+phase)+.08*Math.sin(t*.82));
            yaw+=kick*1.25*Math.sin(t*1.62)+pressure*.14*Math.sin(t*1.13+phase);
            roll+=kick*.78*Math.sin(t*1.21)+pressure*.074*Math.cos(t*.64+phase);
        }
        for(var cue:IMPACTS.values()){
            double t=time-cue.start();
            if(t<0 || t>=36)continue;
            double local=1-smooth(eye.distanceTo(cue.center())/112.);
            double amount=Math.max(local,cue.ownerId()==mc.player.getId()?.56:0);
            double shock=amount*Math.exp(-t*.132)*(1-smooth((t-25)/11));
            pitch+=shock*(2.40*Math.cos(t*.95)+.78*Math.sin(t*1.43));
            yaw+=shock*1.56*Math.sin(t*1.27);
            roll+=shock*.87*Math.cos(t*.83);
        }
        e.setPitch(e.getPitch()+(float)(setting*Mth.clamp(pitch,-3.1,3.1)));
        e.setYaw(e.getYaw()+(float)(setting*Mth.clamp(yaw,-1.85,1.85)));
        e.setRoll(e.getRoll()+(float)(setting*Mth.clamp(roll,-1.05,1.05)));
    }

    private static boolean usingEnuma(LivingEntity owner){
        if(owner==null || !owner.isAlive() || !owner.isUsingItem())return false;
        var held=owner.getUseItem();
        return held.is(StarcrownDoll.EA.get()) && EaSkill.selected(held)==EaSkill.ENUMA;
    }

    public static float ageFor(LivingEntity owner){
        return chargeAge(owner,false);
    }

    public static float effectAgeFor(LivingEntity owner){
        return chargeAge(owner,true);
    }

    /** The use flag clears on fire. Follow the original casting hand, even for late observers. */
    public record Aim(InteractionHand hand, float age, float spinAge, Vec3 direction) {}

    private static InteractionHand hand(EaNetwork.CastPacket packet){
        return packet.offHand()?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;
    }

    private static boolean holding(Visual visual, LivingEntity owner){
        if(owner==null || !owner.isAlive() || owner.isSpectator()
                || visual.trackedOwner!=null && visual.trackedOwner!=owner)return false;
        var hand=hand(visual.packet);
        if(hand==InteractionHand.MAIN_HAND && visual.mainSlot>=0 && owner instanceof net.minecraft.client.player.LocalPlayer p
                && p.getInventory().selected!=visual.mainSlot)return false;
        var held=owner.getItemInHand(hand);
        return held.is(StarcrownDoll.EA.get()) && EaSkill.selected(held)==EaSkill.ENUMA;
    }

    public static Aim aim(LivingEntity owner,float partial){
        if(owner==null || lastLevel==null || owner.level()!=lastLevel)return null;
        for(Visual v:CASTS.values()){
            var p=v.packet;
            if(p.entityId()!=owner.getId() || p.phase()>1 || v.gripEnded || !holding(v,owner))continue;
            float duration=EaServer.CHARGE_TICKS+p.chantTicks();
            float age=lastLevel.getGameTime()-p.startTick()+partial;
            boolean winding=p.phase()==0;
            if(winding){
                age=Math.min(-.001f,age-duration);
                if(age< -5 || !usingEnuma(owner))continue;
            }else if(age<0 || age>=EaAudioConfig.RELEASE_SOUND_TICKS)continue;
            return new Aim(hand(p),age,duration+age,winding?owner.getViewVector(partial):p.direction());
        }
        return null;
    }

    private static float chargeAge(LivingEntity owner,boolean effectTime){
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.level!=lastLevel||!usingEnuma(owner))return -1;
        for(Visual visual:CASTS.values()){
            var packet=visual.packet;
            if(packet.phase()==0&&packet.entityId()==owner.getId()
                    &&(visual.trackedOwner==null||visual.trackedOwner==owner)){
                float age=Math.max(0,mc.level.getGameTime()-packet.startTick()+mc.getFrameTime());
                age=Math.min(age,EaServer.CHARGE_TICKS+packet.chantTicks()-.001f);
                return effectTime?EaChargeStorm.sequenceAge(age,packet.chantTicks()):age;
            }
        }
        return -1;
    }

    /** Shared, interpolated clock for the eclipse. The closest sufficiently strong storm
     * owns the horizon. Local wind geometry is still emitted independently per caster. */
    public record Storm(Vec3 center,float age,float clock,float influence,long seed,java.util.UUID owner) {}

    public static Storm storm(Vec3 eye,float partial){
        if(lastLevel==null || lastLevel!=Minecraft.getInstance().level || CASTS.isEmpty())return null;
        Storm best=null;
        for(Visual v:CASTS.values()){
            var p=v.packet;
            if(p.phase()!=0 || !(lastLevel.getEntity(p.entityId()) instanceof LivingEntity owner)
                    || !usingEnuma(owner) || v.trackedOwner!=null && owner!=v.trackedOwner)continue;
            Vec3 center=owner.getPosition(partial);
            float dist=(float)eye.distanceTo(center);
            if(dist>=144)continue;
            float age=lastLevel.getGameTime()-p.startTick()+partial;
            if(age<0)continue;
            float mapped=EaChargeStorm.sequenceAge(Math.min(age,EaServer.CHARGE_TICKS+p.chantTicks()),p.chantTicks());
            float strength=1-WeaponPackGeometry.smooth((dist-42)/102);
            if(best==null || strength>best.influence() || strength==best.influence() && center.distanceToSqr(eye)<best.center().distanceToSqr(eye))
                best=new Storm(center,mapped,age,strength,p.seed(),owner.getUUID());
        }
        return best;
    }

    public static float visualTick(){
        var mc=Minecraft.getInstance();
        return mc.level==null?0:(mc.level.getGameTime()%100000)+mc.getFrameTime();
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        if(lastLevel!=mc.level)reset(mc);
        if(mc.level==null||mc.isPaused())return;
        long time=mc.level.getGameTime();
        IMPACTS.values().removeIf(cue->time-cue.start()>=EaServer.BLAST_TICKS);
        for(int i=WAITING_AUDIO.size()-1;i>=0;i--){
            if(time>=WAITING_AUDIO.get(i).start())playDetonation(mc,WAITING_AUDIO.remove(i));
        }
        CHANT_CUES.values().removeIf(expiration->time>expiration);
        var iterator=CASTS.values().iterator();
        while(iterator.hasNext()){
            Visual visual=iterator.next();
            var packet=visual.packet;
            long age=time-packet.startTick();
            int limit=switch(packet.phase()){case 0->EaServer.CHARGE_TICKS+packet.chantTicks()+EaServer.PREPARE_TIMEOUT+10;
                case 1->EaAudioConfig.RELEASE_SOUND_TICKS;default->EaServer.CANCEL_TICKS;};
            if(age>=limit){visual.stop(mc);iterator.remove();continue;}
            if(packet.phase()==1 && !visual.gripEnded){
                var e=mc.level.getEntity(packet.entityId());
                if(e instanceof LivingEntity owner){
                    if(visual.trackedOwner==null)visual.trackedOwner=owner;
                    if(!holding(visual,owner))visual.gripEnded=true;
                }else if(visual.trackedOwner!=null)visual.gripEnded=true;
            }
            if(packet.phase()==0){
                var entity=mc.level.getEntity(packet.entityId());
                if(visual.trackedOwner!=null&&(entity!=visual.trackedOwner||!visual.trackedOwner.isAlive())
                        ||entity==null&&time-visual.receivedTick>10){
                    visual.stop(mc);iterator.remove();continue;
                }
                if(entity instanceof LivingEntity owner){
                    visual.trackedOwner=owner;visual.startSpin(mc);
                    visual.lightning(mc,age);
                }
            }
            if(packet.phase()!=0||visual.chantStarted||age<EaServer.CHARGE_TICKS)continue;
            var source=mc.level.getEntity(packet.entityId());
            if(!(source instanceof LivingEntity owner))continue;
            visual.chantStarted=true;
            if(age>EaServer.CHARGE_TICKS+3)continue;
            if(CHANT_CUES.putIfAbsent(packet.castId(),packet.startTick()+EaServer.CHARGE_TICKS+3)!=null)continue;
            visual.chant=new FollowingSound(owner,packet,StarcrownDoll.EA_CHANT.get(),false);
            mc.getSoundManager().play(visual.chant);
        }
        EaChantMusic.update(mc, hasAudibleChant(mc));
    }

    private static boolean hasAudibleChant(Minecraft mc){
        if(mc.options.getSoundSourceVolume(SoundSource.MASTER)<=0 || mc.options.getSoundSourceVolume(SoundSource.PLAYERS)<=0)
            return false;
        for(Visual visual:CASTS.values()){
            var chant=visual.chant;
            if(chant==null || !mc.getSoundManager().isActive(chant))continue;
            if(chant.getVolume()>.001f)return true;
        }
        return false;
    }

    private static void reset(Minecraft mc){
        capturedView=false;
        CASTS.values().forEach(visual->visual.stop(mc));
        CASTS.clear();
        IMPACTS.clear();
        WAITING_AUDIO.clear();
        CHANT_CUES.clear();
        EaChantMusic.update(mc, false);
        lastLevel=mc.level;
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if((CASTS.isEmpty() && IMPACTS.isEmpty()) || lastLevel==null || Minecraft.getInstance().level!=lastLevel)return;
        boolean particles=event.getStage()==RenderLevelStageEvent.Stage.AFTER_PARTICLES;
        boolean late=event.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL;
        if(!particles && !late && event.getStage()!=RenderLevelStageEvent.Stage.AFTER_WEATHER)return;
        if(dev.starcrown.ShaderPackCompat.shadowPass())return;
        // EaAtmosphere runs at HIGHEST. Only charge geometry follows its deferred composite.
        // Keep release and impact on their established passes, even during the fade.
        boolean deferred=dev.starcrown.ShaderPackCompat.active() || Minecraft.useShaderTransparency();
        if(particles && deferred){
            stormView.set(event.getPoseStack().last().pose());
            capturedView=true;
        }
        boolean storm=deferred?late:particles;
        boolean release=!late && particles==deferred;
        if(!storm && !release)return;
        if(late && !capturedView)return;
        var pose=event.getPoseStack();
        if(late){
            // LevelRenderer has already popped its world transform at AFTER_LEVEL.
            capturedView=false;
            pose.pushPose();
            pose.last().pose().set(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix()).invert().mul(stormView);
            pose.last().normal().set(pose.last().pose()).invert().transpose();
        }
        try{renderEffects(event,storm,release);}
        finally{if(late)pose.popPose();}
    }

    private static void renderEffects(RenderLevelStageEvent event,boolean storm,boolean release){
        var frames=new ArrayList<EaFrame>();
        double time=lastLevel.getGameTime()+event.getPartialTick();
        for(Visual visual:CASTS.values()){
            var packet=visual.packet;
            float age=(float)(time-packet.startTick());
            if(storm&&packet.phase()==0&&age>=0
                    &&lastLevel.getEntity(packet.entityId()) instanceof LivingEntity owner&&usingEnuma(owner)
                    &&(visual.trackedOwner==null||visual.trackedOwner==owner)){
                float charge=Math.min(age,EaServer.CHARGE_TICKS+packet.chantTicks()-.001f);
                EaChargeStorm.world(event,owner,age,EaChargeStorm.sequenceAge(charge,packet.chantTicks()),packet.seed());
            }
            if(release&&packet.phase()==1&&age>=0&&age<EaAudioConfig.RELEASE_SOUND_TICKS)
                frames.add(new EaFrame(packet.castId(),packet.entityId(),packet.origin(),packet.direction(),
                        1,age,1,packet.maxLength(),packet.seed()));
        }
        if(!frames.isEmpty()){
            var eye=event.getCamera().getPosition();
            frames.sort(Comparator.comparingDouble(frame->frame.origin().distanceToSqr(eye)));
            EaWorldEffects.render(event,frames);
        }
        if(release)for(var impact:IMPACTS.values()){
            float age=(float)(time-impact.start());
            if(age>=0 && age<EaServer.BLAST_TICKS)EaNova.render(event,impact,age);
        }
    }

    @Mod.EventBusSubscriber(modid=StarcrownDoll.ID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
    public static final class Resources {
        @SubscribeEvent public static void shaders(RegisterShadersEvent event){
            try{EaRibbon.registerShader(event);}
            catch(java.io.IOException|RuntimeException error){LogUtils.getLogger().warn("Ea arc shader unavailable",error);}
            try{EaWorldEffects.registerShader(event);}
            catch(java.io.IOException|RuntimeException error){LogUtils.getLogger().warn("Ea beam shader unavailable",error);}
            EaChargeShader.register(event);
            EaChargeStorm.register(event);
            EaNova.register(event);
            dev.starcrown.EaAtmosphere.register(event);
            dev.starcrown.FateInscription.register(event);
        }
    }
}

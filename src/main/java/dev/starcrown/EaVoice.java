package dev.starcrown;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;

/** Position every Ea channel at the current caster. Keep the local mix audible in a pulled-back camera. */
public abstract class EaVoice extends AbstractTickableSoundInstance {
    protected final LivingEntity caster;
    private final double range;
    protected float gain;

    protected EaVoice(LivingEntity caster,SoundEvent sound,float gain,double range,RandomSource random){
        super(sound,SoundSource.PLAYERS,random);
        this.caster=caster;
        this.range=range;
        this.gain=gain;
        this.relative=false;
        // The world position remains absolute. Only the distance envelope is custom.
        this.attenuation=SoundInstance.Attenuation.NONE;
        follow();
    }

    // SoundEngine may query a tickable source between the movement and sound ticks.
    // Resolve the same live anchor on initial play, subsequent ticks and subtitles.
    @Override public final double getX(){return caster.getX();}
    @Override public final double getY(){return caster.getEyeY();}
    @Override public final double getZ(){return caster.getZ();}

    private void follow(){
        var mc=Minecraft.getInstance();
        if(caster==mc.player){
            volume=gain;
        }else{
            var listener=mc.gameRenderer.getMainCamera().getPosition();
            double r=Math.min(1,Math.sqrt(listener.distanceToSqr(getX(),getY(),getZ()))/range);
            volume=(float)(gain*(1-r*r*(3-2*r)));
        }
    }

    protected boolean advance(){return true;}

    @Override public final void tick(){
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.level!=caster.level() || !caster.isAlive() || caster.isRemoved()
                || mc.level.getEntity(caster.getId())!=caster || !advance()){
            stop();
            return;
        }
        follow();
    }

    public final void cancel(Minecraft mc){
        stop();
        mc.getSoundManager().stop(this);
    }
}

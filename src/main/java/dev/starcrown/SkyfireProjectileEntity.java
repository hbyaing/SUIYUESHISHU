package dev.starcrown;

import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.network.NetworkHooks;

/** A transient, fixed-column, single-target spell; no block changes or splash. */
public final class SkyfireProjectileEntity extends Entity {
    private static final double SPEED=1.70, HALF_WIDTH=.75;
    private UUID ownerId,targetId;
    private double bottom,amount;
    public SkyfireProjectileEntity(EntityType<? extends SkyfireProjectileEntity> type,Level level){
        super(type,level);
        noPhysics=true;
        setNoGravity(true);
        setDeltaMovement(0,-SPEED,0);
    }
    public SkyfireProjectileEntity(ServerLevel level,ServerPlayer owner,LivingEntity target,double amount){
        this(StarcrownDoll.SKYFIRE.get(),level);
        ownerId=owner.getUUID();targetId=target.getUUID();bottom=target.getY();this.amount=amount;
        setPos(target.getX(),bottom+6,target.getZ());
    }
    @Override public void tick(){
        super.tick();
        if(level().isClientSide){

            for(int i=0;i<4;i++){
                double x=getX()+(random.nextDouble()-.5)*1.05, y=getY()+.7+random.nextDouble()*.8, z=getZ()+(random.nextDouble()-.5)*1.05;
                level().addParticle(i==0?ParticleTypes.LAVA:ParticleTypes.FLAME,x,y,z,0,.035,0);
            }
            return;
        }
        var server=(ServerLevel)level();
        if(ownerId==null||targetId==null||tickCount>12
                ||!(server.getEntity(ownerId) instanceof ServerPlayer owner)||!EternalReturn.active(owner)
                ||!(server.getEntity(targetId) instanceof LivingEntity target)||!EternalReturn.foe(owner,target)){
            discard();return;
        }
        double newY=getY()-SPEED;
        var sweep=new AABB(getX()-HALF_WIDTH,newY,getZ()-HALF_WIDTH,getX()+HALF_WIDTH,getY(),getZ()+HALF_WIDTH);
        if(sweep.intersects(target.getBoundingBox())){
            discard(); // discard first, so nested damage and another tick cannot re-impact.
            target.hurt(EternalReturn.damageSource(server,EternalReturn.SKYFIRE,this,owner),(float)Math.min(Float.MAX_VALUE,amount));
        } else if(newY<=bottom-.05) discard();
        else setPos(getX(),newY,getZ());
    }
    @Override protected void defineSynchedData(){}
    @Override protected void addAdditionalSaveData(CompoundTag tag){}
    @Override protected void readAdditionalSaveData(CompoundTag tag){}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(){return NetworkHooks.getEntitySpawningPacket(this);}
}

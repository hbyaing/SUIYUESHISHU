package dev.starcrownstudio;

import dev.starcrown.GripProfile;
import dev.starcrown.GripProfile.Slot;
import dev.starcrown.StarcrownDoll;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Private display actor, never spawned or added to the client world. */
final class Mannequin extends RemotePlayer implements GripProfile.Preview {
    final LocalPlayer owner;
    final Matrix4f transform=new Matrix4f();
    final Vector3f hand=new Vector3f(), tip=new Vector3f(), direction=new Vector3f();
    GripProfile.Pose pose;
    Slot slot;
    boolean limited,projected;
    HumanoidArm arm;
    Mannequin(LocalPlayer player) {
        super((net.minecraft.client.multiplayer.ClientLevel)player.level(),player.getGameProfile());
        owner=player;arm=player.getMainArm();
        setPos(player.getX(),player.getY(),player.getZ());setOnGround(true);
        yBodyRotO=yBodyRot=yHeadRotO=yHeadRot=yRotO=180;setYRot(180);
        for(var s:EquipmentSlot.values()) if(s.getType()==EquipmentSlot.Type.ARMOR) setItemSlot(s,player.getItemBySlot(s).copy());
    }
    void setSlot(Slot key) {
        slot=key;
        boolean ea=key==Slot.EA_READY||key==Slot.EA_WALK||key==Slot.EA_SPRINT;
        var stack=new ItemStack(ea?StarcrownDoll.EA.get():StarcrownDoll.EXCALIBUR.get());
        if (!ea) stack.getOrCreateTag().putLong("ExcaliburLightUntil",Long.MAX_VALUE);
        setItemSlot(EquipmentSlot.MAINHAND,stack);
        setSprinting(key==Slot.SPRINT || key==Slot.EA_SPRINT);
        step();step();
    }
    void step() {
        tickCount++;
        float speed=isSprinting()?.97F:slot==Slot.WALK||slot==Slot.EA_WALK?.68F:0;
        walkAnimation.update(speed,1);
    }
    @Override public HumanoidArm getMainArm() {return arm==null?HumanoidArm.RIGHT:arm;}
    @Override public boolean isModelPartShown(PlayerModelPart part){return owner==null || owner.isModelPartShown(part);}
    @Override public ResourceLocation getSkinTextureLocation() {return owner==null?super.getSkinTextureLocation():owner.getSkinTextureLocation();}
    @Override public String getModelName(){return owner==null?super.getModelName():owner.getModelName();}
    @Override public boolean isSpectator(){return false;}
    @Override public Slot slot(){return slot;}
    @Override public GripProfile.Pose pose(){return pose;}
    @Override public void project(Matrix4f model,Vector3f handle,Vector3f point,boolean limit) {
        transform.set(model);
        direction.set(point).sub(handle);
        model.transformPosition(handle,hand);model.transformPosition(point,tip);
        limited=limit;projected=true;
    }
}

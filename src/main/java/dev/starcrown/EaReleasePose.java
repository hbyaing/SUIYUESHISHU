package dev.starcrown;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.eavfx.EaAudioConfig;
import dev.eavfx.EaClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.RenderHandEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Pivot at the palm. Bring the raised blade into line during the last five ticks of the chant. */
public final class EaReleasePose {
    private EaReleasePose() {}

    private static HumanoidArm arm(Player p,EaClient.Aim aim){
        return aim.hand()==InteractionHand.MAIN_HAND?p.getMainArm():p.getMainArm().getOpposite();
    }

    private static float reach(EaClient.Aim aim){
        return FateClient.step(aim.age(),-5,0)*(1-FateClient.step(aim.age(),
                EaAudioConfig.RELEASE_SOUND_TICKS-7,EaAudioConfig.RELEASE_SOUND_TICKS));
    }

    /** After vanilla walk, attack and idle bob and before both the sleeve and held item layers. */
    public static void settle(PlayerModel<?> model,AbstractClientPlayer player,float partial) {
        var aim=EaClient.aim(player,partial);
        if(aim==null)return;
        boolean right=arm(player,aim)==HumanoidArm.RIGHT;
        var lead=right?model.rightArm:model.leftArm;
        float w=reach(aim);
        var d=aim.direction();
        float pitch=(float)Math.atan2(-d.y,d.horizontalDistance());
        float body=Mth.rotLerp(partial,player.yBodyRotO,player.yBodyRot);
        float turn=d.horizontalDistanceSqr()<1e-7?0:Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(-d.x,d.z))-body);
        // Leave the player's body and camera free. Never fold the shoulder round behind the back.
        float yaw=Mth.clamp(turn,-75,75)*Mth.DEG_TO_RAD;
        lead.setRotation(Mth.lerp(w,lead.xRot,-Mth.HALF_PI+pitch),Mth.lerp(w,lead.yRot,yaw),
                Mth.lerp(w,lead.zRot,0));
        (right?model.rightSleeve:model.leftSleeve).copyFrom(lead);
    }

    static EaClient.Aim forArm(Player owner,boolean left,float partial){
        var aim=EaClient.aim(owner,partial);
        return aim!=null && (arm(owner,aim)==HumanoidArm.LEFT)==left?aim:null;
    }

    static void thirdPerson(PoseStack pose,EaClient.Aim aim) {
        float w=reach(aim);
        // Vanilla's item anchor is on the front of the fist. Centre the pommel in its palm.
        pose.translate(0,-.104*w,.095*w);
        pose.mulPose(Axis.XP.rotationDegrees(-90*(aim.age()<0?1:w)));
    }

    private static Vector3f grip(int sign,float w,float equip){
        return new Vector3f(sign*Mth.lerp(w,.56f,.435f),Mth.lerp(w,-.52f-.6f*equip,-.324f),Mth.lerp(w,-.72f,-.69f));
    }

    static boolean firstPerson(PoseStack pose,LocalPlayer player,HumanoidArm arm,ItemStack stack,float partial,float equip){
        boolean left=arm==HumanoidArm.LEFT;
        var aim=forArm(player,left,partial);
        if(aim==null || !stack.is(StarcrownDoll.EA.get()))return false;
        float w=reach(aim);
        int sign=left?-1:1;
        var grip=grip(sign,w,equip);
        pose.translate(grip.x,grip.y,grip.z);
        // Undo the actual baked display rotation, including left-hand mirroring, then aim
        // local blade +Y into the world. Leave the ordinary display scale unchanged.
        var base=new PoseStack();
        var context=left?ItemDisplayContext.FIRST_PERSON_LEFT_HAND:ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
        Minecraft.getInstance().getItemRenderer().getModel(stack,player.level(),player,player.getId())
                .applyTransform(context,base,left);
        var inverse=base.last().pose().getUnnormalizedRotation(new Quaternionf()).conjugate();
        var direction=new Vector3f(-sign*.155f,.059f,-1).normalize();
        var turn=new Quaternionf().rotationTo(0,1,0,direction.x,direction.y,direction.z).mul(inverse);
        pose.mulPose(new Quaternionf().slerp(turn,w));
        return true;
    }

    static void hand(RenderHandEvent e,LocalPlayer p){
        if(!e.getItemStack().is(StarcrownDoll.EA.get()) || p.isInvisible())return;
        var aim=EaClient.aim(p,e.getPartialTick());
        if(aim==null || e.getHand()!=aim.hand())return;
        float w=reach(aim);
        if(w<.01f || !(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(p) instanceof PlayerRenderer renderer))return;
        var arm=arm(p,aim);
        int sign=arm==HumanoidArm.RIGHT?1:-1;
        var wrist=grip(sign,w,e.getEquipProgress()).add(-sign*.019f,-.011f-.30f*(1-w),-.09f);
        var forward=new Vector3f(-sign*.47f,.32f,-.82f).normalize();
        ExcaliburChantHands.drawArm(e.getPoseStack(),e.getMultiBufferSource(),e.getPackedLight(),p,renderer,
                arm,wrist,forward,sign*.39f,.65f);
    }
}

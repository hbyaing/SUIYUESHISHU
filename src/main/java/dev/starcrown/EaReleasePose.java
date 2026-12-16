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

    /** Shared camera transform. The item renderer and sleeve sample it separately
     * at the same partial tick, including the vanilla equip and swing progress. */
    static boolean firstPerson(PoseStack pose,LocalPlayer player,HumanoidArm arm,ItemStack stack,
                               float partial,float equip,float swing){
        if (!stack.is(StarcrownDoll.EA.get())) return false;
        boolean left=arm==HumanoidArm.LEFT;
        var aim=forArm(player,left,partial);
        float w=aim==null?0:reach(aim);
        int sign=left?-1:1;
        float arc=Mth.sin(Mth.sqrt(swing)*Mth.PI)*(1-w);
        float bob=.008F*Mth.sin((player.tickCount+partial)*.105F);
        pose.translate(sign*Mth.lerp(w,.452F-.23F*arc,.435F),
                Mth.lerp(w,-.304F-.6F*equip+bob+.078F*Mth.sin(2*Mth.PI*swing),-.324F),
                Mth.lerp(w,-.806F-.104F*arc,-.69F));
        if (arc!=0) {
            pose.mulPose(Axis.ZP.rotation(sign*.49F*arc));
            pose.mulPose(Axis.XP.rotation(-1.18F*arc));
        }
        if (w<=0) return true;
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
        var mc=Minecraft.getInstance();
        if (mc.getCameraEntity()!=p || !mc.options.getCameraType().isFirstPerson()
                || !p.getItemInHand(e.getHand()).is(StarcrownDoll.EA.get())
                || !(mc.getEntityRenderDispatcher().getRenderer(p) instanceof PlayerRenderer renderer))return;
        var arm=e.getHand()==InteractionHand.MAIN_HAND?p.getMainArm():p.getMainArm().getOpposite();
        boolean left=arm==HumanoidArm.LEFT;
        int sign=left?-1:1;
        var socket=new PoseStack();
        var stack=e.getItemStack();
        firstPerson(socket,p,arm,stack,e.getPartialTick(),e.getEquipProgress(),e.getSwingProgress());
        var context=left?ItemDisplayContext.FIRST_PERSON_LEFT_HAND:ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
        mc.getItemRenderer().getModel(stack,p.level(),p,p.getId()).applyTransform(context,socket,left);
        // Local +X is reversed by the mesh renderer. The winding ends below the guard.
        var wrist=socket.last().pose().transformPosition(-.009F,-.016F,0,new Vector3f());
        var forward=new Vector3f(-sign*.50F-wrist.x*.25F,.42F,-.76F).normalize();
        float scale="slim".equals(p.getModelName())?.546F:.504F;
        wrist.fma(scale*.125F,forward);
        ExcaliburChantHands.drawArm(e.getPoseStack(),e.getMultiBufferSource(),e.getPackedLight(),p,renderer,
                arm,wrist,forward,sign*.29F,scale);
    }
}

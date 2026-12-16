package dev.starcrown;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;

import static dev.starcrown.ExcaliburSwordStroke.ease;

/** Hand-camera rig. The origin is the centre of the blue winding. Positive
 * elevation raises the hands, negative pitch carries the tip into the scene. */
record ExcaliburView(float x,float y,float z,float roll,float pitch,float turn,
                     float grip,float support,float overhead,float straight,float planted,float bank,float reach,boolean paired) {
    void apply(PoseStack pose, boolean left) {
        int sign=left?-1:1;
        pose.translate(sign*x,y,z);
        pose.mulPose(Axis.ZP.rotationDegrees(sign*roll));
        pose.mulPose(Axis.XP.rotationDegrees(pitch));
        pose.mulPose(Axis.YP.rotationDegrees(sign*turn));
    }

    static boolean paired(LocalPlayer p, InteractionHand hand) {
        var opposite=hand==InteractionHand.MAIN_HAND?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;
        return p.getItemInHand(opposite).isEmpty() && (!p.isUsingItem() || p.getUsedItemHand()==hand);
    }

    static ExcaliburView sample(LocalPlayer p, HumanoidArm arm, float partial, float equip) {
        return sample(p,arm,partial,equip,true);
    }
    // At a studio clip boundary, sample the live carry including bob and sprint.
    static ExcaliburView sample(LocalPlayer p, HumanoidArm arm, float partial, float equip,boolean guard) {
        var hand=arm==p.getMainArm()?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;
        var swing=ExcaliburMotion.swing(p,hand,partial);
        float sweep=ExcaliburGleam.cutAge(p,hand,partial);
        float thrust=ExcaliburGleam.blinkAge(p,hand,partial);
        if(sweep>=0 && sweep<3 && thrust<0)thrust=ExcaliburGleam.previousBlink(p,partial);
        boolean goldHold=ExcaliburGleam.charging(p,hand);
        swing=ExcaliburSwing.surge(swing,thrust,sweep,goldHold?p.getTicksUsingItem()+partial:-1,
                sweep>=0?ExcaliburGleam.preparation(p,hand):0);
        float x=swing.x(), y=swing.y(), z=swing.z();
        float roll=swing.roll(), pitch=swing.pitch(), turn=swing.face();
        boolean paired=paired(p,hand);
        float carry=1F-Mth.clamp(swing.reach(),0F,1F);
        if(carry>0F) {
            var mc=Minecraft.getInstance();
            var window=mc.getWindow();
            float aspect=(float)window.getWidth()/Math.max(1,window.getHeight());
            float narrow=Mth.clamp(1F-aspect*9F/16F,0F,.70F);
            float run=ExcaliburMotion.sprint(p,hand,partial);
            float breath=Mth.sin((p.tickCount+partial)*.083F)*(1F-run);
            // Tuck the elbows in during a sprint. Keep the broad face near the
            // shoulder and scale lateral movement down for narrow viewports.
            float side=(paired?0F:.069F)-.033F*run;
            x+=carry*(side-narrow*(ExcaliburSwing.REST.x()+side));
            y+=carry*(.004F*breath-.022F*run-(paired?0F:.012F));
            z-=carry*(-.015F*run+(paired?0F:.045F));
            // Let the blade stand steeper in narrow windows. Offsets preserve
            // the unwrapped turn at the end of the returning strike.
            roll+=carry*(.68F*breath+6F*run+(23F-5F*run)*narrow);
            pitch+=carry*(.9F*breath-10F*run-(8F+2F*run)*narrow-(paired?0F:4F));
            turn+=carry*(1.2F*breath+8F*run);
            if(mc.options.bobView().get()) {
                // Absorb part of vanilla's downward step in the elbows. Keep
                // the remaining movement on the same footfall as the camera.
                float phase=(p.walkDist+(p.walkDist-p.walkDistO)*partial)*Mth.PI;
                float bob=Mth.lerp(partial,p.oBob,p.bob)*carry;
                y+=.60F*bob*Math.abs(Mth.cos(phase));
                roll+=10F*bob*Mth.sin(phase-.55F);
            }
        }
        float weight=0, other=0, high=0, straight=0;
        var stroke=ExcaliburChant.Client.swordStroke(p,partial);
        boolean wind=guard && !goldHold && p.isUsingItem() && p.getUsedItemHand()==hand && ExcaliburItem.guarding(p.getItemInHand(hand));
        boolean channel=stroke!=null && stroke.hand()==hand || ExcaliburChargePose.chantHand(p)==hand;
        if(wind || channel) {
            float age=ExcaliburChargePose.chargeAge(p,partial);
            float t=stroke==null?0:stroke.tick();
            float lift=ExcaliburSwordStroke.lift(t), edge=ExcaliburSwordStroke.edge(t);
            float windup=ExcaliburSwordStroke.coil(t), cut=ExcaliburSwordStroke.cut(t);
            float tail=ExcaliburSwordStroke.momentum(t);
            float effort=ease(t,155.4F,198F);
            weight=stroke==null?ease(age,0,10):1-ExcaliburSwordStroke.recovery(t);
            other=stroke==null?ease(age,2,10):weight;
            // The hands lead the blade. Roll stays near the vertical plane during
            // contact, with an uninterrupted wrist arc through the release packet.
            high=lift*(1-cut)*weight;
            // Straight vanilla sleeves through the EX cut, including the follow-through.
            if (channel) straight = weight;
            float side=lift*(.026F+.020F*effort+.012F*windup)*(1-cut);
            float reach=ease(t,216F,230F);
            // Keep the wrap near the brow and let the blade travel through the arc.
            float height=-.159F+.195F*lift+.005F*effort+.026F*windup-.246F*reach-.058F*tail;
            float depth=-.474F-.022F*lift+.025F*windup-.129F*reach+.018F*tail;
            x=Mth.lerp(weight,x,side+.018F*tail);
            y=Mth.lerp(weight,y,height);
            z=Mth.lerp(weight,z,depth);
            roll=Mth.lerp(weight,roll,3F*high-1.3F*cut);
            pitch=Mth.lerp(weight,pitch,-4F-4F*lift+10F*effort+13F*windup-99F*cut-24F*tail);
            turn=Mth.lerp(weight,turn,-86F*edge+8F*tail);
        }

        float rest=ExcaliburMotion.rest(p,hand,partial);
        if(rest>0) {
            float centre=ease(rest,.02F,.76F), drop=ease(rest,.53F,.94F);
            float settle=ease(rest,.89F,1F);
            // Let the pommel pass below the reticle and both wrists follow it
            // forward. Plant on the centre line with the guard above the HUD.
            x=Mth.lerp(centre,x,0F);
            y=Mth.lerp(centre,y,-.183F)-.088F*drop+.008F*settle;
            z=Mth.lerp(centre,z,-.813F)-.043F*Mth.sin(rest*Mth.PI);
            roll=Mth.lerp(centre,roll,0F);
            pitch=Mth.lerp(ease(rest,0,.81F),pitch,-186F);
            turn=Mth.lerp(centre,turn,-3F);
            weight=Math.max(weight,centre);
            other=Math.max(other,ease(rest,.28F,.81F));
        }
        // During a real attack vanilla's cooldown also lowers the item renderer.
        // Keep only the actual inventory transition while our grip is inactive.
        float dip=(swing!=ExcaliburSwing.REST || rest>0)?0:equip*(1-weight);
        return new ExcaliburView(x,y-.48F*dip,z,roll,pitch,turn,weight,other,high,straight,ease(rest,.32F,.85F),
                swing.bank()*(1-weight),swing.reach()*(1-weight),paired);
    }
}

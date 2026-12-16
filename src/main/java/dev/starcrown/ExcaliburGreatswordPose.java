package dev.starcrown;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static dev.starcrown.ExcaliburSwordStroke.ease;

/** Upper-body animation in vanilla skin pixels. The legs and view are left to vanilla.
 * The shoulder turn leads the hands, the point lags and then overtakes the hands. */
final class ExcaliburGreatswordPose {
    private ExcaliburGreatswordPose() {}

    record Hold(Quaternionf blade, Vector3f upper, Vector3f lower, float highGrip) {}
    private record Angles(float shoulder, float lean, float reach, float yaw, float elevation, float bank) {
        Angles mix(Angles next,float f) {
            return new Angles(Mth.lerp(f,shoulder,next.shoulder),Mth.lerp(f,lean,next.lean),
                    Mth.lerp(f,reach,next.reach),Mth.lerp(f,yaw,next.yaw),
                    Mth.lerp(f,elevation,next.elevation),Mth.lerp(f,bank,next.bank));
        }
    }

    static float weight(AbstractClientPlayer p, InteractionHand hand, float partial) {
        if (hand!=InteractionHand.MAIN_HAND || !p.getOffhandItem().isEmpty() || !p.isAlive()
                || p.isPassenger() || p.isSwimming() || p.isFallFlying() || p.isAutoSpinAttack()
                || p.isSleeping() || p.onClimbable() || p.isVisuallyCrawling()
                || p.isUsingItem() && (p.getUsedItemHand()!=hand || ExcaliburItem.invoking(p.getUseItem()))) return 0;
        float wave=ExcaliburGleam.cutAge(p,hand,partial);
        if (ExcaliburGleam.charging(p,hand) || wave>=0 && wave<22)return WeaponRig.weight(p,partial);
        // Keep the established sprint stance outside the empowered attack.
        float age=ExcaliburMotion.manaAge(p,hand,partial);
        float strike=ease(age,0,3)*(1-ease(age,13,21));
        return WeaponRig.weight(p,partial)*(1-ExcaliburMotion.sprint(p,hand,partial)*(1-strike));
    }

    // Shoulder, forward lean, hand drop, point yaw, point elevation and edge roll, in degrees.
    private static Angles stroke(Angles ready, float age, boolean reverse, ExcaliburEffects.Cut cut) {
        if (age<0 || age>=21) return ready;
        if (cut!=null) return empowered(ready,age,cut);
        float side=reverse?-1:1;
        float coil=ease(age,0,4.8F), unwind=ease(age,4.1F,8.5F);
        float lift=ease(age,4.45F,9.1F), edge=ease(age,4.90F,8.90F);
        float drive=ease(age,3.9F,7.6F), settle=ease(age,9.6F,15);
        float relax=ease(age,11,21);
        float turn=31*side, sweep=72*side;
        float pitch=30;
        float shoulder=Mth.lerp(coil,ready.shoulder,turn)-59*side*unwind+11*side*settle;
        float lean=ready.lean-4*coil+10*drive-8*settle;
        float hands=Mth.lerp(coil,ready.reach,41)-40*lift+21*settle;
        float yaw=Mth.lerp(coil,ready.yaw,sweep)-sweep*1.83F*edge+side*19*settle;
        float elevation=Mth.lerp(coil,ready.elevation,-23)+(pitch+23)*edge-29*settle;
        float bank=Mth.lerp(coil,ready.bank,reverse?147:31)+side*24*lift;
        return new Angles(shoulder,lean,hands,yaw,elevation,bank).mix(ready,relax);
    }

    // The hands lead the point through contact at tick seven. Keep the lift
    // out of a level cut, and keep the lateral turn out of an overhead one.
    private static Angles empowered(Angles ready,float age,ExcaliburEffects.Cut cut) {
        float coil=ease(age,0,4.65F), unwind=ease(age,4.15F,8.55F);
        float drive=ease(age,3.9F,7.6F), settle=ease(age,9.6F,15);
        float lift=ease(age,4.4F,9.1F), edge=ease(age,4.85F,9.15F);
        float lean=ready.lean-4*coil+15*drive-8*settle;
        Angles a;
        if(cut==ExcaliburEffects.Cut.DROP) {
            float fall=ease(age,4.86F,8.65F);
            a=new Angles(Mth.lerp(coil,ready.shoulder,7)-14*unwind+7*settle,lean+4*drive,
                    Mth.lerp(coil,ready.reach,-37)+76*lift-13*settle,
                    Mth.lerp(coil,ready.yaw,3)-6*edge+15*settle,
                    Mth.lerp(coil,ready.elevation,72)-106*fall+28*settle,
                    Mth.lerp(coil,ready.bank,89)+3*lift);
        } else if(cut==ExcaliburEffects.Cut.SWEEP) {
            a=new Angles(Mth.lerp(coil,ready.shoulder,48)-90*unwind+16*settle,lean,
                    Mth.lerp(coil,ready.reach,11)-3*lift+10*settle,
                    Mth.lerp(coil,ready.yaw,87)-174*edge+19*settle,
                    Mth.lerp(coil,ready.elevation,11)-2*edge-6*settle,
                    Mth.lerp(coil,ready.bank,3)+5*lift);
        } else {
            float side=cut==ExcaliburEffects.Cut.BACK?-1:1;
            // Rotate a single arc into the oblique plane. Deriving the yaw and
            // elevation from its tangent avoids a flat patch near the reticle.
            float phi=(edge*2-1)*68*Mth.DEG_TO_RAD;
            float roll=cut.degrees*Mth.DEG_TO_RAD;
            float yaw=(float)Math.atan2(Mth.sin(phi)*Mth.sin(roll),Mth.cos(phi))*Mth.RAD_TO_DEG;
            float elevation=8+(float)Math.asin(Mth.sin(phi)*Mth.cos(roll))*Mth.RAD_TO_DEG;
            a=new Angles(Mth.lerp(coil,ready.shoulder,35*side)-67*side*unwind+12*side*settle,lean,
                    Mth.lerp(coil,ready.reach,45)-57*lift+21*settle,
                    Mth.lerp(coil,ready.yaw,yaw)+side*15*settle,
                    Mth.lerp(coil,ready.elevation,elevation)-27*settle,
                    Mth.lerp(coil,ready.bank,90+cut.degrees-side*7)+side*14*lift);
        }
        return a.mix(ready,ease(age,11,21));
    }

    static Hold solve(PlayerModel<?> model, AbstractClientPlayer player, InteractionHand hand,
                      ModelPart lead, ModelPart support, float sign, float lengthSq, float spacing,
                      float weight, float idle, float partial) {
        float age=ExcaliburMotion.strokeAge(player,hand,partial);
        float mana=ExcaliburMotion.manaAge(player,hand,partial);
        boolean reverse=ExcaliburMotion.reversingPose(player);
        float breath=Mth.sin((player.tickCount+partial)*.092F);
        var ready=new Angles(19,3,33+1.2F*breath,55,46+1.7F*breath,106);
        var cut=mana>=0?ExcaliburMotion.cut(player,false):null;
        var a=stroke(ready,mana>=0?mana:age,reverse,cut);
        float previous=ExcaliburMotion.previousAge(player,hand,partial);
        if (previous>=0) {
            float outgoing=ExcaliburMotion.previousManaAge(player,partial);
            // Keep the previous exit velocity, then go directly into the
            // opposite wind-up. Passing through ready would reverse twice.
            float u=age/4F;
            float from=(outgoing>=0?outgoing:previous)-age*u*(2-u);
            var prior=stroke(ready,from,!reverse,outgoing>=0?ExcaliburMotion.cut(player,true):null);
            var next=stroke(ready,4F,reverse,cut);
            a=prior.mix(next,ease(age,0,4));
        }
        float guard=ExcaliburMotion.brace(player,partial);
        if(guard>0) a=a.mix(new Angles(-8,7,-7,4,76,76),guard);
        float sun=ExcaliburGleam.cutAge(player,hand,partial);
        boolean winding=ExcaliburGleam.charging(player,hand);
        float blink=ExcaliburGleam.blinkAge(player,hand,partial);
        if(blink>=0 && blink<13 && mana<0) {
            float push=ease(blink,0,4)*(1-ease(blink,6,13));
            a=a.mix(new Angles(16,21,2,1,2,72),push);
        }
        if(winding || sun>=0 && sun<22) {
            float t=winding?0:sun, held=winding?player.getTicksUsingItem()+partial:ExcaliburGleam.preparation(player,hand);
            float entry=ease(held+t,0,winding?5.5F:4.5F);
            float coil=ease(t,0,4),hips=ease(t,3.4F,9.5F),edge=ease(t,4.75F,9.25F),brake=ease(t,10,15);
            float shoulder=-39-7*coil+88*hips-18*brake;
            float lean=10+5*coil+6*ease(t,4.5F,7.5F)-13*ease(t,9,17);
            float raise=12+3*coil-21*edge+13*brake;
            float yaw=-85-13*coil+196*edge-26*brake;
            float tilt=-13+26*edge+2*ease(t,5,8)-4*brake;
            a=a.mix(new Angles(shoulder,lean,raise,yaw,tilt,-12+7*edge),entry*(1-ease(t,12,22)));
            idle=0;
        }
        float planted=ease(idle,.02F,.79F), raised=1-planted;
        float look=Mth.clamp(model.head.yRot,-.86F,.86F);
        float pitch=Mth.clamp(model.head.xRot,-1.05F,1.05F);
        float contact=ease(mana>=0?mana:age,3,7)*(1-ease(mana>=0?mana:age,8,13));
        float twist=raised*(sign*a.shoulder*Mth.DEG_TO_RAD+look*.42F);
        float lean=raised*a.lean*Mth.DEG_TO_RAD;
        float reach=a.reach*Mth.DEG_TO_RAD+pitch*(.17F+.31F*contact);
        float point=sign*a.yaw*Mth.DEG_TO_RAD+look;
        float elevation=a.elevation*Mth.DEG_TO_RAD-pitch*(.26F+.54F*contact);

        model.body.yRot=Mth.lerp(weight,model.body.yRot,twist);
        model.body.xRot+=weight*lean;
        model.jacket.copyFrom(model.body);
        // Rotate the shoulder line around the torso, retaining the sneaking offset.
        float x=-sign*5*Mth.cos(twist), z=sign*5*Mth.sin(twist);
        float forward=-2*Mth.sin(lean);
        float base=(lead.z+support.z)*.5F+forward;
        lead.setPos(Mth.lerp(weight,lead.x,x),lead.y,Mth.lerp(weight,lead.z,base+z));
        support.setPos(Mth.lerp(weight,support.x,-x),support.y,Mth.lerp(weight,support.z,base-z));

        var aim=new Vector3f(0,Mth.sin(reach),-Mth.cos(reach)).rotateY(twist);
        float bank=sign*a.bank*Mth.DEG_TO_RAD;
        if (planted>0) {
            // Keep both palms on the winding while the blade turns down.
            // At full rest this solves the same stagger as the planted pose.
            float drop=ease(idle,.60F,.94F);
            float dy=.23F+3.15F*drop-.11F*ease(idle,.94F,1F);
            float otherDy=dy-3.72F;
            float front=Mth.sqrt(lengthSq-25-dy*dy);
            float back=Mth.sqrt(lengthSq-25-otherDy*otherDy);
            float stagger=(front-back)*.5F*planted;
            lead.setPos(lead.x,lead.y+.56F*drop,lead.z+stagger);
            support.setPos(support.x,support.y+.56F*drop,support.z-stagger);
            point*=raised;
            elevation=Mth.lerp(planted,elevation,-Mth.HALF_PI);
            bank=Mth.lerp(planted,bank,sign*.04F);
            spacing=Mth.lerp(planted,spacing,3.72F);
            aim.lerp(new Vector3f(0,dy-1.86F,-(front+back)*.5F).normalize(),planted);
        }
        var blade=new Quaternionf().rotationY(point).rotateX(-Mth.HALF_PI-elevation).rotateY(bank);
        var axis=blade.transform(new Vector3f(0,1,0));
        // The upper grip lies on two equal reach spheres. Shift the second
        // shoulder by the grip spacing and project our hand aim onto their circle.
        var span=new Vector3f(support.x-lead.x,support.y-lead.y,support.z-lead.z).fma(spacing,axis);
        var upper=new Vector3f(lead.x,lead.y,lead.z).fma(.5F,span);
        float radius=Mth.sqrt(Math.max(0,lengthSq-.25F*span.lengthSquared()));
        span.normalize();
        aim.fma(-span.dot(aim),span).normalize();
        upper.fma(radius,aim);
        return new Hold(blade,upper,new Vector3f(upper).fma(-spacing,axis),raised);
    }
}

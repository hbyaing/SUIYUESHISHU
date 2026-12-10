package dev.starcrownqa;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.starcrown.EternalHaloRenderer;
import java.util.function.BiConsumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;

/** Deterministic attachment audit; also runnable without a window against the mapped client classes. */
public final class EternalHaloPoseAudit {
    private static final float AGE=100, TOLERANCE=1e-6f;

    static void verify(HumanoidModel<?> model,BiConsumer<Boolean,String> check) {
        var baseRing=pose(model,false);
        var baseWings=pose(model,true);
        check.accept(baseRing.equals(expected(model.body,EternalHaloRenderer.WORN_SCALE),TOLERANCE),
                "neutral head keeps the original offsets, scale and hover");
        check.accept(baseWings.equals(expected(model.body,EternalHaloRenderer.WINGS_SCALE),TOLERANCE),
                "neutral wings retain the original torso attachment");

        model.head.xRot=.9f;
        check.accept(!baseRing.equals(pose(model,false),TOLERANCE),"outer ring follows head pitch");
        model.head.xRot=0;model.head.yRot=1.2f;
        check.accept(!baseRing.equals(pose(model,false),TOLERANCE),"outer ring follows head yaw");
        model.head.yRot=0;model.head.zRot=.4f;
        check.accept(!baseRing.equals(pose(model,false),TOLERANCE),"outer ring follows head roll");
        model.head.xRot=.3f;model.head.yRot=.8f;model.head.setPos(1,4,-2);
        var movedRing=pose(model,false);
        check.accept(movedRing.equals(expected(model.head,EternalHaloRenderer.WORN_SCALE),TOLERANCE),
                "head translation and combined rotation carry the ring's original local offset");
        check.accept(baseWings.equals(pose(model,true),TOLERANCE),"wings ignore head position and rotation");

        model.body.xRot=.42f;model.body.yRot=.3f;model.body.setPos(0,2,1);
        check.accept(movedRing.equals(pose(model,false),TOLERANCE),"independent torso joint does not rotate the head ring");
        var movedWings=pose(model,true);
        check.accept(!baseWings.equals(movedWings,TOLERANCE)
                && movedWings.equals(expected(model.body,EternalHaloRenderer.WINGS_SCALE),TOLERANCE),
                "wings continue to follow torso translation and rotation");
    }

    private static Matrix4f pose(HumanoidModel<?> model,boolean wings){
        var pose=new PoseStack();
        if(wings)EternalHaloRenderer.wingsPose(model,pose,AGE);
        else EternalHaloRenderer.wornPose(model,pose,AGE);
        return pose.last().pose();
    }
    private static Matrix4f expected(ModelPart part,float scale){
        var pose=new PoseStack();
        part.translateAndRotate(pose);
        pose.translate(0,EternalHaloRenderer.HEIGHT_OFFSET+(float)Math.sin(AGE*.065f)*.018f,EternalHaloRenderer.BACK_OFFSET);
        pose.scale(scale,scale,scale);
        return pose.last().pose();
    }

    public static void main(String[] args){
        var root=LayerDefinition.create(HumanoidModel.createMesh(CubeDeformation.NONE,0),64,64).bakeRoot();
        verify(new HumanoidModel<LivingEntity>(root),(ok,message)->{
            if(!ok)throw new AssertionError(message);
            System.out.println("PASS "+message);
        });
    }

    private EternalHaloPoseAudit(){}
}

package dev.starcrown.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.starcrown.JointMesh;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ModelPart.class)
abstract class ArticulatedPart {
    @Inject(method={"compile","m_104290_"},at=@At("HEAD"),cancellable=true,remap=false,require=1)
    private void starcrown$skin(PoseStack.Pose pose,VertexConsumer out,int light,int overlay,
                                float r,float g,float b,float a,CallbackInfo ci) {
        if (JointMesh.draw((ModelPart)(Object)this,pose,out,light,overlay,r,g,b,a)) ci.cancel();
    }
    @Inject(method={"copyFrom","m_104315_"},at=@At("RETURN"),remap=false,require=1)
    private void starcrown$armour(ModelPart source,CallbackInfo ci) {
        JointMesh.copy(source,(ModelPart)(Object)this);
    }
}

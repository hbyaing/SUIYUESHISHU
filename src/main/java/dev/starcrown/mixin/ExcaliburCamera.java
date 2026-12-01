package dev.starcrown.mixin;

import dev.starcrown.ExcaliburReleaseCamera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Options.class)
public abstract class ExcaliburCamera {
    @Inject(method = {"getCameraType", "m_92176_"}, at = @At("HEAD"), cancellable = true, remap = false, require = 1)
    private void useRearView(CallbackInfoReturnable<CameraType> info) {
        if (ExcaliburReleaseCamera.rearView()) info.setReturnValue(CameraType.THIRD_PERSON_BACK);
    }

    @Inject(method = {"setCameraType", "m_92157_"}, at = @At("HEAD"), remap = false, require = 1)
    private void releaseManualPerspective(CameraType chosen, CallbackInfo info) {
        ExcaliburReleaseCamera.clear();
    }
}

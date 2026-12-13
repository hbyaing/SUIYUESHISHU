package dev.starcrownqa.mixin;

import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

/** QA-only: no visible or focused window is ever requested. */
@Mixin(Window.class)
public abstract class FateHiddenWindow {
    // Add hints between the Oculus default reset and Embeddium's window creation.
    @ModifyArg(method="<init>",at=@At(value="INVOKE",target="Lorg/lwjgl/glfw/GLFW;glfwWindowHint(II)V",ordinal=0,remap=false),index=1,require=1)
    private int hidden(int original){
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_VISIBLE,org.lwjgl.glfw.GLFW.GLFW_FALSE);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_FOCUSED,org.lwjgl.glfw.GLFW.GLFW_FALSE);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_FOCUS_ON_SHOW,org.lwjgl.glfw.GLFW.GLFW_FALSE);
        return original;
    }
}

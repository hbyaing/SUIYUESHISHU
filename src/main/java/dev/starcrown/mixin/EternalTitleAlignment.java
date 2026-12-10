package dev.starcrown.mixin;

import dev.starcrown.EternalReturnTooltipFrame;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTextTooltip;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Shift only the native title draw selected by our item's Forge Color event, then disarm. */
@Mixin(ClientTextTooltip.class)
public abstract class EternalTitleAlignment implements EternalReturnTooltipFrame.TitleRow {
    @Unique private int starcrowndoll$titleInset;

    @Override
    public void starcrowndoll$setTitleInset(int inset) {
        starcrowndoll$titleInset = inset;
    }

    // 1.20.1 named and production SRG names, matching the project's refmap-free mixins.
    @ModifyVariable(method = {"renderText", "m_142440_"}, at = @At("HEAD"),
            argsOnly = true, ordinal = 0, remap = false, require = 1, allow = 1)
    private int starcrowndoll$centerNativeTitle(int x) {
        int inset = starcrowndoll$titleInset;
        starcrowndoll$titleInset = 0;
        return x + inset;
    }
}

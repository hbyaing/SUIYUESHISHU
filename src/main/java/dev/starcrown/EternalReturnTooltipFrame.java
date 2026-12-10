package dev.starcrown;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.datafixers.util.Either;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTextTooltip;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/**
 * An item-local frame and footer, not a separate tooltip renderer. Uses Forge's ordered components
 * and never cancels Gather/Pre, replaces the host font or positioner, or captures input.
 */
@Mod.EventBusSubscriber(modid = StarcrownDoll.ID, value = Dist.CLIENT)
public final class EternalReturnTooltipFrame {
    static final ResourceLocation ATLAS = new ResourceLocation(StarcrownDoll.ID,
            "textures/gui/eternal_return/frame.png");
    private static final int ATLAS_W = 512, ATLAS_H = 576, SRC_EDGE = 48;
    private EternalReturnTooltipFrame() {}

    /** Implemented on native text rows by our client-only mixin. Kept off the common item class. */
    public interface TitleRow {
        void starcrowndoll$setTitleInset(int inset);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void footer(RenderTooltipEvent.GatherComponents event) {
        if (!event.getItemStack().is(StarcrownDoll.ETERNAL_RETURN.get())) return;
        EternalReturnReading.decorate(event);
        var rows = event.getTooltipElements();
        if (rows.isEmpty()) return;
        String modName = ModList.get().getModContainerById(StarcrownDoll.ID)
                .map(mod -> mod.getModInfo().getDisplayName()).orElse("以神戴冠");

        Either<FormattedText, TooltipComponent> credit = null;
        // Name-adding mods usually insert this as plain text just below the title.
        // Move the original component, preserving its styling, and keep other mods' rows intact.
        for (var it = rows.listIterator(1); it.hasNext(); ) {
            var row = it.next();
            if (row.left().filter(text -> modName.equals(
                    ChatFormatting.stripFormatting(text.getString()).strip())).isPresent()) {
                if (credit == null) credit = row;
                it.remove();
            }
        }
        if (credit == null) {
            credit = Either.left(Component.literal(modName).withStyle(ChatFormatting.BLUE, ChatFormatting.ITALIC));
        }
        rows.add(credit);
        // Keep the centered item name, native image components and all existing paint colors.
        // Every other text row (including Curios, stats, lore and mod credit) uses one body style.
        for (var it = rows.listIterator(1); it.hasNext(); ) {
            var row = it.next();
            if (row.left().isPresent()) it.set(Either.left(EternalReturnTooltipText.regular(row.left().orElseThrow())));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void color(RenderTooltipEvent.Color event) {
        if (!event.getItemStack().is(StarcrownDoll.ETERNAL_RETURN.get())) return;
        var mode = VfxClientConfig.ETERNAL_RETURN_TOOLTIP.get();
        if (mode == VfxClientConfig.TooltipSkin.HOST) return;
        // A mod which cancels Pre (e.g. Modern UI with smooth tooltips enabled) never reaches the
        // native Color call. Modern UI's text engine on its own is NOT a reason to suppress our art.
        if (mode == VfxClientConfig.TooltipSkin.AUTO && (ModList.get().isLoaded("legendarytooltips")
                || event.getBackgroundStart() != event.getOriginalBackgroundStart()
                || event.getBackgroundEnd() != event.getOriginalBackgroundEnd()
                || event.getBorderStart() != event.getOriginalBorderStart()
                || event.getBorderEnd() != event.getOriginalBorderEnd())) return;

        List<ClientTooltipComponent> parts = event.getComponents();
        if (parts.isEmpty()) return;
        // Same measurement as 1.20.1 GuiGraphics.renderTooltipInternal, after Forge wrapping.
        int width = 0, height = parts.size() == 1 ? -2 : 0;
        for (var part : parts) {
            width = Math.max(width, part.getWidth(event.getFont()));
            height += part.getHeight();
        }
        if (width < 1 || height < 1) return;
        // Align only the native first line: no padding glyphs, substitute title, or global font.
        // This runs after wrapping and after the skin ownership checks above.
        if (parts.get(0) instanceof ClientTextTooltip title && title instanceof TitleRow aligned) {
            aligned.starcrowndoll$setTitleInset((width - title.getWidth(event.getFont())) / 2);
        }
        var g = event.getGraphics();
        // Forge Color already supplies the FINAL positioned content origin, not the mouse coords.
        int x = event.getX(), y = event.getY();
        var previousShader = RenderSystem.getShader();
        int previousTexture = RenderSystem.getShaderTexture(0);
        g.pose().pushPose();
        try {
            g.pose().translate(0, 0, 399);
            frame(g, x - 4, y - 4, width + 8, height + 8);
            // The vanilla title gap is two pixels; do not put rules through long text or third-party
            // image components. A subtle inset line leaves the actual title and body unobscured.
            if (parts.size() > 1 && parts.get(0) instanceof ClientTextTooltip && width >= 100) {
                int gap = y + parts.get(0).getHeight();
                g.fill(x + 1, gap, x + width / 2 - 4, gap + 1, 0xff594338);
                g.fill(x + width / 2 + 4, gap, x + width - 1, gap + 1, 0xff594338);
                g.fill(x + width / 2 - 1, gap, x + width / 2 + 1, gap + 2, 0xffdbad69);
            }
        } finally {
            g.pose().popPose();
            RenderSystem.setShader(() -> previousShader);
            RenderSystem.setShaderTexture(0, previousTexture);
        }
        // All atlas pixels have binary alpha; vanilla position_tex discards the transparent ones.
        // No global blend, color, depth, or scissor changes are needed.
        // Native background pass follows immediately at z=400. Let our opaque artwork (z=399)
        // show through while all native text and custom image components still render at z=400.
        event.setBackground(0);
        event.setBorderStart(0);
        event.setBorderEnd(0);
    }

    private static void frame(GuiGraphics g, int x, int y, int w, int h) {
        int ex = Math.min(12, w / 2), ey = Math.min(12, h / 2);
        for (int iy = 0; iy < 3; ++iy) {
            int sy = sliceStart(iy), sh = sliceSize(iy), dy = y + offset(iy, ey, h);
            int dh = iy == 1 ? h - ey * 2 : ey;
            for (int ix = 0; ix < 3; ++ix) {
                int dx = x + offset(ix, ex, w);
                int dw = ix == 1 ? w - ex * 2 : ex;
                if (dw > 0 && dh > 0) blit(g, dx, dy, dw, dh, sliceStart(ix), sy, sliceSize(ix), sh);
            }
        }
        // Stretch the ancient metal rails, never the centre crest or corner engraving.
        if (w >= 64 && h >= 24) {
            blit(g, x + w / 2 - 10, y - 1, 20, 7, 8, 512, 80, 48);
            blit(g, x + w / 2 - 9, y + h - 6, 18, 7, 8, 512, 80, 48);
        }
    }

    private static int sliceStart(int i) { return i == 0 ? 0 : i == 1 ? SRC_EDGE : 512 - SRC_EDGE; }
    private static int sliceSize(int i) { return i == 1 ? 512 - SRC_EDGE * 2 : SRC_EDGE; }
    private static int offset(int i, int edge, int total) { return i == 0 ? 0 : i == 1 ? edge : total - edge; }

    private static void blit(GuiGraphics g, int x, int y, int w, int h,
                             int sx, int sy, int sw, int sh) {
        g.blit(ATLAS, x, y, w, h, (float) sx, (float) sy, sw, sh, ATLAS_W, ATLAS_H);
    }
}

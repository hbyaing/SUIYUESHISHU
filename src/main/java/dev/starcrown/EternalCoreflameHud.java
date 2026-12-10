package dev.starcrown;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Fixed two-dimensional HUD; the baked relief is the original halo's inner star circle. */
final class EternalCoreflameHud {
    private static final int COLUMNS = 4;
    private record Atlas(int tile, ResourceLocation texture) {
        Atlas(int tile, String suffix) {
            this(tile, new ResourceLocation(StarcrownDoll.ID,
                    "textures/gui/eternal_return/coreflames" + suffix + ".png"));
        }
    }
    private static final Atlas SMALL = new Atlas(64, "_64"), MEDIUM = new Atlas(128, "_128"),
            LARGE = new Atlas(192, "_192"), HD = new Atlas(384, "");
    private static Atlas atlasForPixels(double physicalSize) {
        return physicalSize <= 82 ? SMALL : physicalSize <= 154 ? MEDIUM
                : physicalSize <= 234 ? LARGE : HD;
    }
    private static final int MARGIN = 8, MAX_SIZE = 62, MIN_SIZE = 46;

    static int tileIndex(int seeds) { return Mth.clamp(seeds, 0, 12); }

    static void draw(GuiGraphics graphics, Font font, int seeds, int recursions) {
        int safeRight = graphics.guiWidth() / 2 - 122; // Leave the hotbar and its left offhand well clear.
        int size = Mth.clamp(safeRight - MARGIN, MIN_SIZE, MAX_SIZE);
        int bottom = graphics.guiHeight() - (MARGIN + size <= safeRight ? 9 : 32);
        int textY = bottom - font.lineHeight;
        int y = textY - size;
        if (y < MARGIN || MARGIN + size > graphics.guiWidth()) return;
        Atlas atlas = atlasForPixels(size * Minecraft.getInstance().getWindow().getGuiScale());
        int tile = atlas.tile(), textureSize = tile * COLUMNS;
        int stage = tileIndex(seeds), u = (stage % COLUMNS) * tile, v = (stage / COLUMNS) * tile;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            graphics.blit(atlas.texture(), MARGIN, y, size, size, (float) u, (float) v,
                    tile, tile, textureSize, textureSize);
        } finally {
            RenderSystem.disableBlend();
        }
        String count = Integer.toString(Math.max(0, recursions));
        graphics.drawString(font, count, MARGIN + (size - font.width(count)) / 2,
                textY, 0xFFE6AC, true);
    }

    private EternalCoreflameHud() {}
}

package dev.starcrownqa;

import dev.starcrown.EternalReturn;
import dev.starcrown.StarcrownDoll;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Opt-in QA mod only. Uses ordinary ItemStacks and the same renderTooltip entry point as slots. */
@Mod.EventBusSubscriber(modid = "starcrownqa", value = Dist.CLIENT)
public final class EternalTooltipSkinQa {
    private static int ticks, stage;
    private static Path flag() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("enable-eternal-tooltip-qa");
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !Files.exists(flag())) return;
        var mc = Minecraft.getInstance();
        if (mc.getOverlay() != null || mc.screen == null) return;
        ticks++;
        if (ticks == 4) mc.setScreen(new Preview());
        if (ticks == 34 || ticks == 64 || ticks == 94) {
            String name = new String[]{"eternal-auto", "eternal-host-color", "eternal-control"}[stage];
            Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), m -> {});
        }
        if (ticks == 39 || ticks == 69) stage++;
        if (ticks == 115) mc.stop();
    }
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void simulatedHost(RenderTooltipEvent.Color e) {
        if (stage != 1 || !Files.exists(flag()) || !e.getItemStack().is(StarcrownDoll.ETERNAL_RETURN.get())) return;
        e.setBackground(0xff17363a);
        e.setBorderStart(0xff67d4c4);
        e.setBorderEnd(0xff356d68);
    }
    private static final class Preview extends Screen {
        final ItemStack relic = new ItemStack(StarcrownDoll.ETERNAL_RETURN.get());
        final ItemStack control = new ItemStack(Items.CLOCK);
        Preview() {
            super(Component.literal("Eternal Return tooltip QA"));
            EternalReturn.setKindling(relic, 12_500_000);
        }
        @Override public void render(GuiGraphics g, int mx, int my, float partial) {
            g.fill(0, 0, width, height, 0xff27313b);
            var stack = stage == 2 ? control : relic;
            int x = Math.max(12, width / 9), y = Math.max(24, height / 4);
            g.renderItem(stack, x - 16, y - 8);
            g.renderTooltip(font, stack, x, y);
        }
    }
}

package dev.starcrown;

import com.mojang.datafixers.util.Either;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** Keeps the exact Chinese copy in Forge's ordinary, non-scaled tooltip. Only overflow is paged. */
@Mod.EventBusSubscriber(modid = StarcrownDoll.ID, value = Dist.CLIENT)
final class EternalReturnReading {
    private static final String RULE = "starcrowndoll:eternal_return_curse_rule";
    private static final String NAV = "starcrowndoll:eternal_return_reading_page";
    private static Screen screen;
    private static ItemStack hovered;
    private static boolean full, lastResonance;
    private static final int PINK = 0xff8fc7, WHITE = 0xffffff, GOLD = 0xffd887, WARM_RED = 0xff655b;
    private static int page, pageCount, anchorX, anchorY, lineWidth;
    private static long drawnAt;

    private EternalReturnReading() {}

    private static MutableComponent fate(String key, Object... args) {
        return Component.translatable("er.starcrowndoll.fate." + key, args);
    }

    private static int mouseX(Minecraft mc) {
        var window = mc.getWindow();
        return (int)(mc.mouseHandler.xpos() * window.getGuiScaledWidth() / Math.max(1, window.getScreenWidth()));
    }

    private static int mouseY(Minecraft mc) {
        var window = mc.getWindow();
        return (int)(mc.mouseHandler.ypos() * window.getGuiScaledHeight() / Math.max(1, window.getScreenHeight()));
    }

    private record Row(Component component, boolean joinsNext) {}

    static int wrapWidth(Minecraft mc) {
        int width = mc.getWindow().getGuiScaledWidth(), x = mouseX(mc);
        // Leave the same native mouse side margins as Forge before measuring height.
        int side = x > width / 2 ? x - 20 : width - x - 16;
        return Math.max(28, Math.min(235, side));
    }

    static Font tooltipFont(ItemStack stack, Minecraft mc) {
        Font customFont = net.minecraftforge.client.extensions.common.IClientItemExtensions.of(stack)
                .getFont(stack, net.minecraftforge.client.extensions.common.IClientItemExtensions.FontContext.TOOLTIP);
        return customFont == null ? mc.font : customFont;
    }

    static void wrapSummary(List<Component> output, Font font, int wrap) {
        if (output.size() <= 1) return;
        var formatted = new ArrayList<Component>();
        for (int i=1;i<output.size();++i) {
            formatted.addAll(EternalReturnTooltipText.wrap(font,wrap,output.get(i)));
        }
        output.subList(1,output.size()).clear();
        output.addAll(formatted);
    }

    static void append(ItemStack stack, List<Component> output, List<Component> lore, List<Component> worn, boolean resonant) {
        var mc = Minecraft.getInstance();
        var window = mc.getWindow();
        int x = mouseX(mc), y = mouseY(mc), wrap = wrapWidth(mc);
        Font font = tooltipFont(stack,mc);
        // Native rows are 10 px. Reserve the frame, Curios slot, credit, and third-party/advanced rows.
        int available = Math.max(4, (window.getGuiScaledHeight() - 42) / 10 - output.size());
        boolean showFull = Screen.hasShiftDown();
        List<Row> rows = new ArrayList<>(mechanics(font, wrap, showFull, resonant));
        if (!showFull) lines(rows, font, wrap, Component.translatable("er.starcrowndoll.expand")
                .withStyle(ChatFormatting.GRAY), false);
        // Keep the existing Alt behavior, and never let long copy silently hide the wear section.
        var footer = new ArrayList<Row>();
        for (int i=0;i<worn.size();++i) lines(footer,font,wrap,worn.get(i),i<2);
        if (rows.size() + lore.size() + footer.size() <= available) {
            for (var line : lore) rows.add(new Row(line, false));
        } else {
            lines(rows, font, wrap, Component.translatable("er.starcrowndoll.epitaph_alt")
                    .withStyle(ChatFormatting.GOLD), false);
        }
        rows.addAll(footer);

        var pages = splitPages(rows, rows.size() <= available ? available : available - 1);
        long sinceDraw = System.nanoTime() - drawnAt;
        if (screen != mc.screen || hovered != stack || full != showFull || lastResonance != resonant || sinceDraw > 400_000_000L
                || Math.abs(x - anchorX) > 12 || Math.abs(y - anchorY) > 12) page = 0;
        screen = mc.screen;
        hovered = stack;
        full = showFull;
        lastResonance = resonant;
        pageCount = pages.size();
        page = Math.min(page, pageCount - 1);
        anchorX = x;
        anchorY = y;
        lineWidth = wrap;
        for (var row : pages.get(page)) output.add(row.component());
        if (pageCount > 1) output.add(fate("page", page + 1, pageCount)
                .withStyle(s -> s.withColor(ChatFormatting.GRAY).withInsertion(NAV)));
    }

    private static List<List<Row>> splitPages(List<Row> rows, int capacity) {
        var pages = new ArrayList<List<Row>>();
        for (int start = 0; start < rows.size();) {
            int cut = Math.min(rows.size(), start + capacity);
            int end = cut;
            if (cut != rows.size()) {
                while (end > start && rows.get(end - 1).joinsNext()) --end;
            }
            if (end == start) end = cut;
            pages.add(rows.subList(start, end));
            start = end;
        }
        return pages;
    }

    private static List<Row> mechanics(Font font, int wrap, boolean shiftHeld, boolean resonant) {
        if (!shiftHeld) return List.of();
        var rows = core(font, wrap);
        rows.addAll(curse(font, wrap, resonant));
        return rows;
    }

    private static List<Row> core(Font font, int wrap) {
        var rows = new ArrayList<Row>();
        label(rows, font, wrap, "core", ChatFormatting.GOLD);
        accent(rows, font, wrap, "seed_head", "此身为炬：", ChatFormatting.YELLOW, true);
        text(rows, font, wrap, "seed_body", ChatFormatting.YELLOW);
        accent(rows, font, wrap, "release_head", "命运·此躯即神：", ChatFormatting.GOLD, true);
        text(rows, font, wrap, "release_body", ChatFormatting.GOLD);
        // The damage formula is intentionally not presented in the player tooltip.

        accent(rows, font, wrap, "burn_head", "身承炎炬万千：", ChatFormatting.GOLD, true);
        text(rows, font, wrap, "burn_body", ChatFormatting.GOLD);
        accent(rows, font, wrap, "amp_head", "照见英雄本色：", ChatFormatting.YELLOW, true);
        text(rows, font, wrap, "amp_body", ChatFormatting.YELLOW);
        accent(rows, font, wrap, "rebirth_head", "永劫轮回，其将背负：", ChatFormatting.GRAY, true);
        text(rows, font, wrap, "rebirth_body", ChatFormatting.GRAY);
        accent(rows, font, wrap, "rebirth_cost", "轮回代价与馈赠：", ChatFormatting.GRAY, false);
        return rows;
    }

    private static List<Row> curse(Font font, int wrap, boolean resonant) {
        var rows = new ArrayList<Row>();
        rows.add(new Row(Component.empty().withStyle(style -> style.withInsertion(RULE)), true));
        if (resonant) {
            beamText(rows,font,wrap,"resonance_head",true,false);
            beamText(rows,font,wrap,"love_first",true,true);
            beamText(rows,font,wrap,"love_floor",false,false);
            beamText(rows,font,wrap,"love_hello",true,false);
            beamText(rows,font,wrap,"love_luck",true,true);
            beamText(rows,font,wrap,"love_crit",true,true);
            beamText(rows,font,wrap,"love_effects",true,true);
        } else {
            label(rows, font, wrap, "curse_head", ChatFormatting.RED);
            label(rows, font, wrap, "fire_head", ChatFormatting.RED);
            text(rows, font, wrap, "fire_body", ChatFormatting.RED);
            label(rows, font, wrap, "calamity_head", ChatFormatting.RED);
            text(rows, font, wrap, "calamity_body", ChatFormatting.RED);
        }
        return rows;
    }

    private static void beamText(List<Row> rows, Font font, int wrap, String key, boolean title, boolean inline) {
        var raw = fate(key).getString();
        var result = Component.empty();
        int cut = inline ? raw.indexOf('：') + 1 : 0;
        if (cut > 0) {
            result.append(flowingTitle(raw.substring(0, cut)));
            result.append(gradient(raw.substring(cut), false));
        } else if (title && !"love_hello".equals(key)) result.append(flowingTitle(raw));
        else result.append(gradient(raw, title));
        styledLines(rows,font,wrap,result,title && !inline);
    }

    static Component gradient(String text, boolean title) {
        var out = Component.empty();
        int count = text.codePointCount(0,text.length());
        for (int offset=0, glyph=0; offset<text.length(); ++glyph) {
            int next=offset+Character.charCount(text.codePointAt(offset));
            double t=glyph/(double)Math.max(1,count-1);
            int color=title && t>.5 ? colorBetween(WHITE,GOLD,2*t-1)
                    : colorBetween(PINK,WHITE,title?2*t:t);
            out.append(Component.literal(text.substring(offset,next))
                    .withStyle(style -> style.withColor(color)));
            offset=next;
        }
        return out;
    }

    private static Component flowingTitle(String title) {
        var base = Component.literal(title);
        return accentSpan(base, title, true);
    }

    static int flowingColor(int glyph, int count, long millis, boolean resonant) {
        double phase = Math.floorMod(millis, 4800L) / 4800d;
        // A periodic moving ribbon without a color jump at the wrap point or unrelated rainbow hues.
        double t = .5 - .5 * Math.cos(2 * Math.PI * (phase + .96 * glyph / Math.max(1, count)));
        if (!resonant) return colorBetween(GOLD, WARM_RED, t);
        return t <= .5 ? colorBetween(PINK, GOLD, 2 * t) : colorBetween(GOLD, WHITE, 2 * t - 1);
    }

    private static int colorBetween(int begin,int end,double t) {
        int out=0;
        for(int shift=0;shift<=16;shift+=8) {
            int a=(begin>>shift)&255, b=(end>>shift)&255;
            out|=((int)Math.round(a+(b-a)*t))<<shift;
        }
        return out;
    }

    private static void accent(List<Row> rows, Font font, int wrap, String key, String phrase,
            ChatFormatting color, boolean heading) {
        var base = fate(key).withStyle(color);
        styledLines(rows, font, wrap, accentSpan(base, phrase), heading);
    }

    private static void styledLines(List<Row> rows, Font font, int wrap, Component content, boolean heading) {
        var parts = EternalReturnTooltipText.wrap(font,wrap,content);
        for (int i=0;i<parts.size();++i) rows.add(new Row(parts.get(i),heading||i+1<parts.size()));
    }

    // The token only selects coloring. The actual copy always comes from the supplied translation.
    static Component accentSpan(Component base, String phrase) {
        return accentSpan(base, phrase, false);
    }

    private static Component accentSpan(Component base, String phrase, boolean resonant) {
        String original = base.getString();
        int start = original.indexOf(phrase);
        if (start < 0 || phrase.isEmpty()) return base;
        int end = start + phrase.length(), count = phrase.codePointCount(0, phrase.length());
        var accented = Component.empty().setStyle(base.getStyle());
        if (start > 0) accented.append(Component.literal(original.substring(0, start)));
        long now = net.minecraft.Util.getMillis();
        for (int i = start, glyph = 0; i < end; ++glyph) {
            int next = i + Character.charCount(original.codePointAt(i));
            int rgb = flowingColor(glyph, count, now, resonant);
            accented.append(Component.literal(original.substring(i, next)).withStyle(s -> s.withColor(rgb)));
            i = next;
        }
        if (end < original.length()) accented.append(Component.literal(original.substring(end)));
        return accented;
    }

    private static void label(List<Row> rows, Font font, int wrap, String key, ChatFormatting color) {
        lines(rows, font, wrap, fate(key).withStyle(color), true);
    }

    private static void text(List<Row> rows, Font font, int wrap, String key, ChatFormatting color) {
        lines(rows, font, wrap, fate(key).withStyle(color), false);
    }

    private static void lines(List<Row> rows, Font font, int wrap, Component text, boolean joinsNext) {
        styledLines(rows,font,wrap,text,joinsNext);
    }

    static void decorate(RenderTooltipEvent.GatherComponents event) {
        for (var it = event.getTooltipElements().listIterator(); it.hasNext();) {
            var part = it.next();
            if (!(part.left().orElse(null) instanceof Component component)) continue;
            var marker = component.getStyle().getInsertion();
            if (RULE.equals(marker)) {
                it.set(Either.right(new CurseRule(Math.max(28, Math.min(lineWidth, event.getScreenWidth() - 24)),
                        EternalReturnClient.state().curseReversed())));
            } else if (NAV.equals(marker) && event.getItemStack() == hovered) {
                drawnAt = System.nanoTime();
            }
        }
    }

    private static boolean turn(Screen eventScreen, int direction, double x, double y) {
        if (eventScreen != screen || pageCount <= 1 || (full && !Screen.hasShiftDown())
                || System.nanoTime() - drawnAt > 300_000_000L
                || Math.abs(x - anchorX) > 4 || Math.abs(y - anchorY) > 4) return false;
        int next = Math.max(0, Math.min(pageCount - 1, page + direction));
        if (next == page) return false;
        page = next;
        return true;
    }

    @SubscribeEvent public static void scroll(ScreenEvent.MouseScrolled.Pre event) {
        if (event.getScrollDelta() != 0 && turn(event.getScreen(), event.getScrollDelta() < 0 ? 1 : -1,
                event.getMouseX(), event.getMouseY())) event.setCanceled(true);
    }

    @SubscribeEvent public static void key(ScreenEvent.KeyPressed.Pre event) {
        int code = event.getKeyCode();
        if (code != GLFW.GLFW_KEY_PAGE_UP && code != GLFW.GLFW_KEY_PAGE_DOWN) return;
        var mc = Minecraft.getInstance();
        if (turn(event.getScreen(), code == GLFW.GLFW_KEY_PAGE_DOWN ? 1 : -1, mouseX(mc), mouseY(mc))) {
            event.setCanceled(true);
        }
    }

    record CurseRule(int width, boolean resonant) implements TooltipComponent, ClientTooltipComponent {
        @Override public int getHeight() { return 8; }
        @Override public int getWidth(Font font) { return width(); }
        @Override public void renderImage(Font font, int x, int y, GuiGraphics graphics) {
            if (!resonant) {
                graphics.fill(x + 1, y + 3, x + width() - 1, y + 4, 0xffd54950);
                return;
            }
            // GuiGraphics' gradient is along local y; rotate its single thin quad to read left to right.
            graphics.pose().pushPose();
            try {
                graphics.pose().translate(x + 1, y + 4, 0);
                graphics.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(-90f));
                graphics.fillGradient(0, 0, 1, width() - 2, 0xffff8fc7, 0xffffffff);
            } finally {
                graphics.pose().popPose();
            }
        }
    }
}

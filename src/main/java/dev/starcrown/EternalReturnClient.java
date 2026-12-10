package dev.starcrown;

import net.minecraft.Util;
import net.minecraft.client.*;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=StarcrownDoll.ID,value=Dist.CLIENT)
public final class EternalReturnClient {
    private static EternalReturnNetwork.State state=EternalReturnNetwork.State.EMPTY;
    private static final KeyMapping ACTIVATE=new KeyMapping("key.starcrowndoll.eternal_return",
            com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM,org.lwjgl.glfw.GLFW.GLFW_KEY_R,"key.categories.starcrowndoll");
    public static void receive(EternalReturnNetwork.State s) {state=s;}
    public static net.minecraft.world.item.ItemStack rewindVisual() {
        var stack=new net.minecraft.world.item.ItemStack(StarcrownDoll.ETERNAL_RETURN.get());
        stack.getOrCreateTag().putBoolean("EternalRewindVisual",true);return stack;
    }
    public static void rewind(int entityId) {
        var mc=Minecraft.getInstance();if(mc.level==null)return;var entity=mc.level.getEntity(entityId);if(entity==null)return;
        // The ordinary baked halo icon, not the older temporary spinning 3D ring override.
        if(entity==mc.player)mc.gameRenderer.displayItemActivation(new net.minecraft.world.item.ItemStack(StarcrownDoll.ETERNAL_RETURN.get()));
        mc.particleEngine.createTrackingEmitter(entity,net.minecraft.core.particles.ParticleTypes.TOTEM_OF_UNDYING,30);
        mc.level.playLocalSound(entity.getX(),entity.getY(),entity.getZ(),net.minecraft.sounds.SoundEvents.TOTEM_USE,entity.getSoundSource(),1,1,false);
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if(event.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();if(mc.player==null) {state=EternalReturnNetwork.State.EMPTY;return;}
        while(ACTIVATE.consumeClick())if(mc.screen==null&&state.worn())SevenNetwork.CHANNEL.sendToServer(new EternalReturnNetwork.Action());
    }
    public static EternalReturnNetwork.State state(){return state;}
    @SubscribeEvent public static void bulk(ScreenEvent.MouseButtonPressed.Pre e){
        if(e.getButton()!=1||!net.minecraft.client.gui.screens.Screen.hasShiftDown()
                ||!(e.getScreen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen)
                ||screen instanceof net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen)return;
        var mc=Minecraft.getInstance();if(mc.player==null||mc.player.isSpectator())return;
        var m=screen.getMenu();var slot=screen.getSlotUnderMouse();var cursor=m.getCarried();
        if(!EternalReturnItem.writableFuelSlot(mc.player,slot)||cursor.isEmpty()||cursor.is(StarcrownDoll.ETERNAL_RETURN.get()))return;
        SevenNetwork.CHANNEL.sendToServer(new EternalReturnNetwork.Bulk(m.containerId,m.getStateId(),slot.index,
                net.minecraft.world.item.Item.getId(cursor.getItem()),cursor.getCount()));e.setCanceled(true);
    }
    private static net.minecraft.network.chat.MutableComponent tr(String key,Object... args){
        return net.minecraft.network.chat.Component.translatable("er.starcrowndoll."+key,args);
    }
    private static String number(String fmt,Object n){return String.format(java.util.Locale.ROOT,fmt,n);}
    private static Component resonanceText(long milliseconds) {
        // Native colored Components keep wrapping/font overrides and narratable text intact.
        String text=tr("bond_on").getString();
        var line=Component.empty();
        int width=Math.max(1,text.codePointCount(0,text.length())-1);
        double phase=Math.floorMod(milliseconds,3600L)*(2*Math.PI/3600);
        for(int offset=0,glyph=0;offset<text.length();glyph++) {
            int codePoint=text.codePointAt(offset),next=offset+Character.charCount(codePoint);
            double white=(1+Math.cos(Math.PI*glyph/width-phase))*.5;
            int green=143+(int)Math.round(112*white);
            int blue=199+(int)Math.round(56*white);
            int rgb=0xFF0000|(green<<8)|blue;
            line.append(Component.literal(text.substring(offset,next)).withStyle(style->style.withColor(rgb)));
            offset=next;
        }
        return line;
    }
    private static java.util.List<Component> wornBonuses(boolean flightFirst) {
        var green=net.minecraft.ChatFormatting.GREEN;
        String amount=number("+%.0f%%",100d*EternalReturn.INNATE_BONUS);
        String knockback=number("+%.0f%%",100d*EternalReturn.INNATE_KNOCKBACK_RESISTANCE);
        var rows=new java.util.ArrayList<Component>();
        rows.add(Component.empty());
        rows.add(tr("worn_header").withStyle(net.minecraft.ChatFormatting.GRAY));
        var flight=tr("worn_flight").withStyle(green);
        if(flightFirst)rows.add(flight);
        rows.addAll(java.util.List.of(tr("worn_damage",amount).withStyle(green),tr("worn_speed",amount).withStyle(green),
                tr("worn_knockback",knockback).withStyle(green),tr("worn_toughness",amount).withStyle(green),
                tr("worn_armor",amount).withStyle(green)));
        if(!flightFirst)rows.add(flight);
        return rows;
    }
    public static void details(net.minecraft.world.item.ItemStack stack,java.util.List<net.minecraft.network.chat.Component> lines){
        var mc=Minecraft.getInstance();
        int wrap=EternalReturnReading.wrapWidth(mc);
        var font=EternalReturnReading.tooltipFont(stack,mc);
        var lore=new java.util.ArrayList<net.minecraft.network.chat.Component>();
        var style=net.minecraft.network.chat.Style.EMPTY.withColor(0xCBB184);
        for(int i=1;i<=10;i++)
            lore.addAll(EternalReturnTooltipText.wrap(font,wrap,tr("epitaph_"+i).setStyle(style)));
        if(net.minecraft.client.gui.screens.Screen.hasAltDown()) {
            lines.addAll(lore);
            return;
        }
        int fuel=EternalReturn.kindling(stack);boolean book=state.curseReversed();
        int seed=state.seeds();
        lines.add(tr("seeds",seed,"✦".repeat(seed)+"✧".repeat(12-seed)).withStyle(net.minecraft.ChatFormatting.YELLOW));
        lines.add(tr("turns",number("%,d",state.recursions())).withStyle(net.minecraft.ChatFormatting.GOLD));
        // Show the same base attack bonus / defence rating used on the server, not cap progress.
        lines.add(tr("conversion",EternalReturn.kindlingBonusPercent(fuel))
                .withStyle(net.minecraft.ChatFormatting.YELLOW));
        lines.add(tr("scars",number("%,d",state.scars()),EternalReturn.scarBonusPercent(state.scars()))
                .withStyle(net.minecraft.ChatFormatting.DARK_RED));
        EternalReturnReading.wrapSummary(lines,font,wrap);
        if ("zh_cn".equals(mc.getLanguageManager().getSelected())) {
            EternalReturnReading.append(stack,lines,lore,wornBonuses(true),book);
            return;
        }
        if(net.minecraft.client.gui.screens.Screen.hasShiftDown()){
            lines.add(book?resonanceText(Util.getMillis()):tr("bond_off").withStyle(net.minecraft.ChatFormatting.RED));
            detail(lines,tr(book?"resistance":"vulnerable").withStyle(book?net.minecraft.ChatFormatting.AQUA:net.minecraft.ChatFormatting.RED),wrap);
            detail(lines,tr("how_seeds").withStyle(net.minecraft.ChatFormatting.YELLOW),wrap);
            detail(lines,tr("how_active",ACTIVATE.getTranslatedKeyMessage()).withStyle(net.minecraft.ChatFormatting.GOLD),wrap);
            // The damage formula stays internal to the server.
            detail(lines,tr("how_burn").withStyle(net.minecraft.ChatFormatting.GOLD),wrap);
            detail(lines,tr("how_turns").withStyle(net.minecraft.ChatFormatting.GRAY),wrap);
            detail(lines,tr(book?"how_bond":"how_curse").withStyle(book?net.minecraft.ChatFormatting.LIGHT_PURPLE:net.minecraft.ChatFormatting.RED),wrap);
        }else lines.add(tr("expand").withStyle(net.minecraft.ChatFormatting.GRAY));
        var wornBonuses=wornBonuses(false);
        // Reserve the bonuses, Curios slot line, mod-name footer, and vanilla frame before adding lore.
        if((lines.size()+lore.size()+wornBonuses.size()+2)*10+18>mc.getWindow().getGuiScaledHeight())
            lines.add(tr("epitaph_alt").withStyle(net.minecraft.ChatFormatting.GOLD));
        else lines.addAll(lore);
        lines.addAll(wornBonuses);
    }
    private static void detail(java.util.List<Component> list,net.minecraft.network.chat.MutableComponent line,int wrap){
        list.addAll(EternalReturnTooltipText.wrap(Minecraft.getInstance().font,wrap,line));
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post event){
        var mc=Minecraft.getInstance();
        var hudState=state;
        if(!hudState.worn()||mc.options.hideGui||mc.player==null||mc.player.isSpectator()
                ||mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen
                ||EternalReturn.equipped(mc.player).isEmpty())return;
        EternalCoreflameHud.draw(event.getGuiGraphics(),mc.font,hudState.seeds(),hudState.recursions());
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){state=EternalReturnNetwork.State.EMPTY;}
    @Mod.EventBusSubscriber(modid=StarcrownDoll.ID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        @SubscribeEvent public static void shaders(RegisterShadersEvent e) {EternalHaloBloom.register(e);}
        @SubscribeEvent public static void tooltipComponents(RegisterClientTooltipComponentFactoriesEvent e) {
            e.register(EternalReturnReading.CurseRule.class,rule->rule);
        }
        @SubscribeEvent public static void keys(RegisterKeyMappingsEvent e) {e.register(ACTIVATE);}
        @SubscribeEvent public static void entities(EntityRenderersEvent.RegisterRenderers e){
            e.registerEntityRenderer(StarcrownDoll.SKYFIRE.get(),SkyfireRenderer::new);
        }
        @SubscribeEvent public static void init(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent e) {
            e.enqueueWork(()->{
                top.theillusivec4.curios.api.client.CuriosRendererRegistry.register(StarcrownDoll.ETERNAL_RETURN.get(),EternalHaloRenderer::new);
                net.minecraft.client.renderer.item.ItemProperties.register(StarcrownDoll.ETERNAL_RETURN.get(),
                        new net.minecraft.resources.ResourceLocation(StarcrownDoll.ID,"rewind"),
                        (stack,level,entity,seed)->stack.hasTag()&&stack.getTag().getBoolean("EternalRewindVisual")?1:0);
            });
        }
        @SubscribeEvent public static void reload(RegisterClientReloadListenersEvent e) {
            e.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener)resources->{
                EternalHaloBloom.release();EternalHaloRenderer.reload(resources);
            });
        }
    }
}

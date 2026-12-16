package dev.starcrown;

import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Local HUD with skill clocks and charge stages from the server. */
@Mod.EventBusSubscriber(modid=StarcrownDoll.ID,value=Dist.CLIENT)
final class ExcaliburCombatClient {
    private static int wind,burst,light,follow,mana;
    private static boolean counter;
    private ExcaliburCombatClient() {}
    static void receive(ExcaliburCombat.Timers t) {
        if(t.mana()==100 && mana!=100)ExcaliburHud.ready(2);
        mana=t.mana();
        wind=t.wind();burst=t.burst();light=t.light();follow=t.follow();counter=t.counter();
    }
    static boolean lightBlocked(){return light>0 || mana<100;}
    static boolean windBlocked(){return wind>0;}
    static int mana(){return mana;}
    @SubscribeEvent public static void enter(ClientPlayerNetworkEvent.LoggingIn e){
        ExcaliburMana.prepare();
    }
    @SubscribeEvent public static void leave(ClientPlayerNetworkEvent.LoggingOut e){
        wind=burst=light=follow=mana=0;counter=false;ExcaliburHud.clear();
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        var mc=Minecraft.getInstance();
        if(e.phase!=TickEvent.Phase.END || mc.level==null || mc.isPaused())return;
        if(wind>0 && --wind==0)ExcaliburHud.ready(0);
        if(burst>0 && --burst==0)ExcaliburHud.ready(1);
        if(light>0)light--;
        if(follow>0)follow--;
    }
    @SubscribeEvent public static void block(net.minecraftforge.event.entity.player.PlayerInteractEvent.LeftClickBlock e) {
        if(e.getAction()==PlayerInteractEvent.LeftClickBlock.Action.START && e.getEntity()==Minecraft.getInstance().player
                && e.getItemStack().getItem() instanceof ExcaliburItem && ExcaliburGleam.remaining(e.getEntity())>0)
            SevenNetwork.CHANNEL.sendToServer(new ExcaliburCombat.EmptySwing());
    }
    @SubscribeEvent public static void empty(PlayerInteractEvent.LeftClickEmpty e) {
        if (e.getEntity()==Minecraft.getInstance().player && e.getItemStack().getItem() instanceof ExcaliburItem
                && !e.getEntity().isUsingItem() && ExcaliburChant.activeHand(e.getEntity())==null)
            SevenNetwork.CHANNEL.sendToServer(new ExcaliburCombat.EmptySwing());
    }

    @SubscribeEvent public static void message(ClientChatReceivedEvent.System event) {
        ExcaliburHud.message(event);
    }

    @SubscribeEvent public static void hud(RenderGuiOverlayEvent.Post event) {
        if(!event.getOverlay().id().equals(VanillaGuiOverlay.HOTBAR.id()))return;
        var mc=Minecraft.getInstance();
        var p=mc.player;
        if (p==null || mc.screen!=null || mc.options.hideGui || p.isSpectator()
                || !p.isHolding(StarcrownDoll.EXCALIBUR.get()))return;
        var hud = new ExcaliburHud(event.getGuiGraphics(),event.getPartialTick());
        try {
            int gold=ExcaliburGleam.remaining(p);
            boolean stored=p.isUsingItem() && ExcaliburItem.guarding(p.getUseItem()) && ExcaliburItem.instant(p.getUseItem());
            hud.skills(wind,burst,light,follow,gold>0?ExcaliburGleam.instant(p):counter||stored,gold>0,mana);
            hud.meter(mana,gold);
        } finally {
            com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        }
    }
}

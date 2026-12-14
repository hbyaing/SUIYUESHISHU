package dev.starcrown;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static dev.starcrown.ExcaliburWindMesh.*;

/** HUD and aiming are local, while charge stages, range and cooldowns come from the server rules. */
@Mod.EventBusSubscriber(modid=StarcrownDoll.ID,value=Dist.CLIENT)
final class ExcaliburCombatClient {
    private static int wind,burst,light,follow;
    private static boolean counter;
    private ExcaliburCombatClient() {}
    static void receive(ExcaliburCombat.Timers t) {
        wind=t.wind();burst=t.burst();light=t.light();follow=t.follow();counter=t.counter();
    }
    static boolean lightBlocked(){return light>0;}
    @SubscribeEvent public static void leave(ClientPlayerNetworkEvent.LoggingOut e){
        wind=burst=light=follow=0;counter=false;
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        var mc=Minecraft.getInstance();
        if(e.phase!=TickEvent.Phase.END || mc.level==null || mc.isPaused())return;
        if(wind>0)wind--;
        if(burst>0)burst--;
        if(light>0)light--;
        if(follow>0)follow--;
    }
    @SubscribeEvent public static void empty(PlayerInteractEvent.LeftClickEmpty e) {
        if (e.getEntity()==Minecraft.getInstance().player && e.getItemStack().getItem() instanceof ExcaliburItem
                && !e.getEntity().isUsingItem() && ExcaliburChant.activeHand(e.getEntity())==null)
            SevenNetwork.CHANNEL.sendToServer(new ExcaliburCombat.EmptySwing());
    }

    private static Component msg(String id,Object... args) {
        return Component.translatable("hud.starcrowndoll.excalibur."+id,args);
    }
    private static BlockHitResult aim(float partial) {
        var p=Minecraft.getInstance().player;
        Vec3 eye=p.getEyePosition(partial);
        return ExcaliburItem.trace(p,eye,eye.add(p.getViewVector(partial).scale(64)));
    }
    private static boolean carving(BlockHitResult hit){
        return hit.getType()==HitResult.Type.BLOCK && ExcaliburTerrain.CARVE.get();
    }
    private static String seconds(int ticks) {
        int tenths=(ticks+1)/2;
        return tenths/10+"."+tenths%10;
    }

    @SubscribeEvent public static void hud(RenderGuiOverlayEvent.Post event) {
        if(!event.getOverlay().id().equals(VanillaGuiOverlay.HOTBAR.id()))return;
        var mc=Minecraft.getInstance();
        var p=mc.player;
        if (p==null || mc.screen!=null || mc.options.hideGui || p.isSpectator()
                || !p.isHolding(StarcrownDoll.EXCALIBUR.get()))return;
        var g=event.getGuiGraphics();
        var font=mc.font;
        int x=g.guiWidth()/2, y=g.guiHeight()-88;
        int age=ExcaliburChant.elapsed(p);
        if(age>=0) {
            var hit=aim(event.getPartialTick());
            boolean terrain=carving(hit);
            String state=terrain?"target":hit.getType()==HitResult.Type.MISS?"miss":"safe";
            int distance=(int)Math.round(p.getEyePosition().distanceTo(hit.getLocation()));
            var label=msg(state,distance,seconds(Math.max(0,ExcaliburChant.DURATION-age)));
            int tint=terrain?0xffffcb77:0xffc9f8ff;
            g.drawCenteredString(font,label,x,y,tint);
            // The pause between the original voice lines is the fine aiming interval.
            if(age>=118 && age<158)g.drawCenteredString(font,msg("aim"),x,y-14,0xffffecb0);
            return;
        }
        if(p.isUsingItem() && ExcaliburItem.guarding(p.getUseItem()) && (p.getTicksUsingItem()>1 || !p.isShiftKeyDown())){
            int held=ExcaliburItem.instant(p.getUseItem())?60:p.getTicksUsingItem();
            int tier=ExcaliburItem.windTier(held);
            int ink=tier==3?0xffffd384:0xffa6f5ff;
            g.drawCenteredString(font,msg(wind>0?"guard_cd":"guard"+tier,seconds(wind)),x,y-8,ink);
            int width=124;
            g.fill(x-63,y+3,x+63,y+8,0xb309202a);
            g.fill(x-62,y+4,x-62+width*Math.min(60,held)/60,y+7,ink);
            for(int notch:new int[]{12,30}){
                int at=x-62+width*notch/60;
                g.fill(at,y+2,at+1,y+9,0xfff7ffff);
            }
            return;
        }
        if(wind==0 && burst==0 && light==0 && follow==0 && !counter)return;
        int right=g.guiWidth()-8;
        int line=g.guiHeight()-54;
        var items=new Component[]{msg("wind",seconds(wind)),msg("dash",seconds(burst)),msg("light",seconds(light)),
                msg("follow",seconds(follow)),msg("counter")};
        int[] remain={wind,burst,light,follow,counter?1:0};
        for(int i=0;i<items.length;i++)if(remain[i]>0){
            g.drawString(font,items[i],right-font.width(items[i]),line,i>2?0xffffd187:0xffd0edf6,true);
            line-=11;
        }
    }

    /** A small reticle plus a broken, horizontal footprint of the real server crater. Only its owner sees it. */
    static void preview(ExcaliburWindMesh m,float partial) {
        var mc=Minecraft.getInstance();
        var p=mc.player;
        if(p==null || ExcaliburChant.activeHand(p)==null || mc.options.hideGui)return;
        int age=ExcaliburChant.elapsed(p);
        if(age<0 || age>=ExcaliburChant.DURATION)return;
        var hit=aim(partial);
        Vec3 point=hit.getLocation();
        boolean terrain=carving(hit);
        double k=age+partial;
        double opacity=ease(k/7)*(1-ease((k-219)/13))*(age>=118 && age<158?1:.74);
        int col=terrain?0xffb25f:ICE;
        Vec3 along=hit.getType()==HitResult.Type.MISS?p.getViewVector(partial).reverse():Vec3.atLowerCornerOf(hit.getDirection().getNormal());
        Vec3 u=perpendicular(along),v=along.cross(u);
        Vec3 center=point.add(along.scale(.075));
        for(int arc=0;arc<4;arc++){
            var reticle=m.strip(BRUSH,col);
            for(int i=0;i<=16;i++){
                double s=i/16.,a=arc*TAU/4+.035*k+1.31*s;
                Vec3 radial=radial(u,v,a);
                reticle.push(center.add(radial.scale(1.14)),radial.scale(.13),s,opacity);
            }
        }
        m.cloud(HAZE,center,.7,.7,0,col,.51*opacity);
        if(!terrain)return;
        final int r=ExcaliburImpact.CRATER_RADIUS;
        Vec3 plane=new Vec3(hit.getBlockPos().getX()+.5,Math.max(point.y,hit.getBlockPos().getY()+1)+.09,
                hit.getBlockPos().getZ()+.5);
        for(int j=0;j<48;j++){
            double a=TAU*j/48;
            var rim=m.strip(BRUSH,col);
            var haze=m.strip(SAIL,col);
            for(int i=0;i<=5;i++){
                double s=i/5.,th=a+TAU/48*.98*s;
                Vec3 spoke=new Vec3(Math.cos(th),0,Math.sin(th));
                Vec3 c=plane.add(spoke.scale(r));
                rim.push(c,spoke.scale(.22),s,.87*opacity);
                haze.edge(c,c.add(0,.66*wave(s),0),s,.34*opacity);
            }
            Vec3 pos=plane.add(r*Math.cos(a),0,r*Math.sin(a));
            m.fleck(pos.add(0,.5,0),new Vec3(0,j%6==0?1.9:.7,0),.115,col,opacity);
        }
    }
}

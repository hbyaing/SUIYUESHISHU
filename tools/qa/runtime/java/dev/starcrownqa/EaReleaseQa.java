package dev.starcrownqa;

import dev.eavfx.EaClient;
import dev.eavfx.EaNetwork;
import dev.starcrown.StarcrownDoll;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;

/** Opt-in only, in a disposable single-player copy. Uses the real item and release packet. */
@Mod.EventBusSubscriber(modid="starcrownqa", value=Dist.CLIENT)
public final class EaReleaseQa {
    private static final int[] STILL = {-8,-2,0,2,3,5,7,14,23,35,49,62,74,86,101,114,132,149,165,169,170,172,175,178,181,185,188,191,194,197,200,204,209,216,223,228,240,255,263,269,275,282,288,292,301,314};
    private static final boolean FILM=Boolean.getBoolean("ea.qa.film");
    private static final boolean LIVE=Boolean.getBoolean("ea.qa.live");
    private static boolean shown;
    private static volatile net.minecraft.server.level.ServerPlayer fixture;
    private static final boolean END=Boolean.getBoolean("ea.qa.endpoint");
    private static final boolean CASTER=Boolean.getBoolean("ea.qa.caster");
    private static boolean moved;
    private static final boolean ROCK=EaRockQa.ENABLED;
    private static final InteractionHand HAND=Boolean.getBoolean("ea.qa.offhand")?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;
    private static boolean checked, enabled, started, finished;
    private static volatile boolean ready;
    private static int tick, still, frames, errors;
    private static int sounds,channels;
    private static long cueTick;
    private static float kick,pressure,shock,rest;
    @SubscribeEvent public static void sound(net.minecraftforge.client.event.sound.PlaySoundEvent e){
        if(enabled && !finished && e.getSound()!=null
                && e.getSound().getLocation().toString().equals("starcrowndoll:ea_detonation")){
            sounds++;
            cueTick=Minecraft.getInstance().level.getGameTime();
        }
    }
    @SubscribeEvent public static void channel(net.minecraftforge.client.event.sound.PlaySoundSourceEvent e){
        if(enabled && !finished && e.getSound().getLocation().toString().equals("starcrowndoll:ea_detonation"))channels++;
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void vibration(ViewportEvent.ComputeCameraAngles e){
        if(!enabled || finished || start==Long.MIN_VALUE)return;
        double a=Minecraft.getInstance().level.getGameTime()-start+e.getPartialTick();
        float r=Math.abs(e.getRoll());
        if(a<15)kick=Math.max(kick,r);
        else if(a<165)pressure=Math.max(pressure,r);
        else if(a>=170 && a<202)shock=Math.max(shock,r);
        else if(a>208)rest=Math.max(rest,r);
    }
    private static volatile long start=Long.MIN_VALUE;
    private static Method position;
    private static final Vec3 BASE=new Vec3(.5,101,.5);

    private static void prepare(Minecraft mc) {
        var server=mc.getSingleplayerServer();
        if(!server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .toAbsolutePath().normalize().getFileName().toString().equals("EaReleaseQA"))
            throw new IllegalStateException("EaReleaseQa needs its own EaReleaseQA save");
        started=true;
        mc.setScreen(null);
        mc.options.hideGui=true;
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        mc.options.bobView().set(false);
        var id=mc.player.getUUID();
        server.execute(()->{
            var p=server.getPlayerList().getPlayer(id);
            var w=p.serverLevel();
            w.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,server);
            w.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,server);
            w.setDayTime(Long.getLong("ea.qa.time",12400L));
            w.setWeatherParameters(60000,0,false,false);
            // Keep the test platform behind the horizontal muzzle. At 300 blocks
            // the growing pressure can touch the old platform before the rock wall.
            for(int x=-8;x<=8;x++)for(int z=-11;z<=(ROCK?1:5);z++){
                int r=Math.max(Math.abs(x),Math.abs(z+3));
                var block=r==8?Blocks.POLISHED_BLACKSTONE_BRICKS:r==7?Blocks.CUT_SANDSTONE
                        :r==6?Blocks.POLISHED_DEEPSLATE:Blocks.SMOOTH_STONE;
                w.setBlockAndUpdate(new BlockPos(x,100,z),block.defaultBlockState());
            }
            if(ROCK)EaRockQa.place(w);
            p.setGameMode(GameType.CREATIVE);
            p.teleportTo(w,BASE.x,BASE.y,BASE.z,0,ROCK?0:-12);
            p.getInventory().clearContent();
            p.getInventory().selected=0;
            p.setItemInHand(HAND,new ItemStack(StarcrownDoll.EA.get()));
            p.inventoryMenu.broadcastChanges();
            if(LIVE)fixture=p;
            ready=true;
        });
    }

    private static long release(Minecraft mc) {
        try {
            var casts=EaClient.class.getDeclaredField("CASTS");casts.setAccessible(true);
            for(Object v:((Map<?,?>)casts.get(null)).values()){
                var f=v.getClass().getDeclaredField("packet");f.setAccessible(true);
                var p=(EaNetwork.CastPacket)f.get(v);
                if(p.phase()==1 && p.entityId()==mc.player.getId()){
                    if(p.maxLength()!=300)throw new AssertionError("Unexpected Ea range "+p.maxLength());
                    if(start==Long.MIN_VALUE)System.out.println("EA RELEASE range="+p.maxLength());
                    return p.startTick();
                }
            }
        } catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
        return Long.MIN_VALUE;
    }

    /** Only the foreground fixture is constrained. A focus change must not send its
     * shot into the sky while the inspection camera is watching a fixed target. */
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.HIGHEST)
    public static void fixtureAim(TickEvent.ServerTickEvent event){
        var p=fixture;
        if(!LIVE || p==null || event.phase!=TickEvent.Phase.END || p.getServer()!=event.getServer())return;
        if(start!=Long.MIN_VALUE || p.isRemoved()){fixture=null;return;}
        if(p.position().distanceToSqr(BASE)>.005)p.teleportTo(p.serverLevel(),BASE.x,BASE.y,BASE.z,0,ROCK?0:-12);
        p.setYRot(0);p.setYHeadRot(0);p.setXRot(ROCK?0:-12);
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if(e.phase!=TickEvent.Phase.END || finished)return;
        var mc=Minecraft.getInstance();
        if(!checked){checked=true;enabled=Files.isRegularFile(mc.gameDirectory.toPath().resolve("enable-ea-release-qa"));}
        if(!enabled || mc.getOverlay()!=null)return;
        if(!LIVE)GLFW.glfwHideWindow(mc.getWindow().getWindow());
        if(mc.screen instanceof ConfirmScreen && !started){
            mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                    .filter(b->b.getMessage().getString().equals("Proceed")).findFirst().ifPresent(Button::onPress);
            return;
        }
        if(mc.level==null || mc.player==null || mc.gameMode==null || mc.getSingleplayerServer()==null)return;
        if(!started){prepare(mc);return;}
        if(LIVE && ready && !shown){
            long window=mc.getWindow().getWindow();
            GLFW.glfwSetWindowTitle(window,"Minecraft 1.20.1 · 以神戴冠 · Ea   "+(END?"300 格落点  /  半径 25 格":"释放者视角"));
            GLFW.glfwShowWindow(window);
            GLFW.glfwFocusWindow(window);
            mc.mouseHandler.releaseMouse();
            shown=true;
            System.out.println("EA LIVE shown="+GLFW.glfwGetWindowAttrib(window,GLFW.GLFW_VISIBLE)
                    +" focused="+GLFW.glfwGetWindowAttrib(window,GLFW.GLFW_FOCUSED));
        }
        if(!ready || mc.screen!=null)return;
        if(LIVE && start==Long.MIN_VALUE){
            mc.player.setYRot(0);mc.player.setYHeadRot(0);mc.player.setXRot(ROCK?0:-12);
        }
        tick++;
        if(tick==60){
            if(!mc.player.getItemInHand(HAND).is(StarcrownDoll.EA.get()))throw new AssertionError("Ea not equipped");
            mc.options.keyUse.setDown(true);
            mc.gameMode.useItem(mc.player,HAND);
        }
        if(tick>=99 && start==Long.MIN_VALUE){
            start=release(mc);
            if(start!=Long.MIN_VALUE){
                mc.options.keyUse.setDown(false);
                System.out.println("EA RELEASE start="+start+" tick="+tick+" gpu="+GL11.glGetString(GL11.GL_RENDERER));
            } else if(tick>1310)throw new AssertionError("No release packet");
        }
        if(start==Long.MIN_VALUE)return;
        long age=mc.level.getGameTime()-start;
        if(END && !moved && age>=26){
            moved=true;
            var server=mc.getSingleplayerServer();
            var id=mc.player.getUUID();
            server.execute(()->{
                var p=server.getPlayerList().getPlayer(id);
                p.teleportTo(p.serverLevel(),-42,119,267,-47,16);
                p.getAbilities().flying=true;
                p.onUpdateAbilities();
            });
        }
        boolean first=CASTER && age>=135 && age<292 || !END && (FILM || LIVE ? ROCK && age>=70 && age<111 : age>=54 && age<80);
        mc.options.setCameraType(first?CameraType.FIRST_PERSON:CameraType.THIRD_PERSON_BACK);
        mc.options.hideGui=!first;
        if(age>=325){
            finished=true;
            if(FILM)EaReleaseFilm.close();
            boolean clean=release(mc)==Long.MIN_VALUE && !mc.player.isUsingItem();
            System.out.printf(Locale.ROOT,"EA RELEASE AUDIO plays=%d channels=%d tick=%d%n",sounds,channels,cueTick-start);
            System.out.printf(Locale.ROOT,"EA RELEASE SHAKE kick=%.4f sustain=%.4f impact=%.4f rest=%.4f%n",kick,pressure,shock,rest);
            clean&=sounds==1 && channels==1 && Math.abs(cueTick-start-170)<=4 && rest<.001;
            System.out.println("EA RELEASE complete clean="+clean+" glErrors="+errors+" shots="+still+" frames="+frames);
            if(ROCK){
                var server=mc.getSingleplayerServer();
                server.execute(()->{try{EaRockQa.inspect(server.overworld(),start);}finally{mc.execute(mc::stop);}});
            }else mc.stop();
        }
    }

    private static double smooth(double t){t=Math.max(0,Math.min(1,t));return t*t*(3-2*t);}
    @SubscribeEvent public static void camera(ViewportEvent.ComputeCameraAngles e){
        var mc=Minecraft.getInstance();
        if(!ready || finished || mc.options.getCameraType().isFirstPerson())return;
        double t=age(mc);
        Vec3 eye,aim;
        if(END && moved){
            double pan=smooth((t-140)/96.);
            eye=new Vec3(-55,24,262).lerp(new Vec3(-37,41,239),pan);
            aim=new Vec3(-.27,1.34,301.68);
        }else if(ROCK && (FILM || LIVE)){
            if(t<40){
                double pan=smooth((t+21)/56);
                eye=new Vec3(-8.6,2.5,-1).lerp(new Vec3(-12,3.6,-3.7),pan);
                aim=new Vec3(0,2.1,5.3).lerp(new Vec3(0,2.35,8.4),pan);
            }else if(t<111){
                double pan=smooth((t-40)/33);
                eye=new Vec3(-5.5,2.35,4.4).lerp(new Vec3(-5.45,2.6,1.1),pan);
                aim=new Vec3(0,1.53,3.68);
            }else if(t<192){
                double pan=smooth((t-111)/81);
                eye=new Vec3(-13,5.6,7.4).lerp(new Vec3(-4.35,2.76,-4.2),pan);
                aim=new Vec3(0,2.25,9.5).lerp(new Vec3(0,1.7,7.7),pan);
            }else if(t<260){
                double pan=smooth((t-192)/70);
                eye=new Vec3(HAND==InteractionHand.MAIN_HAND?-.27:.27,1.34,.70+25.8*pan);
                aim=eye.add(0,0,6);
            }else{
                double pan=smooth((t-260)/32);
                eye=new Vec3(-9,20,72).lerp(new Vec3(-4,22,77),pan);
                aim=new Vec3(0,-1.2,75);
            }
        }else if(ROCK && t>=191){
            if(t<200){eye=new Vec3(HAND==InteractionHand.MAIN_HAND?-.27:.27,1.34,.70);aim=eye.add(0,0,20);}
            else if(t<210){eye=new Vec3(0,1.42,14);aim=new Vec3(0,1.42,23);}
            else if(t<222){eye=new Vec3(0,1.45,21);aim=new Vec3(0,1.45,35);}
            else if(t<233){eye=new Vec3(-5,23,76);aim=new Vec3(0,-1.4,75);}
            else {eye=new Vec3(-9,6,-2);aim=new Vec3(0,1.32,16);}
        }else if(ROCK && t<40){
            eye=new Vec3(-11,6,-3);aim=new Vec3(0,1.85,9.4);
        }else if(FILM){
            double fly=smooth((t+1)/32), turn=smooth((t-26)/92), back=smooth((t-126)/72);
            eye=new Vec3(-5.8,2.45,3.65).lerp(new Vec3(-13,3.3,7),fly)
                    .lerp(new Vec3(-4.6,4.5,-5),turn).lerp(new Vec3(-8.4,1.8,4.5),back);
            aim=new Vec3(0,2.1,2.4).lerp(new Vec3(0,3.34,9.3),fly)
                    .lerp(new Vec3(0,2.25,3.9),turn).lerp(new Vec3(0,2.4,4.3),back);
        }else if(t<10){
            eye=new Vec3(-6,2.8,4.5); aim=new Vec3(0,2.1,3.9);
        }else if(t<54 || t>=154){
            eye=new Vec3(-13.2,3.9,7.2); aim=new Vec3(0,3.35,9.1);
        }else if(t<95){
            return; // vanilla first person and vanilla shoulder view
        }else if(t<120){
            eye=new Vec3(-6,3.4,-3.7);aim=new Vec3(0,2.4,3.7);
        }else if(t<140){
            eye=ROCK?new Vec3(-3,4,13):new Vec3(-1,7,21);aim=new Vec3(0,2,1.7);
        }else{
            eye=new Vec3(-32,13,18);aim=new Vec3(0,6,22);
        }
        var d=aim.subtract(eye);
        try{
            if(position==null){
                position=Arrays.stream(Camera.class.getDeclaredMethods()).filter(m->m.getReturnType()==void.class
                        && Arrays.equals(m.getParameterTypes(),new Class<?>[]{Vec3.class})).findFirst().orElseThrow();
                position.setAccessible(true);
            }
            position.invoke(e.getCamera(),BASE.add(eye));
        }catch(ReflectiveOperationException ex){throw new IllegalStateException(ex);}
        e.setYaw((float)Math.toDegrees(Math.atan2(-d.x,d.z)));
        e.setPitch((float)Math.toDegrees(Math.atan2(-d.y,d.horizontalDistance())));
    }
    private static float age(Minecraft mc){
        if(start!=Long.MIN_VALUE)return mc.level.getGameTime()-start+mc.getFrameTime();
        float winding=EaClient.ageFor(mc.player);
        return (winding>=0?winding:tick-60)-40-Integer.getInteger("ea.qa.chant",20);
    }
    @SubscribeEvent public static void gui(RenderGuiEvent.Pre e){if(enabled && started && !finished)e.setCanceled(true);}
    // The inspection camera enters the aperture along the lowered item's axis.
    @SubscribeEvent public static void inspect(net.minecraftforge.client.event.RenderPlayerEvent.Pre e){
        var mc=Minecraft.getInstance();
        if(enabled && ROCK && !finished && start!=Long.MIN_VALUE && mc.level!=null
                && e.getEntity()==mc.player && (END && moved || mc.level.getGameTime()-start>=191 && mc.level.getGameTime()-start<210))
            e.setCanceled(true);
    }
    @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e){
        if(!ready || finished || e.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.screen!=null || mc.getOverlay()!=null)return;
        float t=age(mc);
        if(FILM && t>=(END?135:-40) && t<320){
            if(EaReleaseFilm.capture(mc,mc.level.getGameTime()+mc.getFrameTime(),t,start))frames++;
            return;
        }
        if(start==Long.MIN_VALUE && t>=0)return;
        if(GL11.glGetError()!=0)errors++;
        String name;
        if(!FILM){
            if(still>=STILL.length || t<STILL[still])return;
            name=String.format(Locale.ROOT,"ea-%03d.png",STILL[still++]);
            System.out.println("EA RELEASE shot="+name+" age="+t);
        }else return;
        frames++;
        Screenshot.grab(mc.gameDirectory,name,mc.getMainRenderTarget(),m->{});
    }
}

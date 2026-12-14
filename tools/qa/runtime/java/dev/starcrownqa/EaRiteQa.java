package dev.starcrownqa;

import dev.eavfx.EaClient;
import dev.starcrown.FateAnalysisPlacement;
import dev.starcrown.EaVoice;
import dev.starcrown.FateOrbBloom;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import dev.starcrown.StarcrownDoll;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Locale;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;

/** Runs the actual key, stack conversion, charge, and release in a disposable QA world. */
@Mod.EventBusSubscriber(modid="starcrownqa",value=Dist.CLIENT)
public final class EaRiteQa {
    private static final boolean ALT=Boolean.getBoolean("ea.rite.alt"),LIVE=Boolean.getBoolean("ea.qa.live");
    private static final boolean FILM=Boolean.getBoolean("ea.qa.film"),CANCEL=Boolean.getBoolean("ea.rite.cancel");
    private static final boolean MOVE=Boolean.getBoolean("ea.rite.move");
    private static final boolean FIRST=Boolean.getBoolean("ea.rite.first");
    private static final boolean HUD=Boolean.getBoolean("ea.rite.hud");
    private static final boolean HIDDEN=Boolean.getBoolean("ea.rite.hidden");
    private static final boolean LONG=Boolean.getBoolean("ea.rite.long") || MOVE;
    private static final java.util.List<TickableSoundInstance> channels=new java.util.ArrayList<>();
    private static final java.util.Map<String,Integer> samples=new java.util.TreeMap<>();
    private static final java.util.Map<String,Double> travel=new java.util.TreeMap<>();
    private static final java.util.Map<TickableSoundInstance,Vec3> origins=new java.util.IdentityHashMap<>();
    private static double maxDelta;
    private static int orbLeaks,oldBloom=-1,thunderCount,overlap,activeAfterCancel;
    private static float loudestThunder,quietestChant=1;
    private static long lastSample=Long.MIN_VALUE;
    private static final InteractionHand HAND=Boolean.getBoolean("ea.qa.offhand")?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;
    private static final int[] SHOTS={-8,8,15,22,29,34,40,47,54,60,67,74,77,79,81,83,86,91,100,109,116,124,131,137,139,140,141,142,143,144,145,146,147,148,150,152,158,167,179,
            190,204,219,236,252,270,293,313,335,351,373,397,411,437,459,483,507,521,547,564,590,608,625,651,680,701,716,734,740,748,759,776,799};
    private static final Vec3 BASE=new Vec3(.5,101,.5);
    private static boolean checked,enabled,shown,done,started,drawn,held,charged,fired;
    private static int tick=-60,stage,step,shot,errors,frames;
    private static volatile ServerPlayer fixture;
    private static long firstTick,releaseTick;
    private static double stamp=-100;
    private static Method position;
    private static int onsets;
    private static final java.util.concurrent.atomic.AtomicInteger voices=new java.util.concurrent.atomic.AtomicInteger();

    private static void prepare(Minecraft mc){
        var server=mc.getSingleplayerServer();
        if(!server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .toAbsolutePath().normalize().getFileName().toString().equals("EaReleaseQA"))
            throw new IllegalStateException("Expected isolated EaReleaseQA world");
        started=true;mc.setScreen(null);mc.options.bobView().set(FIRST);
        var uuid=mc.player.getUUID();
        server.execute(()->{
            var p=server.getPlayerList().getPlayer(uuid);
            var w=p.serverLevel();
            w.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,server);
            w.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,server);
            w.setDayTime(Long.getLong("ea.qa.time",6000L));w.setWeatherParameters(60000,0,false,false);
            for(int x=-15;x<=15;x++)for(int z=-15;z<=15;z++){
                double r=Math.hypot(x,z);
                if(r>15)continue;
                var block=r<4.1?Blocks.SMOOTH_STONE:r<4.7?Blocks.POLISHED_BLACKSTONE_BRICKS:r<9?Blocks.STONE_BRICKS:
                        r<10?Blocks.CUT_SANDSTONE:r>14?Blocks.POLISHED_DEEPSLATE:Blocks.DEEPSLATE_TILES;
                w.setBlockAndUpdate(new BlockPos(x,100,z),block.defaultBlockState());
            }
            p.setGameMode(GameType.CREATIVE);p.teleportTo(w,.5,101,.5,0,-20);
            p.getInventory().clearContent();p.getInventory().selected=0;
            p.setItemInHand(HAND,new ItemStack(StarcrownDoll.BAB_ILU.get()));p.inventoryMenu.broadcastChanges();
            fixture=p;
        });
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void fixAim(TickEvent.ServerTickEvent e){
        var p=fixture;
        if(p==null||p.isRemoved()||e.phase!=TickEvent.Phase.END||p.getServer()!=e.getServer())return;
        if(MOVE){
            long now=p.serverLevel().getGameTime();
            if(now%4==0)p.teleportTo(p.serverLevel(),.5+4*Math.sin(now*.043),101,.5,0,-20);
            return;
        }
        if(!LIVE)return;
        p.setYRot(0);p.setXRot(-20);p.setYHeadRot(0);
        if(p.position().distanceToSqr(BASE)>.01)p.teleportTo(p.serverLevel(),.5,101,.5,0,-20);
    }

    private static void use(Minecraft mc){
        held=true;mc.options.keyUse.setDown(true);mc.gameMode.useItem(mc.player,HAND);
    }
    private static void stop(Minecraft mc){
        mc.options.keyUse.setDown(false);held=false;
    }

    @SubscribeEvent public static void keyFinished(net.minecraftforge.event.entity.living.LivingEntityUseItemEvent.Finish e){
        if(!enabled || done || e.getEntity()!=fixture || !e.getItem().is(StarcrownDoll.BAB_ILU.get())
                || !e.getResultStack().is(StarcrownDoll.EA.get()))return;
        var mc=Minecraft.getInstance();
        mc.execute(()->{if(held && stage==0)stop(mc);});
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END || done)return;
        var mc=Minecraft.getInstance();
        if(!checked){checked=true;enabled=Files.isRegularFile(mc.gameDirectory.toPath().resolve("enable-ea-rite-qa"));}
        if(!enabled || mc.getOverlay()!=null)return;
        if(!LIVE)GLFW.glfwHideWindow(mc.getWindow().getWindow());
        if(mc.screen instanceof ConfirmScreen && !started){
            mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                    .filter(b->java.util.Set.of("Proceed","继续","仍然继续","继续进行").contains(b.getMessage().getString())).findFirst().ifPresent(Button::onPress);
            return;
        }
        if(mc.level==null || mc.player==null || mc.gameMode==null || mc.getSingleplayerServer()==null)return;
        if(!started){prepare(mc);return;}
        if(fixture==null || mc.screen!=null)return;
        if(LIVE && !shown){
            long handle=mc.getWindow().getWindow();shown=true;
            GLFW.glfwSetWindowTitle(handle,"Minecraft 1.20.1 · 王律之键与 Ea · 天幕演示");
            GLFW.glfwShowWindow(handle);GLFW.glfwFocusWindow(handle);mc.mouseHandler.releaseMouse();
            System.out.println("RITE window="+GLFW.glfwGetWindowAttrib(handle,GLFW.GLFW_VISIBLE)+" focus="+GLFW.glfwGetWindowAttrib(handle,GLFW.GLFW_FOCUSED));
        }
        mc.player.setXRot(FIRST?0:-20);mc.player.setYRot(0);mc.player.setYHeadRot(0);
        ++tick;
        if(tick==0){firstTick=mc.level.getGameTime();use(mc);}
        if(stage==0 && tick>0 && mc.player.getItemInHand(HAND).is(StarcrownDoll.EA.get())){
            stop(mc);drawn=true;stage=1;step=0;System.out.println("RITE retrieved="+tick);
        }
        if(stage==1 && ++step==22){stage=2;step=0;use(mc);}
        if(stage==2){
            if(EaClient.ageFor(mc.player)>=0)charged=true;
            if(CANCEL && EaClient.ageFor(mc.player)>320){
                stop(mc);mc.gameMode.releaseUsingItem(mc.player);releaseTick=mc.level.getGameTime();stage=3;
            }
            if(fired){stop(mc);stage=3;}
        }
        double a=age(mc);
        boolean first=!ALT?(a<24||a>=79 && a<224||a>=390 && a<421):a>=29&&a<74||a>=540&&a<595;
        mc.options.setCameraType(FIRST||first?CameraType.FIRST_PERSON:CameraType.THIRD_PERSON_BACK);
        mc.options.hideGui=HIDDEN || (!HUD && !FIRST && !first);
        if((stage==3 && mc.level.getGameTime()-releaseTick>(LONG&&!CANCEL?302:65)) || tick>1240 || (stage==0&&tick>200)){
            done=true;fixture=null;stop(mc);
            if(FILM)EaReleaseFilm.close();
            System.out.println("RITE follow samples="+samples+" travel="+travel+" maxDelta="+maxDelta);
            System.out.println("RITE mix thunder="+thunderCount+" loudest="+loudestThunder+" chantMin="+quietestChant+
                    " simultaneous="+overlap+" leaks="+orbLeaks+" activeAfterCancel="+activeAfterCancel);
            System.out.println("RITE complete drawn="+drawn+" charged="+charged+" fired="+fired+" canceled="+CANCEL+
                " GL="+errors+" shots="+shot+" frames="+frames+" voices="+voices+" triggers="+onsets);
            mc.stop();
        }
    }

    private static float age(Minecraft mc){
        if(tick<0)return tick+mc.getFrameTime();
        if(stage==0)return mc.level.getGameTime()-firstTick+mc.getFrameTime();
        if(stage==1)return 160+step+mc.getFrameTime();
        if(stage==2 && !fired)return 182+Math.max(0,EaClient.ageFor(mc.player));
        return 743+mc.level.getGameTime()-releaseTick+mc.getFrameTime();
    }
    @SubscribeEvent public static void sound(net.minecraftforge.client.event.sound.PlaySoundEvent e){
        if(!enabled||done||e.getSound()==null)return;
        var id=e.getSound().getLocation();
        if(e.getSound() instanceof EaVoice){
            TickableSoundInstance voice=(TickableSoundInstance)e.getSound();
            var mc=Minecraft.getInstance();onsets++;
            if(voice.isRelative())throw new IllegalStateException("Unexpected camera-relative audio");
            channels.add(voice);
            origins.put(voice,new Vec3(voice.getX(),voice.getY(),voice.getZ()));
            if(id.getPath().equals("entity.lightning_bolt.thunder"))thunderCount++;
            if(id.getPath().equals("ea_blast")){
                fired=true;releaseTick=mc.level.getGameTime();stop(mc);
            }
            System.out.println("RITE sound="+id.getPath()+" age="+age(mc)+" time="+(mc.level.getGameTime()-firstTick+mc.getFrameTime()));
        }
    }
    @SubscribeEvent public static void source(net.minecraftforge.client.event.sound.PlaySoundSourceEvent e){
        if(enabled&&!done&&e.getSound() instanceof EaVoice){
            voices.incrementAndGet();
            System.out.println("RITE source="+e.getSound().getLocation()+" file="+e.getSound().getSound().getLocation()
                    +" volume="+e.getSound().getVolume()+" pitch="+e.getSound().getPitch());
        }
    }
    @SubscribeEvent public static void voice(net.minecraftforge.client.event.sound.PlayStreamingSourceEvent e){
        if(enabled&&!done&&e.getSound() instanceof EaVoice)voices.incrementAndGet();
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Pre e){if(enabled && started && !done && !HUD)e.setCanceled(true);}

    private static double ease(double x){x=Math.max(0,Math.min(1,x));return x*x*(3-2*x);}
    @SubscribeEvent public static void camera(ViewportEvent.ComputeCameraAngles e){
        var mc=Minecraft.getInstance();
        if(!started||done||fixture==null||mc.player==null||FIRST)return;
        double t=age(mc);
        if(mc.options.getCameraType().isFirstPerson()){
            if(t<79)e.setPitch((float)(-21-46*ease((t-6)/47.)));
            if(t>=390)e.setPitch((float)(-20-45*Math.sin(Math.PI*ease((t-(ALT?540:390))/(ALT?55:31)))));
            return;
        }
        Vec3 eye,aim;
        if(t<80){
            double z=ease((t-24)/52);
            eye=new Vec3(-7,2.2,6).lerp(new Vec3(-27,5.5,24),z);
            aim=new Vec3(0,6.2,0).lerp(new Vec3(0,18.7,0),z);
        }else if(t<182){
            double z=ease((t-80)/80);
            eye=new Vec3(-3.3,2.38,3.4).lerp(new Vec3(-2,1.84,3.5),z);
            aim=new Vec3(0,1.62,.43);
        }else{
            double a=t-182;
            double retreat=ease((a-62)/136),turn=ease((a-130)/338);
            double close=ease((a-352)/124),drive=ease((a-511)/47);
            double dist=(4.4+retreat*23-close*20)+drive*4;
            double angle=-.44-1.55*turn;
            eye=new Vec3(Math.sin(angle)*dist,2.54+retreat*1.9-3.25*close+drive*1.4,Math.cos(angle)*dist);
            aim=new Vec3(0,2.6+retreat*10-8.56*close-drive*2,drive*4.2);
            if(ALT){
                double wide=ease((a-0)/68);
                eye=new Vec3(-4,2.8,2).lerp(new Vec3(-17,6,-24),wide);
                aim=new Vec3(0,2.9,0).lerp(new Vec3(0,13,0),wide);
                if(a>=192 && a<350){
                    double ang=a*.015;eye=new Vec3(Math.cos(ang)*12,26,Math.sin(ang)*12);aim=new Vec3(0,2,0);
                }
            }
        }
        Vec3 d=aim.subtract(eye);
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

    private static void observe(Minecraft mc,float t){
        if(t>85 && t<109 && (FateAnalysisPlacement.tip(mc.player.getUUID())!=null ||
                oldBloom>=0 && oldBloom!=FateOrbBloom.composites))orbLeaks++;
        oldBloom=FateOrbBloom.composites;
        if(lastSample==mc.level.getGameTime())return;
        lastSample=mc.level.getGameTime();
        boolean chant=false,thunder=false;
        for(var channel:channels){
            if(channel.isStopped() || !mc.getSoundManager().isActive(channel))continue;
            String key=channel.getLocation().getPath();
            Vec3 pos=new Vec3(channel.getX(),channel.getY(),channel.getZ());
            double error=pos.distanceTo(mc.player.getEyePosition());
            maxDelta=Math.max(maxDelta,error);
            samples.merge(key,1,Integer::sum);
            travel.merge(key,origins.get(channel).distanceTo(pos),Math::max);
            if(key.equals("ea_chant")){chant=true;quietestChant=Math.min(quietestChant,channel.getVolume());}
            if(key.equals("entity.lightning_bolt.thunder")){thunder=true;loudestThunder=Math.max(loudestThunder,channel.getVolume());}
            if(CANCEL && stage==3 && lastSample-releaseTick>8)activeAfterCancel++;
        }
        if(chant && thunder)overlap++;
    }

    @SubscribeEvent public static void capture(TickEvent.RenderTickEvent event){
        if(done||fixture==null||event.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.getOverlay()!=null || mc.screen!=null)return;
        float t=age(mc);
        observe(mc,t);
        if(GL11.glGetError()!=0)errors++;
        if(FILM && t>=-14 && t-stamp>=.69){
            if(EaReleaseFilm.capture(mc,mc.level.getGameTime()+mc.getFrameTime(),t,firstTick))frames++;
            stamp=t;
        }
        while(shot+1<SHOTS.length && t>=SHOTS[shot+1])shot++;
        if(shot>=SHOTS.length||t<SHOTS[shot])return;
        String name=String.format(Locale.ROOT,"rite-%04d.png",SHOTS[shot++]);
        System.out.println("RITE capture="+name+" age="+t+" GL="+errors+" tip="+FateAnalysisPlacement.tip(mc.player.getUUID()));
        Screenshot.grab(mc.gameDirectory,name,mc.getMainRenderTarget(),message->{});
    }
}

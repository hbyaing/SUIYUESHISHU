package dev.starcrownqa;

import dev.starcrown.ExcaliburChant;
import dev.starcrown.ExcaliburReleaseCamera;
import dev.starcrown.StarcrownDoll;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;

/** Black-box audiovisual check in a private disposable world. No direct effect injection. */
@Mod.EventBusSubscriber(modid="starcrownqa",value=Dist.CLIENT)
public final class ExcaliburShowQa {
    static final boolean FIRST=Boolean.getBoolean("holy.first"), WIDE=Boolean.getBoolean("holy.wide"),
            CANCEL=Boolean.getBoolean("holy.cancel"), AIR=Boolean.getBoolean("holy.air"),
            FILM=Boolean.getBoolean("holy.film"), LIVE=Boolean.getBoolean("holy.live"),
            WALL=Boolean.getBoolean("holy.wall"), CEILING=Boolean.getBoolean("holy.ceiling"),
            HUD=Boolean.getBoolean("holy.hud"), KEEP=Boolean.getBoolean("holy.keep");
    private static final float PITCH=CEILING?-45F:WALL?0F:AIR?-9F:2.8F;
    private static net.minecraft.client.resources.sounds.SoundInstance chantSource,impactSource;
    static int bed;
    static long soundTick = -1;
    static Vec3 end, origin;
    static BlockPos contact;

    // Read the actual client packet clock, independently of the two audio callbacks.
    // Only the QA jar uses reflection. No public test hooks in the release.
    static Object call(Object target, String method) throws ReflectiveOperationException {
        Class<?> cls = target instanceof Class<?> type ? type : target.getClass();
        var m = cls.getDeclaredMethod(method);
        m.setAccessible(true);
        return m.invoke(target instanceof Class<?> ? null : target);
    }
    private static Method beamClock;
    private static long clock(){
        try {
            if(beamClock==null){
                beamClock=dev.starcrown.ExcaliburVisuals.class.getDeclaredMethod("beamClock");
                beamClock.setAccessible(true);
            }
            return (long)beamClock.invoke(null);
        } catch(ReflectiveOperationException ex){ throw new IllegalStateException(ex); }
    }
    static void observeRelease(Minecraft mc) {
        if (!charging || release >= 0 || mc.level.getGameTime() - start < 190) return;
        try {
            for (var effect : (Iterable<?>) call(dev.starcrown.ExcaliburVisuals.class, "activeEffects")) {
                var cue = call(effect, "cue");
                if (!call(cue, "kind").toString().equals("BEAM") || (int)call(cue, "owner") != mc.player.getId()) continue;
                end = (Vec3)call(cue, "end");
                var face=(Direction)call(cue,"hitFace");
                if(face!=null)contact=BlockPos.containing(end.relative(face,-.01));
                release = (long)call(effect, "born");
                System.out.println("HOLY release="+release+" target="+end+" face="+call(cue, "hitFace"));
                return;
            }
        } catch (ReflectiveOperationException ex) { throw new IllegalStateException(ex); }
    }
    static String soundAsset(Minecraft mc,String name){
        var id=net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("starcrowndoll","sounds/excalibur/"+name+".ogg");
        var asset=mc.getResourceManager().getResource(id).orElseThrow();
        try(var input=asset.open()){
            var digest=java.security.MessageDigest.getInstance("SHA-256").digest(input.readAllBytes());
            String hex=java.util.HexFormat.of().formatHex(digest);
            System.out.println("HOLY assets="+name+" source="+asset.sourcePackId()+" sha256="+hex);
            return hex;
        }catch(java.io.IOException | java.security.NoSuchAlgorithmException ex){
            throw new IllegalStateException(ex);
        }
    }
    static final InteractionHand HAND=Boolean.getBoolean("holy.off")?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;
    private static final int[] SHOTS={-15,-10,-8,-6,-4,-2,0,1,2,3,4,5,6,7,8,9,10,12,14,16,19,24,46,70,88,95,101,104,108,112,119,128,138,146,154,160,173,185,193,205,214,
            220,224,227,229,231,232,233,235,238,241,244,247,248,250,252,256,261,267,273,283,294,302,309,314,317,327,344};
    private static final Vec3 BASE=new Vec3(.5,106,.5);
    static boolean checked,enabled,started,done,charging,stopped,interrupted;
    static volatile boolean ready;
    // Allow initial terrain meshing and resource uploads to settle before lossless recording.
    private static final int PRE_ROLL=FILM && !LIVE ? 280 : 63;
    static int tick=-PRE_ROLL,shot,gl,charge,chant,beam,air,solid,frames;
    static long start=Long.MIN_VALUE,release=-1;
    private static double stamp=-100;
    static final AtomicInteger channels=new AtomicInteger();
    static Method setPosition;
    static void prepare(Minecraft mc){
        String chant=soundAsset(mc,"chant");
        String expected=System.getProperty("holy.expectedChant");
        if(expected!=null && !expected.equalsIgnoreCase(chant))throw new AssertionError("Mismatched chant");
        soundAsset(mc,"solid_impact");
        for(String name:new String[]{"resonance","beam","impact","charge"}) {
            var id=net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("starcrowndoll","sounds/excalibur/"+name+".ogg");
            if(mc.getResourceManager().getResource(id).isPresent())throw new AssertionError("Retired sound present: "+name);
        }
        var server=mc.getSingleplayerServer();
        if(!server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .toAbsolutePath().normalize().getFileName().toString().equals("HolyBladeQA"))
            throw new IllegalStateException("Expected isolated HolyBladeQA save");
        started=true;mc.setScreen(null);mc.options.bobView().set(true);
        mc.options.setCameraType(WIDE?CameraType.THIRD_PERSON_BACK:CameraType.FIRST_PERSON);
        var id=mc.player.getUUID();
        server.execute(()->{
            var p=server.getPlayerList().getPlayer(id);
            var w=p.serverLevel();
            w.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,server);
            w.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,server);
            w.setDayTime(Long.getLong("ea.qa.time",6000L));w.setWeatherParameters(60000,0,false,false);
            for(int x=-15;x<=15;x++)for(int z=-15;z<=15;z++){
                double r=Math.hypot(x,z);
                if(r>15)continue;
                var b=r<3.42?Blocks.SMOOTH_STONE:r<4.2?Blocks.DEEPSLATE_TILES:r<7?Blocks.STONE_BRICKS:
                        r<7.85?Blocks.CUT_SANDSTONE:r<13?Blocks.DEEPSLATE_BRICKS:Blocks.POLISHED_BLACKSTONE_BRICKS;
                w.setBlockAndUpdate(new BlockPos(x,105,z),b.defaultBlockState());
            }
            if(!AIR)for(int z=22;z<=85;z++)for(int x=-33;x<=33;x++){
                double d=Math.hypot(x,z-54);
                if(d>32.5)continue;
                for(int y=101;y<=104;y++)w.setBlock(new BlockPos(x,y,z),
                        (y==104?Blocks.GRASS_BLOCK:Blocks.STONE).defaultBlockState(),18);
            }
            if(WALL || CEILING)for(int x=-10;x<=10;x++)for(int i=-9;i<=9;i++){
                var pos=CEILING?new BlockPos(x,134,27+i):new BlockPos(x,109+i,38);
                w.setBlock(pos,Blocks.STONE_BRICKS.defaultBlockState(),18);
            }
            p.setGameMode(GameType.CREATIVE);
            p.teleportTo(w,BASE.x,BASE.y,BASE.z,0,PITCH);
            p.getInventory().clearContent();p.getInventory().selected=0;
            var stack=new ItemStack(StarcrownDoll.EXCALIBUR.get());
            // Start with a naturally concealed sword and invoke with the vanilla sneak state.
            p.setItemInHand(HAND,stack);p.inventoryMenu.broadcastChanges();ready=true;
        });
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END||done)return;
        var mc=Minecraft.getInstance();
        if(!checked){checked=true;enabled=Files.isRegularFile(mc.gameDirectory.toPath().resolve("enable-holy-qa"));}
        if(!enabled||mc.getOverlay()!=null)return;
        if(!LIVE)GLFW.glfwHideWindow(mc.getWindow().getWindow());
        if(mc.screen instanceof ConfirmScreen && !started){
            mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                    .filter(b->java.util.Set.of("Proceed","继续","仍然继续").contains(b.getMessage().getString())).findFirst().ifPresent(Button::onPress);
            return;
        }
        if(mc.level==null||mc.player==null||mc.gameMode==null||mc.getSingleplayerServer()==null)return;
        if(!started){prepare(mc);return;}
        if(!ready||mc.screen!=null)return;
        if(LIVE && tick==-PRE_ROLL){
            long win=mc.getWindow().getWindow();
            GLFW.glfwSetWindowTitle(win,"以神戴冠 · 誓约胜利之剑");
            GLFW.glfwShowWindow(win);GLFW.glfwFocusWindow(win);mc.mouseHandler.releaseMouse();
            System.out.println("HOLY foreground="+GLFW.glfwGetWindowAttrib(win,GLFW.GLFW_VISIBLE));
        }
        mc.options.hideGui=(FILM || Boolean.getBoolean("holy.clean")) && !HUD && !FIRST;
        mc.player.setXRot(PITCH);mc.player.setYRot(0);mc.player.setYHeadRot(0);
        ++tick;
        if(tick==-5)mc.options.keyShift.setDown(true);
        if(tick==3)mc.options.keyShift.setDown(false);
        if(tick==0){
            if(!mc.player.getItemInHand(HAND).is(StarcrownDoll.EXCALIBUR.get()))throw new AssertionError("Wrong item");
            System.out.println("HOLY sneak="+mc.player.isShiftKeyDown()+" hidden="+dev.starcrown.ExcaliburItem.isConcealed(mc.player.getItemInHand(HAND)));
            mc.options.keyUse.setDown(true);mc.gameMode.useItem(mc.player,HAND);
        }
        int a=ExcaliburChant.elapsed(mc.player);
        if(a>=0&&!charging){charging=true;start=mc.level.getGameTime()-a;System.out.println("HOLY charging="+start);}
        observeRelease(mc);
        if(a>=5 && !stopped){mc.options.keyUse.setDown(false);mc.gameMode.releaseUsingItem(mc.player);stopped=true;}
        if(CANCEL && a>=111 && !interrupted){
            interrupted=true;
            System.out.println("HOLY interrupt="+HAND+" t="+a);
            if(Boolean.getBoolean("holy.recast")){
                var event=new net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered(1,mc.options.keyUse,HAND);
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(event);
                if(!event.isCanceled())throw new AssertionError("second use must cancel directly");
                System.out.println("HOLY recast=cancel");
            } else if(HAND==InteractionHand.MAIN_HAND)mc.player.getInventory().selected=1;
            else {
                var server=mc.getSingleplayerServer();
                var id=mc.player.getUUID();
                server.execute(()->{
                    var caster=server.getPlayerList().getPlayer(id);
                    if(caster==null)return;
                    caster.setItemInHand(HAND,ItemStack.EMPTY);
                    caster.inventoryMenu.broadcastChanges();
                });
            }
        }
        // A lagging integrated server can advance fewer world ticks than the local client.
        // Let the actual beam play to the end, even if the local charge has timed out.
        if(tick>2400 || (!charging && tick>460)
                || (charging && CANCEL && mc.level.getGameTime()-start>310)
                || (!CANCEL && release>=0 && clock()-release>120)){
            done=true;
            mc.options.keyUse.setDown(false);
            if(FILM)EaReleaseFilm.close();
            boolean silent=chantSource!=null && !mc.getSoundManager().isActive(chantSource)
                    && (impactSource==null || !mc.getSoundManager().isActive(impactSource));
            double error=end!=null && origin!=null ? end.distanceTo(origin) : -1;
            boolean synced=CANCEL ? interrupted && release<0 && soundTick<0 : release>=0 && soundTick-release==16
                    && error>=0 && error<.001 && AIR==(end.y>BASE.y+5 && !CEILING);
            if(KEEP){
                boolean protectedHit=!dev.starcrown.ExcaliburTerrain.CARVE.get() && contact!=null
                        && mc.level.getBlockState(contact).is(WALL || CEILING ? Blocks.STONE_BRICKS : Blocks.GRASS_BLOCK);
                System.out.println("HOLY terrainDisabled="+!dev.starcrown.ExcaliburTerrain.CARVE.get()+
                        " keptContact="+protectedHit+" position="+contact);
                synced &= protectedHit;
            }
            boolean ok=charging && gl==0 && chant==1 && charge==0 && beam==0 && air==0 && bed==0
                    && solid==(CANCEL?0:1) && synced && a<0 && !ExcaliburReleaseCamera.rearView() && silent
                    && channels.get()==(CANCEL?1:2);
            System.out.println("HOLY complete="+ok+" charge="+charge+" chant="+chant+" beam="+beam+" solid="+solid+
                    " air="+air+" voices="+channels+" GL="+gl+" frames="+frames+" restored="+!ExcaliburReleaseCamera.rearView()+
                    " silent="+silent+" resonance="+bed+" delta="+(soundTick-release)+" offset="+error+" synced="+synced);
            mc.stop();
        }
    }
    static float time(Minecraft mc){
        if(!charging)return Math.min(-.01f,tick-10+mc.getFrameTime());
        if(release>=0)return 232+clock()-release+mc.getFrameTime();
        return Math.min(231.99f,mc.level.getGameTime()-start+mc.getFrameTime());
    }
    @SubscribeEvent public static void sound(net.minecraftforge.client.event.sound.PlaySoundEvent e){
        if(!enabled||!ready||done||e.getSound()==null)return;
        var mc=Minecraft.getInstance();var key=e.getSound().getLocation().getPath();
        if(!key.startsWith("excalibur_"))return;
        switch(key){
            case "excalibur_charge"->charge++;
            case "excalibur_chant"->{chant++;chantSource=e.getSound();}
            case "excalibur_resonance"->bed++;
            case "excalibur_beam"->beam++;
            case "excalibur_impact"->air++;
            case "excalibur_solid_impact"->{
                solid++;
                impactSource=e.getSound();
                origin=new Vec3(impactSource.getX(),impactSource.getY(),impactSource.getZ());
                soundTick=clock();
                System.out.println("HOLY origin="+origin+" at="+soundTick);
            }
        }
        System.out.println("HOLY sound="+key+" t="+time(mc)+" clock="+(mc.level.getGameTime()+mc.getFrameTime()));
    }
    @SubscribeEvent public static void source(net.minecraftforge.client.event.sound.SoundEvent.SoundSourceEvent e){
        if(!enabled||done || !e.getSound().getLocation().getPath().startsWith("excalibur_"))return;
        channels.incrementAndGet();
        System.out.println("HOLY voice="+e.getSound().getLocation().getPath()+" file="+e.getSound().getSound().getLocation()+
                " gain="+e.getSound().getVolume()+" pitch="+e.getSound().getPitch());
    }
    private static double ease(double x){x=Math.max(0,Math.min(1,x));return x*x*(3-2*x);}
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void camera(ViewportEvent.ComputeCameraAngles e){
        var mc=Minecraft.getInstance();if(!WIDE||!ready||done||mc.player==null)return;
        float t=time(mc);
        Vec3 eye,aim;
        if(t<232){
            double back=ease((t-70)/51),returning=ease((t-134)/47);
            double scale=6.1+back*11.3-returning*11+ease((t-196)/34)*6;
            double close=1-ease((t-22)/37);
            scale-=close*2.65;
            double angle=-.9-t*.0061;
            eye=BASE.add(Math.sin(angle)*scale,2.37+.55*Math.sin(.03*t)+back*2.65+1.45*(1-returning)-close*1.72,Math.cos(angle)*scale);
            aim=BASE.add(0,1.01+back*6.2-returning*5.48+close*.29,close*.46);
        }else if(t<248){
            double travel=ease((t-232)/16);
            eye=BASE.add(-24-8*travel,6.3,4+travel*16);aim=BASE.add(0,2.4,10+travel*22);
        }else{
            double pan=ease((t-248)/70);
            eye=BASE.add(-34-11*pan,13+14*pan,12+24*pan);aim=BASE.add(0,12+3*Math.sin(Math.PI*pan),53);
        }
        Vec3 d=aim.subtract(eye);
        try{
            if(setPosition==null){setPosition=Arrays.stream(Camera.class.getDeclaredMethods()).filter(m->m.getReturnType()==void.class
                    && Arrays.equals(m.getParameterTypes(),new Class<?>[]{Vec3.class})).findFirst().orElseThrow();setPosition.setAccessible(true);}
            setPosition.invoke(e.getCamera(),eye);
        }catch(ReflectiveOperationException ex){throw new IllegalStateException(ex);}
        e.setYaw((float)Math.toDegrees(Math.atan2(-d.x,d.z)));
        e.setPitch((float)Math.toDegrees(Math.atan2(-d.y,d.horizontalDistance())));
    }
    @SubscribeEvent public static void capture(TickEvent.RenderTickEvent e){
        if(!ready||done||e.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();if(mc.level==null||mc.screen!=null||mc.getOverlay()!=null)return;
        observeRelease(mc);
        float t=time(mc);
        if(GL11.glGetError()!=0)gl++;
        if(FILM && t>=-23 && (!Boolean.getBoolean("holy.short") || t<64) && t-stamp>=.46 && EaReleaseFilm.capture(mc,clock()+mc.getFrameTime(),t,start)){
            frames++;stamp=t;
        }
        if(FILM)return;
        while(shot+1<SHOTS.length&&t>=SHOTS[shot+1])shot++;
        if(shot>=SHOTS.length||t<SHOTS[shot])return;
        String name=String.format(Locale.ROOT,"rite-%04d.png",SHOTS[shot++]);
        System.out.println("HOLY capture="+name+" t="+t+" view="+mc.options.getCameraType()+" GL="+gl);
        Screenshot.grab(mc.gameDirectory,name,mc.getMainRenderTarget(),x->{});
    }
}

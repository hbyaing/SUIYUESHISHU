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
    private static final boolean SURGE=Boolean.getBoolean("holy.surge");
    private static final boolean SUSTAIN=Boolean.getBoolean("holy.sustain");
    private static final boolean BADGES=Boolean.getBoolean("holy.badges");
    private static final boolean COMPARE=Boolean.getBoolean("holy.compare");
    private static final boolean STRIDE=Boolean.getBoolean("holy.stride");
    private static final boolean LONG=Boolean.getBoolean("holy.longclip") || STRIDE;
    private static final boolean DUEL=Boolean.getBoolean("holy.duel") || STRIDE;
    private static final boolean POSES=BADGES || Boolean.getBoolean("holy.poses") || DUEL;
    private static final boolean TRACK=Boolean.getBoolean("holy.raise") || POSES;
    private static final boolean STROKE=Boolean.getBoolean("holy.stroke");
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
    private static final boolean SWAP_AFTER = Boolean.getBoolean("holy.swapAfter");
    private static int swapStep;
    private static boolean recovering(Minecraft mc) {
        try {
            var type=Class.forName("dev.starcrown.ExcaliburChant$Client");
            var m=type.getDeclaredMethod("swordStroke",net.minecraft.world.entity.player.Player.class,float.class);
            m.setAccessible(true);
            return m.invoke(null,mc.player,mc.getFrameTime())!=null;
        } catch(ReflectiveOperationException ex){ throw new IllegalStateException(ex); }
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
    private static final boolean VISTA=POSES && Boolean.getBoolean("holy.vista");
    private static final Vec3 BASE=new Vec3(.5,VISTA?77:106,.5);
    static boolean checked,enabled,started,done,charging,stopped,interrupted;
    static volatile boolean ready;
    // Allow initial terrain meshing and resource uploads to settle before lossless recording.
    private static final int PRE_ROLL=FILM && !LIVE && !STROKE ? 280 : 63;
    static int tick=POSES?-65:-PRE_ROLL,shot,gl,charge,chant,beam,air,solid,frames;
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
                int floor=(int)BASE.y-1;
                if(VISTA) {
                    for(int y=floor+1;y<=floor+15;y++) {
                        var above=new BlockPos(x,y,z);
                        if(!w.isEmptyBlock(above))w.setBlock(above,Blocks.AIR.defaultBlockState(),18);
                    }
                    if(r>8) b=r<9?Blocks.ANDESITE:Blocks.GRASS_BLOCK;
                    if(r>9 && (x*17+z*3)%9==0)w.setBlock(new BlockPos(x,floor+1,z),Blocks.FERN.defaultBlockState(),18);
                }
                w.setBlockAndUpdate(new BlockPos(x,floor,z),b.defaultBlockState());
            }
            if(VISTA) {
                for(int z:new int[]{-4,5,11})for(int x:new int[]{-6,6}) {
                    var pos=new BlockPos(x,(int)BASE.y,z);
                    w.setBlockAndUpdate(pos,Blocks.MOSSY_STONE_BRICKS.defaultBlockState());
                    w.setBlockAndUpdate(pos.above(),Blocks.STONE_BRICK_WALL.defaultBlockState());
                    w.setBlockAndUpdate(pos.above(2),Blocks.LANTERN.defaultBlockState());
                }
            }
            if(!VISTA)for(int z=0;z<=66;z++)for(int x=-3;x<=3;x++) {
                w.setBlock(new BlockPos(x,(int)BASE.y-1,z),Blocks.GRASS_BLOCK.defaultBlockState(),18);
            }
            if(!AIR && !VISTA)for(int z=22;z<=85;z++)for(int x=-33;x<=33;x++){
                double d=Math.hypot(x,z-54);
                if(d>32.5)continue;
                for(int y=101;y<=104;y++)w.setBlock(new BlockPos(x,y,z),
                        (y==104?Blocks.GRASS_BLOCK:Blocks.STONE).defaultBlockState(),18);
            }
            if(WALL || CEILING)for(int x=-10;x<=10;x++)for(int i=-9;i<=9;i++){
                var pos=CEILING?new BlockPos(x,134,27+i):new BlockPos(x,109+i,38);
                w.setBlock(pos,Blocks.STONE_BRICKS.defaultBlockState(),18);
            }
            if(SURGE) {
                w.getGameRules().getRule(GameRules.RULE_ANNOUNCE_ADVANCEMENTS).set(false,server);
                // A continuous 30-block approach. Leave the beam's usual distant grass target alone.
                for(int x=-21;x<=21;x++)for(int z=-2;z<=32;z++){
                    var tile=Math.abs(x)%7==0 || z%7==0?Blocks.POLISHED_ANDESITE:Blocks.STONE_BRICKS;
                    w.setBlock(new BlockPos(x,105,z),tile.defaultBlockState(),18);
                    if(Math.abs(x)==19 && z%5==0){
                        w.setBlock(new BlockPos(x,106,z),Blocks.MOSSY_STONE_BRICKS.defaultBlockState(),18);
                        w.setBlock(new BlockPos(x,107,z),Blocks.LANTERN.defaultBlockState(),18);
                    }
                }
            }
            p.setGameMode(GameType.CREATIVE);
            p.teleportTo(w,BASE.x,BASE.y,BASE.z,0,PITCH);
            p.getInventory().clearContent();p.getInventory().selected=0;
            var stack=new ItemStack(StarcrownDoll.EXCALIBUR.get());
            // Start with a naturally concealed sword and invoke with the vanilla sneak state.
            if(POSES && !Boolean.getBoolean("holy.hidden"))stack.getOrCreateTag().putLong("ExcaliburLightUntil",Long.MAX_VALUE);
            if(Boolean.getBoolean("holy.shield"))p.setItemInHand(HAND==InteractionHand.MAIN_HAND?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND,
                    new ItemStack(net.minecraft.world.item.Items.SHIELD));
            if(STRIDE && HAND==InteractionHand.OFF_HAND)
                p.getInventory().setItem(1,new ItemStack(net.minecraft.world.item.Items.SHIELD));
            if(STRIDE && HAND==InteractionHand.MAIN_HAND)p.getInventory().setItem(1,stack);
            else p.setItemInHand(HAND,stack);
            if(COMPARE) p.getInventory().setItem(1,new ItemStack(net.minecraft.world.item.Items.IRON_SWORD));
            p.inventoryMenu.broadcastChanges();ready=true;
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
        if(BADGES){badges(mc);return;}
        if(POSES){poseTick(mc);return;}
        if(Boolean.getBoolean("holy.testF5") && (tick==141 || tick==219))mc.options.setCameraType(
                tick==141?CameraType.THIRD_PERSON_BACK:CameraType.FIRST_PERSON);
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
        if(SURGE && release>=0)surge(mc,(int)(clock()-release));
        if(SWAP_AFTER && release>=0) {
            long elapsed=clock()-release;
            if(elapsed>=3 && swapStep==0 && recovering(mc)){
                mc.player.getInventory().selected=1;
                swapStep=1;
            }else if(elapsed>=6 && swapStep==1 && !recovering(mc)){
                mc.player.getInventory().selected=0;
                swapStep=2;
            }else if(elapsed>=9 && swapStep==2 && !recovering(mc)){
                System.out.println("HOLY switchedAwayAndBack=true");
                swapStep=3;
            }
        }
        if(a>=5 && !stopped && !Boolean.getBoolean("holy.hold")){mc.options.keyUse.setDown(false);mc.gameMode.releaseUsingItem(mc.player);stopped=true;}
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
                || (!CANCEL && release>=0 && clock()-release>(SURGE?209:120))){
            done=true;
            mc.options.keyUse.setDown(false);
            if(FILM)EaReleaseFilm.close();
            boolean silent=chantSource!=null && !mc.getSoundManager().isActive(chantSource)
                    && (impactSource==null || !mc.getSoundManager().isActive(impactSource));
            double error=end!=null && origin!=null ? end.distanceTo(origin) : -1;
            boolean synced=CANCEL ? interrupted && release<0 && soundTick<0 : release>=0 && soundTick-release==16
                    && error>=0 && error<.001 && contact!=null && end.y<=BASE.y+1.01;
            if(KEEP){
                boolean protectedHit=!dev.starcrown.ExcaliburTerrain.CARVE.get() && contact!=null
                        && !mc.level.getBlockState(contact).isAir();
                System.out.println("HOLY terrainDisabled="+!dev.starcrown.ExcaliburTerrain.CARVE.get()+
                        " keptContact="+protectedHit+" position="+contact);
                synced &= protectedHit;
            }
            boolean ok=(!SWAP_AFTER || swapStep==3) && charging && gl==0 && chant==1 && charge==0 && beam==0 && air==0 && bed==0
                    && solid==(CANCEL?0:1) && synced && a<0 && !ExcaliburReleaseCamera.rearView() && silent
                    && (SURGE ? channels.get()>=2 && (SUSTAIN ? reverted : blinkAt>0 && waveAt>blinkAt && hits>=4)
                    : channels.get()==(CANCEL?1:2));
            System.out.println("HOLY complete="+ok+" charge="+charge+" chant="+chant+" beam="+beam+" solid="+solid+
                    " air="+air+" voices="+channels+" GL="+gl+" frames="+frames+" restored="+!ExcaliburReleaseCamera.rearView()+
                    " silent="+silent+" resonance="+bed+" delta="+(soundTick-release)+" offset="+error+" synced="+synced);
            mc.stop();
        }
    }
    private static int blinkAt=-1,waveAt=-1;
    private static boolean reverted;
    private static volatile int hits;
    private static final java.util.List<net.minecraft.world.entity.LivingEntity> DUMMIES=new java.util.ArrayList<>();
    private static void surge(Minecraft mc,int t) {
        var p=mc.player;
        if(SUSTAIN) {
            if(t>183 && dev.starcrown.ExcaliburItem.isConcealed(p.getItemInHand(HAND)))reverted=true;
            if(t==191)System.out.println("HOLY surge expired="+reverted);
            return;
        }
        var server=mc.getSingleplayerServer();
        var id=p.getUUID();
        if(t==52)server.execute(()->{
            var owner=server.getPlayerList().getPlayer(id);
            var w=owner.serverLevel();
            int[][] spots={{0,11},{-5,16},{5,16},{-8,20},{8,20},{0,24},{-3,22},{3,22}};
            for(int[] a:spots) {
                var mob=net.minecraft.world.entity.EntityType.VINDICATOR.create(w);
                mob.setNoAi(true);mob.setPersistenceRequired();
                mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(40);
                mob.setHealth(40);mob.moveTo(a[0]+.5,106,a[1]+.5,180,0);
                mob.setYBodyRot(180);mob.setYHeadRot(180);
                w.addFreshEntity(mob);
                DUMMIES.add(mob);
            }
        });
        if(Boolean.getBoolean("holy.surgeF5") && (t==65 || t==156))
            mc.options.setCameraType(t==65?CameraType.THIRD_PERSON_BACK:CameraType.FIRST_PERSON);
        if(t==82) {mc.options.keyUp.setDown(true);mc.options.keySprint.setDown(true);}
        if(t==90) {
            System.out.println("HOLY surge use="+p.isSprinting()+" pos="+p.position());
            net.minecraft.client.KeyMapping.click(mc.options.keyUse.getKey());
        }
        if(t==91) {mc.options.keyUp.setDown(false);mc.options.keySprint.setDown(false);}
        if(t==117)net.minecraft.client.KeyMapping.click(mc.options.keyAttack.getKey());
        if(t==160)server.execute(()->{
            int hurt=0;
            for(var mob:DUMMIES)if(mob.isDeadOrDying() || mob.getHealth()<mob.getMaxHealth())hurt++;
            hits=hurt;
            System.out.println("HOLY surge hit="+hits+" targets="+DUMMIES.size()+" pos="+server.getPlayerList().getPlayer(id).position());
        });
        if(t>=90 && t<160)try {
            for(var fx:(Iterable<?>)call(dev.starcrown.ExcaliburVisuals.class,"activeEffects")) {
                var cue=call(fx,"cue");
                String k=call(cue,"kind").toString();
                if(k.equals("BLINK") && blinkAt<0) {blinkAt=t;System.out.println("HOLY blink="+t+" pos="+p.position());}
                if(k.equals("SUNWAVE") && waveAt<0){waveAt=t;System.out.println("HOLY wave="+t+" pos="+p.position());}
            }
        }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
    }

    private static void badges(Minecraft mc) {
        if(tick==0) {
            var server=mc.getSingleplayerServer();var id=mc.player.getUUID();
            server.execute(()->{
                try {
                    var method=dev.starcrown.ExcaliburCombat.class.getDeclaredMethod("sanctuaryEnd",net.minecraft.server.level.ServerPlayer.class);
                    method.setAccessible(true);method.invoke(null,server.getPlayerList().getPlayer(id));
                }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
            });
        }
        if(tick==12){mc.options.keyUp.setDown(true);mc.options.keySprint.setDown(true);}
        if(tick==19)net.minecraft.client.KeyMapping.click(mc.options.keyUse.getKey());
        if(tick==20){mc.options.keyUp.setDown(false);mc.options.keySprint.setDown(false);}
        if(tick==64)net.minecraft.client.KeyMapping.click(mc.options.keyAttack.getKey());
        if(tick==105)mc.options.keyUse.setDown(true);
        if(tick==119)mc.options.keyUse.setDown(false);
        if(tick==195) {
            if(FILM)EaReleaseFilm.close();
            done=true;
            System.out.println("HOLY complete="+(gl==0)+" GL="+gl+" badges=true frames="+frames);
            mc.stop();
        }
    }

    private static long lastSlash=Long.MIN_VALUE;
    private static void observeSlash(Minecraft mc) {
        try {
            for(var fx:(Iterable<?>)call(dev.starcrown.ExcaliburVisuals.class,"activeEffects")) {
                var cue=call(fx,"cue");
                var kind=call(cue,"kind").toString();
                if(!kind.endsWith("_CUT"))continue;
                var t=(long)call(fx,"born");
                if(t>lastSlash) {
                    lastSlash=t;
                    System.out.println("DUEL effect="+kind+" t="+(tick+t-clock())+" clock="+t+" arrival="+tick);
                }
            }
        } catch(ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    static int began=-1,settled=-1,exited=-1;
    static int pairedSamples, shieldSamples;

    @SubscribeEvent(priority=EventPriority.LOWEST,receiveCanceled=true)
    public static void supportHand(net.minecraftforge.client.event.RenderHandEvent event) {
        if(!ready || done || !STRIDE || HAND!=InteractionHand.OFF_HAND
                || event.getHand()!=InteractionHand.MAIN_HAND || tick<4 || tick>=64)return;
        if(tick<22 || tick>=59) {
            if(!event.isCanceled())throw new AssertionError("Extra bare arm with off-hand sword");
            pairedSamples++;
        } else if(tick>=36 && tick<48) {
            if(event.isCanceled() || !event.getItemStack().is(net.minecraft.world.item.Items.SHIELD))
                throw new AssertionError("Main-hand shield missing");
            shieldSamples++;
        }
    }
    private static void poseTick(Minecraft mc) {
        var p=mc.player;
        if(tick<0)return;
        if(tick==0)System.out.println("HOLY model="+p.getModelName()+" side="+p.getMainArm());
        if(LONG) {
            if(STRIDE) {
                // Draw, travel at two speeds, let both swings recover, then chain.
                if(tick==1 && HAND==InteractionHand.MAIN_HAND)p.getInventory().selected=1;
                if(HAND==InteractionHand.OFF_HAND && (tick==25 || tick==50))
                    p.getInventory().selected=tick==25?1:0;
                if(tick==64 || tick==110)mc.options.keyUp.setDown(tick==64);
                if(tick==84 || tick==110)mc.options.keySprint.setDown(tick==84);
                // Optional direct contact before the three empty swings. Spawn only in this QA world.
                if(tick==114 && Boolean.getBoolean("holy.contact")) {
                    var server=mc.getSingleplayerServer();
                    var id=p.getUUID();
                    server.execute(()->{
                        var owner=server.getPlayerList().getPlayer(id);
                        if(owner==null)return;
                        var level=owner.serverLevel();
                        var dummy=net.minecraft.world.entity.EntityType.VINDICATOR.create(level);
                        if(dummy==null)throw new AssertionError("No contact target");
                        dummy.setNoAi(true);
                        dummy.setHealth(1);
                        dummy.moveTo(owner.getX(),owner.getY(),owner.getZ()+2.6,180,0);
                        level.addFreshEntity(dummy);
                    });
                }
            }
            boolean pressed=STRIDE ? tick==127 || tick==167 || tick==207 || tick==220 :
                    tick==12 || tick==55 || tick==99 || tick==112 || tick==125 || tick==138 || tick==176 || tick==183 || tick==190;
            if(pressed) {
                if(Boolean.getBoolean("holy.click"))net.minecraft.client.KeyMapping.click(mc.options.keyAttack.getKey());
                else p.swing(HAND);
            }
            if(pressed)System.out.println("HOLY input="+tick+" hand="+HAND+" target="+
                    (mc.hitResult==null?"none":mc.hitResult.getType()));
            if(Boolean.getBoolean("holy.click"))observeSlash(mc);
            if(p.swinging)System.out.println("ACTION "+tick+" "+p.swingTime+" "+p.swingingArm);
            if(tick==(STRIDE?256:226)){
                if(STRIDE && HAND==InteractionHand.OFF_HAND) {
                    System.out.println("HOLY mainArmHidden="+pairedSamples+" mainShieldVisible="+shieldSamples);
                    if(pairedSamples==0 || shieldSamples==0)throw new AssertionError("No arm samples");
                }
                if(FILM)EaReleaseFilm.close();
                done=true;
                System.out.println("HOLY complete="+(gl==0)+" GL="+gl+" duel=true frames="+frames);
                mc.stop();
            }
            return;
        }
        if(DUEL) {
            // Only request vanilla swings. The production client drives the displayed motion.
            if(tick==13 || tick==47 || tick==54 || tick==88 || tick==94 || tick==100 ||
                    tick==125 || tick==129 || tick==133 || tick==137) {
                if(Boolean.getBoolean("holy.click"))
                    net.minecraft.client.KeyMapping.click(mc.options.keyAttack.getKey());
                else p.swing(HAND);
                System.out.println("HOLY input="+tick+" hand="+HAND);
            }
            if(Boolean.getBoolean("holy.click"))observeSlash(mc);
            if(p.swinging)System.out.println("ACTION "+tick+" "+p.swingTime+" "+p.swingingArm);
            if(tick==81 || tick==104)mc.options.keyUp.setDown(tick==81);
            if(tick==155) {
                if(FILM)EaReleaseFilm.close();
                done=true;
                System.out.println("HOLY complete="+(gl==0)+" GL="+gl+" duel=true frames="+frames);
                mc.stop();
            }
            return;
        }
        if(COMPARE && tick==0)p.getInventory().selected=1;
        if(COMPARE && tick==11)p.getInventory().selected=0;
        if((!COMPARE && tick==12) || tick==28 || tick==248 || tick==260 || tick==264)p.swing(HAND);
        if(COMPARE && (tick==38 || tick==50))mc.options.keyUp.setDown(tick==38);
        if(tick==240 && Boolean.getBoolean("holy.carry"))mc.options.keyUp.setDown(true);
        if(tick==258)mc.options.keyUp.setDown(false);
        if(tick==270)p.getInventory().selected=1;
        if(tick==275)p.getInventory().selected=0;
        if(tick==246 && Boolean.getBoolean("holy.restart"))mc.options.keyJump.setDown(true);
        if(tick==247)mc.options.keyJump.setDown(false);
        float rest=0;
        try{
            var type=Class.forName("dev.starcrown.ExcaliburMotion");
            var method=type.getDeclaredMethod("rest",net.minecraft.world.entity.player.Player.class,InteractionHand.class,float.class);
            method.setAccessible(true);
            rest=(float)method.invoke(null,p,HAND,1F);
        }catch(ReflectiveOperationException ex){throw new IllegalStateException(ex);}
        if(rest>.001F && began<0)began=tick;
        if(rest>=.999F && settled<0)settled=tick;
        if(settled>=0 && rest==0 && exited<0)exited=tick;
        if(tick<287)return;
        if(FILM)EaReleaseFilm.close();
        boolean ok=gl==0 && (COMPARE?began>=209 && began<228:began>=190 && began<=199) && settled>=began+21 && settled<=began+24 && exited>=240 && exited<=255;
        done=true;
        System.out.println("HOLY complete="+ok+" GL="+gl+" idle="+began+" settled="+settled+" exit="+exited+" frames="+frames);
        mc.stop();
    }

    static float time(Minecraft mc){
        if(POSES)return tick+mc.getFrameTime();
        if(!charging)return Math.min(-.01f,tick-10+mc.getFrameTime());
        if(release>=0)return 232+clock()-release+mc.getFrameTime();
        return Math.min(231.99f,mc.level.getGameTime()-start+mc.getFrameTime());
    }
    @SubscribeEvent public static void sound(net.minecraftforge.client.event.sound.PlaySoundEvent e){
        if(!enabled||!ready||done||e.getSound()==null)return;
        var mc=Minecraft.getInstance();var key=e.getSound().getLocation().getPath();
        if(DUEL && e.getSound().getLocation().getNamespace().equals("starcrowndoll"))
            System.out.println("DUEL sound="+key+" clock="+time(mc));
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
        // The sound is resolved after PlaySoundEvent. Read gain and pitch in SoundSourceEvent.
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
        if(SURGE && t>=232) {
            double approach=ease((t-295)/30);
            eye=BASE.add(-6.5-approach*2.7,2.55+approach*6.8,1.9+approach*.06);
            aim=BASE.add(0,1.0,1.6+approach*14.3);
        }else if(POSES || Boolean.getBoolean("holy.front") || Boolean.getBoolean("holy.offset")) {
            double a=Boolean.getBoolean("holy.front")?0:Boolean.getBoolean("holy.offset")?-.77:
                    Boolean.getBoolean("holy.rearview")?-2.24:
                    (Boolean.getBoolean("holy.strokeSide") || Boolean.getBoolean("holy.sideview"))?-1.57:-.62;
            double r=Boolean.getBoolean("holy.close")?1.96:2.98;
            var base=COMPARE ? mc.player.getPosition(mc.getFrameTime()) : BASE;
            eye=base.add(r*Math.sin(a),1.19,r*Math.cos(a));
            aim=base.add(0,POSES?.9:1.16,COMPARE?.45:.15);
        }else if(Boolean.getBoolean("holy.strokeSide")){
            eye=BASE.add(-3.25,1.46,-.64);
            aim=BASE.add(0,1.38,.15);
        }else if(t<232){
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
    // Follow the displayed model, including the actual wrist transform and vanilla hand slot refresh.
    @SubscribeEvent public static void stroke(net.minecraftforge.client.event.RenderPlayerEvent.Post event){
        if(!ready || !(STROKE || TRACK) || !(charging || POSES) || done)return;
        var mc=Minecraft.getInstance();
        var player=mc.player;
        if(player==null || event.getEntity()!=player || !TRACK && (time(mc)<206 || time(mc)>260))return;
        var arm=HAND==InteractionHand.MAIN_HAND?player.getMainArm():player.getMainArm().getOpposite();
        boolean left=arm==net.minecraft.world.entity.HumanoidArm.LEFT;
        var pose=new com.mojang.blaze3d.vertex.PoseStack();
        dev.starcrown.ExcaliburGrip.applyWrist(player,arm,pose);
        event.getRenderer().getModel().translateToHand(arm,pose);
        pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-90));
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180));
        pose.translate((left?-1:1)/16F,.125F,-.625F);
        if((POSES || TRACK) && player.getItemInHand(HAND).getItem() instanceof dev.starcrown.ExcaliburItem) {
            var model=event.getRenderer().getModel();
            var palm=new com.mojang.blaze3d.vertex.PoseStack();
            (left?model.leftArm:model.rightArm).translateAndRotate(palm);
            float sign=left?1:-1;
            var centre=palm.last().pose().transformPosition(sign*("slim".equals(player.getModelName())?.5F:1F)/16F,.5F,0,new org.joml.Vector3f());
            var ctx=left?net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_LEFT_HAND:net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
            var stack=player.getItemInHand(HAND);
            pose.pushPose();
            mc.getItemRenderer().getModel(stack,player.level(),player,player.getId()).applyTransform(ctx,pose,left);
            var grip=pose.last().pose().transformPosition(0,0,0,new org.joml.Vector3f());
            var axis=pose.last().pose().transformDirection(0,1,0,new org.joml.Vector3f()).normalize();
            System.out.printf(Locale.ROOT,"PALM %.4f %.7f %.5f %.5f %.5f%n",time(mc),grip.distance(centre)*16F,axis.x,axis.y,axis.z);
            var other=new com.mojang.blaze3d.vertex.PoseStack();
            (left?model.rightArm:model.leftArm).translateAndRotate(other);
            var support=other.last().pose().transformPosition(-sign*("slim".equals(player.getModelName())?.5F:1F)/16F,.5F,0,new org.joml.Vector3f());
            var delta=support.sub(grip).mul(16F);
            float along=delta.dot(axis);
            System.out.printf(Locale.ROOT,"SUPPORT %.4f %.6f %.6f %.6f%n",time(mc),along,delta.fma(-along,axis).length(),grip.y*16F);
            pose.popPose();
        }
        trace(mc,pose,left,false,0);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void strokeHand(net.minecraftforge.client.event.RenderHandEvent event){
        if(!ready || !(STROKE || TRACK) || !(charging || POSES) || done || event.getHand()!=HAND)return;
        var mc=Minecraft.getInstance();
        var player=mc.player;
        if(player==null || !TRACK && (time(mc)<206 || time(mc)>260))return;
        var arm=HAND==InteractionHand.MAIN_HAND?player.getMainArm():player.getMainArm().getOpposite();
        var pose=new com.mojang.blaze3d.vertex.PoseStack();
        var item=event.getItemStack();
        net.minecraftforge.client.extensions.common.IClientItemExtensions.of(item).applyForgeHandTransform(pose,
                player,arm,item,event.getPartialTick(),event.getEquipProgress(),event.getSwingProgress());
        trace(mc,pose,arm==net.minecraft.world.entity.HumanoidArm.LEFT,true,event.getEquipProgress());
    }
    private static void trace(Minecraft mc,com.mojang.blaze3d.vertex.PoseStack pose,boolean left,boolean first,float equip) {
        var p=mc.player;
        var stack=p.getItemInHand(HAND);
        var display=net.minecraft.world.item.ItemDisplayContext.valueOf((first?"FIRST":"THIRD")+"_PERSON_"+(left?"LEFT":"RIGHT")+"_HAND");
        mc.getItemRenderer().getModel(stack,p.level(),p,p.getId()).applyTransform(display,pose,left);
        var matrix=pose.last().pose();
        var h=matrix.transformPosition(0,.075F,0,new org.joml.Vector3f());
        if(TRACK){
            var width=matrix.transformDirection(1,0,0,new org.joml.Vector3f()).normalize();
            System.out.printf(Locale.ROOT,"BLADE %.4f %d %.6f %.6f %.6f%n",time(mc),first?1:0,width.x,width.y,width.z);
        }
        var t=matrix.transformPosition(0,1.21030F,0,new org.joml.Vector3f());
        System.out.printf(Locale.ROOT,"STROKE %.4f %.4f %.4f %d %d %d %d %.4f %.6f %.6f %.6f %.6f %.6f %.6f%n",
                clock()+mc.getFrameTime(),time(mc),POSES?time(mc):mc.level.getGameTime()-start+mc.getFrameTime(),release,
                System.identityHashCode(stack),dev.starcrown.ExcaliburItem.invoking(stack)?1:0,
                dev.starcrown.ExcaliburGrip.stillGripping(p,left?net.minecraft.world.entity.HumanoidArm.RIGHT:net.minecraft.world.entity.HumanoidArm.LEFT)?1:0,
                equip,h.x,h.y,h.z,t.x,t.y,t.z);
    }
    @SubscribeEvent public static void capture(TickEvent.RenderTickEvent e){
        if(!ready||done||e.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();if(mc.level==null||mc.screen!=null||mc.getOverlay()!=null)return;
        if(!POSES)observeRelease(mc);
        float t=time(mc);
        if(GL11.glGetError()!=0)gl++;
        boolean sample=BADGES ? t>0 : SURGE ? t>=222 : DUEL ? t>0 : POSES ? t>0 && (t<65 || t>=179) : STROKE ? t>=208 && t<259 : t>=-23 && (!Boolean.getBoolean("holy.short") || t<64);
        if(FILM && sample && (POSES || SURGE || STROKE || t-stamp>=.46) && EaReleaseFilm.capture(mc,clock()+mc.getFrameTime(),t,start)){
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

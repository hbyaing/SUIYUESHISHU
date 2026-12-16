package dev.starcrownqa;

import dev.starcrown.ExcaliburItem;
import dev.starcrown.ExcaliburVisuals;
import dev.starcrown.StarcrownDoll;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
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
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;

/** Exercises real item use, interruption, attack animation, tiered wind, dash and a follow-up in a disposable world. */
@Mod.EventBusSubscriber(modid="starcrownqa",value=Dist.CLIENT)
public final class WindShowQa {
    static final boolean FILM=Boolean.getBoolean("wind.film"), SIDE=Boolean.getBoolean("wind.side"),
            CLOSE=Boolean.getBoolean("wind.close"), REAR=Boolean.getBoolean("wind.rear"),
            NEAR=Boolean.getBoolean("wind.near"), AIR=Boolean.getBoolean("wind.air"),
            HUD=Boolean.getBoolean("wind.hud"), UP=Boolean.getBoolean("wind.up"),
            OFF=Boolean.getBoolean("wind.off"), WET=Boolean.getBoolean("wind.wet");
    // Optional unrecorded practice cast so initial GPU uploads are outside a video take.
    static final boolean REHEARSE=FILM && Boolean.getBoolean("wind.rehearse");
    static final boolean COMBO=Boolean.getBoolean("wind.combo");
    static final int TIER=Integer.getInteger("wind.tier",3);
    static final boolean LATE=Boolean.getBoolean("wind.late"), ANGLE=Boolean.getBoolean("wind.angle");
    static final boolean GRASS=Boolean.getBoolean("wind.grass");
    static final boolean PORTRAIT=Boolean.getBoolean("wind.portrait"), BROAD=Boolean.getBoolean("wind.broad");
    static final boolean MOVING=Boolean.getBoolean("wind.moving"), QUARTER=Boolean.getBoolean("wind.quarter");
    static final boolean PEEK=Boolean.getBoolean("wind.peek"), SWITCH=Boolean.getBoolean("wind.switch");
    static final boolean WALLSTOP=Boolean.getBoolean("wind.wallstop"), RETREAT=Boolean.getBoolean("wind.retreat");
    static final boolean HIGH=Boolean.getBoolean("wind.high"), YAW=Boolean.getBoolean("wind.yaw");
    static final boolean MIRROR=Boolean.getBoolean("wind.mirror"), SHIELD=Boolean.getBoolean("wind.shield");
    static final int FIRE=TIER==1?74:TIER==2?93:121;
    static final int EXTRA=LATE?109:0;
    // Record just the desired sequence on long takes. The earlier controls,
    // spell checks and audio assertions still run without synchronous GPU reads.
    static final int RECORD_FROM=Integer.getInteger("wind.recordFrom",-12);
    static int strength;
    static boolean airCut,burst,golden,blue;
    static final InteractionHand HAND=OFF?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;
    static final Vec3 BASE=new Vec3(.5,106,.5);
    static final int WALL=NEAR?3:20;
    static final float PITCH=UP?-89f:AIR?-7F:1.6F;
    static final int[] SHOTS=java.util.stream.IntStream.of(5,12,20,23,24,25,26,28,31,39,45,50,56,62,68,72,73,FIRE-1,FIRE,FIRE+1,FIRE+2,
            FIRE+3,FIRE+4,FIRE+5,FIRE+6,FIRE+7,FIRE+8,FIRE+9,FIRE+10,FIRE+12,FIRE+14,FIRE+16,FIRE+18,FIRE+24,
            FIRE+26,FIRE+27,FIRE+28,FIRE+29,FIRE+30,FIRE+31,FIRE+32,FIRE+35,FIRE+37,FIRE+38,FIRE+39,FIRE+40,
            FIRE+41,FIRE+42,FIRE+45,FIRE+48,FIRE+51,FIRE+67,FIRE+83,FIRE+98,FIRE+101,FIRE+104,FIRE+107,FIRE+110,FIRE+114,FIRE+116,FIRE+120,FIRE+124, FIRE+142,FIRE+145,FIRE+146,FIRE+147,FIRE+148,FIRE+149,FIRE+150,FIRE+151,FIRE+152,FIRE+153,FIRE+154,FIRE+155,FIRE+156,FIRE+157, 80, 87, 92, 97, 103, 113, 116, 118).distinct().sorted().toArray();
    static boolean checked,enabled,started,done,interrupted,charging,revealed,concealed,again;
    static volatile boolean ready;
    static int tick=FILM?-280:-110,gl,frames,shot,windSounds,chargeSounds,other,veil,reveal,release=-1;
    static double stamp=-100;
    static final java.util.concurrent.atomic.AtomicInteger audioChannels=new java.util.concurrent.atomic.AtomicInteger();
    static Method position;
    static Vec3 endpoint;
    static String face;
    private static void prepare(Minecraft mc){
        var server=mc.getSingleplayerServer();
        var root=server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize();
        if(!root.equals(mc.gameDirectory.toPath().resolve("saves/HolyBladeQA").toAbsolutePath().normalize()))
            throw new IllegalStateException("Requires a private HolyBladeQA save");
        started=true;mc.setScreen(null);
        mc.options.setCameraType(SIDE||CLOSE||REAR?CameraType.THIRD_PERSON_BACK:CameraType.FIRST_PERSON);
        var id=mc.player.getUUID();
        server.execute(()->{
            var p=server.getPlayerList().getPlayer(id);
            var w=p.serverLevel();
            w.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,server);
            w.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,server);
            w.setDayTime(Long.getLong("ea.qa.time",6000L));w.setWeatherParameters(60000,0,false,false);
            for(int z=-10;z<=30;z++)for(int x=-9;x<=9;x++){
                int d=Math.abs(x);
                var stone=d==8||d==4?Blocks.POLISHED_BLACKSTONE_BRICKS:d==5?Blocks.CUT_SANDSTONE:
                        d>5?Blocks.DEEPSLATE_TILES:d==0||d==3?Blocks.POLISHED_ANDESITE:Blocks.STONE_BRICKS;
                if(WET && d<4 && z>2 && z<17){
                    w.setBlockAndUpdate(new BlockPos(x,104,z),Blocks.PRISMARINE.defaultBlockState());
                    stone=Blocks.WATER;
                }
                w.setBlockAndUpdate(new BlockPos(x,105,z),(GRASS?Blocks.GRASS_BLOCK:stone).defaultBlockState());
                if(d==9)w.setBlockAndUpdate(new BlockPos(x,106,z),Blocks.STONE_BRICK_SLAB.defaultBlockState());
            }
            if(!GRASS) for(int z=-7;z<=30;z+=6)for(int x:new int[]{-8,8}){
                if(x<0 && z>=-2 && z<23)continue;
                for(int h=0;h<8;h++){
                    var block=h==0||h==7?Blocks.POLISHED_BLACKSTONE:h==1||h==5?Blocks.CHISELED_STONE_BRICKS:
                            h==6?Blocks.SEA_LANTERN:Blocks.DEEPSLATE_BRICKS;
                    w.setBlockAndUpdate(new BlockPos(x,106+h,z),block.defaultBlockState());
                }
            }
            if(!AIR && !UP)for(int x=-6;x<=6;x++)for(int y=106;y<=113;y++){
                int d=Math.abs(x);
                var block=(d==5||y==113)?Blocks.POLISHED_BLACKSTONE_BRICKS:
                        d==4&&y==110?Blocks.SEA_LANTERN:d==3||y==106?Blocks.CHISELED_STONE_BRICKS:Blocks.STONE_BRICKS;
                w.setBlockAndUpdate(new BlockPos(x,y,WALL),block.defaultBlockState());
            }
            if(WALLSTOP) for(int x=-3;x<=3;x++)for(int y=106;y<=111;y++)
                w.setBlockAndUpdate(new BlockPos(x,y,11),Blocks.CHISELED_STONE_BRICKS.defaultBlockState());
            p.setGameMode(GameType.CREATIVE);p.teleportTo(w,BASE.x,BASE.y,BASE.z,0,PITCH);
            p.getInventory().clearContent();p.getInventory().selected=0;
            p.setItemInHand(HAND,new ItemStack(StarcrownDoll.EXCALIBUR.get()));
            if(SHIELD && !OFF) p.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(net.minecraft.world.item.Items.SHIELD));
            p.inventoryMenu.broadcastChanges();ready=true;
        });
    }
    static Object call(Object o,String name) throws ReflectiveOperationException {
        var m=(o instanceof Class<?> c?c:o.getClass()).getDeclaredMethod(name);
        m.setAccessible(true);return m.invoke(o instanceof Class<?>?null:o);
    }
    static void inspect(){
        if(tick<19)return;
        try{
            for(var a:(Iterable<?>)call(ExcaliburVisuals.class,"activeEffects")){
                var e=call(a,"cue");
                String kind=call(e,"kind").toString();
                if(kind.equals("AIR_CUT")){airCut=true;if((int)call(e,"strength")==2)blue=true;}
                if(kind.equals("DASH"))burst=true;
                if(kind.equals("GOLD_CUT") && (int)call(e,"strength")==2)golden=true;
                if(!kind.equals("WIND") || release>=0)continue;
                strength=(int)call(e,"strength");
                release=tick;endpoint=(Vec3)call(e,"end");face=String.valueOf(call(e,"hitFace"));
                System.out.println("GALE at="+tick+" from="+call(e,"start")+" end="+endpoint+" face="+face);
                break;
            }
        }catch(ReflectiveOperationException ex){throw new IllegalStateException(ex);}
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(done||e.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        if(!checked){enabled=Files.isRegularFile(mc.gameDirectory.toPath().resolve("enable-wind-qa"));checked=true;}
        if(!enabled||mc.getOverlay()!=null)return;
        GLFW.glfwHideWindow(mc.getWindow().getWindow());
        if(mc.screen instanceof ConfirmScreen && !started){
            mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                    .filter(b->Set.of("Proceed","继续","仍然继续").contains(b.getMessage().getString()))
                    .findFirst().ifPresent(Button::onPress);return;
        }
        if(mc.level==null||mc.player==null||mc.gameMode==null||mc.getSingleplayerServer()==null)return;
        if(!started){prepare(mc);return;}
        if(!ready||mc.screen!=null)return;
        var p=mc.player;
        mc.options.hideGui=(SIDE||CLOSE||REAR)&&!HUD;
        float yaw=YAW && tick>FIRE+29+EXTRA?54.1F:0;
        p.setYRot(yaw);p.setYHeadRot(yaw);p.setXRot(HIGH && tick>FIRE+29+EXTRA?-28F:PITCH);
        tick++;
        if(REHEARSE && tick<0){
            if(tick==-244)p.swing(HAND);
            if(tick==-222){mc.options.keyUse.setDown(true);mc.gameMode.useItem(p,HAND);}
            if(tick==-178){mc.options.keyUse.setDown(false);mc.gameMode.releaseUsingItem(p);}
            if(tick==-98)mc.options.keyShift.setDown(true);
            if(tick==-93)mc.gameMode.useItem(p,HAND);
            if(tick==-88)mc.options.keyShift.setDown(false);
            if(tick==-36 && (!ExcaliburItem.isConcealed(p.getItemInHand(HAND)) || p.isUsingItem()
                    || p.getCooldowns().isOnCooldown(p.getItemInHand(HAND).getItem())))throw new AssertionError("Incomplete rehearsal");
        }
        if(tick==0&&!p.getItemInHand(HAND).is(StarcrownDoll.EXCALIBUR.get()))throw new AssertionError("Missing item");
        if(tick==22 && !OFF) {
            p.swing(HAND);
            net.minecraftforge.common.ForgeHooks.onEmptyLeftClick(p);
        }
        if(tick==36 || tick==55) {
            mc.options.keyUse.setDown(true);
            mc.gameMode.useItem(p,HAND);
        }
        if(tick==42 || tick==FIRE) {
            mc.options.keyUse.setDown(false);
            mc.gameMode.releaseUsingItem(p);
        }
        if(tick==49)interrupted=windSounds==0&&!p.isUsingItem()&&ExcaliburItem.isConcealed(p.getItemInHand(HAND));
        if(tick==68)charging=p.isUsingItem()&&p.getUsedItemHand()==HAND&&p.getTicksUsingItem()>=10;
        if(tick==FIRE+14)revealed=!ExcaliburItem.isConcealed(p.getItemInHand(HAND))&&!p.getCooldowns().isOnCooldown(p.getItemInHand(HAND).getItem());
        if(COMBO) {
            if(tick==FIRE+22+EXTRA){
                mc.options.keyUp.setDown(true);
                mc.options.keySprint.setDown(true);
            }
            if(tick==FIRE+26+EXTRA) {
                System.out.println("GALE sprint="+p.isSprinting()+" from="+p.position());
                mc.options.keyUse.setDown(true);
                mc.gameMode.useItem(p,HAND);
            }
            if(MOVING && tick==FIRE+52+EXTRA) {
                mc.options.keySprint.setDown(false);mc.options.keyUp.setDown(false);
            }
            if(tick==FIRE+27+EXTRA){
                mc.options.keySprint.setDown(MOVING);mc.options.keyUp.setDown(MOVING);
                mc.options.keyUse.setDown(false);
            }
            if(tick==FIRE+37+EXTRA) {
                System.out.println("GALE chase="+p.position()+" running="+p.isSprinting());
                p.swing(HAND);
                net.minecraftforge.common.ForgeHooks.onEmptyLeftClick(p);
            }
        }
        if(SWITCH && tick==FIRE+45+EXTRA) mc.options.setCameraType(CameraType.FIRST_PERSON);
        if(SWITCH && tick==FIRE+50+EXTRA) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        if(RETREAT && (tick==FIRE+50+EXTRA || tick==FIRE+63+EXTRA)) {
            p.swing(HAND);
            net.minecraftforge.common.ForgeHooks.onEmptyLeftClick(p);
        }
        if(tick==FIRE+113)concealed=ExcaliburItem.isConcealed(p.getItemInHand(HAND));
        inspect();
        if(tick<FIRE+129+EXTRA)return;
        done=true;
        if(FILM)EaReleaseFilm.close();
        boolean air=AIR||UP;
        boolean location=endpoint!=null && (air?Math.abs(endpoint.distanceTo(BASE.add(0,1.62,0))-24)<.03:
                Math.abs(endpoint.z-(WALLSTOP?11:WALL))<.01&&mc.level.getBlockState(BlockPos.containing(endpoint.add(0,0,.01))).is(WALLSTOP?Blocks.CHISELED_STONE_BRICKS:Blocks.STONE_BRICKS));
        boolean verifiedFace=air?"null".equals(face):"north".equals(face);
        boolean ok=gl==0 && windSounds==(COMBO?2:1) && chargeSounds==2 && release>=FIRE && interrupted && charging && location
                && revealed && concealed && verifiedFace && strength==TIER && (OFF||airCut) && (!COMBO || burst && (LATE?blue:golden) && p.getZ()>5);
        System.out.println("GALE complete="+ok+" interrupted="+interrupted+" charging="+charging+" release="+release+
                " reveal="+revealed+" veil="+concealed+" path="+location+" face="+verifiedFace+" tier="+strength+
                " airCut="+airCut+" burst="+burst+" golden="+golden+" blue="+blue+" wind="+windSounds+" charge="+chargeSounds+
                " other="+other+" channels="+audioChannels.get()+" GL="+gl+" frames="+frames);
        mc.stop();
    }
    @SubscribeEvent public static void sound(net.minecraftforge.client.event.sound.PlaySoundEvent e){
        if(!enabled||!ready||done||e.getSound()==null)return;
        String key=e.getSound().getLocation().getPath();
        if(!key.startsWith("excalibur_"))return;
        if(REHEARSE && tick<0){System.out.println("PRACTICE sound="+key+" tick="+tick);return;}
        switch(key){
            case "excalibur_wind"->windSounds++;
            case "excalibur_wind_charge"->chargeSounds++;
            case "excalibur_veil"->veil++;
            case "excalibur_reveal"->reveal++;
            default->other++;
        }
        System.out.println("GALE sound="+key+" tick="+tick);
    }
    @SubscribeEvent public static void audible(net.minecraftforge.client.event.sound.SoundEvent.SoundSourceEvent e){
        if(!enabled || !ready || done || !e.getSound().getLocation().getPath().startsWith("excalibur_"))return;
        if(REHEARSE && tick<0)return;
        audioChannels.incrementAndGet();
        System.out.println("GALE audible="+e.getSound().getLocation().getPath()+" tick="+tick+
                " pitch="+e.getSound().getPitch()+" volume="+e.getSound().getVolume());
    }
    private static double ease(double x){x=Math.max(0,Math.min(1,x));return x*x*(3-2*x);}
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void camera(ViewportEvent.ComputeCameraAngles e){
        if(!enabled||!(SIDE||CLOSE)||!ready||done||Minecraft.getInstance().options.getCameraType().isFirstPerson())return;
        double t=tick+Minecraft.getInstance().getFrameTime()+112-FIRE;
        double open=SIDE?ease((t-82)/28):0;
        double far=SIDE?ease((t-112)/12):0;
        double near=SIDE?ease((t-145)/33):0;
        double r=3.05+open*11.1-far*2.5-near*8.3;
        double a=-2.36+.009*t-.39*open-.60*far+.73*near;
        Vec3 eye=BASE.add(Math.sin(a)*r,1.68+.24*Math.cos(t*.05)+open*2-near*1.9,
                Math.cos(a)*r+open*8+far*3.2-near*11);
        Vec3 aim=BASE.add(0,1.12+.25*open, .1+open*9+far*5.3-near*14);
        if(COMBO && t>124) {
            // Move to a side view of the dash, then return to the actual standing position.
            double close=ease((t-124)/13),follow=ease((t-138)/13);
            eye=eye.lerp(BASE.add(-10.1+3.54*follow,2.40,2.45+5.7*follow),close);
            aim=aim.lerp(BASE.add(0,1.01,4.7+6.48*follow),close);
            if(t>161) {
                Vec3 pos=Minecraft.getInstance().player.position();
                double restore=ease((t-161)/32);
                eye=eye.lerp(pos.add(-2.9,1.6,2.17),restore);
                aim=aim.lerp(pos.add(0,1.09,.28),restore);
            }
        }
        if(ANGLE && tick>FIRE+18){
            eye=BASE.add(-4.3,2.28,5.8);
            aim=BASE.add(0,1.1,11.6);
        }
        double sign=MIRROR?1:-1;
        if(ANGLE && tick>FIRE+18 && MIRROR) eye=BASE.add(4.3,2.28,5.8);
        if(BROAD && tick>FIRE+18) {
            eye=BASE.add(sign*6.7,1.68,9.48);
            aim=BASE.add(0,1.24,11.56);
        }
        if(PEEK && tick>FIRE+18){
            eye=BASE.add(sign*3.65,1.94,6.75);
            aim=BASE.add(.0,1.28,10.55);
        }
        if(QUARTER) {
            var p=Minecraft.getInstance().player;
            var base=p.getPosition(Minecraft.getInstance().getFrameTime());
            eye=base.add(sign*3.64,1.55,1.13);
            aim=base.add(0,1.26,.47);
        }
        if(MOVING && !QUARTER && tick>FIRE+18) {
            eye=BASE.add(5.2,1.96,11.85);
            aim=BASE.add(0,1.22,13.92);
        }
        if(PORTRAIT) {
            var p=Minecraft.getInstance().player;
            var base=p.getPosition(Minecraft.getInstance().getFrameTime());
            eye=base.add(sign*2.13,1.52,2.58);
            aim=base.add(0,1.10,.18);
        }
        Vec3 d=aim.subtract(eye);
        try{
            if(position==null){position=Arrays.stream(Camera.class.getDeclaredMethods()).filter(m->m.getReturnType()==void.class
                    &&Arrays.equals(m.getParameterTypes(),new Class[]{Vec3.class})).findFirst().orElseThrow();position.setAccessible(true);}
            position.invoke(e.getCamera(),eye);
        }catch(ReflectiveOperationException ex){throw new IllegalStateException(ex);}
        e.setYaw((float)Math.toDegrees(Math.atan2(-d.x,d.z)));
        e.setPitch((float)Math.toDegrees(Math.atan2(-d.y,d.horizontalDistance())));
    }
    @SubscribeEvent public static void grip(net.minecraftforge.client.event.RenderPlayerEvent.Post event){
        if(!enabled||!ready||done||tick<RECORD_FROM || !(SIDE||CLOSE||REAR))return;
        var mc=Minecraft.getInstance();
        var p=mc.player;
        if(p==null || event.getEntity()!=p || !p.getItemInHand(HAND).is(StarcrownDoll.EXCALIBUR.get()))return;
        var arm=HAND==InteractionHand.MAIN_HAND?p.getMainArm():p.getMainArm().getOpposite();
        boolean left=arm==net.minecraft.world.entity.HumanoidArm.LEFT;
        var model=event.getRenderer().getModel();
        var pose=new com.mojang.blaze3d.vertex.PoseStack();
        dev.starcrown.ExcaliburGrip.applyWrist(p,arm,pose);
        model.translateToHand(arm,pose);
        pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-90));
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180));
        pose.translate((left?-1:1)/16F,.125F,-.625F);
        var ctx=left?net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_LEFT_HAND:net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        mc.getItemRenderer().getModel(p.getItemInHand(HAND),p.level(),p,p.getId()).applyTransform(ctx,pose,left);
        var matrix=pose.last().pose();
        var upper=matrix.transformPosition(0,.038F,0,new org.joml.Vector3f());
        var lower=matrix.transformPosition(0,-.116F,0,new org.joml.Vector3f());
        var centre=matrix.transformPosition(0,0,0,new org.joml.Vector3f());
        var tip=matrix.transformPosition(0,1.2103F,0,new org.joml.Vector3f()).mul(16F);
        float shift=(left?1:-1)*("slim".equals(p.getModelName())?.5F:1F)/16F;
        var main=new com.mojang.blaze3d.vertex.PoseStack();
        (left?model.leftArm:model.rightArm).translateAndRotate(main);
        var first=main.last().pose().transformPosition(shift,.5F,0,new org.joml.Vector3f());
        var other=new com.mojang.blaze3d.vertex.PoseStack();
        (left?model.rightArm:model.leftArm).translateAndRotate(other);
        var second=other.last().pose().transformPosition(-shift,.5F,0,new org.joml.Vector3f());
        System.out.printf(Locale.ROOT,"HOLD %.3f %s %s %s %.6f %.6f %.6f %.3f %.3f %.3f %.3f %.3f %.3f %.3f%n",
                tick+mc.getFrameTime(),arm,p.getModelName(),dev.starcrown.ExcaliburGrip.stillGripping(p,arm.getOpposite()),
                first.distance(upper)*16,second.distance(lower)*16,first.distance(centre)*16,
                model.body.yRot,tip.x,tip.y,tip.z,upper.x*16,upper.y*16,upper.z*16);
    }

    @SubscribeEvent public static void capture(TickEvent.RenderTickEvent e){
        if(!enabled||!ready||done||e.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();if(mc.level==null||mc.screen!=null||mc.getOverlay()!=null)return;
        inspect();
        float t=tick+mc.getFrameTime();
        if(GL11.glGetError()!=0)gl++;
        if(FILM){
            if(t>=RECORD_FROM && t<FIRE+126+EXTRA && t-stamp>=.42 && EaReleaseFilm.capture(mc,t+300,t,release)){
                frames++;stamp=t;
            }
            return;
        }
        while(shot+1<SHOTS.length&&t>=SHOTS[shot+1])shot++;
        if(shot>=SHOTS.length||t<SHOTS[shot])return;
        String name=String.format(Locale.ROOT,"rite-%04d.png",SHOTS[shot++]);
        System.out.println("GALE capture="+name+" t="+t+" GL="+gl);
        Screenshot.grab(mc.gameDirectory,name,mc.getMainRenderTarget(),x->{});
    }
}

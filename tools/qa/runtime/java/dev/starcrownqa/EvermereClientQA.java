package dev.starcrownqa;

import dev.starcrown.StarcrownDoll;
import dev.starcrown.evermere.Evermere;
import dev.starcrown.evermere.Glyph;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPOutputStream;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** Opt-in QA only. Start with a fresh overworld and an empty record directory. */
@Mod.EventBusSubscriber(modid="starcrownqa",value=Dist.CLIENT)
public final class EvermereClientQA {
    static final Path OUT=Path.of("record");
    static final boolean ACTIVE=Boolean.getBoolean("qa.evermere") && Files.isDirectory(OUT);
    static final boolean REVERSE=Boolean.getBoolean("qa.reverse"), RESTART=Files.exists(OUT.resolve("restart"));
    static volatile int step=-1;
    static int ticks, since, last=-1, end, index, stopped;
    static ServerPlayer player;
    static ServerLevel level;
    static BlockPos origin, heart, tide, spring;
    static Rotation rot;
    static final List<Action> route=new ArrayList<>();
    record Action(String kind, double x, double z, String photo, BlockPos focus, int stage) {}
    static void note(String t) {
        try { Files.writeString(OUT.resolve("result.txt"),t+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND); }
        catch(IOException ex) { throw new UncheckedIOException(ex); }
    }
    static void require(boolean b,String label){ if(!b) throw new IllegalStateException(label);note("PASS "+label); }
    static BlockPos at(int x,int y,int z){return origin.offset(new BlockPos(x,y,z).rotate(rot));}
    static void visit(double x,double y,double z,double a,double b,double c){
        Vec3 eye=new Vec3(x,y,z),aim=new Vec3(a,b,c);
        int u=rot.ordinal();
        Vec3 dif=aim.subtract(eye);
        float yaw=(float)Math.toDegrees(Math.atan2(-dif.x,dif.z))+90*u;
        float pitch=(float)-Math.toDegrees(Math.atan2(dif.y,dif.horizontalDistance()));
        Vec3 q=eye.yRot((float)(-u*Math.PI/2));
        player.teleportTo(level,origin.getX()+.5+q.x,origin.getY()+y-1.62,origin.getZ()+.5+q.z,yaw,pitch);
    }
    static void dump() throws Exception {
        Map<BlockState,Integer> idx=new LinkedHashMap<>();idx.put(Blocks.AIR.defaultBlockState(),0);
        try(var o=new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(OUT.resolve("site.bin.gz")))))) {
            for(int x=-63;x<=63;x++) for(int y=-14;y<50;y++) for(int z=-63;z<=63;z++){
                BlockState st=level.getBlockState(at(x,y,z)).rotate(Rotation.values()[(4-rot.ordinal())&3]);
                o.writeShort(idx.computeIfAbsent(st,b->idx.size()));
            }
        }
        Files.write(OUT.resolve("site.txt"),idx.keySet().stream().map(net.minecraft.commands.arguments.blocks.BlockStateParser::serialize).toList());
        note("Native block readback "+idx.size());
    }
    static int phase(){return level.getBlockState(heart).getValue(Glyph.PHASE);}
    static void locate() {
        var registry=level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var key=ResourceKey.create(Registries.STRUCTURE,new ResourceLocation("starcrowndoll:evermere"));
        var holder=registry.getHolderOrThrow(key);
        var gen=level.getChunkSource().getGenerator();
        var found=gen.findNearestMapStructure(level,HolderSet.direct(holder),new BlockPos(0,70,0),96,false);
        require(found!=null,"natural locate");var pos=found.getFirst();note("locate "+pos);
        var start=level.getChunkAt(pos).getStartForStructure(holder.value());
        require(start!=null && start.isValid(),"natural structure start");
        var bb=start.getBoundingBox();origin=new BlockPos(bb.minX()+62,bb.minY()+32,bb.minZ()+62);
        heart=origin.above();var st=level.getBlockState(heart);note("seed "+level.getSeed()+" base "+origin+" state "+st);
        require(st.is(Evermere.HEART.get()),"center");rot=Glyph.orientation(st);tide=at(-20,-3,5);spring=at(18,2,-27);
        note("rotation "+rot+" gate "+at(3,2,43)+" tide "+tide+" spring "+spring);
        require(level.getBlockState(tide).is(Evermere.TIDE.get()) && level.getBlockState(spring).is(Evermere.SPRING.get()),"both glyphs in neighboring chunks");
        require(level.getBlockEntity(heart) instanceof Evermere.Reflection,"reflection block entity");
        require(level.getBlockState(at(14,2,-11)).isAir() && level.getBlockState(at(14,3,-11)).isAir(),"waterfall arch is clear");
        require(level.getRecipeManager().byKey(new ResourceLocation("starcrowndoll:excalibur")).isEmpty(),"recipe absent in client world");
        require(level.getRecipeManager().byKey(new ResourceLocation("starcrowndoll:avalon")).isPresent(),"Avalon retained");
        require(phase()==(RESTART?4:0),RESTART?"spent altar persists":"untouched altar");
        player.setGameMode(GameType.SPECTATOR);level.setWeatherParameters(99000,0,false,false);level.setDayTime(3400);
        for(var rule:List.of(GameRules.RULE_DAYLIGHT,GameRules.RULE_WEATHER_CYCLE,GameRules.RULE_DOMOBSPAWNING))level.getGameRules().getRule(rule).set(false,level.getServer());
        visit(16,13,32,0,9,-5);
    }
    static void go(double x,double z){route.add(new Action("go",x,z,"",null,0));}
    static void aim(String photo,BlockPos at){route.add(new Action("look",0,0,photo,at,0));}
    static void tap(String photo,BlockPos at,int next){route.add(new Action("tap",0,0,photo,at,next));}
    static void water(int stage){
        go(0,4.15);go(-8,4.15);go(-14,4.55);go(-17.55,5);
        aim("tide",tide);tap("tide-hit",tide,stage);
        go(-14,4.35);go(-8,4.1);go(0,4);
    }
    static void falls(int stage){
        go(0,4);go(8.1,4);go(8.1,-4.2);go(10.5,-5.8);go(13.2,-7.2);
        aim("falls",at(18,7,-22));go(14,-13.5);go(14,-16);go(13.1,-18);go(13.1,-24.1);go(18,-24.1);
        aim("spring",spring);tap("spring-hit",spring,stage);
        go(13.1,-24.1);go(13.1,-18);go(14,-16);go(14,-13.5);go(13.2,-7.2);go(10.5,-5.8);go(8.1,-4.2);go(8.1,4);go(0,4);
    }
    static void plan(){
        if(RESTART){tap("recheck",heart,4);return;}
        aim("gate",at(0,8,-2));go(3,27);go(1.5,21);go(0,14);aim("window",at(0,10,-8));go(0,3.4);tap("locked",heart,0);
        if(REVERSE){falls(2);water(3);}else{water(1);falls(3);}
        go(0,3.35);aim("reveal",at(0,3,0));tap("received",heart,4);tap("spent",heart,4);
        go(0,14);go(1.5,21);go(3,27);go(3,44);
    }
    static int serverTime;
    @SubscribeEvent public static void server(TickEvent.ServerTickEvent e){
        if(!ACTIVE||e.phase!=TickEvent.Phase.END || step>=5 || e.getServer().getPlayerList().getPlayers().isEmpty())return;
        try{
            if(++serverTime==35){level=e.getServer().overworld();player=e.getServer().getPlayerList().getPlayers().get(0);locate();step=0;return;}
            if(step==1){dump();visit(31,42,52,0,5,-3);step=2;return;}
            if(step==3){
                if(RESTART){require(player.getInventory().countItem(StarcrownDoll.EXCALIBUR.get())==1,"saved player retained the single sword");visit(0,3.62,3.32,0,1.5,0);}
                else{player.getInventory().clearContent();visit(3,3.62,46,0,8,-2);}
                player.setGameMode(GameType.SURVIVAL);player.setHealth(20);player.getFoodData().setFoodLevel(20);
                plan();step=4;return;
            }
            if(step==4 && finished){
                require(phase()==4 && player.getInventory().countItem(StarcrownDoll.EXCALIBUR.get())==1,"exactly one real Excalibur after repeat clicks");
                require(player.gameMode.getGameModeForPlayer()==GameType.SURVIVAL && player.isAlive(),"survival route completed alive");
                note("received "+StarcrownDoll.EXCALIBUR.getId()+" at "+player.position());level.getServer().saveEverything(false,true,true);note("SUCCESS");step=5;
            }
        }catch(Throwable ex){ex.printStackTrace();note("ERROR "+ex);step=5;}
    }
    static volatile boolean finished;
    static String requested;
    static void shot(String name){requested=name;}
    static void halt(Minecraft mc){mc.options.keyUp.setDown(false);mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);}
    static void face(Minecraft mc,Vec3 d){var p=mc.player;p.setYRot((float)Math.toDegrees(Math.atan2(-d.x,d.z)));p.setYHeadRot(p.getYRot());p.setXRot((float)-Math.toDegrees(Math.atan2(d.y,d.horizontalDistance())));}
    static void advance(){index++;since=0;}
    static void follow(Minecraft mc){
        if(requested!=null || finished)return;
        if(index>=route.size()){halt(mc);finished=true;return;}
        Action a=route.get(index);var p=mc.player;
        Vec3 rel=p.position().subtract(origin.getX()+.5,origin.getY(),origin.getZ()+.5).yRot((float)(rot.ordinal()*Math.PI/2));
        since++;
        if(since==1||since%55==0)note("walk "+index+" "+a.kind+" "+a.photo+" local "+rel+" air="+p.getAirSupply()+" target "+a.x+" "+a.z);
        if(since>210 || p.isDeadOrDying())throw new IllegalStateException("route blocked at "+index+" "+rel+" "+mc.hitResult);
        if(a.kind.equals("go")){
            double dx=a.x-rel.x,dz=a.z-rel.z,dist=Math.hypot(dx,dz);
            if(dist<.36){halt(mc);advance();return;}
            boolean up=dx>0 && rel.x < -8.4 && rel.y<1.9;
            face(mc,new Vec3(dx,-dist*(p.isInWater()?0.04:0.13),dz).yRot((float)(-rot.ordinal()*Math.PI/2)));
            mc.options.hideGui=true;mc.options.keyUp.setDown(true);mc.options.keyJump.setDown(up);mc.options.keyShift.setDown(false);return;
        }
        halt(mc);face(mc,Vec3.atCenterOf(a.focus).subtract(p.getEyePosition()));
        mc.options.hideGui=a.kind.equals("look");
        if(a.kind.equals("look")){
            if(since==15)shot(a.photo);
            if(since>18)advance();return;
        }
        if(since==10){
            if(!(mc.hitResult instanceof BlockHitResult hit) || !hit.getBlockPos().equals(a.focus))throw new IllegalStateException("miss "+a.photo+" "+rel+" "+mc.hitResult);
            note("use "+a.photo+" "+hit.getBlockPos()+" distance "+p.getEyePosition().distanceTo(hit.getLocation()));
            KeyMapping.click(mc.options.keyUse.getKey());
        }
        if(since==26){
            int stage=mc.level.getBlockState(heart).getValue(Glyph.PHASE);require(stage==a.stage,"synced "+a.photo+" stage "+stage);
            shot(a.photo);
        }
        if(since>29)advance();
    }
    @SubscribeEvent public static void drive(TickEvent.ClientTickEvent e){
        if(!ACTIVE || e.phase!=TickEvent.Phase.END)return;
        var m=Minecraft.getInstance();GLFW.glfwHideWindow(m.getWindow().getWindow());
        if(step>=5){if(++end==30)m.stop();return;}
        if(m.screen instanceof ConfirmScreen && step<0){m.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).filter(b->Set.of("Proceed","继续","仍然继续").contains(b.getMessage().getString())).findFirst().ifPresent(Button::onPress);return;}
        if(m.player==null||m.level==null||m.gameMode==null||m.screen!=null||m.getOverlay()!=null||step<0)return;
        if(step!=last){ticks=0;last=step;}
        ticks++;
        try{
            if(step==0){m.options.hideGui=true;if(RESTART && ticks>35){step=3;return;}if(ticks==180)shot("shore");if(ticks>185 && requested==null)step=1;}
            else if(step==2){if(ticks==85)shot("aerial");if(ticks>90 && requested==null)step=3;}
            else if(step==4 && ticks>24)follow(m);
        }catch(Throwable ex){ex.printStackTrace();note("ERROR "+ex);halt(m);shot("blocked");step=5;}
    }
    @SubscribeEvent public static void image(TickEvent.RenderTickEvent e){
        if(!ACTIVE || e.phase!=TickEvent.Phase.END || requested==null)return;
        var mc=Minecraft.getInstance();
        try(var img=Screenshot.takeScreenshot(mc.getMainRenderTarget())){img.writeToFile(OUT.resolve(requested+".png"));}
        catch(Exception ex){note("ERROR screenshot "+ex);}requested=null;
    }
}

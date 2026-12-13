package dev.starcrownqa;

import dev.eavfx.EaTerrainCut;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Only invoked by the opt-in release acceptance world. Read the resulting blocks back, not a mesh mockup. */
@Mod.EventBusSubscriber(modid="starcrownqa")
public final class EaRockQa {
    static final boolean ENABLED=Boolean.getBoolean("ea.qa.rock");
    static final BlockPos CANCEL=new BlockPos(2,102,31), HARD=new BlockPos(-2,102,31);
    private static final Set<Long> attempted=new HashSet<>();
    private static ServerLevel target;
    private static int rejected, duplicates, peak, count, ticks;
    private static long firstNanos, lastNanos;
    private static long last;
    private static BlockPos protectedLining;
    private static Block liningBefore;
    private static int placements;
    private static final boolean END=Boolean.getBoolean("ea.qa.endpoint");
    private static long blastTick=-1;
    private static int blasts, sphereErrors=-1, flows, sourcesPlaced, flowsInWorld;
    private static double blastError;
    private static net.minecraft.world.phys.Vec3 center;
    private static final Set<Long> flowPositions=new HashSet<>();
    private static final Block[] STONE={Blocks.STONE,Blocks.ANDESITE,Blocks.STONE,Blocks.SMOOTH_BASALT,
            Blocks.TUFF,Blocks.STONE,Blocks.DEEPSLATE,Blocks.STONE,Blocks.ANDESITE,Blocks.STONE};

    static void place(ServerLevel world){
        if(END){
            for(int z=975;z<=1029;z++)for(int y=75;y<=101;y++)for(int x=-27;x<=27;x++)
                world.setBlock(new BlockPos(x,y,z),STONE[Math.floorMod(y+z/6,STONE.length)].defaultBlockState(),
                        Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
        }
        // Solid for 48 m, then open the top for a 24 m grazing/trench view.
        for(int z=16;z<88;z++)for(int y=89;y<=(z<64?115:102);y++)for(int x=-13;x<=13;x++){
            Block rock=STONE[Math.floorMod(y+(z/9)+(x/8),STONE.length)];
            if(z%8==0)rock=Blocks.DEEPSLATE;
            if(z==17)rock=Blocks.ANDESITE;
            if(z==16)rock=Blocks.POLISHED_DEEPSLATE;
            world.setBlock(new BlockPos(x,y,z),rock.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
        }
        world.setBlockAndUpdate(CANCEL,Blocks.GOLD_BLOCK.defaultBlockState());
        world.setBlockAndUpdate(HARD,Blocks.BEDROCK.defaultBlockState());
        target=world;
    }

    @SubscribeEvent public static void check(BlockEvent.BreakEvent event){
        if(target==null || event.getLevel()!=target || !(event instanceof EaTerrainCut.ShearBreak))return;
        if(target.getGameTime()==blastTick)return;
        var pos=event.getPos();
        if(last!=target.getGameTime()){last=target.getGameTime();count=0;ticks++;}
        lastNanos=System.nanoTime();
        if(firstNanos==0)firstNanos=lastNanos;
        peak=Math.max(peak,++count);
        if(!attempted.add(pos.asLong()))duplicates++;
        if(pos.equals(CANCEL)){event.setCanceled(true);rejected++;}
    }

    @SubscribeEvent public static void lining(BlockEvent.EntityPlaceEvent e){
        if(target==null || e.getLevel()!=target || !(e instanceof dev.starcrown.ExcaliburImpactHeat.LiningPlace))return;
        placements++;
        if(e.getPlacedBlock().is(Blocks.LAVA)){
            if(e.getPlacedBlock().getFluidState().isSource())sourcesPlaced++;
            else if(e.getPos().getZ()>=16 && e.getPos().getZ()<88){flows++;flowPositions.add(e.getPos().asLong());}
        }
        if(protectedLining==null && e.getPos().getZ()>=17 && e.getPos().getZ()<62 && e.getPlacedBlock().is(Blocks.MAGMA_BLOCK)){
            protectedLining=e.getPos().immutable();
            liningBefore=target.getBlockState(protectedLining).getBlock();
            e.setCanceled(true);
        }
    }

    @SubscribeEvent public static void burst(ExplosionEvent.Start e){
        if(target==null || e.getLevel()!=target || !(e.getExplosion().getDirectSourceEntity() instanceof net.minecraft.server.level.ServerPlayer))return;
        blastTick=target.getGameTime();
        blasts++;
        center=e.getExplosion().getPosition();
        double x=Boolean.getBoolean("ea.qa.offhand")?.77:.23;
        blastError=center.distanceTo(new net.minecraft.world.phys.Vec3(x,102.34,1002.18));
    }

    @SubscribeEvent public static void sample(TickEvent.ServerTickEvent e){
        if(target==null || e.phase!=TickEvent.Phase.START)return;
        if(last>0 && target.getGameTime()==last){
            for(long key:flowPositions){
                var fluid=target.getFluidState(BlockPos.of(key));
                if(!fluid.isEmpty() && !fluid.isSource())flowsInWorld++;
            }
        }
        if(END && blastTick>=0 && target.getGameTime()==blastTick && sphereErrors<0){
            sphereErrors=0;
            var p=new BlockPos.MutableBlockPos();
            for(int z=1003;z<=1029;z++)for(int y=75;y<=101;y++)for(int x=-27;x<=27;x++){
                p.set(x,y,z);
                boolean expected=center.distanceToSqr(x+.5,y+.5,z+.5)<=625;
                if(target.getBlockState(p).isAir()!=expected)sphereErrors++;
            }
        }
    }

    static void inspect(ServerLevel world,long start){
        var data=new StringBuilder();
        int cleared=0, eyes=0, skin=0, min=999, max=0, lipErrors=0;
        int hot=0, sources=0, leaks=0, fungus=0;
        var caster=world.getServer().getPlayerList().getPlayers().get(0);
        boolean left=(caster.getMainArm()==net.minecraft.world.entity.HumanoidArm.LEFT)^Boolean.getBoolean("ea.qa.offhand");
        double centreX=.5+(left?.27:-.27),centreY=102.34;
        for(int z=16;z<88;z++){
            int area=0;
            for(int y=89;y<=115;y++){
                for(int x=-13;x<=13;x++){
                    var p=new BlockPos(x,y,z);
                    if(y>102 && z>=64){data.append(' ');continue;}
                    var block=world.getBlockState(p);
                    boolean air=block.isAir() && !flowPositions.contains(p.asLong());
                    if(block.is(Blocks.MAGMA_BLOCK))hot++;
                    if(block.is(Blocks.SHROOMLIGHT) || block.is(Blocks.WARPED_FUNGUS))fungus++;
                    if(block.is(Blocks.LAVA)){
                        if(block.getFluidState().isSource() && y<101)sources++;
                        else leaks++;
                    }
                    if(z==16 && air!=(Math.hypot(x+.5-centreX,y+.5-centreY)<=9.5))lipErrors++;
                    if(air){
                        data.append('.');
                        cleared++;
                        area++;
                        if(Math.abs(x)==13 || y==89 || y==115)skin++;
                    }else{
                        data.append(p.equals(CANCEL)?'G':p.equals(HARD)?'B':block.is(Blocks.MAGMA_BLOCK)?'M':block.is(Blocks.LAVA)?'L':'#');
                        if(x==0 && y==102)eyes++;
                    }
                }
                data.append('\n');
            }
            if(z>16 && z<64){min=Math.min(min,area);max=Math.max(max,area);}
        }
        try{
            Files.writeString(world.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                    .resolve("ea-rock.txt"),data);
        }catch(IOException e){throw new IllegalStateException(e);}
        System.out.printf("EA RELEASE EVENT ticks=%d gameTime=%d contact=%d breakWindowMs=%.2f%n",ticks,last,last-start,(lastNanos-firstNanos)/1e6);
        System.out.println("EA RELEASE ROUND lipErrors="+lipErrors+" centre="+centreX+","+centreY);
        boolean preserved=protectedLining!=null && world.getBlockState(protectedLining).is(liningBefore);
        System.out.printf("EA RELEASE HEAT magma=%d flows=%d seen=%d sources=%d remaining=%d leaks=%d fungus=%d protected=%s placements=%d%n",
                hot,flows,flowsInWorld,sourcesPlaced,sources,leaks,fungus,preserved,placements);
        System.out.printf("EA RELEASE BLAST count=%d distanceError=%.7f tick=%d sphereErrors=%d%n",blasts,blastError,blastTick-start,sphereErrors);
        boolean ok=ticks==1 && last-start==3 && cleared>11300 && eyes==0 && min>=183 && max<274 && skin==0
                && lipErrors==0 && rejected==1 && duplicates==0
                && hot>100 && flows>0 && flowsInWorld>0 && sourcesPlaced==0 && sources==0 && leaks==0 && fungus==0 && preserved
                && blasts==1 && blastTick-start==170 && blastError<.001 && (!END || sphereErrors==0)
                && world.getBlockState(CANCEL).is(Blocks.GOLD_BLOCK) && world.getBlockState(HARD).is(Blocks.BEDROCK);
        System.out.printf("EA RELEASE ROCK pass=%s removed=%d area=%d..%d blockedCentre=%d outside=%d rejected=%d duplicates=%d peakAttempts=%d%n",
                ok,cleared,min,max,eyes,skin,rejected,duplicates,peak);
        target=null;
        if(!ok)throw new AssertionError("Ea spiral excavation");
    }
}

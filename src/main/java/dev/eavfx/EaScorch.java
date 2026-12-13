package dev.eavfx;

import dev.starcrown.ExcaliburImpactHeat;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.ForgeEventFactory;

/** Scorch only dry substrate immediately adjoining cells actually removed during this cast.
 * The three hot seams follow the spiral in the same local basis as the excavator. */
final class EaScorch {
    private static final Direction[] FACES=Direction.values();
    private final ServerLevel level;
    private final Vec3 origin;
    private final EaSpiral spiral;
    private final boolean terminal;
    private final LongOpenHashSet candidates=new LongOpenHashSet(), excluded=new LongOpenHashSet();
    private final BlockPos.MutableBlockPos cursor=new BlockPos.MutableBlockPos();

    EaScorch(ServerLevel level,Vec3 origin,EaSpiral spiral,boolean terminal){
        this.level=level;
        this.origin=origin;
        this.spiral=spiral;
        this.terminal=terminal;
    }

    void exclude(BlockPos p){excluded.add(p.asLong());}

    void expose(BlockPos p){
        double x=p.getX()+.5-origin.x,y=p.getY()+.5-origin.y,z=p.getZ()+.5-origin.z;
        if(terminal){
            if(x*x+y*y+z*z>=Math.pow(EaServer.BLAST_RADIUS-1.01,2))
                for(Direction side:FACES)candidates.add(BlockPos.offset(p.asLong(),side));
            return;
        }
        double along=dot(spiral.axis,x,y,z);
        double radial2=x*x+y*y+z*z-along*along;
        if(along<5 || radial2<36)return;
        // Skip the interior of the bore. Only the outward and forward neighbours
        // of the fresh cut can carry material, including a recessed entrance.
        for(Direction side:FACES){
            double a=side.getStepX(),b=side.getStepY(),c=side.getStepZ();
            double forward=dot(spiral.axis,a,b,c);
            if(x*a+y*b+z*c-along*forward>.05 || forward>.68)
                candidates.add(BlockPos.offset(p.asLong(),side));
        }
    }

    private static double dot(Vec3 v,double x,double y,double z){
        return v.x*x+v.y*y+v.z*z;
    }

    void finish(ServerPlayer owner,int flags,BooleanSupplier active){
        var iterator=candidates.iterator();
        while(iterator.hasNext()){
            long key=iterator.nextLong();
            if(excluded.contains(key))continue;
            cursor.set(key);
            if(level.isOutsideBuildHeight(cursor))continue;
            var chunk=level.getChunkSource().getChunkNow(cursor.getX()>>4,cursor.getZ()>>4);
            if(chunk==null)continue;
            BlockState old=chunk.getBlockState(cursor);
            if(old.isAir() || old.hasBlockEntity() || !rock(old) || !old.getFluidState().isEmpty()
                    || !level.getWorldBorder().isWithinBounds(cursor) || !level.isAreaLoaded(cursor,1))continue;
            BlockPos pos=cursor.immutable();
            Block lining=old.is(Blocks.SHROOMLIGHT) || old.is(Blocks.WARPED_FUNGUS)
                    ? Blocks.MAGMA_BLOCK : material(pos);
            if(lining==null || old.is(lining) || old.getDestroySpeed(level,pos)<0 || !level.mayInteract(owner,pos)
                    || !old.canEntityDestroy(level,pos,owner))continue;
            if(!active.getAsBoolean())return;
            if(!ForgeEventFactory.onEntityDestroyBlock(owner,pos,old)
                    || MinecraftForge.EVENT_BUS.post(new EaTerrainCut.ShearBreak(level,pos,old,owner))
                    || level.getBlockState(pos)!=old)continue;
            if(!active.getAsBoolean())return;
            // LiquidBlock.LEVEL 1..7 maps to vanilla flowing lava. No permanent source.
            var next=lining.defaultBlockState();
            if(lining==Blocks.LAVA)next=next.setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL,
                    1+Math.floorMod(net.minecraft.util.Mth.getSeed(pos),3));
            ExcaliburImpactHeat.place(level,owner,pos,old,next,flags);
        }
    }

    private static boolean rock(BlockState state){
        return state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER)
                || state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL)
                || state.is(Blocks.CALCITE) || state.is(Blocks.SMOOTH_BASALT)
                || state.is(Blocks.TUFF) || state.is(Blocks.BLACKSTONE) || state.is(Blocks.BASALT)
                || state.is(Blocks.SHROOMLIGHT) || state.is(Blocks.WARPED_FUNGUS);
    }

    private Block material(BlockPos p){
        double x=p.getX()+.5-origin.x,y=p.getY()+.5-origin.y,z=p.getZ()+.5-origin.z;
        double along=dot(spiral.axis,x,y,z);
        if(!terminal && (along<4 || along>=EaServer.BEAM_LENGTH))return null;
        double azimuth=Math.atan2(dot(spiral.up,x,y,z),dot(spiral.side,x,y,z));
        double angle=azimuth-EaSpiral.angle(spiral.phase,along,.64);
        double curl=3*angle+.17*Math.sin(along*.77+azimuth*2);
        double veins=Math.cos(curl);
        double grain=.12*Math.sin(x*2.67+z*.88+y*.73)+.09*Math.sin(y*2+x*1.13-z*2.03);
        double heat=veins+grain;
        // Never line ceilings with flowing lava. Only replace a stable floor cell,
        // with air above and a sealed, non-flammable basin below and on all sides.
        boolean floor=(terminal?y:y-along*spiral.axis.y)<-2 && level.getBlockState(p.above()).isAir();
        if(floor && heat>.10 && ExcaliburImpactHeat.canContainLava(level,p))return Blocks.LAVA;
        if(heat>.52 || Math.cos(curl+1.51)+grain*.25>.977)return Blocks.MAGMA_BLOCK;
        if(heat>-.15)return Blocks.BLACKSTONE;
        if(heat>-.56)return Blocks.SMOOTH_BASALT;
        return null;
    }
}

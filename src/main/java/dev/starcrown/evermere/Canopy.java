package dev.starcrown.evermere;

import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Late tree branches can cross chunk boundaries, even after TOP_LAYER_MODIFICATION.
 * A hidden two-stone survey mark records level and orientation for just this chunk. It also
 * works after an unfinished protochunk has been saved. No neighbor access or global cache. */
@Mod.EventBusSubscriber(modid=Evermere.ID)
public final class Canopy {
    static BlockPos survey(ChunkPos chunk, BlockPos center) {
        int x=net.minecraft.util.Mth.clamp(center.getX(),chunk.getMinBlockX()+1,chunk.getMaxBlockX()-1);
        int z=net.minecraft.util.Mth.clamp(center.getZ(),chunk.getMinBlockZ()+1,chunk.getMaxBlockZ()-1);
        return new BlockPos(x,center.getY()-13,z);
    }
    static boolean vegetation(BlockState s) {
        return s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || s.getBlock() instanceof HugeMushroomBlock
            || s.getBlock() instanceof BushBlock || s.is(Blocks.VINE) || s.is(Blocks.BEE_NEST)
            || s.is(Blocks.SUGAR_CANE) || s.is(Blocks.BAMBOO) || s.is(Blocks.HANGING_ROOTS);
    }
    @SubscribeEvent public static void finish(ChunkEvent.Load event) {
        if (!event.isNewChunk() || !(event.getLevel() instanceof ServerLevel level)
                || !(event.getChunk() instanceof LevelChunk chunk) || !chunk.hasAnyStructureReferences()) return;
        for (var entry:chunk.getAllReferences().entrySet()) {
            if (!(entry.getKey() instanceof Sanctuary)) continue;
            for(long origin:entry.getValue()) {
                ChunkPos center=new ChunkPos(origin);
                var mark=survey(chunk.getPos(),center.getMiddleBlockPosition(0));
                var pos=new BlockPos.MutableBlockPos();
                for(int y=chunk.getMinBuildHeight();y<chunk.getMaxBuildHeight()-1;y++) {
                    pos.set(mark.getX(),y,mark.getZ());
                    if (!chunk.getBlockState(pos).is(Blocks.CHISELED_DEEPSLATE)) continue;
                    var tile=chunk.getBlockState(pos.above());
                    if (!tile.is(Blocks.BLACK_GLAZED_TERRACOTTA)) continue;
                    var turn=Glyph.orientation(tile);
                    int water=y+13;
                    var anchor=center.getMiddleBlockPosition(water);
                    var repair=new ArrayList<BlockPos>();
                    chunk.findBlocks(Canopy::vegetation,(p,st)->{
                        int h=p.getY()-water;
                        if(h>=-10 && h<=48) repair.add(p.immutable());
                    });
                    for(var p:repair){
                        BlockState old=chunk.getBlockState(p);
                        BlockState desired=Shore.designAt(p.subtract(anchor),turn);
                        if(desired==null || old.getBlock()==desired.getBlock() || desired.hasBlockEntity()) continue;
                        if(old.hasBlockEntity()) continue;
                        chunk.setBlockState(p,desired,false);
                        level.getChunkSource().getLightEngine().checkBlock(p);
                    }
                    // Both marker stones are below the deepest lakebed. Return them to native stone.
                    chunk.setBlockState(pos,Blocks.STONE.defaultBlockState(),false);
                    chunk.setBlockState(pos.above(),Blocks.STONE.defaultBlockState(),false);
                    break;
                }
            }
        }
    }
}

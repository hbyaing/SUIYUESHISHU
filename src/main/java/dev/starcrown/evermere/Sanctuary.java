package dev.starcrown.evermere;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.*;
import java.util.*;

/** Look only at generator heights here. Never request a neighboring chunk from a generation worker. */
public final class Sanctuary extends Structure {
    public static final Codec<Sanctuary> CODEC=simpleCodec(Sanctuary::new);
    public Sanctuary(StructureSettings settings) { super(settings); }
    @Override protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        var g=ctx.chunkGenerator();
        int x=ctx.chunkPos().getMiddleBlockX(), z=ctx.chunkPos().getMiddleBlockZ();
        int sea=g.getSeaLevel();
        int[] bed=new int[25];
        int n=0,wet=0;
        for(int u=-2;u<=2;u++) for(int v=-2;v<=2;v++) {
            int y=g.getBaseHeight(x+u*22,z+v*22,Heightmap.Types.OCEAN_FLOOR_WG,ctx.heightAccessor(),ctx.randomState())-1;
            if(y<sea-5 || y>ctx.heightAccessor().getMaxBuildHeight()-69 || y<ctx.heightAccessor().getMinBuildHeight()+34) return Optional.empty();
            if(y<sea-1 && ++wet>5) return Optional.empty();
            bed[n++]=y;
        }
        Arrays.sort(bed);
        if(bed[24]-bed[0]>23 || bed[21]-bed[3]>14) return Optional.empty();
        int water=Math.max(sea-1,bed[12]-3);
        BlockPos anchor=new BlockPos(x,water,z);
        Rotation turn=Rotation.getRandom(ctx.random());
        return Optional.of(new GenerationStub(anchor,b -> b.addPiece(new Shore(anchor,turn))));
    }
    @Override public StructureType<?> type() { return Evermere.LAKE.get(); }
}

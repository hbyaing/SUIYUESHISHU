package dev.starcrown.evermere;

import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.*;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import java.io.*;
import java.util.zip.GZIPInputStream;

/** The saved piece owns its orientation and water level. Columns outside the irregular footprint are untouched. */
final class Shore extends StructurePiece {
    private static final int R=62, W=2*R+1, LOW=-13;
    private final BlockPos anchor;
    private final Rotation turn;
    Shore(BlockPos p,Rotation r) {
        super(Evermere.SHORE.get(),0,new BoundingBox(p.getX()-R,p.getY()-32,p.getZ()-R,p.getX()+R,p.getY()+64,p.getZ()+R));
        anchor=p;
        turn=r;
    }
    Shore(CompoundTag tag) {
        super(Evermere.SHORE.get(),tag);
        anchor=BlockPos.of(tag.getLong("LakeAnchor"));
        turn=Rotation.values()[tag.getInt("LakeRotation")&3];
    }
    @Override protected void addAdditionalSaveData(StructurePieceSerializationContext ctx,CompoundTag tag) {
        tag.putLong("LakeAnchor",anchor.asLong());
        tag.putInt("LakeRotation",turn.ordinal());
    }
    private record Column(float rim,int ground,short[] states) { }
    private record Design(BlockState[][] palette,Column[] columns) { }
    private static class Model {
        static final Design DATA=load();
        private static Design load() {
            try (var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Shore.class.getResourceAsStream("/data/starcrowndoll/evermere/shore.lake"))))) {
                if (in.readInt()!=0x4c4b3031 || in.readInt()!=W) throw new IOException("Bad Evermere asset");
                int n=in.readUnsignedShort();
                BlockState[][] palette=new BlockState[4][n];
                for(int i=0;i<n;++i) {
                    String key=in.readUTF();
                    var state=BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(),key,false).blockState();
                    for(Rotation r:Rotation.values()) palette[r.ordinal()][i]=state.rotate(r);
                }
                Column[] cols=new Column[W*W];
                for(int i=0;i<cols.length;++i) {
                    int mix=in.readUnsignedByte();
                    if(mix==255) continue;
                    int ground=in.readByte();
                    short[] values=new short[in.readUnsignedByte()];
                    for (int j=0; j<values.length; ++j) {
                        values[j]=in.readShort();
                        if (values[j]<0 || values[j]>=n) throw new IOException("Invalid state in lake column "+i);
                    }
                    cols[i]=new Column(mix/255f,ground,values);
                }
                if(in.read()!=-1) throw new IOException("Unexpected trailing data");
                return new Design(palette,cols);
            } catch(Exception e) { throw new IllegalStateException("Cannot read the lake design",e); }
        }
    }
    static BlockState designAt(BlockPos rel, Rotation turn) {
        BlockPos local=rel.rotate(Rotation.values()[(4-turn.ordinal())&3]);
        int x=local.getX(), z=local.getZ(), j=local.getY()-LOW;
        if (Math.abs(x)>R || Math.abs(z)>R || j<0) return null;
        var c=Model.DATA.columns[(x+R)*W+z+R];
        if (c==null || c.rim>0) return null;
        return j<c.states.length ? Model.DATA.palette[turn.ordinal()][c.states[j]] : Blocks.AIR.defaultBlockState();
    }
    private static void set(WorldGenLevel l,BlockPos.MutableBlockPos m,BlockState state) {
        var old=l.getBlockState(m);
        if(old==state || old.hasBlockEntity() || old.is(Blocks.BEDROCK)) return;
        l.setBlock(m,state,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
        if(state.hasProperty(LiquidBlock.LEVEL) && state.getValue(LiquidBlock.LEVEL)==8)
            l.scheduleTick(m.immutable(),state.getFluidState().getType(),5);
    }
    @Override public void postProcess(WorldGenLevel l, StructureManager sm, ChunkGenerator gen, RandomSource rand,
                                      BoundingBox clip, ChunkPos chunk, BlockPos ref) {
        Design model=Model.DATA;
        var palette=model.palette[turn.ordinal()];
        var m=new BlockPos.MutableBlockPos();
        int water=anchor.getY();
        BlockPos mark=Canopy.survey(chunk,anchor);
        Rotation inverse=Rotation.values()[(4-turn.ordinal())&3];
        for (int x=Math.max(clip.minX(),boundingBox.minX());x<=Math.min(clip.maxX(),boundingBox.maxX());x++) {
            for(int z=Math.max(clip.minZ(),boundingBox.minZ());z<=Math.min(clip.maxZ(),boundingBox.maxZ());z++) {
                BlockPos local=new BlockPos(x-anchor.getX(),0,z-anchor.getZ()).rotate(inverse);
                Column c=model.columns[(local.getX()+R)*W+local.getZ()+R];
                if (c==null) continue;
                // WORLD_SURFACE_WG may predate trees and tall grass during the final placement pass.
                int top=Math.min(l.getMaxBuildHeight()-1,boundingBox.maxY());
                while (top>water-30 && l.getBlockState(m.set(x,top,z)).isAir()) top--;
                int ground=top;
                while (ground>water-30) {
                    var b=l.getBlockState(m.set(x,ground,z));
                    if (!b.is(BlockTags.LOGS) && !b.is(BlockTags.LEAVES) && b.blocksMotion() && !b.is(Blocks.SNOW)) break;
                    ground--;
                }
                if (c.rim>0) {
                    int target=Math.round(Mth.lerp(c.rim,(float)(water+c.ground),(float)ground));
                    if (Math.abs(local.getX()-3)<=2 && local.getZ()>=44 && local.getZ()<=54) {
                        int rise=Math.max(0,(local.getZ()-48)/2);
                        target=Mth.clamp(target,water+1-rise,water+1+rise);
                    }
                    if (target==ground && c.rim>.6f) continue;
                    int high=Math.min(Math.max(top,target),boundingBox.maxY());
                    for (int y=Math.max(ground<target?ground:target-3,boundingBox.minY());y<=high;y++) {
                        BlockState b=y>target ? (y<gen.getSeaLevel()?Blocks.WATER:Blocks.AIR).defaultBlockState() :
                            (y<target-2?Blocks.STONE:y<target?Blocks.DIRT:y<gen.getSeaLevel()?Blocks.GRAVEL:Blocks.GRASS_BLOCK).defaultBlockState();
                        set(l,m.set(x,y,z),b);
                    }
                    continue;
                }
                for(int y=Math.max(ground+1,boundingBox.minY());y<water+LOW;y++) set(l,m.set(x,y,z),Blocks.STONE.defaultBlockState());
                for(int j=0;j<c.states.length;j++) set(l,m.set(x,water+LOW+j,z),palette[c.states[j]]);
                if(x==mark.getX() && z==mark.getZ()) {
                    set(l,m.set(mark),Blocks.CHISELED_DEEPSLATE.defaultBlockState());
                    set(l,m.set(mark.above()),Blocks.BLACK_GLAZED_TERRACOTTA.defaultBlockState().setValue(Glyph.FACING,turn.rotate(net.minecraft.core.Direction.NORTH)));
                }
                for(int y=water+LOW+c.states.length;y<=Math.min(top,boundingBox.maxY());y++) set(l,m.set(x,y,z),Blocks.AIR.defaultBlockState());
            }
        }
    }
}

package dev.eavfx;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.BlockEvent;

/**
 * Precompute only coordinates, never block state or permissions. All writes belong to
 * the first contact tick. A late change of direction invalidates the whole provisional path.
 */
public final class EaTerrainCut implements AutoCloseable {
    private static final TicketType<Long> TICKET=TicketType.create("starcrowndoll_ea_cut",Long::compare);
    private static final int FLAGS=Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS;
    private static final int STEP=4;
    private final long id;
    private final ServerLevel level;
    private final Vec3 origin;
    private final EaSpiral spiral;
    private final Long2ObjectLinkedOpenHashMap<Slab> plan=new Long2ObjectLinkedOpenHashMap<>();
    private final BlockPos.MutableBlockPos cursor=new BlockPos.MutableBlockPos();
    private int distance;
    private boolean closed, used, terminalPrepared;

    private static final class Slab {
        final ChunkPos chunk;
        final LongArrayList cells=new LongArrayList(512);
        final LongArrayList lip=new LongArrayList(128);
        int first=Integer.MAX_VALUE;
        int last;
        LevelChunk loaded;
        Slab(ChunkPos chunk){this.chunk=chunk;}
    }

    EaTerrainCut(long id,ServerLevel level,Vec3 origin,Vec3 axis,long seed){
        this.id=id;
        this.level=level;
        this.origin=origin;
        spiral=new EaSpiral(axis,seed);
    }

    /** A normal, cancellable Forge break. Do not recursively start area mining. */
    public static final class ShearBreak extends BlockEvent.BreakEvent {
        ShearBreak(ServerLevel level,BlockPos pos,BlockState state,ServerPlayer player) {
            super(level,pos,state,player);
        }
    }

    boolean matches(Vec3 start,Vec3 direction) {
        return !closed && start.distanceToSqr(origin)<1e-12 && direction.distanceToSqr(spiral.axis)<1e-16;
    }

    /** Half-open intervals prevent duplicates for diagonal shots and negative coordinates. */
    void prepare(int blocks) {
        int limit=Math.min(EaServer.BEAM_LENGTH,distance+blocks);
        var axis=spiral.axis;
        double ex=EaSpiral.extent(axis.x),ey=EaSpiral.extent(axis.y),ez=EaSpiral.extent(axis.z);
        while(!closed && distance<limit){
            int start=distance, end=Math.min(start+STEP,limit);
            distance=end;
            var a=origin.add(axis.scale(start));
            var b=origin.add(axis.scale(end));
            int minY=Math.max(level.getMinBuildHeight(),Mth.floor(Math.min(a.y,b.y)-ey));
            int maxY=Math.min(level.getMaxBuildHeight()-1,Mth.floor(Math.max(a.y,b.y)+ey));
            if(minY>maxY)continue;
            int minX=Mth.floor(Math.min(a.x,b.x)-ex),maxX=Mth.floor(Math.max(a.x,b.x)+ex);
            int minZ=Mth.floor(Math.min(a.z,b.z)-ez),maxZ=Mth.floor(Math.max(a.z,b.z)+ez);
            for(int y=maxY;y>=minY;y--)for(int z=minZ;z<=maxZ;z++)for(int x=minX;x<=maxX;x++){
                var shape=spiral.classify(x+.5-origin.x,y+.5-origin.y,z+.5-origin.z,start,end);
                if(shape==EaSpiral.Cell.OUTSIDE)continue;
                cursor.set(x,y,z);
                if(!level.getWorldBorder().isWithinBounds(cursor))continue;
                long key=ChunkPos.asLong(x>>4,z>>4);
                Slab slab=plan.get(key);
                if(slab==null){
                    slab=new Slab(new ChunkPos(key));
                    level.getChunkSource().addRegionTicket(TICKET,slab.chunk,0,id);
                    plan.put(key,slab);
                }
                (shape==EaSpiral.Cell.BORE ? slab.cells : slab.lip).add(cursor.asLong());
                slab.first=Math.min(slab.first,start);
                slab.last=end;
            }
        }
    }

    private boolean active(ServerPlayer player) {
        return !closed && player.isAlive() && !player.isRemoved() && !player.isSpectator()
                && player.serverLevel()==level && player.getAbilities().mayBuild;
    }

    /** Finish preparing the corridor asynchronously, before the first visible frame. */
    boolean ready(){
        if(closed)return false;
        if(distance<EaServer.BEAM_LENGTH){
            prepare(112);
            if(distance<EaServer.BEAM_LENGTH)return false;
        }
        if(!terminalPrepared){
            Vec3 c=origin.add(spiral.axis.scale(EaServer.BEAM_LENGTH));
            int r=EaServer.BLAST_RADIUS+1;
            if(c.y+r>=level.getMinBuildHeight() && c.y-r<level.getMaxBuildHeight()){
                for(int cx=Mth.floor(c.x-r)>>4;cx<=Mth.floor(c.x+r)>>4;cx++)
                    for(int cz=Mth.floor(c.z-r)>>4;cz<=Mth.floor(c.z+r)>>4;cz++){
                        var chunk=new ChunkPos(cx,cz);
                        if(plan.containsKey(chunk.toLong()) || !level.getWorldBorder().isWithinBounds(chunk))continue;
                        level.getChunkSource().addRegionTicket(TICKET,chunk,0,id);
                        plan.put(chunk.toLong(),new Slab(chunk));
                    }
            }
            terminalPrepared=true;
        }
        for(Slab s:plan.values()){
            s.loaded=level.getChunkSource().getChunkNow(s.chunk.x,s.chunk.z);
            if(s.loaded==null)return false;
        }
        return true;
    }

    /** The wide gouges are a result of contact. Air, fluids, and blocks outside the
     * travelling wind envelope cannot trigger the carve merely by being inside its plan. */
    double contact(ServerPlayer player,double front,double age){
        if(used || !active(player))return -1;
        double nearest=Double.POSITIVE_INFINITY;
        double previous=EaFrame.lengthAt((float)age-1,EaServer.BEAM_LENGTH);
        var axis=spiral.axis;
        for(Slab s:plan.values()){
            if(!active(player))return -1;
            if(s.first>front || s.first>nearest)continue;
            // Both the six-tick expansion and the ten-block taper have passed this
            // chunk. A settled section of empty air need not be scanned all over again.
            if(age>6 && previous>=s.last+10)continue;
            var chunk=s.loaded;
            for(int i=0;i<s.cells.size();i++){
                cursor.set(s.cells.getLong(i));
                double x=cursor.getX()+.5-origin.x,y=cursor.getY()+.5-origin.y,z=cursor.getZ()+.5-origin.z;
                double along=axis.x*x+axis.y*y+axis.z*z;
                if(along>front || along>=nearest)continue;
                double r=EaSpiral.windRadius(along,age,front);
                if(x*x+y*y+z*z-along*along>r*r)continue;
                var state=chunk.getBlockState(cursor);
                if(!state.isAir() && !state.liquid() && !state.getCollisionShape(level,cursor).isEmpty()
                        && state.getDestroySpeed(level,cursor)>=0 && level.getWorldBorder().isWithinBounds(cursor)
                        && level.mayInteract(player,cursor))nearest=along;
            }
        }
        return Double.isFinite(nearest)?nearest:-1;
    }

    /** Snapshot each entrance before removing anything. Testing after the preceding
     * voxel is gone would propagate a round cut all the way through and erase the grooves. */
    private void openLips() {
        Vec3 a=spiral.axis;
        var before=new BlockPos.MutableBlockPos();
        for(Slab s:plan.values()){
            for(int i=0;i<s.lip.size();i++){
                cursor.set(s.lip.getLong(i));
                if(s.loaded.getBlockState(cursor).isAir())continue;
                double x=cursor.getX()+.5,y=cursor.getY()+.5,z=cursor.getZ()+.5;
                before.set(x-a.x*1.15,y-a.y*1.15,z-a.z*1.15);
                LevelChunk source=level.getChunkSource().getChunkNow(before.getX()>>4,before.getZ()>>4);
                if(source!=null && source.getBlockState(before).isAir())s.cells.add(cursor.asLong());
            }
        }
    }

    /** Independent, one-tick terminal sphere. Never called at an intermediate wall. */
    void burst(ServerPlayer player,Vec3 centre){
        if(!active(player))return;
        int radius=EaServer.BLAST_RADIUS;
        var heat=new EaScorch(level,centre,spiral,true);
        int top=Math.min(level.getMaxBuildHeight()-1,Mth.floor(centre.y+radius));
        int bottom=Math.max(level.getMinBuildHeight(),Mth.floor(centre.y-radius));
        for(int y=top;y>=bottom;y--)for(int z=Mth.floor(centre.z-radius);z<=Mth.floor(centre.z+radius);z++){
            double dy=y+.5-centre.y,dz=z+.5-centre.z,span=radius*radius-dy*dy-dz*dz;
            if(span<0)continue;
            double dx=Math.sqrt(span);
            int first=Mth.ceil(centre.x-dx-.5), last=Mth.floor(centre.x+dx-.5);
            for(int x=first;x<=last;x++){
                if(!active(player))return;
                var slab=plan.get(ChunkPos.asLong(x>>4,z>>4));
                if(slab==null || slab.loaded==null)continue;
                cursor.set(x,y,z);
                remove(slab.loaded,player,heat);
            }
        }
        if(active(player))heat.finish(player,FLAGS,()->active(player));
    }

    private BlockState remove(LevelChunk chunk,ServerPlayer player,EaScorch heat){
        var state=chunk.getBlockState(cursor);
        if(state.isAir() || state.liquid() || !level.getWorldBorder().isWithinBounds(cursor)
                || state.getDestroySpeed(level,cursor)<0 || !level.mayInteract(player,cursor))return null;
        BlockPos pos=cursor.immutable();
        if(MinecraftForge.EVENT_BUS.post(new ShearBreak(level,pos,state,player))
                || !active(player) || chunk.getBlockState(pos)!=state){heat.exclude(pos);return null;}
        if(!level.setBlock(pos,state.getFluidState().createLegacyBlock(),FLAGS)){heat.exclude(pos);return null;}
        if(state.getFluidState().isEmpty())heat.expose(pos);
        return state;
    }

    /** Commit the channel only once. Keep the tickets until the separate endpoint blast. */
    void carve(ServerPlayer player) {
        if(used || !active(player))return;
        used=true;
        openLips();
        var heat=new EaScorch(level,origin,spiral,false);
        int bursts=0;
        for(Slab s:plan.values()){
            for(int i=0;i<s.cells.size();i++){
                if(!active(player))return;
                cursor.set(s.cells.getLong(i));
                var state=remove(s.loaded,player,heat);
                if(state==null)continue;
                if(bursts<24 && (cursor.asLong()*0x9E3779B97F4A7C15L>>>56)<4
                        && player.distanceToSqr(cursor.getX()+.5,cursor.getY()+.5,cursor.getZ()+.5)<48*48){
                    BlockPos pos=cursor.immutable();
                    var debris=new BlockParticleOption(ParticleTypes.BLOCK,state).setPos(pos);
                    level.sendParticles(debris,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,6,.27,.32,.27,.21);
                    bursts++;
                }
            }
        }
        if(active(player))heat.finish(player,FLAGS,()->active(player));
    }

    @Override public void close() {
        if(closed)return;
        closed=true;
        for(Slab s:plan.values())level.getChunkSource().removeRegionTicket(TICKET,s.chunk,0,id);
        plan.clear();
    }
}

package dev.starcrown;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.level.BlockEvent;

/** Scorch only dry natural substrate directly under a freshly excavated, supported terrace. */
public final class ExcaliburImpactHeat {
    private ExcaliburImpactHeat() {}
    private static final Direction[] SIDES = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    static BlockState material(ServerLevel level, Vec3 hit, BlockPos pos, BlockState old) {
        double x = pos.getX() + .5 - hit.x, z = pos.getZ() + .5 - hit.z;
        double r = Math.hypot(x, z);
        if (r > ExcaliburImpact.CRATER_RADIUS - 3 || !natural(old) || !old.getFluidState().isEmpty()
                || !level.getBlockState(pos.above()).isAir() || !solid(level, pos.below())) return null;
        for (Direction side : SIDES) {
            if (level.getFluidState(pos.relative(side)).is(FluidTags.WATER)) return null;
        }

        long seed = level.getSeed() ^ Mth.getSeed(BlockPos.containing(hit));
        double phase = (seed & 0xffffL) * (Math.PI * 2 / 65536);
        // Intersecting broad veins form coherent hot pockets, broken basalt and charcoal-black stone.
        double heat = .45 * Math.sin(x * .31 + z * .23 + phase)
                + .32 * Math.sin(z * .52 - x * .19 - phase)
                + .23 * Math.cos(x * .47 + z * .11 + phase * 2) + .22 * (1 - r / ExcaliburImpact.CRATER_RADIUS);
        Block result;
        if ((r <= 1.5 || heat > .72) && sealedBasin(level, pos)) result = Blocks.LAVA;
        else if (r <= 2.5 || heat > .37) result = Blocks.MAGMA_BLOCK;
        else if (heat > .16) result = Blocks.BASALT;
        else if (heat > -.14) result = Blocks.BLACKSTONE;
        else return null;
        return old.is(result) ? null : result.defaultBlockState();
    }

    private static boolean natural(BlockState state) {
        return state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER)
                || state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL);
    }

    private static boolean solid(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getFluidState().isEmpty() && !(state.getBlock() instanceof FallingBlock)
                && state.isCollisionShapeFullBlock(level, pos);
    }

    private static boolean sealedBasin(ServerLevel level, BlockPos pos) {
        if (level.getBlockState(pos.below()).isFlammable(level, pos.below(), Direction.UP)) return false;
        for (Direction side : SIDES) {
            BlockPos rim = pos.relative(side);
            BlockState state = level.getBlockState(rim);
            if (state.is(Blocks.LAVA) && state.getFluidState().isSource()) continue;
            if (!solid(level, rim) || state.isFlammable(level, rim, side.getOpposite())) return false;
        }
        return true;
    }

    /** Shared by both effects. The floor and all four sides must retain a source. */
    public static boolean canContainLava(ServerLevel level, BlockPos pos) {
        return solid(level,pos.below()) && sealedBasin(level,pos);
    }

    public static void place(ServerLevel level, ServerPlayer owner, BlockPos pos, BlockState old, BlockState lining, int flags) {
        var snapshot = BlockSnapshot.create(level.dimension(), level, pos);
        var event = new LiningPlace(snapshot, level.getBlockState(pos.below()), owner, lining);
        if (!MinecraftForge.EVENT_BUS.post(event) && level.getBlockState(pos) == old) level.setBlock(pos, lining, flags);
    }

    /** Present the planned block to claim handlers before any on-place/fluid callbacks can run. */
    public static final class LiningPlace extends BlockEvent.EntityPlaceEvent {
        private final BlockState proposed;

        LiningPlace(BlockSnapshot original, BlockState support, ServerPlayer player, BlockState proposed) {
            super(original, support, player);
            this.proposed = proposed;
        }

        @Override public BlockState getPlacedBlock() { return proposed; }
        @Override public BlockState getState() { return proposed; }
    }
}

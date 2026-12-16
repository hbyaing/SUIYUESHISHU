package dev.starcrown;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Lady of the Lake. A one-way tread at the actual fluid height, shared by both logical sides. */
@Mod.EventBusSubscriber(modid = StarcrownDoll.ID)
public final class ExcaliburLake {
    private static final VoxelShape[] TREAD = new VoxelShape[9];
    static {
        for (int i = 1; i <= 8; i++) TREAD[i] = Shapes.box(0, 0, 0, 1, i / 9f, 1);
    }

    static boolean blessed(Player p) {
        return (p.getMainHandItem().getItem() instanceof ExcaliburItem || p.getOffhandItem().getItem() instanceof ExcaliburItem)
                && p.isAlive() && !p.isSpectator() && !p.getAbilities().flying && !p.isFallFlying()
                && !p.isPassenger() && !p.isSleeping() && !p.isSwimming();
    }

    // Submerged kelp is common in oceans. Waterlogged structures keep their own collision.
    static boolean openWater(BlockState state) {
        return state.is(Blocks.WATER) || state.is(Blocks.KELP) || state.is(Blocks.KELP_PLANT)
                || state.is(Blocks.SEAGRASS) || state.is(Blocks.TALL_SEAGRASS) || state.is(Blocks.BUBBLE_COLUMN);
    }

    static double surface(BlockGetter level, BlockPos pos, BlockState state) {
        if (!openWater(state) || !level.getFluidState(pos.above()).isEmpty()) return Double.NaN;
        return pos.getY() + (double)state.getFluidState().getOwnHeight();
    }

    public static VoxelShape tread(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        var shape = state.getCollisionShape(level, pos, context);
        if (!shape.isEmpty() || state.isAir() || !(context instanceof EntityCollisionContext c)
                || !(c.getEntity() instanceof Player p) || !openWater(state) || !blessed(p)
                || !level.getFluidState(pos.above()).isEmpty()) return shape;
        var floor = TREAD[state.getFluidState().getAmount()];
        // Sneaking is the EX input. Only approach from above, or step up an adjacent current.
        if (context.isAbove(floor, pos, false) || p.onGround() && !p.isInWater()
                && pos.getY() + (double)state.getFluidState().getOwnHeight() - p.getY() <= p.maxUpStep()) return floor;
        return shape;
    }

    static boolean supported(Player p) {
        if (!blessed(p)) return false;
        var box = p.getBoundingBox();
        var level = p.level();
        var pos = new BlockPos.MutableBlockPos();
        for (int x = Mth.floor(box.minX + 1e-6); x <= Mth.floor(box.maxX - 1e-6); x++) {
            for (int z = Mth.floor(box.minZ + 1e-6); z <= Mth.floor(box.maxZ - 1e-6); z++) {
                pos.set(x, Mth.floor(box.minY), z);
                if (level.hasChunkAt(pos) && Math.abs(surface(level, pos, level.getBlockState(pos)) - box.minY) < .001) return true;
            }
        }
        return false;
    }

    // Restoring walkable collision must not turn an ordinary water landing into a damaging fall.
    @SubscribeEvent public static void land(LivingFallEvent e) {
        if (e.getEntity() instanceof Player p && supported(p)) e.setCanceled(true);
    }
}

package dev.starcrown.mixin;

import dev.starcrown.ExcaliburLake;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Scope water support to body collisions. Ray picks, projectiles and line of sight keep vanilla water. */
@Mixin(BlockCollisions.class)
public abstract class ExcaliburWaterCollision {
    @Group(name = "starcrownLake", min = 1)
    @Redirect(method = "computeNext", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;"), remap = false, require = 0)
    private VoxelShape starcrown$lake(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return ExcaliburLake.tread(state, level, pos, context);
    }

    @Group(name = "starcrownLake", min = 1)
    @Redirect(method = "computeNext", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;m_60742_(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;"), remap = false, require = 0)
    private VoxelShape starcrown$lakeSrg(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return ExcaliburLake.tread(state, level, pos, context);
    }
}

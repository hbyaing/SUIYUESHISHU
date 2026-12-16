package dev.starcrown.evermere;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import dev.starcrown.StarcrownDoll;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.*;

public final class Evermere {
    public static final String ID = StarcrownDoll.ID;
    static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ID);
    static final DeferredRegister<BlockEntityType<?>> BE = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, ID);
    static final DeferredRegister<StructureType<?>> TYPES = DeferredRegister.create(Registries.STRUCTURE_TYPE, ID);
    static final DeferredRegister<StructurePieceType> PARTS = DeferredRegister.create(Registries.STRUCTURE_PIECE, ID);
    public static final RegistryObject<StructureType<Sanctuary>> LAKE = TYPES.register("evermere", () -> () -> Sanctuary.CODEC);
    static final RegistryObject<StructurePieceType> SHORE = PARTS.register("evermere_shore", () -> (ctx, tag) -> new Shore(tag));
    public static final RegistryObject<Block> HEART = BLOCKS.register("evermere_heart", Heart::new);
    public static final RegistryObject<Block> TIDE = BLOCKS.register("evermere_tide", () -> new Glyph(1, -20, -4, 5));
    public static final RegistryObject<Block> SPRING = BLOCKS.register("evermere_spring", () -> new Glyph(2, 18, 1, -27));
    public static final RegistryObject<BlockEntityType<Reflection>> IMAGE = BE.register("evermere_reflection",
            () -> BlockEntityType.Builder.of(Reflection::new, HEART.get()).build(null));

    private Evermere() {}

    /** Called exactly once from StarcrownDoll on the existing mod bus. */
    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        BE.register(bus);
        TYPES.register(bus);
        PARTS.register(bus);
    }
    static final class Heart extends Glyph implements EntityBlock {
        Heart() { super(0,0,0,0); }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Reflection(pos,state); }
    }
    public static final class Reflection extends BlockEntity {
        Reflection(BlockPos pos, BlockState state) { super(IMAGE.get(),pos,state); }
        @Override public AABB getRenderBoundingBox() { return new AABB(worldPosition).inflate(1,3,1); }
    }
}

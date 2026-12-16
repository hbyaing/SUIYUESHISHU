package dev.starcrownqa;

import dev.starcrown.StarcrownDoll;
import dev.starcrown.evermere.Evermere;
import dev.starcrown.evermere.Glyph;
import java.util.LinkedHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("excaliburqa")
@PrefixGameTestTemplate(false)
public final class EvermereTests {
    private static void click(ServerPlayer player, BlockPos pos, BlockState snapshot, InteractionHand hand) {
        player.moveTo(pos.above(), 0, 70);
        snapshot.use(player.serverLevel(), player, hand,
            new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }

    @GameTest(template = "empty", timeoutTicks = 150)
    public static void oneOfferingPerSiteInEveryRotation(GameTestHelper h) {
        var level = h.getLevel();
        var origin = h.absolutePos(new BlockPos(6, 0, 6));
        var a = ChastityTests.player(h);
        var b = ChastityTests.player(h);
        var saved = new LinkedHashMap<BlockPos, BlockState>();
        var sword = StarcrownDoll.EXCALIBUR.get();
        try {
            for (Rotation rotation : Rotation.values()) {
                var heart = new BlockPos(origin.getX(), 280 + 6 * rotation.ordinal(), origin.getZ());
                var tide = heart.offset(new BlockPos(-20, -4, 5).rotate(rotation));
                var spring = heart.offset(new BlockPos(18, 1, -27).rotate(rotation));
                var other = heart.above(2);
                BlockPos[] locations = {heart, tide, spring, other};
                Block[] blocks = {Evermere.HEART.get(), Evermere.TIDE.get(), Evermere.SPRING.get(), Evermere.HEART.get()};
                for (int i = 0; i < locations.length; i++) {
                    saved.put(locations[i], level.getBlockState(locations[i]));
                    level.setBlockAndUpdate(locations[i], blocks[i].defaultBlockState().rotate(rotation));
                }
                h.assertTrue(level.getBlockEntity(heart) instanceof Evermere.Reflection, "altar block entity");
                var first = rotation.ordinal() % 2 == 0 ? tide : spring;
                var second = first == tide ? spring : tide;
                click(a, heart, level.getBlockState(heart), InteractionHand.MAIN_HAND);
                click(b, first, level.getBlockState(first), InteractionHand.OFF_HAND);
                h.assertTrue(level.getBlockState(heart).getValue(Glyph.PHASE) == 0, "locked and offhand ignored");
                var firstState = level.getBlockState(first);
                level.setBlockAndUpdate(first, firstState.rotate(Rotation.CLOCKWISE_90));
                click(a, first, firstState, InteractionHand.MAIN_HAND);
                h.assertTrue(level.getBlockState(heart).getValue(Glyph.PHASE) == 0, "misaligned glyph cannot activate");
                level.setBlockAndUpdate(first, firstState);
                click(a, first, firstState, InteractionHand.MAIN_HAND);
                click(a, first, firstState, InteractionHand.MAIN_HAND);
                click(b, heart, level.getBlockState(heart), InteractionHand.MAIN_HAND);
                h.assertTrue(level.getBlockState(heart).getValue(Glyph.PHASE) == (first == tide ? 1 : 2), "first bit only");
                h.assertTrue(a.getInventory().countItem(sword) == 0 && b.getInventory().countItem(sword) == 0, "no early rewards");
                click(b, second, level.getBlockState(second), InteractionHand.MAIN_HAND);
                BlockState ready = level.getBlockState(heart);
                h.assertTrue(ready.getValue(Glyph.PHASE) == 3 && level.getBlockState(tide).getValue(Glyph.PHASE) == 3
                        && level.getBlockState(spring).getValue(Glyph.PHASE) == 3, "both glyphs awaken this altar");
                h.assertTrue(level.getBlockState(other).getValue(Glyph.PHASE) == 0, "independent altar");
                for (int i = 0; i < 36; i++) a.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
                click(a, heart, ready, InteractionHand.MAIN_HAND);
                h.assertTrue(level.getBlockState(heart) == ready, "full bag leaves the offering ready");
                a.getInventory().setItem(17, ItemStack.EMPTY);
                click(a, heart, ready, InteractionHand.MAIN_HAND);
                click(b, heart, ready, InteractionHand.MAIN_HAND);
                click(a, first, firstState, InteractionHand.MAIN_HAND);
                h.assertTrue(level.getBlockState(heart).getValue(Glyph.PHASE) == 4 && a.getInventory().getItem(17).is(sword)
                        && a.getInventory().countItem(sword) == 1 && b.getInventory().countItem(sword) == 0,
                        "a stale second request cannot duplicate the gift: " + rotation);
                a.getInventory().clearContent();
            }
            h.succeed();
        } finally {
            saved.forEach(level::setBlockAndUpdate);
            ChastityTests.close(a);
            ChastityTests.close(b);
        }
    }
}

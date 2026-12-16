package dev.starcrownqa;

import dev.starcrown.AvalonItem;
import dev.starcrown.DivineSeven;
import dev.starcrown.EaSkill;
import dev.starcrown.ExcaliburItem;
import dev.starcrown.ExcaliburPower;
import dev.starcrown.ExcaliburCombat;
import dev.starcrown.ExcaliburSurge;
import dev.starcrown.ExcaliburCombat.Skill;
import dev.starcrown.ExcaliburChant;
import dev.starcrown.ExcaliburTerrain;
import dev.starcrown.StarcrownDoll;
import dev.starcrown.YuleDiligence;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.EntityMobGriefingEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("excaliburqa")
@PrefixGameTestTemplate(false)
public final class ExcaliburTests {
    private static final InteractionHand MAIN = InteractionHand.MAIN_HAND;
    private static final InteractionHand OFF = InteractionHand.OFF_HAND;
    private static final int PREPARE_TICKS = 10;
    // The server releases at 11.60 seconds, just after the spoken name.
    private static final int SPOKEN_NAME_END_TICK = 232;
    private static final int CHANT_TEST_TIMEOUT = SPOKEN_NAME_END_TICK + 20;
    private static final int IMPACT_TICK = SPOKEN_NAME_END_TICK + 16;
    private static final TicketType<Integer> WALL_FIXTURE = TicketType.create("excaliburqa_wall", Integer::compare);

    // The fixtures live at different heights because a single beam can leave the empty GameTest structure.
    private static class Arena implements AutoCloseable {
        final ServerPlayer player;
        final ItemStack sword = new ItemStack(StarcrownDoll.EXCALIBUR.get());
        final List<Entity> entities = new ArrayList<>();
        final List<BlockPos> blocks = new ArrayList<>();
        final HashSet<ChunkPos> fixtureChunks = new HashSet<>();
        Consumer<LivingAttackEvent> attackListener;
        int held;
        String firstBlock;

        Arena(GameTestHelper h, int height) {
            this(h, height, 0);
        }

        Arena(GameTestHelper h, int height, int xOffset) {
            BlockPos anchor = h.absolutePos(new BlockPos(6, 0, 6)).offset(xOffset, 0, 0);
            player = ChastityTests.playerAt(h, new BlockPos(anchor.getX(), 210 + height / 3, anchor.getZ()));
            net.minecraftforge.fml.util.ObfuscationReflectionHelper.setPrivateValue(ServerPlayer.class, player, 0, "f_8921_");
            player.setNoGravity(true);
            player.setItemInHand(MAIN, sword);
            mana(100); // existing ritual fixtures start at a full gauge
            player.setYRot(0);
            player.setXRot(0);
            // The spawn moves with the batch grid. Keep the four neighbouring
            // columns resident even if the bearer is on a chunk boundary.
            for(int dx:new int[]{-1,1})for(int dz:new int[]{-1,1})holdChunkAt(player.blockPosition().offset(dx,0,dz));
        }

        void mana(int amount) { player.getPersistentData().putInt("starcrowndoll_excalibur_mana",amount); }
        int mana() { return ExcaliburPower.mana(player); }
        void ticks(int count) {
            // Detached test players have no connection-list tick. Drive the vanilla use/cooldown clocks.
            for (int i = 0; i < count; i++) player.doTick();
        }

        void charge(int ticks) {
            sword.use(player.level(), player, MAIN);
            ticks(ticks);
            held = player.getTicksUsingItem();
            var eye = player.getEyePosition();
            var hit = player.level().clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(64)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            firstBlock = hit.getType() + " " + hit.getDirection() + " " + hit.getBlockPos() + " " + player.level().getBlockState(hit.getBlockPos());
            player.releaseUsingItem();
        }

        void sneak() {
            player.setShiftKeyDown(true);
        }

        Cow target(double x, double z) {
            Cow cow = ChastityTests.spawn(EntityType.COW, player, x, 0, z);
            cow.setNoAi(true);
            cow.setNoGravity(true);
            cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
            cow.setHealth(100);
            entities.add(cow);
            return cow;
        }

        void stone(BlockPos pos) {
            place(pos, Blocks.STONE);
        }

        void place(BlockPos pos, Block block) {
            player.serverLevel().setBlockAndUpdate(pos, block.defaultBlockState());
            blocks.add(pos);
        }

        void runway(int distance) {
            var base = player.blockPosition().below();
            for (int i = 0; i <= distance; i++) {
                BlockPos at = base.south(i);
                holdChunkAt(at.west(1));
                holdChunkAt(at.east(1));
                stone(at);
            }
        }

        // Isolate crater geometry with a half-block approach to the original test center.
        void shortApproach(GameTestHelper h, BlockPos center) {
            player.setPos(player.getX(), player.getY(), player.getZ() - .5);
            // Leave a gap only during target selection. Restore the test substrate
            // before the impact so the original heat and protection probes still apply.
            h.runAfterDelay(SPOKEN_NAME_END_TICK - 2, () -> {
                var level = player.serverLevel();
                var lip = center.south();
                var top = level.getBlockState(lip);
                var lower = level.getBlockState(lip.below());
                level.setBlock(lip, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                level.setBlock(lip.below(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                h.runAfterDelay(4, () -> {
                    level.setBlock(lip, top, Block.UPDATE_CLIENTS);
                    level.setBlock(lip.below(), lower, Block.UPDATE_CLIENTS);
                });
            });
        }

        void holdChunkAt(BlockPos pos) {
            ChunkPos chunk = new ChunkPos(pos);
            if (!fixtureChunks.add(chunk)) return;
            var source = player.serverLevel().getChunkSource();
            source.addRegionTicket(WALL_FIXTURE, chunk, 1, player.getId());
            source.getChunk(chunk.x, chunk.z, true);
        }

        List<Long> recordHitsOn(Cow target) {
            List<Long> times = new ArrayList<>();
            attackListener = event -> {
                if (event.getEntity() == target && event.getSource().getEntity() == player) {
                    times.add(player.level().getGameTime());
                }
            };
            MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, LivingAttackEvent.class, attackListener);
            return times;
        }

        ItemStack sheath() {
            ItemStack sheath = new ItemStack(StarcrownDoll.AVALON.get());
            player.setItemInHand(OFF, sheath);
            return sheath;
        }

        @Override
        public void close() {
            if (attackListener != null) MinecraftForge.EVENT_BUS.unregister(attackListener);
            for (BlockPos pos : blocks) player.serverLevel().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            for (ChunkPos chunk : fixtureChunks) player.serverLevel().getChunkSource()
                    .removeRegionTicket(WALL_FIXTURE, chunk, 1, player.getId());
            entities.forEach(Entity::discard);
            ChastityTests.close(player);
        }
    }

    private static void step(ServerPlayer p, double y, double z) {
        p.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(0, y, z));
    }

    @GameTest(template = "empty", batch = "excaliburLake")
    public static void lakeWalksAtWaterHeightAndReleasesOnStow(GameTestHelper h) {
        try (var a = new Arena(h, 246, 130)) {
            var p = a.player;
            var base = p.blockPosition().below();
            double water = base.getY() + (double)(8 / 9f);
            a.mana(0);
            for (int i = 0; i < 10; i++) {
                a.holdChunkAt(base.south(i));
                a.place(base.south(i), i == 4 ? Blocks.SEAGRASS : Blocks.WATER);
            }
            step(p, -2, 0);
            h.assertTrue(p.onGround() && Math.abs(p.getY() - water) < 1e-6, "walk at the waterline " + p.position());
            p.setSprinting(true);
            for (int i = 0; i < 25; i++) {
                step(p, -.08, .28);
                h.assertTrue(p.onGround() && Math.abs(p.getY() - water) < 1e-6, "sprint, including across seagrass " + p.position());
            }
            var at = p.position();
            var ray = p.level().clip(new ClipContext(at.add(0, 1, 0), at.add(0, -2, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
            h.assertTrue(ray.getType() == net.minecraft.world.phys.HitResult.Type.MISS, "the support must not block rays");
            h.assertTrue(p.level().getBlockState(p.blockPosition()).is(Blocks.WATER) && a.mana() == 0,
                    "no converted blocks or resource requirement");
            p.setItemInHand(MAIN, ItemStack.EMPTY);
            p.setItemInHand(OFF, a.sword);
            step(p, -.08, 0);
            h.assertTrue(p.onGround(), "support with off-hand sword");
            p.setItemInHand(OFF, ItemStack.EMPTY);
            p.getInventory().setItem(6, a.sword);
            step(p, -.8, 0);
            h.assertTrue(!p.onGround() && p.getY() < water - .7, "a sword in the pack must allow diving");
            p.setItemInHand(MAIN, a.sword);
            step(p, -.8, 0);
            h.assertTrue(!p.onGround() && p.getY() < water - 1.5, "no underwater floor on re-equip");
            h.succeed();
        }
    }

    @GameTest(template = "empty", batch = "excaliburLake")
    public static void lakeRejectsLavaFlightAndSolidFallDamageImmunity(GameTestHelper h) {
        try (var a = new Arena(h, 267, 167)) {
            var p = a.player;
            var pos = p.blockPosition().below();
            var origin = p.position();
            a.place(pos, Blocks.WATER);
            p.getAbilities().flying = true;
            step(p, -1.2, 0);
            h.assertTrue(!p.onGround(), "no floor in flight");
            p.getAbilities().flying = false;
            p.setPos(origin);
            step(p, -1.2, 0);
            p.causeFallDamage(12, 1, p.damageSources().fall());
            h.assertTrue(p.onGround() && p.getHealth() == 20, "falling onto water still cushions the landing");
            p.setPos(origin);
            a.place(pos, Blocks.LAVA);
            step(p, -1.2, 0);
            h.assertTrue(!p.onGround() && p.getY() < pos.getY(), "no lava support");
            p.setPos(origin);
            a.stone(pos);
            step(p, -.1, 0);
            p.causeFallDamage(12, 1, p.damageSources().fall());
            h.assertTrue(p.onGround() && p.getHealth() < 20, "ordinary falls onto stone must still hurt");
            h.succeed();
        }
    }

    @GameTest(template = "empty", batch = "excaliburLake")
    public static void lakeKeepsSneakCastAndDash(GameTestHelper h) {
        try (var a = new Arena(h, 258, 202)) {
            var p = a.player;
            var base = p.blockPosition().below();
            for (int i = 0; i < 10; i++) {
                a.holdChunkAt(base.south(i));
                a.place(base.south(i), Blocks.WATER);
            }
            step(p, -1, 0);
            var origin = p.position();
            a.sneak();
            step(p, -.5, 0);
            a.charge(PREPARE_TICKS);
            h.assertTrue(ExcaliburChant.activeHand(p) == MAIN && p.position().distanceToSqr(origin) < 1e-6,
                    "sneak and use starts EX without sinking " + p.position());
            a.sword.use(p.level(), p, MAIN);
            p.setShiftKeyDown(false);
            blink(a);
            step(p, -.08, 0);
            h.assertTrue(ExcaliburChant.activeHand(p) == null && p.onGround() && p.getZ() - origin.z > 6.9
                    && Math.abs(p.getY() - origin.y) < 1e-6 && a.mana() == 100, "water dash must keep its range and height");
            h.succeed();
        }
    }

    @GameTest(template = "empty", batch = "excaliburLake")
    public static void lakeUsesFlowHeightAndLeavesSubmergedCellsOpen(GameTestHelper h) {
        try (var a = new Arena(h, 255, 256)) {
            var p = a.player;
            var origin = p.position();
            var base = p.blockPosition().below();
            var flow = Blocks.WATER.defaultBlockState().setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL, 3);
            a.blocks.add(base);
            p.level().setBlock(base, flow, Block.UPDATE_CLIENTS);
            step(p, -1, 0);
            h.assertTrue(p.onGround() && Math.abs(p.getY() - base.getY() - flow.getFluidState().getOwnHeight()) < 1e-6,
                    "running water uses its own height " + p.getY());
            p.setPos(origin);
            a.place(base.above(), Blocks.WATER);
            p.setOnGround(false);
            step(p, -1.2, 0);
            h.assertTrue(!p.onGround() && p.getY() < base.getY(), "no internal floor below the top water layer");
            h.succeed();
        }
    }

    @GameTest(template = "empty", batch = "excaliburLake", timeoutTicks = IMPACT_TICK + 35)
    public static void lakeReleaseAndGoldenBlinkUseTheSurface(GameTestHelper h) {
        var a = new Arena(h, 186, -180);
        var p = a.player;
        var base = p.blockPosition().below();
        for (int z = -2; z <= 16; z++) for (int x = -2; x <= 2; x++) {
            var at = base.offset(x, 0, z);
            a.holdChunkAt(at);
            a.stone(at.below(3));
            var fill = (z == -2 || z == 16 || Math.abs(x) == 2) ? Blocks.STONE : Blocks.WATER;
            for (int i = 2; i >= 0; i--) a.place(at.below(i), fill);
        }
        step(p, -1, 0);
        Vec3 from = p.position();
        a.sneak();
        a.charge(PREPARE_TICKS);
        p.setShiftKeyDown(false);
        h.runAfterDelay(IMPACT_TICK + 4, () -> {
            try (a) {
                h.assertTrue(a.mana() == 20 && ExcaliburSurge.ready(p), "water supports full EX and activates gold");
                a.target(0, 12);
                p.setXRot(3);
                blink(a);
                step(p, -.08, 0);
                h.assertTrue(ExcaliburSurge.sweeping(p) && p.onGround() && Math.abs(p.getY() - from.y) < .0001
                        && Math.abs(p.getZ() - from.z - 10.1) < .01, "blink should land on the lake, never the bed " + p.position());
                h.succeed();
            }
        });
    }

    @GameTest(template = "empty")
    public static void standaloneTreasuryItemsAreNotRegistered(GameTestHelper h) {
        for (String path : List.of("gate_of_babylon", "chains_of_heaven")) {
            h.assertTrue(!ForgeRegistries.ITEMS.containsKey(new ResourceLocation(StarcrownDoll.ID, path)),
                    "Retired standalone treasury item must not be registered: " + path);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void eaGateAndExcaliburKeepSeparateHandState(GameTestHelper h) {
        try (Arena arena = new Arena(h, 90)) {
            ServerPlayer player = arena.player;
            ItemStack ea = new ItemStack(StarcrownDoll.EA.get());
            player.setItemInHand(OFF, ea);
            EaSkill.cycle(player, OFF);
            h.assertTrue(player.gameMode.useItem(player, player.level(), ea, OFF).consumesAction()
                            && player.getUseItem() == ea && dev.starcrown.treasury.TreasuryItems.isOnCooldown(player, dev.starcrown.treasury.TreasuryItems.Ability.GATE),
                    "Offhand Ea must open the Gate of Babylon while the main hand holds Excalibur");
            player.releaseUsingItem();
            player.setShiftKeyDown(true);
            h.assertTrue(player.gameMode.useItem(player, player.level(), arena.sword, MAIN).consumesAction()
                            && !ExcaliburItem.isConcealed(arena.sword),
                    "Main-hand Excalibur must reveal while the Gate of Babylon cools down");
            h.assertTrue(player.getMainHandItem() == arena.sword && player.getOffhandItem() == ea
                            && EaSkill.selected(ea) == EaSkill.GATE_NORMAL,
                    "Both original stacks and Ea's selected gate skill must survive");
            h.succeed();
        }
    }

    @GameTest(template = "empty")
    public static void onlyAvalonRemainsCraftable(GameTestHelper h) {
        ServerPlayer player = ChastityTests.player(h);
        try {
            var sword = new ResourceLocation(StarcrownDoll.ID, "excalibur");
            var sheath = new ResourceLocation(StarcrownDoll.ID, "avalon");
            var book = player.getRecipeBook();
            h.assertTrue(!book.contains(sword) && !book.contains(sheath), "fresh recipe book");
            ItemStack star = new ItemStack(Items.NETHER_STAR);
            player.getInventory().setItem(0, star);
            CriteriaTriggers.INVENTORY_CHANGED.trigger(player, player.getInventory(), star);
            h.assertTrue(!book.contains(sword) && book.contains(sheath), "the star only unlocks Avalon of this pair");
            var recipes = h.getLevel().getRecipeManager();
            h.assertTrue(recipes.byKey(sword).isEmpty(), "removed Excalibur recipe id");
            h.assertTrue(h.getLevel().getServer().getAdvancements().getAdvancement(
                    new ResourceLocation(StarcrownDoll.ID, "recipes/combat/excalibur")) == null, "removed unlock advancement");
            h.assertTrue(recipes.getRecipes().stream().noneMatch(r -> r.getResultItem(h.getLevel().registryAccess())
                    .is(StarcrownDoll.EXCALIBUR.get())), "no other built-in recipe grants the sword");

            assertWorkbenchResult(h, player, Items.AIR, new Item[] {
                    Items.AIR, Items.AIR, Items.NETHER_STAR,
                    Items.AIR, Items.DIAMOND_SWORD, Items.GOLD_INGOT,
                    Items.BLAZE_ROD, Items.GOLD_INGOT, Items.AIR
            });
            assertWorkbenchResult(h, player, StarcrownDoll.AVALON.get(), new Item[] {
                    Items.GOLD_INGOT, Items.LAPIS_BLOCK, Items.GOLD_INGOT,
                    Items.GOLD_INGOT, Items.NETHER_STAR, Items.GOLD_INGOT,
                    Items.GOLD_INGOT, Items.AMETHYST_SHARD, Items.GOLD_INGOT
            });
            h.succeed();
        } finally {
            ChastityTests.close(player);
        }
    }

    private static void assertWorkbenchResult(GameTestHelper h, ServerPlayer player, Item expected, Item[] ingredients) {
        var grid = new TransientCraftingContainer(player.inventoryMenu, 3, 3);
        for (int i = 0; i < ingredients.length; i++) {
            if (ingredients[i] != Items.AIR) grid.setItem(i, new ItemStack(ingredients[i]));
        }
        var level = player.serverLevel();
        var match = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level);
        if (expected == Items.AIR) {
            h.assertTrue(match.isEmpty(), "the old Excalibur pattern no longer matches");
            return;
        }
        h.assertTrue(match.isPresent(), "workbench matches " + expected);
        ItemStack result = match.orElseThrow().assemble(grid, level.registryAccess());
        h.assertTrue(result.is(expected) && result.getCount() == 1, "workbench crafts one " + expected);
    }

    @GameTest(template = "empty")
    public static void swordAndInterruptedCharge(GameTestHelper h) {
        try (Arena a = new Arena(h, 60)) {
            Cow target = a.target(0, 2);
            h.assertTrue(ExcaliburItem.isConcealed(a.sword), "new blade is concealed");
            a.ticks(25);
            a.player.attack(target);
            h.assertTrue(target.getHealth() < 100 && !a.sword.isDamaged(), "ordinary sword swing deals damage without wear");
            float before = target.getHealth();
            a.charge(ExcaliburItem.WIND_CHARGE - 1);
            h.assertTrue(before == target.getHealth() && ExcaliburItem.isConcealed(a.sword)
                    && ExcaliburCombat.remaining(a.player,Skill.LIGHT)==0, "early release consumes no charge or cooldown");
            a.sneak();

            a.charge(PREPARE_TICKS - 1);
            h.assertTrue(before == target.getHealth() && ExcaliburChant.activeHand(a.player) == null
                    && ExcaliburCombat.remaining(a.player,Skill.LIGHT)==0,
                    "an early light release cannot fire");
            h.succeed();
        }
    }

    @GameTest(template = "empty",timeoutTicks=135)
    public static void strikeAirReleasesWind(GameTestHelper h) {
        Arena a=new Arena(h,80);
        a.mana(0);
        Cow near=a.target(0,7),far=a.target(0,22),outside=a.target(0,26);
        var hits=a.recordHitsOn(near);
        a.charge(ExcaliburItem.WIND_CHARGE);
        h.assertTrue(near.getHealth()==100 && far.getHealth()==100 && hits.isEmpty(),"wind cannot hit before its front travels");
        h.assertTrue(!ExcaliburItem.isConcealed(a.sword) && ExcaliburCombat.remaining(a.player,Skill.WIND)==60
                && ExcaliburCombat.remaining(a.player,Skill.LIGHT)==0,"release opens five seconds of light and only starts the wind clock");
        h.runAfterDelay(6,()->{
            h.assertTrue(near.getHealth()==88 && far.getHealth()==100 && hits.size()==1,"near target is struck before the far one");
        });
        h.runAfterDelay(13,()->{
            h.assertTrue(near.getHealth()==88 && far.getHealth()==88 && outside.getHealth()==100 && hits.size()==1,
                    "the moving wave strikes once and stops at twenty-four blocks");
            h.assertTrue(a.mana()==5,"one reward across the whole flight");
            a.charge(ExcaliburItem.WIND_CHARGE);
            h.assertTrue(ExcaliburCombat.remaining(a.player,Skill.WIND)<60,"guards during cooldown cannot immediately fire again");
        });
        h.runAfterDelay(63,()->{
            h.assertTrue(ExcaliburCombat.remaining(a.player,Skill.WIND)==0 && !ExcaliburItem.isConcealed(a.sword),"wind recovers before veil");
        });
        h.runAfterDelay(102,()->{
            try(a) {
                a.ticks(1);
                h.assertTrue(ExcaliburItem.isConcealed(a.sword),"conceal automatically without a second action");
                h.succeed();
            }
        });
    }

    @GameTest(template="empty",timeoutTicks=45)
    public static void vortexThresholdsAndCover(GameTestHelper h) {
        var a=new Arena(h,198,81);
        var b=new Arena(h,210,99);
        Cow medium=a.target(1.87,10),large=b.target(2.64,11),behind=b.target(0,19);
        b.stone(b.player.blockPosition().offset(0,1,14));
        h.assertTrue(ExcaliburItem.windTier(11)==0 && ExcaliburItem.windTier(12)==1 && ExcaliburItem.windTier(29)==1
                && ExcaliburItem.windTier(30)==2 && ExcaliburItem.windTier(59)==2 && ExcaliburItem.windTier(60)==3,"all charge boundaries");
        a.mana(30); b.mana(30);
        a.charge(30);b.charge(60);
        h.assertTrue(a.mana()==25 && b.mana()==20,"two higher wind tiers debit on release");
        h.runAfterDelay(13,()->{
            try(a;b){
                h.assertTrue(a.mana()==40 && b.mana()==50,"higher tiers return 15 and 30 on contact");
                h.assertTrue(medium.getHealth()==84 && large.getHealth()==78 && behind.getHealth()==100,
                        "tier 2 and 3 have different reach across the axis and stop at cover "+medium.getHealth()+" / "+large.getHealth()+" / "+behind.getHealth());
                h.succeed();
            }
        });
    }

    @GameTest(template="empty")
    public static void guardFacesAndPerfectWindow(GameTestHelper h) {
        try(var a=new Arena(h,84,41);var b=new Arena(h,94,56);var rear=new Arena(h,84,75)){
            for(var arena:List.of(a,b,rear)){
                arena.mana(0);
                arena.player.setHealth(20);
                arena.sword.use(arena.player.level(),arena.player,MAIN);
            }
            Cow one=a.target(0,2),two=b.target(0,2),three=rear.target(0,-2);
            a.ticks(4);
            b.ticks(5);
            // Normal difficulty is not guaranteed in a headless game-test world.
            a.player.hurt(a.player.damageSources().mobAttack(one),10);
            b.player.hurt(b.player.damageSources().mobAttack(two),10);
            rear.player.hurt(rear.player.damageSources().mobAttack(three),10);
            h.assertTrue(a.player.getHealth()==20 && ExcaliburItem.instant(a.sword),"before 0.25s guard negates and primes");
            h.assertTrue(a.mana()==20 && b.mana()==5 && rear.mana()==0,"perfect, ordinary, rear mana "+a.mana()+"/"+b.mana()+"/"+rear.mana());
            float base=20-rear.player.getHealth();
            h.assertTrue(base>0 && Math.abs((20-b.player.getHealth())-base*.4f)<.001f && !ExcaliburItem.instant(b.sword),"normal frontal damage reduction, HP "+b.player.getHealth()+" age "+b.player.getTicksUsingItem()+" full "+ExcaliburItem.instant(b.sword));
            h.assertTrue(base>0 && !ExcaliburItem.instant(rear.sword),"rear attacks bypass the guard");
            a.player.releaseUsingItem();
            h.assertTrue(ExcaliburCombat.remaining(a.player,Skill.WIND)==60 && !ExcaliburItem.instant(a.sword),"perfect guard fires immediately on release");
            h.succeed();
        }
    }

    private static Arena surging(GameTestHelper h, int x) {
        Arena a=new Arena(h,219,x);
        a.runway(12);
        a.sneak();
        a.charge(PREPARE_TICKS);
        a.player.setShiftKeyDown(false);
        return a;
    }

    private static void blink(Arena a) {
        a.player.setSprinting(true);
        a.sword.use(a.player.level(),a.player,MAIN);
        a.player.setSprinting(false);
    }

    @GameTest(template="empty",timeoutTicks=590)
    public static void surgeEndsFifteenSecondsAfterImpact(GameTestHelper h) {
        Arena a=surging(h,187);
        h.runAfterDelay(IMPACT_TICK-2,()->h.assertTrue(!ExcaliburSurge.ready(a.player),"no blink onto terrain before detonation"));
        h.runAfterDelay(IMPACT_TICK+1,()->h.assertTrue(ExcaliburSurge.ready(a.player),"release enables the golden window"));
        h.runAfterDelay(IMPACT_TICK+299,()->{
            a.ticks(1);
            h.assertTrue(ExcaliburSurge.ready(a.player) && !ExcaliburItem.isConcealed(a.sword),
                    "one tick left, the original stack is still lit");
        });
        h.runAfterDelay(IMPACT_TICK+301,()->{
            try(a) {
                a.ticks(1);
                h.assertTrue(!ExcaliburSurge.ready(a.player) && ExcaliburItem.isConcealed(a.sword)
                        && a.mana()==20 && ExcaliburCombat.remaining(a.player,Skill.LIGHT)==0,"veil returns with the refund and the EX clock ends");
                h.succeed();
            }
        });
    }

    @GameTest(template="empty",timeoutTicks=282)
    public static void blinkRejectsUnsafeLandingsWithoutSpending(GameTestHelper h) {
        Arena a=surging(h,239);
        h.runAfterDelay(IMPACT_TICK+2,()->{
            try(a) {
                ServerPlayer p=a.player;
                Vec3 before=p.position();
                blink(a);
                h.assertTrue(before.equals(p.position()) && ExcaliburSurge.ready(p),"no auto-dash at an empty crosshair");
                a.target(0,12);
                p.setXRot(3);
                blink(a);
                h.assertTrue(before.equals(p.position()) && ExcaliburSurge.ready(p),"no blink into the void");
                BlockPos floor=p.blockPosition().offset(0,-1,10);
                a.place(floor,Blocks.MAGMA_BLOCK);
                blink(a);
                h.assertTrue(before.equals(p.position()) && ExcaliburSurge.ready(p),"no blink onto a hot crater block");
                a.stone(floor);
                a.place(p.blockPosition().offset(0,1,5),Blocks.GLASS_PANE);
                blink(a);
                h.assertTrue(before.equals(p.position()) && ExcaliburSurge.ready(p)
                        && ExcaliburCombat.remaining(p,Skill.BURST)==0,"panes block the sweep and failed blinks spend no cooldown");
                p.setItemInHand(MAIN,a.sword.copy());
                h.assertTrue(!ExcaliburSurge.ready(p),"a duplicate of the golden sword does not inherit its charge");
                h.succeed();
            }
        });
    }

    @GameTest(template="empty",timeoutTicks=340)
    public static void goldenWaveChecksArcCoverAndTravel(GameTestHelper h) {
        Arena a=surging(h,298);
        var p=a.player;
        var victims=new ArrayList<Cow>();
        var contacts=new ArrayList<Long>();
        h.runAfterDelay(IMPACT_TICK+2,()->{
            // The ultimate now excavates its route. Set up the follow-up course after impact.
            for(int x=-13;x<=13;x++)for(int z=-1;z<=37;z++) {
                var floor=p.blockPosition().offset(x,-1,z);
                a.holdChunkAt(floor);
                a.stone(floor);
            }
            var near=a.target(0,12);
            victims.add(near);
            p.setXRot(3);
            Vec3 before=p.position();
            blink(a);
            h.assertTrue(ExcaliburSurge.sweeping(p) && !ExcaliburSurge.ready(p) && !ExcaliburCombat.empowered(p)
                    && ExcaliburCombat.remaining(p,Skill.BURST)==80,"one blink replaces the regular follow-up");
            h.assertTrue(Math.abs(before.distanceTo(p.position())-10.1)<.01 && p.getZ()<near.getZ(),
                    "front-side clearance, no crossing "+p.position());
            Cow far=a.target(0,16);
            victims.add(far);
            victims.add(a.target(6,4));       // 56 degrees
            victims.add(a.target(-8,4));      // 63 degrees
            victims.add(a.target(0,-3));      // behind
            victims.add(a.target(-4,10));     // behind wall
            victims.add(a.target(0,20));      // beyond range
            victims.add(a.target(4,10));      // on the raised step
            for(int z=8;z<=12;z++)for(int x=2;x<=6;x++)a.stone(p.blockPosition().offset(x,0,z));
            victims.get(7).setPos(victims.get(7).position().add(0,1,0));
            for(int y=0;y<3;y++)for(int x=-4;x<=-1;x++)a.stone(p.blockPosition().offset(x,y,5));
            a.attackListener=ev->{
                if(ev.getEntity()==near && ev.getSource().getEntity()==p)contacts.add(p.level().getGameTime());
            };
            MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL,false,LivingAttackEvent.class,a.attackListener);
            a.charge(1);
            h.assertTrue(!ExcaliburSurge.sweeping(p) && near.getHealth()==100 && ExcaliburSurge.active(p)
                    && a.mana()==20 && ExcaliburCombat.remaining(p,Skill.WIND)==60,"instant sweep keeps gold and refund");
        });
        h.runAfterDelay(IMPACT_TICK+15,()->h.assertTrue(victims.get(0).getHealth()==68 && victims.get(1).getHealth()==100,
                "near hit precedes far hit"));
        h.runAfterDelay(IMPACT_TICK+32,()->{
            try(a) {
                var health=victims.stream().map(Cow::getHealth).toList();
                h.assertTrue(health.equals(List.of(68f,68f,68f,68f,100f,100f,68f,68f)),
                        "150 degree instant wave, cover, one step, and 24 block reach "+health);
                h.assertTrue(contacts.size()==1,"no second damage on a stationary victim");
                h.succeed();
            }
        });
    }

    @GameTest(template="empty",timeoutTicks=360)
    public static void lastMomentPressLocksOneInstantSweep(GameTestHelper h) {
        var a=surging(h,549);var p=a.player;
        h.runAfterDelay(IMPACT_TICK+2,()->{
            a.stone(p.blockPosition().offset(0,-1,10));a.target(0,12);p.setXRot(3);blink(a);
            h.assertTrue(ExcaliburSurge.sweeping(p),"a safe blink earns a follow-up");
        });
        h.runAfterDelay(IMPACT_TICK+61,()->{a.sword.use(p.level(),p,MAIN);a.ticks(1);});
        h.runAfterDelay(IMPACT_TICK+64,()->{
            try(a) {
                a.ticks(2);p.releaseUsingItem();
                h.assertTrue(ExcaliburCombat.remaining(p,Skill.WIND)==60 && !ExcaliburSurge.sweeping(p)
                        && ExcaliburSurge.active(p) && a.mana()==20,"pressing before expiry locks a free sweep");
                h.succeed();
            }
        });
    }

    @GameTest(template="empty",timeoutTicks=340)
    public static void surgeFollowupTimesOut(GameTestHelper h) {
        var a=surging(h,369);
        h.runAfterDelay(IMPACT_TICK+2,()->{
            a.stone(a.player.blockPosition().offset(0,-1,10));
            a.target(0,12);
            a.player.setXRot(3);
            blink(a);
            h.assertTrue(ExcaliburSurge.sweeping(a.player),"follow-up started");
        });
        h.runAfterDelay(IMPACT_TICK+61,()->h.assertTrue(ExcaliburSurge.sweeping(a.player),"3 second follow-up remains on tick 59"));
        h.runAfterDelay(IMPACT_TICK+63,()->{
            try(a){
                h.assertTrue(!ExcaliburSurge.sweeping(a.player) && !ExcaliburSurge.ready(a.player)
                        && ExcaliburCombat.remaining(a.player,Skill.BURST)>0,"no extra window when a sweep is missed");
                h.succeed();
            }
        });
    }

    @GameTest(template="empty")
    public static void dashStopsAtPaneAndEmpowersOneStrike(GameTestHelper h) {
        try(var a=new Arena(h,129,61);var b=new Arena(h,132,88)){
            a.mana(10);b.mana(30);
            var wall=a.player.blockPosition().offset(0,1,4);
            a.place(wall,Blocks.GLASS_PANE);
            Vec3 begin=a.player.position();
            a.player.setSprinting(true);a.sword.use(a.player.level(),a.player,MAIN);
            double moved=begin.distanceTo(a.player.position());
            h.assertTrue(moved>2.5 && moved<4.5 && a.player.level().noCollision(a.player),"body sweep stops before even a thin pane "+moved);
            h.assertTrue(ExcaliburCombat.remaining(a.player,Skill.BURST)==80 && ExcaliburCombat.remaining(a.player,Skill.WIND)==0
                    && ExcaliburCombat.empowered(a.player),"only dash is on cooldown");
            b.player.setXRot(-25);b.player.setSprinting(true);
            Vec3 old=b.player.position();
            b.sword.use(b.player.level(),b.player,MAIN);
            h.assertTrue(b.player.getY()>old.y+2.5 && Math.abs(old.distanceTo(b.player.position())-7)<.01,"free air movement follows the gaze");
            b.player.setXRot(0);
            Cow close=b.target(0,2);
            Cow inArc=b.target(0,4);
            b.ticks(20);b.player.attack(close);
            h.assertTrue(a.mana()==0 && b.mana()==40,"dash costs 10 and earns 20 only once "+a.mana()+"/"+b.mana());
            h.assertTrue(close.getHealth()<=82.1f && inArc.getHealth()==90 && !ExcaliburCombat.empowered(b.player),
                    "one follow-up on primary and nearby entities "+close.getHealth()+" / "+inArc.getHealth());
            b.player.setSprinting(true);
            b.sword.use(b.player.level(),b.player,MAIN);
            h.assertTrue(!ExcaliburCombat.empowered(b.player),"cooldown cannot refresh the empowered hit");
            h.succeed();
        }
    }

    @GameTest(template="empty")
    public static void cancelRevealedCastAndKeepWindCooldown(GameTestHelper h) {
        try (var a=new Arena(h,117,40)){
            a.charge(12);
            h.assertTrue(a.mana()==100,"full gauge remains locked through wind");
            a.sneak();
            a.charge(PREPARE_TICKS);
            h.assertTrue(ExcaliburChant.activeHand(a.player)==MAIN,"a new EX begins during wind cooldown");
            a.player.setShiftKeyDown(false);
            a.sword.use(a.player.level(),a.player,MAIN);
            h.assertTrue(ExcaliburChant.activeHand(a.player)==null && !ExcaliburItem.invoking(a.sword) && !ExcaliburItem.isConcealed(a.sword)
                && ExcaliburCombat.remaining(a.player,Skill.LIGHT)==0 && ExcaliburCombat.remaining(a.player,Skill.WIND)>0,
                "manual cancel restores a prior golden window but keeps the independent wind timer");
            h.assertTrue(a.mana()==100,"interruption cannot spend mana");
            h.succeed();
        }
    }

    @GameTest(template = "empty", timeoutTicks = IMPACT_TICK + 200)
    public static void lightBeamChecksCoverAndAllies(GameTestHelper h) {
        Arena a = new Arena(h, 100, 320);
        a.runway(64);
        try {
            a.sneak();
            Cow near = a.target(0, 4);
            Cow far = a.target(0, 54);
            Cow protectedFriend = a.target(0, 9);
            CompoundTag friends = new CompoundTag();
            friends.putBoolean(protectedFriend.getUUID().toString(), true);
            DivineSeven.settings(a.player).put("friends", friends);
            Cow behindWall = a.target(0, 60);
            Cow offAxis = a.target(4, 12);
            // Keep the cow outside the wall's collision box while its near flank remains inside the beam radius.
            Cow sideCover = a.target(2.05, 14);
            // The side wall shadows one otherwise eligible target while the central beam passes it.
            for (int z = 2; z <= 14; z++) {
                for (int y = 0; y <= 2; y++) a.stone(a.player.blockPosition().offset(1, y, z));
            }
            for (int x = -2; x <= 2; x++) {
                for (int y = 0; y <= 2; y++) a.stone(a.player.blockPosition().offset(x, y, 57));
            }
            var hitTimes = a.recordHitsOn(near);
            BlockPos wall = a.player.blockPosition().offset(0, 1, 57);
            BlockPos tiltedCore = wall.offset(0, 20, -10);
            BlockPos besideCore = tiltedCore.east(35);
            BlockPos beyondTip = wall.offset(0, 34, -16);
            for (int x = -7; x <= 7; x++) a.stone(tiltedCore.east(x));
            for (int z = 0; z <= 14; z++) a.stone(wall.east(5).south(z));
            for (BlockPos pos : List.of(wall.east(5).south(41), besideCore, beyondTip)) {
                a.holdChunkAt(pos.north().west());
                a.holdChunkAt(pos.south().east());
                a.stone(pos);
            }
            long started = a.player.level().getGameTime();
            a.charge(PREPARE_TICKS);
            h.assertTrue(ExcaliburChant.activeHand(a.player) == MAIN && !a.player.isUsingItem() && near.getHealth() == 100,
                    "releasing the button after the opening word keeps the chant and deals no early damage");
            h.runAfterDelay(IMPACT_TICK - 5, () -> {
                h.assertTrue(a.player.serverLevel().getBlockState(wall).is(Blocks.STONE),
                        "the wall stays solid until the front arrives");
                // Hold the chunks crossed by the far edge of the crater.
                var level = a.player.serverLevel();
                var initial = new StringBuilder();
                for (int z = 0; z <= 16; z++) initial.append(level.isAreaLoaded(wall.east(5).south(z), 1) ? '+' : '-');
                com.mojang.logging.LogUtils.getLogger().info("Siege wall QA: hit={}, first probe={}, loaded before test tickets={}",
                        a.firstBlock, wall.east(5), initial);
                for (BlockPos pos : BlockPos.betweenClosed(wall.offset(4, 0, -1), wall.offset(6, 0, 17))) a.holdChunkAt(pos);
            });
            h.runAfterDelay(IMPACT_TICK - 1, () -> {
                try {
                    h.assertTrue(hitTimes.equals(List.of(started + SPOKEN_NAME_END_TICK)),
                            "one automatic hit on the final spoken syllable; observed ticks since chant start: "
                                    + hitTimes.stream().map(t -> t - started).toList());
                    h.assertTrue(near.getHealth() == 60 && far.getHealth() == 60, "chant fires automatically and pierces two targets");
                    h.assertTrue(behindWall.getHealth() == 60 && sideCover.getHealth() == 100 && offAxis.getHealth() == 100,
                            "the central wall is pierced, side cover and beam width are respected: "
                                    + behindWall.getHealth() + " / " + sideCover.getHealth() + " / " + offAxis.getHealth());
                    h.assertTrue(protectedFriend.getHealth() == 100 && a.player.getHealth() == a.player.getMaxHealth(), "skips allies and caster");
                    h.assertTrue(a.player.serverLevel().isEmptyBlock(wall),
                            "the beam opens the wall before the final impact");
                    h.assertTrue(ExcaliburChant.activeHand(a.player) == null && ExcaliburCombat.remaining(a.player,Skill.LIGHT)>0,
                            "completing the chant clears the state and applies cooldown");
                } catch (Throwable failure) {
                    a.close();
                    throw failure;
                }
            });
            h.runAfterDelay(IMPACT_TICK + 2, () -> {
                try (a) {
                    var level = a.player.serverLevel();
                    h.assertTrue(level.isEmptyBlock(wall), "wall opens at the actual contact");
                    for (int x = -7; x <= 7; x++) h.assertTrue(level.isEmptyBlock(tiltedCore.east(x)), "15-block wide tilted core at " + x);
                    for (int z = 0; z <= 14; z++) {
                        BlockPos probe = wall.east(5).south(z);
                        h.assertTrue(level.isAreaLoaded(probe, 1) && level.isEmptyBlock(probe), "fifteen layers of loaded wall pierced at " + probe);
                    }
                    for (BlockPos pos : List.of(besideCore, wall.east(5).south(41)))
                        h.assertTrue(level.getBlockState(pos).is(Blocks.STONE), "outside the disk must survive " + pos + " " + level.getBlockState(pos));
                    for (BlockPos pos : List.of(beyondTip, a.player.blockPosition().offset(1, 1, 12)))
                        h.assertTrue(level.isEmptyBlock(pos), "the disk and path must clear " + pos + " " + level.getBlockState(pos));
                    h.assertTrue(behindWall.getHealth() == 60 && hitTimes.size() == 1, "pillar adds no entity damage");
                    h.succeed();
                }
            });
        } catch (Throwable e) {
            a.close();
            throw e;
        }
    }

    @GameTest(template = "empty", timeoutTicks = IMPACT_TICK + 200)
    public static void floorImpactOpensShallowCraterAtTickSixteen(GameTestHelper h) {
        Arena a = new Arena(h, -132, -320);
        a.player.setPos(a.player.getX() + .45, a.player.getY(), a.player.getZ() + .45);
        BlockPos floor = a.player.blockPosition().below(7);
        BlockPos protectedStone = floor.west(1);
        List<Long> contactBreaks = new ArrayList<>();
        long started = a.player.level().getGameTime();
        Consumer<BlockEvent.BreakEvent> protection = event -> {
            if (event.getPlayer() != a.player) return;
            if (event.getPos().equals(floor)) contactBreaks.add(a.player.level().getGameTime() - started);
            if (event.getPos().equals(protectedStone)) event.setCanceled(true);
        };
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, false, BlockEvent.BreakEvent.class, protection);
        a.place(floor, Blocks.WAXED_CUT_COPPER_SLAB);
        a.shortApproach(h, floor);
        for (BlockPos pos : List.of(floor.east(32), floor.east(32).below(), floor.west(32), floor.east(23).south(23),
                floor.west(23).north(23), floor.east(16).below(16), floor.east(16).below(17), floor.below(31), floor.below(32),
                floor.above(22), floor.above(22).east(34), protectedStone)) a.stone(pos);
        a.place(floor.north(), Blocks.OBSIDIAN);
        a.place(floor.south(), Blocks.BEDROCK);
        a.place(floor.south(2), Blocks.BARREL);
        a.sneak();
        a.player.setXRot(90);
        a.charge(PREPARE_TICKS);
        h.runAfterDelay(IMPACT_TICK + 2, () -> {
            try (a) {
                var level = a.player.serverLevel();
                h.assertTrue(contactBreaks.equals(List.of((long)IMPACT_TICK)), "exactly one break at release +16: " + contactBreaks);
                for (BlockPos pos : List.of(floor, floor.east(32), floor.east(23).south(23), floor.east(16).below(16),
                        floor.below(31), floor.above(22))) {
                    h.assertTrue(level.isEmptyBlock(pos), "off-center slab, circular lip and inward steps cut at " + pos);
                }
                for (BlockPos pos : List.of(floor.east(32).below(), floor.west(32), floor.west(23).north(23),
                        floor.east(16).below(17), floor.below(32), floor.above(22).east(34), protectedStone)) {
                    h.assertTrue(level.getBlockState(pos).is(Blocks.STONE), "outside crater, outer light or protected stone " + pos);
                }
                h.assertTrue(level.getBlockState(floor.north()).is(Blocks.OBSIDIAN)
                        && level.getBlockState(floor.south()).is(Blocks.BEDROCK)
                        && level.getBlockState(floor.south(2)).is(Blocks.BARREL), "high resistance, bedrock and containers survive");
                h.succeed();
            } finally {
                MinecraftForge.EVENT_BUS.unregister(protection);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = IMPACT_TICK + 200)
    public static void upwardLookCutsGroundProgressively(GameTestHelper h) {
        Arena a = new Arena(h, -270, 640);
        a.runway(64);
        var world = a.player.serverLevel();
        var floor = a.player.blockPosition().below();
        BlockPos ceiling = floor.above(9), early = floor.south(7), late = floor.south(46);
        BlockPos veto = floor.south(10), barrel = floor.south(15).east(), hard = floor.south(19).west();
        a.stone(ceiling);
        a.place(barrel, Blocks.BARREL);
        a.place(hard, Blocks.BEDROCK);
        // Match the 15-wide, five-high sandstone ridge in the client playback.
        List<BlockPos> ridge = new ArrayList<>();
        for (int z = 10; z < 40; z++) {
            a.holdChunkAt(floor.south(z).east(9));
            a.holdChunkAt(floor.south(z).west(9));
            int height = Math.min(5, Math.min((z - 6) / 4, (42 - z) / 3));
            for (int x = -7; x <= 7; x++) for (int y = 1; y <= height; y++) {
                BlockPos pos = floor.offset(x, y, z);
                a.place(pos, Blocks.SANDSTONE);
                ridge.add(pos);
            }
        }
        BlockPos hill = floor.south(25), crest = hill.above(9);
        List<BlockPos> outside = List.of(crest.above(), hill.west(8).above(), hill.east(8).above(), floor.south(2).east(3).above());
        outside.forEach(a::stone);
        a.stone(crest);
        var end = floor.south(64).below(25);
        a.stone(end);
        List<Long> earlyTicks = new ArrayList<>(), lateTicks = new ArrayList<>();
        long start = world.getGameTime();
        Consumer<BlockEvent.BreakEvent> listener = event -> {
            if(event.getPlayer()!=a.player)return;
            if(event.getPos().equals(veto))event.setCanceled(true);
            if(event.getPos().equals(early))earlyTicks.add(world.getGameTime()-start);
            if(event.getPos().equals(late))lateTicks.add(world.getGameTime()-start);
        };
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH,false,BlockEvent.BreakEvent.class,listener);
        a.sneak();
        a.player.setXRot(-90);
        a.charge(PREPARE_TICKS);
        // The end crater overlaps the very last rows. Check before it can mask a missed block.
        h.runAfterDelay(IMPACT_TICK - 1, () -> {
            try {
                h.assertTrue(ridge.size() == 1200 && world.getBlockState(end).is(Blocks.STONE),
                        "ridge check must precede the terminal crater");
                for (BlockPos pos : ridge) h.assertTrue(world.isEmptyBlock(pos), "sandstone left at " + pos);
                h.assertTrue(world.isEmptyBlock(hill) && world.isEmptyBlock(crest), "clear the full nine-block crest");
                for (BlockPos pos : outside) h.assertTrue(world.getBlockState(pos).is(Blocks.STONE), "outside sweep at " + pos);
            } catch (Throwable error) {
                MinecraftForge.EVENT_BUS.unregister(listener);
                a.close();
                throw error;
            }
        });
        h.runAfterDelay(IMPACT_TICK + 2, () -> {
            try (a) {
                h.assertTrue(earlyTicks.size()==1 && lateTicks.size()==1 && earlyTicks.get(0)>SPOKEN_NAME_END_TICK
                        && earlyTicks.get(0)<lateTicks.get(0) && lateTicks.get(0)<IMPACT_TICK,
                        "progressive ground contact before impact: "+earlyTicks+" then "+lateTicks);
                h.assertTrue(world.isEmptyBlock(end) && world.isEmptyBlock(early), "beam detonates at 64 blocks");
                h.assertTrue(world.getBlockState(ceiling).is(Blocks.STONE) && world.getBlockState(floor).is(Blocks.STONE)
                        && world.getBlockState(veto).is(Blocks.STONE) && world.getBlockState(barrel).is(Blocks.BARREL)
                        && world.getBlockState(hard).is(Blocks.BEDROCK), "overhead, feet, veto, container and bedrock intact");
                h.succeed();
            } finally { MinecraftForge.EVENT_BUS.unregister(listener); }
        });
    }

    @GameTest(template = "empty", timeoutTicks = IMPACT_TICK + 40)
    public static void cliffNeverBridgesToTheFarBank(GameTestHelper h) {
        Arena a = new Arena(h, -105, 840);
        a.runway(13);
        var last = a.player.blockPosition().below().south(13).below(25);
        var far = a.player.blockPosition().below().south(56);
        a.stone(last);
        a.stone(far);
        a.sneak();
        a.player.setXRot(90);
        a.charge(PREPARE_TICKS);
        h.runAfterDelay(IMPACT_TICK+2,()->{
            try(a){
                h.assertTrue(a.player.level().isEmptyBlock(last) && a.player.level().getBlockState(far).is(Blocks.STONE),
                        "looking down follows the floor to the lip without jumping the gap");
                h.succeed();
            }
        });
    }

    // Independent reference: 32 nested filled circles of integer radii 1 through 32.
    private static int expectedTerrace(int x, int z) {
        int layers = 0;
        for (int radius = 1; radius <= 32; radius++) {
            if (x * x + z * z <= radius * radius) layers++;
        }
        return layers;
    }

    @GameTest(template = "empty", batch = "excaliburInstantImpact", timeoutTicks = IMPACT_TICK + 110)
    public static void simultaneousImpactsFinishInOneTickAndLeaveSealedHeat(GameTestHelper h) {
        Arena full = new Arena(h, -180), small = new Arena(h, -180, 128);
        BlockPos floor = full.player.blockPosition().below(7), second = small.player.blockPosition().below(7);
        List<BlockPos> roof = List.of(floor.east(32).above(60), floor.north(20).above(100),
                new BlockPos(floor.getX(), full.player.level().getMaxBuildHeight() - 1, floor.getZ()));
        BlockPos outsideRoof = floor.east(33).above(100);
        for (Arena a : List.of(full, small)) {
            int radius = a == full ? 33 : 8;
            BlockPos surface = a.player.blockPosition().below(7);
            a.shortApproach(h, surface);
            for(int dx=-radius;dx<=radius+15;dx+=16)for(int dz=-radius;dz<=radius+15;dz+=16)
                a.holdChunkAt(surface.offset(dx,0,dz));
            for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
                int depth = a == full ? expectedTerrace(x, z) + 2 : 8;
                for (int layer = 0; layer < depth; layer++) {
                    BlockPos pos = surface.offset(x, -layer, z);
                    a.player.level().setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    a.blocks.add(pos);
                }
            }
            a.sneak();
            a.player.setXRot(90);
            a.charge(PREPARE_TICKS);
        }
        for (BlockPos p : roof) full.stone(p);
        full.stone(outsideRoof);
        BlockPos protectedBreak = floor.below(32), protectedPlacement = floor.east().below(32);
        var ticks = new HashSet<Long>();
        int[] counts = new int[3];
        long start = full.player.level().getGameTime();
        Consumer<BlockEvent.BreakEvent> meter = event -> {
            if (!(event instanceof ExcaliburTerrain.PillarBreak br) || event.getPlayer() != full.player && event.getPlayer() != small.player) return;
            ticks.add(event.getLevel().getLevelData().getGameTime() - start);
            if (br.isLining()) {
                if (event.getPos().equals(protectedBreak)) event.setCanceled(true);
            } else counts[event.getPlayer() == full.player ? 0 : 1]++;
        };
        Consumer<BlockEvent.EntityPlaceEvent> placement = event -> {
            if (event.getEntity() == full.player && event.getPos().equals(protectedPlacement)) {
                counts[2]++;
                event.setCanceled(true);
            }
        };
        long[] times = new long[3];
        int[] emptyByEnd = {-1};
        Consumer<TickEvent.ServerTickEvent> before = event -> {
            long age = full.player.level().getGameTime() - start;
            if (event.phase == TickEvent.Phase.START && age == IMPACT_TICK - 1) times[2] = System.nanoTime();
            if (event.phase == TickEvent.Phase.END && age == IMPACT_TICK) times[0] = System.nanoTime();
        };
        Consumer<TickEvent.ServerTickEvent> clock = event -> {
            long age = full.player.level().getGameTime() - start;
            if (event.phase == TickEvent.Phase.END && age == IMPACT_TICK) {
                times[1] = System.nanoTime();
                int cleared = 0;
                for (int x = -32; x <= 32; x++) for (int z = -32; z <= 32; z++) {
                    for (int i = 0; i < expectedTerrace(x, z); i++) if (full.player.level().isEmptyBlock(floor.offset(x, -i, z))) cleared++;
                }
                emptyByEnd[0] = cleared;
            }
        };
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, BlockEvent.BreakEvent.class, meter);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, BlockEvent.EntityPlaceEvent.class, placement);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, TickEvent.ServerTickEvent.class, before);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, TickEvent.ServerTickEvent.class, clock);
        h.runAfterDelay(IMPACT_TICK - 1, () -> {
            h.assertTrue(full.mana()==20 && small.mana()==20,"both beams launched "+full.mana()+"/"+small.mana()+" "+floor+" "+second);
            ChastityTests.equip(full.player);
            h.assertTrue(YuleDiligence.active(full.player), "caster wears the diligence doll at impact");
            h.assertTrue(counts[0] == 0 && counts[1] == 0 && full.player.level().getBlockState(floor.below(31)).is(Blocks.STONE)
                    && full.player.level().getBlockState(roof.get(2)).is(Blocks.STONE), "terrain and build-height roof intact before impact");
        });
        h.runAfterDelay(IMPACT_TICK + 80, () -> {
            try (full; small) {
                var level = full.player.serverLevel();
                int expected = 0, lava = 0, magma = 0, basalt = 0, blackstone = 0;
                for (int x = -33; x <= 33; x++) for (int z = -33; z <= 33; z++) {
                    int layers = expectedTerrace(x, z);
                    expected += layers;
                    BlockPos bottom = floor.offset(x, -layers, z);
                    var state = level.getBlockState(bottom);
                    if (state.is(Blocks.LAVA)) {
                        h.assertTrue(state.getFluidState().isSource(), "all remaining lava is contained source lava");
                        lava++;
                    } else if (state.is(Blocks.MAGMA_BLOCK)) magma++;
                    else if (state.is(Blocks.BASALT)) basalt++;
                    else if (state.is(Blocks.BLACKSTONE)) blackstone++;
                    else if (!state.is(Blocks.STONE)) h.fail("missing supported terrace at " + bottom);
                    if (!state.is(Blocks.STONE) && x * x + z * z > 29 * 29) h.fail("outside heat margin at " + bottom);
                    if (!level.getBlockState(bottom.below()).is(Blocks.STONE)) h.fail("subfloor damaged at " + bottom);
                    for (int i = 0; i < layers; i++) {
                        BlockPos p = floor.offset(x, -i, z);
                        if (!level.isEmptyBlock(p)) h.fail("obstruction or spilled fluid in excavated cavity at " + p);
                    }
                }
                for (BlockPos p : roof) h.assertTrue(level.isEmptyBlock(p), "disconnected overhead roof removed at " + p);
                h.assertTrue(level.getBlockState(outsideRoof).is(Blocks.STONE), "radius 33 roof survives");
                h.assertTrue(ticks.equals(java.util.Set.of((long)IMPACT_TICK)) && emptyByEnd[0] == expected
                        && counts[0] == expected + roof.size() && counts[1] == 17 * 17 * 8, "both entire impacts finish at +16: "
                        + ticks + "/" + emptyByEnd[0] + "/" + expected + "/" + java.util.Arrays.toString(counts));
                h.assertTrue(lava > 0 && magma > 0 && basalt > 0 && blackstone > 0, "contained source pools, magma, basalt and blackstone all present");
                YuleDiligence.flush(full.player);
                h.assertTrue(YuleDiligence.units(full.player) == 0, "crater heat grants no player building rewards");
                h.assertTrue(counts[2] == 1 && level.getBlockState(protectedBreak).is(Blocks.STONE)
                        && level.getBlockState(protectedPlacement).is(Blocks.STONE), "breaking and placement claim vetoes protect the intact substrate");
                com.mojang.logging.LogUtils.getLogger().info("Instant siege QA: crater={}, roofs={}, second={}, end-phase effects={} ms, whole server tick={} ms, lava={}, magma={}, basalt={}, blackstone={}",
                        expected, roof.size(), counts[1], (times[1] - times[0]) / 1_000_000.0, (times[1] - times[2]) / 1_000_000.0,
                        lava, magma, basalt, blackstone);
                h.succeed();
            } finally {
                MinecraftForge.EVENT_BUS.unregister(clock);
                MinecraftForge.EVENT_BUS.unregister(before);
                MinecraftForge.EVENT_BUS.unregister(placement);
                MinecraftForge.EVENT_BUS.unregister(meter);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = IMPACT_TICK + 24)
    public static void wetAndUnexcavatedColumnsReceiveNoHeat(GameTestHelper h) {
        Arena a = new Arena(h, -60, -640);
        BlockPos floor = a.player.blockPosition().below(7);
        BlockPos wet = floor.east(), empty = floor.west();
        a.shortApproach(h, floor);
        for (int x = -2; x <= 2; x++) for (int z = -1; z <= 1; z++) a.stone(floor.offset(x, 0, z));
        var waterlogged = Blocks.OAK_SLAB.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true);
        a.player.level().setBlockAndUpdate(wet, waterlogged);
        for (BlockPos pos : List.of(wet.below(31), wet.below(32), wet.below(33), empty.below(32), empty.below(33))) a.stone(pos);
        a.sneak();
        a.player.setXRot(90);
        a.charge(PREPARE_TICKS);
        h.runAfterDelay(IMPACT_TICK + 1, () -> {
            try (a) {
                var level = a.player.serverLevel();
                h.assertTrue(level.getFluidState(wet).is(net.minecraft.tags.FluidTags.WATER)
                        && level.isEmptyBlock(wet.below(31)) && level.getBlockState(wet.below(32)).is(Blocks.STONE),
                        "waterlogged material clears to water and its wet column receives no lining");
                h.assertTrue(level.isEmptyBlock(empty.below(31)) && level.getBlockState(empty.below(32)).is(Blocks.STONE),
                        "a pre-existing void above supported substrate never seeds heat");
                h.succeed();
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = IMPACT_TICK + 45)
    public static void missWindAndGriefDeniedKeepTerrain(GameTestHelper h) {
        Arena miss = new Arena(h, 240), wind = new Arena(h, 258), denied = new Arena(h, 279);
        BlockPos besideMiss = miss.player.blockPosition().offset(2, 1, 63);
        BlockPos windWall = wind.player.blockPosition().offset(0, 1, 9);
        BlockPos deniedWall = denied.player.blockPosition().offset(0, 1, 9);
        miss.stone(besideMiss);
        wind.stone(windWall);
        denied.runway(15);
        denied.stone(deniedWall);
        Consumer<EntityMobGriefingEvent> grief = event -> {
            if (event.getEntity() == denied.player) event.setResult(Event.Result.DENY);
        };
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, EntityMobGriefingEvent.class, grief);
        wind.charge(ExcaliburItem.WIND_CHARGE);
        miss.sneak();
        miss.charge(PREPARE_TICKS);
        denied.sneak();
        denied.charge(PREPARE_TICKS);
        h.runAfterDelay(IMPACT_TICK + 25, () -> {
            try (miss; wind; denied) {
                var level = miss.player.serverLevel();
                h.assertTrue(miss.mana()==100 && denied.mana()==20,"invalid release is free, valid release refunds 20");
                h.assertTrue(miss.firstBlock.startsWith("MISS ") && wind.firstBlock.startsWith("BLOCK ")
                        && denied.firstBlock.startsWith("BLOCK "), "the three rays encounter the intended fixtures");
                h.assertTrue(ExcaliburCombat.remaining(miss.player,Skill.LIGHT)==0 && !ExcaliburSurge.ready(miss.player),
                        "unsupported casts never emit a beam or spend a cooldown");
                h.assertTrue(ExcaliburCombat.remaining(denied.player,Skill.LIGHT)>0 && level.getBlockState(denied.player.blockPosition().below().south(5)).is(Blocks.STONE),
                        "grief denial protects the traveling front too");
                h.assertTrue(level.getBlockState(besideMiss).is(Blocks.STONE) && level.getBlockState(windWall).is(Blocks.STONE)
                        && level.getBlockState(deniedWall).is(Blocks.STONE), "missed EX, wind and Forge grief denial each preserve terrain");
                h.succeed();
            } finally {
                MinecraftForge.EVENT_BUS.unregister(grief);
            }
        });
    }

    @GameTest(template = "empty", batch = "excaliburTerrainDisabled", timeoutTicks = IMPACT_TICK + 45)
    public static void serverCanDisableImpactTerrain(GameTestHelper h) {
        Arena a = new Arena(h, -60);
        a.runway(24);
        BlockPos wall = a.player.blockPosition().offset(0, 1, 12);
        a.stone(wall);
        a.sneak();
        a.charge(PREPARE_TICKS);
        boolean previous = ExcaliburTerrain.CARVE.get();
        ExcaliburTerrain.CARVE.set(false);
        h.runAfterDelay(IMPACT_TICK + 25, () -> {
            try (a) {
                h.assertTrue(ExcaliburCombat.remaining(a.player,Skill.LIGHT)>0
                        && a.player.level().getBlockState(wall).is(Blocks.STONE)
                        && a.player.level().getBlockState(a.player.blockPosition().below().south(6)).is(Blocks.STONE),
                        "terrain disabled protects both the wall and the path");
                h.succeed();
            } finally {
                ExcaliburTerrain.CARVE.set(previous);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = IMPACT_TICK + 45)
    public static void departureDuringFlightCancelsQueuedTerrain(GameTestHelper h) {
        Arena logout = new Arena(h, -195), changeWorld = new Arena(h, -213);
        BlockPos first = logout.player.blockPosition().offset(0, 1, 9);
        BlockPos second = changeWorld.player.blockPosition().offset(0, 1, 9);
        logout.stone(first);
        changeWorld.stone(second);
        for (Arena arena : List.of(logout, changeWorld)) {
            arena.runway(24);
            arena.sneak();
            arena.charge(PREPARE_TICKS);
        }
        h.runAfterDelay(SPOKEN_NAME_END_TICK + 2, () -> {
            h.assertTrue(logout.mana()==20 && changeWorld.mana()==20,"both paths accepted before departure "+logout.mana()+"/"+changeWorld.mana()+" "+first+" "+second);
            MinecraftForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(logout.player));
            MinecraftForge.EVENT_BUS.post(new PlayerEvent.PlayerChangedDimensionEvent(changeWorld.player, Level.OVERWORLD, Level.NETHER));
            MinecraftForge.EVENT_BUS.post(new PlayerEvent.PlayerChangedDimensionEvent(changeWorld.player, Level.NETHER, Level.OVERWORLD));
        });
        h.runAfterDelay(IMPACT_TICK + 25, () -> {
            try (logout; changeWorld) {
                h.assertTrue(ExcaliburCombat.remaining(logout.player,Skill.LIGHT)>0
                        && ExcaliburCombat.remaining(changeWorld.player,Skill.LIGHT)>0,
                        "both players finished firing before leaving");
                h.assertTrue(logout.player.level().getBlockState(first).is(Blocks.STONE)
                        && changeWorld.player.level().getBlockState(second).is(Blocks.STONE),
                        "logout and a dimension round-trip invalidate terrain from an earlier shot");
                h.succeed();
            }
        });
    }

    @GameTest(template = "empty")
    public static void windOnlyDeflectsFrontalArrows(GameTestHelper h) {
        try (Arena a = new Arena(h, 120)) {
            a.sword.use(a.player.level(), a.player, MAIN);
            Arrow arrow = new Arrow(a.player.level(), a.player.getX(), a.player.getEyeY(), a.player.getZ() + 1);
            Cow owner = a.target(0, 5);
            arrow.setOwner(owner);
            arrow.setDeltaMovement(0, 0, -1);
            var front = new ProjectileImpactEvent(arrow, new EntityHitResult(a.player));
            MinecraftForge.EVENT_BUS.post(front);
            h.assertTrue(front.getImpactResult() == ProjectileImpactEvent.ImpactResult.SKIP_ENTITY
                    && arrow.getDeltaMovement().z > 0 && arrow.getOwner() == owner && !arrow.isRemoved(),
                    "incoming frontal arrow is turned away and keeps its owner");
            var back = new ProjectileImpactEvent(arrow, new EntityHitResult(a.player));
            MinecraftForge.EVENT_BUS.post(back);
            h.assertTrue(back.getImpactResult() == ProjectileImpactEvent.ImpactResult.DEFAULT, "rear attacks pass the guard");
            a.player.stopUsingItem();
            arrow.setDeltaMovement(0, 0, -1);
            var idle = new ProjectileImpactEvent(arrow, new EntityHitResult(a.player));
            MinecraftForge.EVENT_BUS.post(idle);
            h.assertTrue(idle.getImpactResult() == ProjectileImpactEvent.ImpactResult.DEFAULT, "idle sword does not guard");
            h.succeed();
        }
    }

    @GameTest(template = "empty", timeoutTicks = CHANT_TEST_TIMEOUT)
    public static void beamHonorsPvpAndRange(GameTestHelper h) {
        Arena a = new Arena(h, 180);
        a.runway(64);
        ServerPlayer other = ChastityTests.playerAt(h, a.player.blockPosition().offset(0, 0, 4));
        var server = a.player.serverLevel().getServer();
        boolean oldPvp = server.isPvpAllowed();
        try {
            server.setPvpAllowed(false);
            Cow inside = a.target(0, 62);
            Cow outside = a.target(0, 66);
            a.sneak();
            a.player.setYRot(90);
            a.sword.use(a.player.level(), a.player, MAIN);
            a.ticks(ExcaliburChant.PREPARE_TICKS);
            h.assertTrue(ExcaliburChant.activeHand(a.player) == MAIN, "holding starts the chant");
            a.player.setYRot(0);
            h.runAfterDelay(ExcaliburChant.DURATION + 3, () -> {
                try (a) {
                    h.assertTrue(!a.player.isUsingItem() && other.getHealth() == other.getMaxHealth()
                                    && inside.getHealth() == 60 && outside.getHealth() == 100,
                            "without releasing, fire once along the final gaze out to 64 blocks with PvP disabled");
                    a.ticks(301);
                    h.assertTrue(ExcaliburChant.activeHand(a.player) == null, "holding across the cooldown cannot repeat the chant");
                    a.player.releaseUsingItem();
                    h.assertTrue(inside.getHealth() == 60, "releasing after the automatic shot deals no second hit");
                    h.succeed();
                } finally {
                    server.setPvpAllowed(oldPvp);
                    ChastityTests.close(other);
                }
            });
        } catch (Throwable e) {
            server.setPvpAllowed(oldPvp);
            ChastityTests.close(other);
            a.close();
            throw e;
        }
    }

    @GameTest(template = "empty", timeoutTicks = CHANT_TEST_TIMEOUT)
    public static void copiedOffhandSwordCannotContinueChant(GameTestHelper h) {
        Arena a = new Arena(h, 195);
        try {
            a.sneak();
            a.player.setItemInHand(MAIN, ItemStack.EMPTY);
            a.player.setItemInHand(OFF, a.sword);
            Cow target = a.target(0, 8);
            a.sword.use(a.player.level(), a.player, OFF);
            a.ticks(ExcaliburChant.PREPARE_TICKS);
            a.player.releaseUsingItem();
            h.assertTrue(ExcaliburChant.activeHand(a.player) == OFF, "server remembers the offhand after key release");
            h.runAfterDelay(SPOKEN_NAME_END_TICK - 1, () -> {
                var viewer = ChastityTests.playerAt(h, a.player.blockPosition().offset(4, 0, 0));
                try {
                    long started = a.player.level().getGameTime() - ExcaliburChant.elapsed(a.player);
                    MinecraftForge.EVENT_BUS.post(new PlayerEvent.StartTracking(viewer, a.player));
                    h.assertTrue(hasChantPacket(viewer, a.player, started, true),
                            "late observer receives the original offhand chant and start timestamp");
                    MinecraftForge.EVENT_BUS.post(new PlayerEvent.StopTracking(viewer, a.player));
                    h.assertTrue(hasChantPacket(viewer, a.player, started, false),
                            "leaving tracking range stops the same chant for this listener");
                    a.player.setItemInHand(OFF, a.sword.copy());
                } finally {
                    ChastityTests.close(viewer);
                }
            });
            h.runAfterDelay(ExcaliburChant.DURATION + 2, () -> {
                try (a) {
                    h.assertTrue(ExcaliburChant.activeHand(a.player) == null && target.getHealth() == 100
                            && ExcaliburCombat.remaining(a.player,Skill.LIGHT)==0, "identical replacement cancels without firing or cooldown");
                    h.succeed();
                }
            });
        } catch (Throwable e) {
            a.close();
            throw e;
        }
    }

    private static boolean hasChantPacket(ServerPlayer viewer, ServerPlayer caster, long started, boolean active) {
        var channel = (io.netty.channel.embedded.EmbeddedChannel)viewer.connection.connection.channel();
        channel.runPendingTasks();
        Object outgoing;
        while ((outgoing = channel.readOutbound()) != null) {
            if (!(outgoing instanceof ClientboundCustomPayloadPacket packet)
                    || !packet.getIdentifier().equals(new ResourceLocation(StarcrownDoll.ID, "seven"))) continue;
            var buf = packet.getData();
            try {
                if (buf.readVarInt() == 13 && buf.readUUID().equals(caster.getUUID())
                        && buf.readResourceLocation().equals(caster.level().dimension().location())
                        && buf.readEnum(InteractionHand.class) == OFF && buf.readLong() == started
                        && buf.readBoolean() == active && !buf.readBoolean()) return true;
            } finally {
                buf.release();
            }
        }
        return false;
    }

    @GameTest(template = "empty", timeoutTicks = 950)
    public static void sanctuaryExpiresBeforeCooldown(GameTestHelper h) {
        Arena a = new Arena(h, 140);
        try {
            ItemStack sheath = a.sheath();
            Cow target = a.target(0, 2);
            a.sneak();
            a.player.addEffect(new MobEffectInstance(MobEffects.POISON, 80));
            a.sword.use(a.player.level(), a.player, MAIN);
            a.ticks(ExcaliburChant.PREPARE_TICKS);
            h.assertTrue(ExcaliburChant.activeHand(a.player) == MAIN, "chant active before entering Avalon");
            sheath.use(a.player.level(), a.player, OFF);
            h.assertTrue(!a.player.isUsingItem() && ExcaliburChant.activeHand(a.player) == null && AvalonItem.isSheltered(a.player),
                    "sanctuary immediately interrupts an active chant");
            h.assertTrue(!a.player.hasEffect(MobEffects.POISON) && !a.player.addEffect(new MobEffectInstance(MobEffects.WITHER, 80))
                    && a.player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 150)), "cleanses and rejects only harmful effects");
            h.assertTrue(!a.player.hurt(a.player.damageSources().generic(), 3), "sanctuary rejects incoming damage");
            a.player.attack(target);
            h.assertTrue(target.getHealth() == 100 && a.sword.use(a.player.level(), a.player, MAIN).getResult() == InteractionResult.FAIL,
                    "sanctuary prevents both sword attacks and new casts");
            h.runAtTickTime(104, () -> {
                try {
                    AvalonItem.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END,a.player));
                    h.assertTrue(ExcaliburCombat.counterReady(a.player) && ExcaliburItem.isConcealed(a.sword),"Avalon restores wind and a free counter");
                    a.player.setShiftKeyDown(false);
                    a.charge(1);
                    h.assertTrue(!ExcaliburCombat.counterReady(a.player) && ExcaliburCombat.remaining(a.player,Skill.WIND)>0,"counter is spent once on an immediate cast");
                    h.assertTrue(!AvalonItem.isSheltered(a.player) && a.player.hurt(a.player.damageSources().generic(), 3),
                            "ordinary damage resumes after five seconds");
                    h.assertTrue(sheath.use(a.player.level(), a.player, OFF).getResult() == InteractionResult.FAIL,
                            "forty-five second cooldown still blocks reactivation");
                } catch (Throwable e) {
                    a.close();
                    throw e;
                }
            });
            h.runAtTickTime(906, () -> {
                try (a) {
                    h.assertTrue(sheath.use(a.player.level(), a.player, OFF).getResult().consumesAction()
                            && AvalonItem.isSheltered(a.player), "after forty-five seconds the same bearer can activate sanctuary again");
                    h.succeed();
                }
            });
        } catch (Throwable e) {
            a.close();
            throw e;
        }
    }

    @GameTest(template = "empty")
    public static void sheathHealingIsPerBearer(GameTestHelper h) {
        try (Arena a = new Arena(h, 160)) {
            a.player.setHealth(6);
            a.sheath();
            a.player.getInventory().setItem(8, new ItemStack(StarcrownDoll.AVALON.get()));
            a.player.tickCount = 40;
            AvalonItem.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, a.player));
            h.assertTrue(a.player.getHealth() == 8, "two sheaths with the sword heal once");
            a.player.setItemInHand(MAIN, ItemStack.EMPTY);
            a.player.tickCount = 120;
            AvalonItem.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, a.player));
            h.assertTrue(a.player.getHealth() == 8, "without a sword the shorter interval does not heal");
            a.player.tickCount = 160;
            AvalonItem.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, a.player));
            h.assertTrue(a.player.getHealth() == 10, "carried sheath heals once at the longer interval");
            a.player.setItemInHand(OFF, ItemStack.EMPTY);
            a.player.getInventory().setItem(8, ItemStack.EMPTY);
            a.player.tickCount = 240;
            AvalonItem.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, a.player));
            h.assertTrue(a.player.getHealth() == 10, "dropping the last sheath ends healing");
            h.succeed();
        }
    }

    @GameTest(template = "empty")
    public static void sheathingPreservesTheOriginalBlade(GameTestHelper h) {
        try (Arena a = new Arena(h, 200)) {
            a.sneak();
            a.sword.setHoverName(Component.literal("Saber"));
            a.sword.enchant(Enchantments.SHARPNESS, 3);
            ItemStack expected = a.sword.copy();
            ItemStack sheath = new ItemStack(StarcrownDoll.AVALON.get());
            a.player.setItemInHand(MAIN, sheath);
            a.player.setItemInHand(OFF, a.sword);
            a.player.setShiftKeyDown(true);
            sheath.use(a.player.level(), a.player, MAIN);
            h.assertTrue(AvalonItem.isSheathed(sheath) && a.player.getOffhandItem().isEmpty(), "sheathing moves exactly one sword");
            // Inventory/level saves serialize the sheath before players can draw the blade again.
            sheath = ItemStack.of(sheath.save(new CompoundTag()));
            a.player.setItemInHand(MAIN, sheath);
            a.ticks(12);
            ItemStack occupied = new ItemStack(Items.APPLE, 3);
            a.player.setItemInHand(OFF, occupied);
            sheath.use(a.player.level(), a.player, MAIN);
            h.assertTrue(AvalonItem.isSheathed(sheath) && a.player.getOffhandItem() == occupied && occupied.getCount() == 3,
                    "drawing cannot overwrite an occupied offhand");
            a.player.setItemInHand(OFF, ItemStack.EMPTY);
            a.ticks(12);
            sheath.use(a.player.level(), a.player, MAIN);
            h.assertTrue(!AvalonItem.isSheathed(sheath) && ItemStack.matches(expected, a.player.getOffhandItem()),
                    "drawing restores the original name, enchantment and blade state");
            h.succeed();
        }
    }

    @GameTest(template="empty")
    public static void fullGaugeRequiredAndSpendOnSuccess(GameTestHelper h) {
        try(var a=new Arena(h,151,200);var b=new Arena(h,151,230);var c=new Arena(h,151,260)) {
            a.mana(99);a.sneak();a.charge(12);
            h.assertTrue(a.mana()==99 && !ExcaliburItem.invoking(a.sword) && !a.player.isUsingItem()
                    && ExcaliburChant.activeHand(a.player)==null,"99 cannot begin EX");
            a.player.setShiftKeyDown(false);a.mana(9);Vec3 start=a.player.position();blink(a);a.charge(60);
            h.assertTrue(start.equals(a.player.position()) && a.mana()==9 && ExcaliburItem.isConcealed(a.sword)
                    && ExcaliburCombat.remaining(a.player,Skill.BURST)==0 && ExcaliburCombat.remaining(a.player,Skill.WIND)==0,"insufficient mana keeps position and cooldowns");
            b.mana(14);b.charge(60);
            h.assertTrue(b.mana()==4,"a missed fully charged wind still costs 10");
            c.charge(60);blink(c);
            h.assertTrue(c.mana()==100 && ExcaliburCombat.empowered(c.player),"full mana is locked even on a dash");
            h.succeed();
        }
    }

    @GameTest(template="empty")
    public static void ordinaryHitsCritKillsAndReveal(GameTestHelper h) {
        try(var a=new Arena(h,195,240);var b=new Arena(h,195,265);var c=new Arena(h,195,290);var d=new Arena(h,195,315)) {
            for(var f:List.of(a,b,c,d)){f.mana(0);f.ticks(20);}
            a.player.attack(a.target(0,2));
            b.charge(12);b.player.attack(b.target(0,2));
            var low=c.target(0,2);low.setHealth(2);c.player.attack(low);
            var side=d.target(.82,2.2);
            d.player.setOnGround(false);d.player.fallDistance=2;d.player.attack(d.target(0,2));
            h.assertTrue(side.getHealth()<100,"a secondary hit precedes the critical hit");
            h.assertTrue(a.mana()==10 && b.mana()==15 && c.mana()==15 && d.mana()==15,
                    "normal/revealed/kill/critical "+a.mana()+"/"+b.mana()+"/"+c.mana()+"/"+d.mana());
            h.succeed();
        }
    }

    @GameTest(template="empty",timeoutTicks=150)
    public static void restIsBoundedAndCannotDrain(GameTestHelper h) {
        var a=new Arena(h,152,300);a.mana(27);a.ticks(1);
        h.runAfterDelay(99,()->{a.ticks(1);h.assertTrue(a.mana()==27,"no mana before five seconds");});
        h.runAfterDelay(101,()->{a.ticks(1);h.assertTrue(a.mana()==29,"two mana after rest "+a.mana());});
        h.runAfterDelay(121,()->{a.ticks(1);h.assertTrue(a.mana()==30,"cap at 30");a.mana(88);});
        h.runAfterDelay(142,()->{try(a){a.ticks(1);h.assertTrue(a.mana()==88,"never drain stored mana");h.succeed();}});
    }

    @GameTest(template="empty",timeoutTicks=595)
    public static void repeatedGoldWavesAndHeldExpiry(GameTestHelper h) {
        var a=surging(h,458);var p=a.player;var v=new ArrayList<Cow>();
        h.runAfterDelay(IMPACT_TICK+3,()->{
            for(int z=0;z<=27;z++)for(int x=-11;x<=11;x++){
                var floor=p.blockPosition().offset(x,-1,z);a.holdChunkAt(floor);a.stone(floor);
            }
            v.add(a.target(0,8));v.add(a.target(0,13));v.add(a.target(8,5));v.add(a.target(0,22));v.add(a.target(0,26));
            a.charge(5);h.assertTrue(ExcaliburCombat.remaining(p,Skill.WIND)==0,"short tap is free");
            a.charge(6);h.assertTrue(ExcaliburCombat.remaining(p,Skill.WIND)==60,"short threshold");
        });
        h.runAfterDelay(IMPACT_TICK+35,()->{
            h.assertTrue(v.get(0).getHealth()==86 && v.get(1).getHealth()==100 && v.get(2).getHealth()==100,"90 degrees 10 blocks");
            a.charge(16);h.assertTrue(ExcaliburCombat.remaining(p,Skill.WIND)<60,"cooldown cannot restart");
        });
        h.runAfterDelay(IMPACT_TICK+66,()->a.charge(16));
        h.runAfterDelay(IMPACT_TICK+98,()->h.assertTrue(v.get(1).getHealth()==76 && v.get(2).getHealth()==76 && v.get(3).getHealth()==100,"120 degrees 18 blocks"));
        h.runAfterDelay(IMPACT_TICK+129,()->a.charge(30));
        h.runAfterDelay(IMPACT_TICK+163,()->{
            h.assertTrue(v.get(3).getHealth()==68 && v.get(4).getHealth()==100,"150 degrees 24 blocks");
            h.assertTrue(ExcaliburSurge.ready(p) && a.mana()==20 && p.level().getBlockState(p.blockPosition().below().south(8)).is(Blocks.STONE),"gold, blink and terrain retained");
        });
        h.runAfterDelay(IMPACT_TICK+281,()->{a.sword.use(p.level(),p,MAIN);a.ticks(18);});
        h.runAfterDelay(IMPACT_TICK+303,()->{try(a){p.releaseUsingItem();a.ticks(1);
            h.assertTrue(!ExcaliburSurge.active(p) && ExcaliburItem.isConcealed(a.sword) && a.mana()==20 && ExcaliburCombat.remaining(p,Skill.WIND)==0,"held gold cannot become wind");h.succeed();}});
    }
}

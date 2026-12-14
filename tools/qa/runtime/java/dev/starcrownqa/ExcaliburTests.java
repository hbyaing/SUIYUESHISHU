package dev.starcrownqa;

import dev.starcrown.AvalonItem;
import dev.starcrown.DivineSeven;
import dev.starcrown.EaSkill;
import dev.starcrown.ExcaliburItem;
import dev.starcrown.ExcaliburCombat;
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
            player.setYRot(0);
            player.setXRot(0);
        }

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
    public static void netherStarUnlocksBothWorkbenchRecipes(GameTestHelper h) {
        ServerPlayer player = ChastityTests.player(h);
        try {
            var sword = new ResourceLocation(StarcrownDoll.ID, "excalibur");
            var sheath = new ResourceLocation(StarcrownDoll.ID, "avalon");
            var book = player.getRecipeBook();
            h.assertTrue(!book.contains(sword) && !book.contains(sheath), "fresh recipe book");
            ItemStack star = new ItemStack(Items.NETHER_STAR);
            player.getInventory().setItem(0, star);
            CriteriaTriggers.INVENTORY_CHANGED.trigger(player, player.getInventory(), star);
            h.assertTrue(book.contains(sword) && book.contains(sheath), "one nether star unlocks both recipes");

            assertWorkbenchResult(h, player, StarcrownDoll.EXCALIBUR.get(), new Item[] {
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
        a.charge(30);b.charge(60);
        h.runAfterDelay(13,()->{
            try(a;b){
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
            float base=20-rear.player.getHealth();
            h.assertTrue(base>0 && Math.abs((20-b.player.getHealth())-base*.4f)<.001f && !ExcaliburItem.instant(b.sword),"normal frontal damage reduction, HP "+b.player.getHealth()+" age "+b.player.getTicksUsingItem()+" full "+ExcaliburItem.instant(b.sword));
            h.assertTrue(base>0 && !ExcaliburItem.instant(rear.sword),"rear attacks bypass the guard");
            a.player.releaseUsingItem();
            h.assertTrue(ExcaliburCombat.remaining(a.player,Skill.WIND)==60 && !ExcaliburItem.instant(a.sword),"perfect guard fires immediately on release");
            h.succeed();
        }
    }

    @GameTest(template="empty")
    public static void dashStopsAtPaneAndEmpowersOneStrike(GameTestHelper h) {
        try(var a=new Arena(h,129,61);var b=new Arena(h,132,88)){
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
            a.sneak();
            a.charge(PREPARE_TICKS);
            h.assertTrue(ExcaliburChant.activeHand(a.player)==MAIN,"a new EX begins during wind cooldown");
            a.player.setShiftKeyDown(false);
            a.sword.use(a.player.level(),a.player,MAIN);
            h.assertTrue(ExcaliburChant.activeHand(a.player)==null && !ExcaliburItem.invoking(a.sword) && !ExcaliburItem.isConcealed(a.sword)
                && ExcaliburCombat.remaining(a.player,Skill.LIGHT)==0 && ExcaliburCombat.remaining(a.player,Skill.WIND)>0,
                "manual cancel restores a prior golden window but keeps the independent wind timer");
            h.succeed();
        }
    }

    @GameTest(template = "empty", timeoutTicks = IMPACT_TICK + 200)
    public static void lightBeamChecksCoverAndAllies(GameTestHelper h) {
        Arena a = new Arena(h, 100, 320);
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
            for (BlockPos pos : List.of(wall.east(5).south(33), besideCore, beyondTip)) a.stone(pos);
            long started = a.player.level().getGameTime();
            a.charge(PREPARE_TICKS);
            h.assertTrue(ExcaliburChant.activeHand(a.player) == MAIN && !a.player.isUsingItem() && near.getHealth() == 100,
                    "releasing the button after the opening word keeps the chant and deals no early damage");
            h.runAfterDelay(IMPACT_TICK - 5, () -> {
                // A detached player's 57-block shot plus 15 layers crosses the GameTest's loaded area.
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
                    h.assertTrue(behindWall.getHealth() == 100 && sideCover.getHealth() == 100 && offAxis.getHealth() == 100,
                            "solid walls, side cover and beam width are respected: "
                                    + behindWall.getHealth() + " / " + sideCover.getHealth() + " / " + offAxis.getHealth());
                    h.assertTrue(protectedFriend.getHealth() == 100 && a.player.getHealth() == a.player.getMaxHealth(), "skips allies and caster");
                    h.assertTrue(a.player.serverLevel().getBlockState(wall).is(Blocks.STONE),
                            "wall remains in place during the beam's flight");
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
                    h.assertTrue(level.getBlockState(besideCore).is(Blocks.STONE) && level.isEmptyBlock(beyondTip)
                            && level.getBlockState(wall.east(5).south(33)).is(Blocks.STONE)
                            && level.getBlockState(a.player.blockPosition().offset(1, 1, 12)).is(Blocks.STONE),
                            "upper structures clear inside the disk; outside radius and the shot path are preserved");
                    h.assertTrue(behindWall.getHealth() == 100 && hitTimes.size() == 1, "pillar adds no entity damage");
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
    public static void ceilingImpactCarvesDownward(GameTestHelper h) {
        Arena a = new Arena(h, -270, 640);
        BlockPos ceiling = a.player.blockPosition().above(8);
        for (BlockPos pos : List.of(ceiling, ceiling.above(15), ceiling.above(103), ceiling.below(25),
                ceiling.below(25).east(24), ceiling.below(34))) a.stone(pos);
        a.sneak();
        a.player.setXRot(-90);
        a.charge(PREPARE_TICKS);
        h.runAfterDelay(IMPACT_TICK + 2, () -> {
            try (a) {
                var level = a.player.serverLevel();
                h.assertTrue(level.isEmptyBlock(ceiling) && level.isEmptyBlock(ceiling.above(15)) && level.isEmptyBlock(ceiling.below(25)),
                        "a ceiling strike excavates the same horizontal disk and terraced depth");
                h.assertTrue(level.isEmptyBlock(ceiling.above(103))
                        && level.getBlockState(ceiling.below(25).east(24)).is(Blocks.STONE)
                        && level.getBlockState(ceiling.below(34)).is(Blocks.STONE), "ceiling strike clears overhead structures and respects the bottom profile");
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
                h.assertTrue(miss.firstBlock.startsWith("MISS ") && wind.firstBlock.startsWith("BLOCK ")
                        && denied.firstBlock.startsWith("BLOCK "), "the three rays encounter the intended fixtures");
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
        BlockPos wall = a.player.blockPosition().offset(0, 1, 12);
        a.stone(wall);
        a.sneak();
        a.charge(PREPARE_TICKS);
        boolean previous = ExcaliburTerrain.CARVE.get();
        ExcaliburTerrain.CARVE.set(false);
        h.runAfterDelay(IMPACT_TICK + 25, () -> {
            try (a) {
                h.assertTrue(ExcaliburCombat.remaining(a.player,Skill.LIGHT)>0
                        && a.player.level().getBlockState(wall).is(Blocks.STONE), "full cast with terrain disabled leaves the wall intact");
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
            arena.sneak();
            arena.charge(PREPARE_TICKS);
        }
        h.runAfterDelay(SPOKEN_NAME_END_TICK + 2, () -> {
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
}

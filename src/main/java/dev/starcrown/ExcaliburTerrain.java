package dev.starcrown;

import java.util.ArrayDeque;
import java.util.Deque;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;

@Mod.EventBusSubscriber(modid = StarcrownDoll.ID)
public final class ExcaliburTerrain {
    private static final ForgeConfigSpec.Builder CONFIG = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec.BooleanValue CARVE = CONFIG
            .comment("Allow Excalibur to carve the traveling beam's path, impact crater and pillar.")
            .define("excaliburImpactTerrain", true);
    private static final ForgeConfigSpec SPEC = CONFIG.build();
    private static final Deque<Impact> PENDING = new ArrayDeque<>();
    private static final float MAX_RESISTANCE = 100;

    static void registerConfig() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, SPEC, "starcrowndoll-server.toml");
    }

    private static final class Impact {
        final ServerPlayer owner;
        final ServerLevel level;
        final BlockHitResult hit;
        final ExcaliburGroundPath path;
        final Carve carve;
        double previous;
        final int due;
        boolean left;

        Impact(ServerPlayer player, ExcaliburGroundPath path) {
            owner = player;
            level = player.serverLevel();
            this.path = path;
            hit = path.impact();
            carve = new Carve(this);
            due = level.getServer().getTickCount() + ExcaliburEffects.IMPACT_DELAY_TICKS;
        }

        boolean mayCarve() {
            return !left && CARVE.get() && owner.serverLevel() == level && !owner.isRemoved()
                    && owner.isAlive() && !owner.isSpectator() && owner.getAbilities().mayBuild;
        }
    }

    static void schedule(ServerPlayer player, ExcaliburGroundPath path) {
        PENDING.addLast(new Impact(player, path));
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        int tick = event.getServer().getTickCount();
        for (int count = PENDING.size(); count > 0; count--) {
            Impact impact = PENDING.removeFirst();
            int age = ExcaliburEffects.IMPACT_DELAY_TICKS + (tick - impact.due);
            boolean contact = age >= ExcaliburEffects.IMPACT_DELAY_TICKS;
            if (!impact.mayCarve()) continue;
            if (age > 0) {
                double front = ExcaliburGroundPath.reach(age) * impact.path.length;
                if (ForgeEventFactory.getMobGriefingEvent(impact.level, impact.owner)) {
                    impact.carve.sweep(impact.previous, front);
                    if (contact && impact.level.isLoaded(impact.hit.getBlockPos())) impact.carve.apply();
                }
                impact.previous = front;
            }
            if (!contact) PENDING.addLast(impact);
        }
    }

    private static void leave(ServerPlayer player) {
        for (Impact impact : PENDING) if (impact.owner == player) impact.left = true;
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) leave(player);
    }

    @SubscribeEvent
    public static void changeWorld(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) leave(player);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        PENDING.removeIf(impact -> impact.level == level);
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        PENDING.clear();
    }

    /** Protection listeners receive a normal player break; the mod's area-mining crown can identify the skill. */
    public static final class PillarBreak extends BlockEvent.BreakEvent {
        private final boolean lining;

        PillarBreak(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer owner, boolean lining) {
            super(level, pos, state, owner);
            this.lining = lining;
        }

        public boolean isLining() { return lining; }
    }

    private static final int UPDATE_FLAGS = Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS;

    private static final class Carve {
        final Impact impact;
        final ServerLevel level;
        final Vec3 point;
        final int datum;
        final Explosion resistanceContext;
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        final LongArrayList surfaces = new LongArrayList();

        Carve(Impact impact) {
            this.impact = impact;
            level = impact.level;
            point = impact.hit.getLocation();
            datum = impact.hit.getBlockPos().getY();
            // Context for blocks with source-dependent blast resistance. Never execute an explosion.
            resistanceContext = new Explosion(level, impact.owner, point.x, point.y, point.z,
                    ExcaliburImpact.CRATER_RADIUS, false, Explosion.BlockInteraction.KEEP);
        }

        /** Only visit the slice crossed this tick. Half-open projected distances prevent
         * re-firing protection events on diagonals, including for cancelled block breaks. */
        void sweep(double from, double to) {
            var path = impact.path;
            from = Math.max(.66, from);
            if (to <= from) return;
            Vec3 a = path.core(from / path.length), b = path.core(to / path.length);
            double margin = ExcaliburGroundPath.halfWidth(to);
            int left = (int)Math.floor(Math.min(a.x, b.x) - margin), right = (int)Math.floor(Math.max(a.x, b.x) + margin);
            int near = (int)Math.floor(Math.min(a.z, b.z) - margin), far = (int)Math.floor(Math.max(a.z, b.z) + margin);
            for (int z = near; z <= far; z++) for (int x = left; x <= right; x++) {
                double dx = x + .5 - path.start.x, dz = z + .5 - path.start.z;
                double d = dx * path.forward.x + dz * path.forward.z;
                if (d <= from || d > to || d >= path.length - .5) continue;
                double side = Math.abs(dx * path.forward.z - dz * path.forward.x);
                double width = ExcaliburGroundPath.halfWidth(d);
                if (side > width) continue;
                double cross = Math.sqrt(1 - side * side / (width * width));
                int surface = datum;
                cursor.set(x, surface, z);
                if (!level.getWorldBorder().isWithinBounds(cursor) || !level.isAreaLoaded(cursor, 1)) continue;
                int bottom = Math.max(level.getMinBuildHeight(), d <= 2 ? surface + 1 : surface - (int)(2.15 * cross));
                // Keep a broad base even at the banks, with a rounded crown above.
                double crest = ExcaliburGroundPath.SHOULDER_HEIGHT
                        + (ExcaliburGroundPath.CREST_HEIGHT - ExcaliburGroundPath.SHOULDER_HEIGHT) * cross;
                int height = (int)Math.round(3 + (crest - 3) * ExcaliburGroundPath.expansion(d));
                int top = Math.min(level.getMaxBuildHeight() - 1, surface + height);
                for (int y = top; y >= bottom; y--) {
                    cursor.set(x, y, z);
                    BlockState state = level.getBlockState(cursor);
                    if (!state.isAir() && !state.liquid() && mayChange(cursor, state, false))
                        level.setBlock(cursor, state.getFluidState().createLegacyBlock(), UPDATE_FLAGS);
                }
            }
        }

        void apply() {
            int radius = ExcaliburImpact.CRATER_RADIUS;
            int minX = (int)Math.floor(point.x - radius), maxX = (int)Math.floor(point.x + radius);
            int minZ = (int)Math.floor(point.z - radius), maxZ = (int)Math.floor(point.z + radius);
            for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
                for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                    LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk != null) clearChunk(chunk, cx << 4, cz << 4);
                }
            }
            for (int i = 0; i < surfaces.size(); i++) {
                BlockPos surface = BlockPos.of(surfaces.getLong(i));
                BlockState state = level.getBlockState(surface);
                BlockState lining = ExcaliburImpactHeat.material(level, point, surface, state);
                if (lining != null && mayChange(surface, state, true)) {
                    ExcaliburImpactHeat.place(level, impact.owner, surface, state, lining, UPDATE_FLAGS);
                }
            }
        }

        private void clearChunk(LevelChunk chunk, int originX, int originZ) {
            int[] bottom = new int[256];
            boolean[] wet = new boolean[256];
            for (int localZ = 0; localZ < 16; localZ++) for (int localX = 0; localX < 16; localX++) {
                int x = originX + localX, z = originZ + localZ;
                int layers = ExcaliburImpact.craterLayers(x + .5 - point.x, z + .5 - point.z);
                cursor.set(x, datum, z);
                // Neighbour shape updates should also stay in the loaded area.
                bottom[localZ * 16 + localX] = layers > 0 && level.getWorldBorder().isWithinBounds(cursor)
                        && level.isAreaLoaded(cursor, 1) ? datum - layers + 1 : Integer.MAX_VALUE;
            }
            int minSection = level.getSectionIndex(Math.max(level.getMinBuildHeight(), datum - ExcaliburImpact.CRATER_DEPTH + 1));
            // The real build height and nonempty section palette define the upward limit, including detached roofs.
            for (int index = chunk.getHighestFilledSectionIndex(); index >= minSection; index--) {
                var section = chunk.getSection(index);
                if (section.hasOnlyAir()) continue;
                int baseY = level.getSectionYFromSectionIndex(index) << 4;
                for (int column = 0; column < 256; column++) {
                    if (bottom[column] > baseY + 15) continue;
                    int localX = column & 15, localZ = column >> 4;
                    int minY = Math.max(baseY, bottom[column]);
                    for (int y = baseY + 15; y >= minY; y--) {
                        BlockState state = section.getBlockState(localX, y & 15, localZ);
                        if (state.isAir()) continue;
                        var fluid = state.getFluidState();
                        if (!fluid.isEmpty()) wet[column] = true;
                        if (state.liquid()) continue;
                        cursor.set(originX + localX, y, originZ + localZ);
                        if (!mayChange(cursor, state, false)) continue;
                        // Standard world writes maintain heightmaps, lighting, neighbours and batched section packets.
                        if (level.setBlock(cursor, fluid.createLegacyBlock(), UPDATE_FLAGS)
                                && y == bottom[column] && y > level.getMinBuildHeight() && !wet[column]) {
                            surfaces.add(cursor.below().asLong());
                        }
                    }
                }
            }
        }

        private boolean mayChange(BlockPos pos, BlockState state, boolean lining) {
            ServerPlayer player = impact.owner;
            if (state.hasBlockEntity() || state.getDestroySpeed(level, pos) < 0
                    || state.getExplosionResistance(level, pos, resistanceContext) >= MAX_RESISTANCE
                    || !level.mayInteract(player, pos) || !state.canEntityDestroy(level, pos, player)) return false;
            BlockPos location = pos.immutable();
            return ForgeEventFactory.onEntityDestroyBlock(player, location, state)
                    && !MinecraftForge.EVENT_BUS.post(new PillarBreak(level, location, state, player, lining))
                    && level.getBlockState(pos) == state;
        }
    }
}

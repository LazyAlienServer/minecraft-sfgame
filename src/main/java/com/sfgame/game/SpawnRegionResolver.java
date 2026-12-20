package com.sfgame.game;

import com.sfgame.data.ArenaPosition;
import com.sfgame.data.BoxCaptureRegion;
import com.sfgame.data.CaptureRegion;
import com.sfgame.data.SpawnTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Picks a random ground-level position inside a configured spawn region. */
public final class SpawnRegionResolver {
    private static final int FULL_SCAN_COLUMNS = 256;
    private static final int RANDOM_COLUMN_ATTEMPTS = 64;

    private SpawnRegionResolver() {
    }

    @Nullable
    public static ArenaPosition random(MinecraftServer server, @Nullable CaptureRegion region) {
        if (server == null || region == null) return null;
        ServerLevel level = level(server, region.dimension());
        if (level == null) return null;
        return random(region, level.getRandom(), new LevelColumnView(level));
    }

    /**
     * Resolves one spawn from a target pool. Target order is shuffled so dots
     * and regions share the same random priority; a region with no standable
     * column falls through to the remaining targets across all configured
     * dimensions instead of failing the whole respawn.
     */
    @Nullable
    public static ArenaPosition resolve(MinecraftServer server, List<SpawnTarget> targets) {
        return resolve(targets, target -> {
            if (target.isDot()) {
                ArenaPosition dot = target.dot();
                return server == null || level(server, dot.dimension()) != null ? dot : null;
            }
            return random(server, target.region());
        });
    }

    @Nullable
    static ArenaPosition resolve(List<SpawnTarget> targets, TargetSampler sampler) {
        if (targets == null || targets.isEmpty()) return null;
        List<SpawnTarget> order = new ArrayList<>(targets);
        Collections.shuffle(order, java.util.concurrent.ThreadLocalRandom.current());
        for (SpawnTarget target : order) {
            ArenaPosition resolved = sampler.sample(target);
            if (resolved != null) return resolved;
        }
        return null;
    }

    @FunctionalInterface
    interface TargetSampler {
        @Nullable
        ArenaPosition sample(SpawnTarget target);
    }

    /**
     * First free y above the highest motion-blocking, non-leaf block in the
     * column. Scans real blocks so the chunk is loaded first: {@code
     * Level#getHeight} returns {@code minBuildHeight} (-64) for unloaded
     * chunks, which teleported spawn-region respawns far below the map.
     */
    public static int surface(ServerLevel level, int x, int z) {
        return globalSurface(new LevelColumnView(level), x, z);
    }

    private static int globalSurface(ColumnView view, int x, int z) {
        for (int y = view.maxBuildY() - 1; y >= view.minBuildY(); y--) {
            if (view.floor(x, y, z)) return y + 1;
        }
        return view.minBuildY();
    }

    /**
     * Standable player feet y within the selected height slice (inclusive
     * block Y range), or null when the column has no two-block-tall room
     * (wall, pillar, low ceiling). Picks the highest open cell resting on a
     * floor inside the slice, so roofs above the selection are ignored. A
     * solid slice (for example a 1-block-tall floor selection) stands on the
     * slice top only if the player fits there; an air-only slice stays inside
     * the slice. Unbounded regions keep the legacy whole-column surface.
     */
    @Nullable
    static Integer columnSpawnY(ColumnView view, int x, int z, @Nullable Integer minY, @Nullable Integer maxY) {
        if (minY == null) {
            int surface = globalSurface(view, x, z);
            return hasPlayerClearance(view, x, surface, z) ? surface : null;
        }
        int bottom = Math.max(minY, view.minBuildY());
        int top = Math.min(maxY, view.maxBuildY() - 1);
        if (top < bottom) return null;
        boolean hasOpenCell = false;
        for (int y = top; y >= bottom; y--) {
            if (view.blocking(x, y, z)) continue;
            hasOpenCell = true;
            if (y > view.minBuildY() && view.floor(x, y - 1, z)
                    && hasPlayerClearance(view, x, y, z)) {
                return y;
            }
        }
        int candidate = hasOpenCell ? bottom : top + 1;
        return hasPlayerClearance(view, x, candidate, z) ? candidate : null;
    }

    private static boolean hasPlayerClearance(ColumnView view, int x, int y, int z) {
        return y >= view.minBuildY() && y + 1 < view.maxBuildY()
                && !view.blocking(x, y, z) && !view.blocking(x, y + 1, z);
    }

    @Nullable
    static ArenaPosition random(BoxCaptureRegion region, RandomSource random, ColumnView view) {
        return random((CaptureRegion) region, random, view);
    }

    @Nullable
    static ArenaPosition random(CaptureRegion region, RandomSource random, ColumnView view) {
        return random(region, random, (x, z, minY, maxY) -> columnSpawnY(view, x, z, minY, maxY));
    }

    @Nullable
    static ArenaPosition random(BoxCaptureRegion region, RandomSource random, ColumnSpawner columns) {
        return random((CaptureRegion) region, random, columns);
    }

    @Nullable
    static ArenaPosition random(CaptureRegion region, RandomSource random, ColumnSpawner columns) {
        int minX = Mth.floor(region.minBoundX());
        int maxX = Mth.floor(region.maxBoundX());
        int minZ = Mth.floor(region.minBoundZ());
        int maxZ = Mth.floor(region.maxBoundZ());
        if (maxX < minX || maxZ < minZ) return null;
        int spanX = maxX - minX + 1;
        int spanZ = maxZ - minZ + 1;
        long totalColumns = (long) spanX * spanZ;
        if (totalColumns <= FULL_SCAN_COLUMNS) {
            int total = (int) totalColumns;
            int start = random.nextInt(total);
            for (int i = 0; i < total; i++) {
                int index = (start + i) % total;
                int x = minX + index % spanX;
                int z = minZ + index / spanX;
                Integer y = columns.spawnY(x, z, region.minY(), region.maxY());
                if (y != null) return spawnAt(region, random, x, z, y);
            }
            return null;
        }
        for (int attempt = 0; attempt < RANDOM_COLUMN_ATTEMPTS; attempt++) {
            int x = minX + random.nextInt(spanX);
            int z = minZ + random.nextInt(spanZ);
            Integer y = columns.spawnY(x, z, region.minY(), region.maxY());
            if (y != null) return spawnAt(region, random, x, z, y);
        }
        return null;
    }

    private static ArenaPosition spawnAt(CaptureRegion region, RandomSource random, int x, int z, int y) {
        return new ArenaPosition(region.dimension(), x + 0.5, y, z + 0.5, random.nextFloat() * 360.0F, 0.0F);
    }

    @Nullable
    public static ServerLevel level(MinecraftServer server, String dimension) {
        ResourceLocation id = ResourceLocation.tryParse(dimension);
        return id == null ? null
                : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    interface ColumnView {
        int minBuildY();

        int maxBuildY();

        /** True when a player would collide with the cell or it contains fluid. */
        boolean blocking(int x, int y, int z);

        /** True when the cell supports standing; leaves are ignored like the heightmap. */
        boolean floor(int x, int y, int z);
    }

    @FunctionalInterface
    interface ColumnSpawner {
        @Nullable
        Integer spawnY(int x, int z, @Nullable Integer minY, @Nullable Integer maxY);
    }

    private static final class LevelColumnView implements ColumnView {
        private final ServerLevel level;
        private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        LevelColumnView(ServerLevel level) {
            this.level = level;
        }

        @Override
        public int minBuildY() {
            return level.getMinBuildHeight();
        }

        @Override
        public int maxBuildY() {
            return level.getMaxBuildHeight();
        }

        @Override
        public boolean blocking(int x, int y, int z) {
            BlockState state = level.getBlockState(cursor.set(x, y, z));
            return !state.isAir() && (state.blocksMotion() || !state.getFluidState().isEmpty());
        }

        @Override
        public boolean floor(int x, int y, int z) {
            BlockState state = level.getBlockState(cursor.set(x, y, z));
            if (state.isAir() || state.is(BlockTags.LEAVES)) return false;
            return state.blocksMotion() || !state.getFluidState().isEmpty();
        }
    }
}

package com.sfgame.game;

import com.sfgame.data.ArenaPosition;
import com.sfgame.data.BoxCaptureRegion;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;

/** Picks a random ground-level position inside a configured spawn region. */
public final class SpawnRegionResolver {
    private SpawnRegionResolver() {
    }

    @Nullable
    public static ArenaPosition random(MinecraftServer server, @Nullable BoxCaptureRegion region) {
        if (server == null || region == null) return null;
        ServerLevel level = level(server, region.dimension());
        if (level == null) return null;
        return random(region, level.getRandom(),
                (x, z) -> level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z));
    }

    /** Pure resolution seam: the surface height of every column is supplied by the caller. */
    @Nullable
    static ArenaPosition random(BoxCaptureRegion region, RandomSource random, HeightLookup heights) {
        int minX = Mth.floor(region.minX());
        int maxX = Mth.floor(region.maxX());
        int minZ = Mth.floor(region.minZ());
        int maxZ = Mth.floor(region.maxZ());
        if (maxX < minX || maxZ < minZ) return null;
        int x = minX + random.nextInt(maxX - minX + 1);
        int z = minZ + random.nextInt(maxZ - minZ + 1);
        int surface = heights.height(x, z);
        int y = region.minY() == null ? surface : Mth.clamp(surface, region.minY(), region.maxY());
        return new ArenaPosition(region.dimension(), x + 0.5, y, z + 0.5, random.nextFloat() * 360.0F, 0.0F);
    }

    @Nullable
    public static ServerLevel level(MinecraftServer server, String dimension) {
        ResourceLocation id = ResourceLocation.tryParse(dimension);
        return id == null ? null
                : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    @FunctionalInterface
    interface HeightLookup {
        int height(int x, int z);
    }
}

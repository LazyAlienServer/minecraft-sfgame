package com.sfgame.game;

import com.sfgame.data.ArenaPosition;
import com.sfgame.data.BoxCaptureRegion;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SpawnRegionResolverTest {
    @Test
    void randomSpawnStaysInsideRegionOnTheSurface() {
        BoxCaptureRegion region = new BoxCaptureRegion(
                "minecraft:overworld", -5, 4, 10, 19, null, null);
        RandomSource random = RandomSource.create(42L);

        for (int i = 0; i < 200; i++) {
            ArenaPosition spawn = SpawnRegionResolver.random(region, random, (x, z) -> 70);
            assertTrue(spawn.x() >= -5 && spawn.x() <= 5, "x=" + spawn.x());
            assertTrue(spawn.z() >= 10 && spawn.z() <= 20, "z=" + spawn.z());
            assertEquals(70.0, spawn.y());
            assertTrue(spawn.yaw() >= 0.0F && spawn.yaw() < 360.0F);
        }
    }

    @Test
    void boundedHeightClampsTheSurfaceIntoTheRegion() {
        BoxCaptureRegion region = new BoxCaptureRegion(
                "minecraft:overworld", 0, 0, 0, 0, 40, 50);

        ArenaPosition low = SpawnRegionResolver.random(region, RandomSource.create(1L), (x, z) -> 10);
        ArenaPosition high = SpawnRegionResolver.random(region, RandomSource.create(1L), (x, z) -> 90);
        assertEquals(40.0, low.y());
        assertEquals(50.0, high.y());
        assertEquals(0.5, low.x());
        assertEquals(0.5, low.z());
    }
}

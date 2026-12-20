package com.sfgame.game;

import com.sfgame.data.ArenaPosition;
import com.sfgame.data.BoxCaptureRegion;
import com.sfgame.data.CaptureRegion;
import com.sfgame.data.SpawnTarget;
import com.sfgame.data.SquareCaptureRegion;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SpawnRegionResolverTest {
    @Test
    void randomSpawnStaysInsideRegionOnTheSurface() {
        TestTerrain terrain = new TestTerrain();
        for (int x = -5; x <= 4; x++) {
            for (int z = 10; z <= 19; z++) terrain.column(x, z, 69, 69);
        }
        BoxCaptureRegion region = new BoxCaptureRegion(
                "minecraft:overworld", -5, 4, 10, 19, null, null);
        RandomSource random = RandomSource.create(42L);

        for (int i = 0; i < 200; i++) {
            ArenaPosition spawn = SpawnRegionResolver.random(region, random, terrain);
            assertNotNull(spawn);
            assertTrue(spawn.x() >= -4.5 && spawn.x() <= 4.5, "x=" + spawn.x());
            assertTrue(spawn.z() >= 10.5 && spawn.z() <= 19.5, "z=" + spawn.z());
            assertEquals(70.0, spawn.y());
            assertTrue(spawn.yaw() >= 0.0F && spawn.yaw() < 360.0F);
        }
    }

    @Test
    void groundUnderACeilingInsideTheSameSliceIsSpawnable() {
        TestTerrain terrain = new TestTerrain()
                .column(0, 0, 30, 30)   // floor
                .column(0, 0, 40, 40);  // ceiling above the floor

        // Region covering floor and ceiling: ceiling is skipped, floor is used.
        assertEquals(31, SpawnRegionResolver.columnSpawnY(terrain, 0, 0, 30, 40));
        // One-block floor slice: the ceiling outside the slice is irrelevant.
        assertEquals(31, SpawnRegionResolver.columnSpawnY(terrain, 0, 0, 30, 30));
        // One-block air slice directly above the floor stays at that level.
        assertEquals(31, SpawnRegionResolver.columnSpawnY(terrain, 0, 0, 31, 31));
    }

    @Test
    void wallAndPillarColumnsAreRejected() {
        TestTerrain wall = new TestTerrain()
                .column(0, 0, 30, 30)   // floor
                .column(0, 0, 31, 40);  // wall/pillar continuing above the slice
        assertNull(SpawnRegionResolver.columnSpawnY(wall, 0, 0, 30, 30));
        assertNull(SpawnRegionResolver.columnSpawnY(wall, 0, 0, 30, 35));

        TestTerrain lowCeiling = new TestTerrain()
                .column(0, 0, 30, 30)   // floor
                .column(0, 0, 32, 32);  // only one air block of headroom
        assertNull(SpawnRegionResolver.columnSpawnY(lowCeiling, 0, 0, 30, 30));
    }

    @Test
    void boundedRegionUsesGroundInsideTheSelectedRange() {
        TestTerrain terrain = new TestTerrain()
                .column(0, 0, 39, 39)   // floor below the slice
                .column(0, 0, 46, 46);  // protruding floor inside the slice
        assertEquals(47, SpawnRegionResolver.columnSpawnY(terrain, 0, 0, 40, 50));
    }

    @Test
    void randomSpawnSkipsBlockedColumns() {
        TestTerrain terrain = new TestTerrain()
                .column(0, 0, 30, 40)   // wall/pillar column
                .column(1, 0, 30, 30)   // floor
                .column(1, 0, 35, 35);  // roof above the floor, inside the region
        BoxCaptureRegion slice = new BoxCaptureRegion("minecraft:overworld", 0, 1, 0, 0, 30, 30);
        BoxCaptureRegion tall = new BoxCaptureRegion("minecraft:overworld", 0, 1, 0, 0, 30, 35);

        for (long seed = 1; seed <= 20; seed++) {
            for (BoxCaptureRegion region : new BoxCaptureRegion[] {slice, tall}) {
                ArenaPosition spawn = SpawnRegionResolver.random(region, RandomSource.create(seed), terrain);
                assertNotNull(spawn);
                assertEquals(1.5, spawn.x(), "seed=" + seed);
                assertEquals(0.5, spawn.z());
                assertEquals(31.0, spawn.y());
            }
        }
    }

    @Test
    void squareRegionResolvesInsideSquareBounds() {
        TestTerrain terrain = new TestTerrain();
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) terrain.column(x, z, 69, 69);
        SquareCaptureRegion square = new SquareCaptureRegion(
                "minecraft:overworld", 0, 0, 3, null, null);
        RandomSource random = RandomSource.create(7L);
        for (int i = 0; i < 100; i++) {
            ArenaPosition spawn = SpawnRegionResolver.random(square, random, terrain);
            assertNotNull(spawn);
            assertTrue(Math.abs(spawn.x()) <= 3.5 && Math.abs(spawn.z()) <= 3.5);
            assertEquals(70.0, spawn.y());
        }
    }

    @Test
    void multiTargetPoolFallsThroughInvalidRegionsToValidTarget() {
        ArenaPosition dot = new ArenaPosition("minecraft:overworld", 9, 64, 9, 0, 0);
        java.util.List<SpawnTarget> targets = List.of(
                SpawnTarget.region(new SquareCaptureRegion("minecraft:overworld", 0, 0, 2, null, null)),
                SpawnTarget.region(new BoxCaptureRegion("minecraft:overworld", 5, 6, 5, 6, null, null)),
                SpawnTarget.dot(dot));
        int[] seen = {0};
        assertNull(SpawnRegionResolver.resolve(targets, target -> {
            seen[0]++;
            return null;
        }));
        assertEquals(3, seen[0]);
        seen[0] = 0;
        ArenaPosition result = SpawnRegionResolver.resolve(targets, target -> {
            seen[0]++;
            return target.isDot() ? target.dot() : null;
        });
        assertEquals(dot, result);
        assertTrue(seen[0] >= 1 && seen[0] <= 3);
        assertNull(SpawnRegionResolver.resolve(List.of(SpawnTarget.region(
                new SquareCaptureRegion("minecraft:overworld", 0, 0, 2, null, null))), target -> null));
    }

    @Test
    void regionWithOnlyBlockedColumnsHasNoSpawn() {
        TestTerrain terrain = new TestTerrain().column(0, 0, 30, 40);
        BoxCaptureRegion region = new BoxCaptureRegion("minecraft:overworld", 0, 0, 0, 0, 30, 30);
        assertNull(SpawnRegionResolver.random(region, RandomSource.create(1L), terrain));
    }

    /** Grid of solid stone columns; every unset cell is air. */
    private static final class TestTerrain implements SpawnRegionResolver.ColumnView {
        private static final int MIN_Y = -64;
        private static final int MAX_Y = 320;
        private final Map<Long, BitSet> solid = new HashMap<>();

        TestTerrain column(int x, int z, int fromY, int toY) {
            solid.computeIfAbsent(key(x, z), ignored -> new BitSet())
                    .set(fromY - MIN_Y, toY - MIN_Y + 1);
            return this;
        }

        private boolean isSolid(int x, int y, int z) {
            if (y < MIN_Y || y >= MAX_Y) return false;
            BitSet bits = solid.get(key(x, z));
            return bits != null && bits.get(y - MIN_Y);
        }

        private static long key(int x, int z) {
            return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
        }

        @Override
        public int minBuildY() {
            return MIN_Y;
        }

        @Override
        public int maxBuildY() {
            return MAX_Y;
        }

        @Override
        public boolean blocking(int x, int y, int z) {
            return isSolid(x, y, z);
        }

        @Override
        public boolean floor(int x, int y, int z) {
            return isSolid(x, y, z);
        }
    }
}

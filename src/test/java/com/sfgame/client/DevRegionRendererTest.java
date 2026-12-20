package com.sfgame.client;

import com.sfgame.game.TeamSide;
import com.sfgame.network.MatchSnapshot;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DevRegionRendererTest {
    @Test
    void defaultLabelIsCompactAndF3AddsDetailedLines() {
        MatchSnapshot.DevRegion region = new MatchSnapshot.DevRegion(
                1, 60, 2, 5, 70, 8, 0x30FF0000,
                "point_respawn_inside_region", TeamSide.RED, "Sector1", "PointA", "inside",
                2, 3, "breakthrough:Sector1:PointA:red:inside:2", "minecraft:overworld");

        List<String> compact = DevRegionRenderer.labelLines(region, false);
        assertEquals(1, compact.size());
        assertTrue(compact.get(0).contains("#2"));

        List<String> detailed = DevRegionRenderer.labelLines(region, true);
        assertEquals(5, detailed.size());
        assertEquals(compact.get(0), detailed.get(0));
    }

    @Test
    void aimedRegionsShowLabelsAnchoredOnNearestVerticalEdge() {
        org.joml.Matrix4f projection = new org.joml.Matrix4f()
                .setOrtho(-10.0F, 10.0F, -10.0F, 10.0F, -100.0F, 100.0F);
        net.minecraft.world.phys.Vec3 camera = new net.minecraft.world.phys.Vec3(0, 0, 0);
        net.minecraft.world.phys.Vec3 look = new net.minecraft.world.phys.Vec3(0, 0, 1);

        MatchSnapshot.DevRegion sideA = new MatchSnapshot.DevRegion(
                -0.2, -0.2, 0.0, -0.05, -0.05, 1.0, 0x30FF0000,
                "team_spawn_region", TeamSide.RED, "", "", "", 1, 2, "team:red:1", "minecraft:overworld");
        MatchSnapshot.DevRegion sideB = new MatchSnapshot.DevRegion(
                0.05, 0.05, 0.0, 0.2, 0.2, 1.0, 0x3000FF00,
                "capture_point", TeamSide.NONE, "S1", "A", "", 0, 0, "point:S1:A", "minecraft:overworld");
        assertEquals(0, DevRegionRenderer.computeLabelTargets(
                List.of(sideA, sideB), projection, camera, look, "minecraft:overworld", 800, 600).size());

        MatchSnapshot.DevRegion largeFirst = new MatchSnapshot.DevRegion(
                -2.0, -2.0, 0.0, 2.0, 2.0, 1.0, 0x30FF0000,
                "team_spawn_region", TeamSide.RED, "", "", "", 1, 2, "team:red:1", "minecraft:overworld");
        MatchSnapshot.DevRegion largeSecond = new MatchSnapshot.DevRegion(
                -1.5, -1.5, 0.0, 1.5, 1.5, 1.0, 0x3000FF00,
                "capture_point", TeamSide.NONE, "S1", "A", "", 0, 0, "point:S1:A", "minecraft:overworld");
        List<DevRegionRenderer.LabelTarget> insideTargets = DevRegionRenderer.computeLabelTargets(
                List.of(largeFirst, largeSecond), projection, camera, look, "minecraft:overworld", 800, 600);
        assertEquals(2, insideTargets.size());
        for (DevRegionRenderer.LabelTarget target : insideTargets) {
            assertTrue(Math.abs(target.anchorX() - 400.0D) > 1.0D);
        }

        MatchSnapshot.DevRegion horizontal = new MatchSnapshot.DevRegion(
                -5.0, 0.0, 0.0, 5.0, 1.0, 1.0, 0x30FF0000,
                "team_spawn_region", TeamSide.RED, "", "", "", 1, 1, "horizontal", "minecraft:overworld");
        List<DevRegionRenderer.LabelTarget> horizontalTargets = DevRegionRenderer.computeLabelTargets(
                List.of(horizontal), projection, camera, look, "minecraft:overworld", 800, 600);
        assertEquals(1, horizontalTargets.size());
        assertTrue(Math.abs(horizontalTargets.get(0).anchorX() - 400.0D) > 1.0D);
        assertEquals(300.0D, horizontalTargets.get(0).anchorY(), 0.001D);

        MatchSnapshot.DevRegion verticalNearMiss = new MatchSnapshot.DevRegion(
                0.125, -5.0, 0.0, 1.0, 5.0, 1.0, 0x30FF0000,
                "team_spawn_region", TeamSide.RED, "", "", "", 1, 1, "vertical_near", "minecraft:overworld");
        assertEquals(0, DevRegionRenderer.computeLabelTargets(
                List.of(verticalNearMiss), projection, camera, look, "minecraft:overworld", 800, 600).size());
        assertEquals(1, DevRegionRenderer.computeLabelTargets(
                List.of(horizontal, verticalNearMiss), projection, camera, look,
                "minecraft:overworld", 800, 600).size());
    }

    @Test
    void overlappingRegionsCycleAllComponentColorsAndSkipSelection() {
        MatchSnapshot.DevRegion first = region("a", -1, -1, 0, 1, 1, 1, 0x30FF0000, "minecraft:overworld");
        MatchSnapshot.DevRegion second = region("b", 1, -1, 0, 2, 1, 1, 0x3000FF00, "minecraft:overworld");
        MatchSnapshot.DevRegion third = region("c", 2, -1, 0, 3, 1, 1, 0x300000FF, "minecraft:overworld");
        MatchSnapshot.DevRegion separate = region("d", 10, 10, 0, 11, 11, 1, 0x30FFFF00, "minecraft:overworld");
        MatchSnapshot.DevRegion selection = region("selection", -2, -2, 0, 0, 0, 1, 0xE000E5FF, "minecraft:overworld");

        int[][] palettes = DevRegionRenderer.overlapPalettes(
                List.of(first, second, third, separate, selection));

        int[] expected = {0xE0FF0000, 0xE000FF00, 0xE00000FF};
        assertArrayEquals(expected, palettes[0]);
        assertArrayEquals(expected, palettes[1]);
        assertArrayEquals(expected, palettes[2]);
        assertNull(palettes[3]);
        assertNull(palettes[4]);
    }

    @Test
    void intersectingVolumesWithoutCoincidentOutlinesAreNotMerged() {
        MatchSnapshot.DevRegion outer = region("outer", -2, -2, 0, 2, 2, 2, 0x30FF0000, "minecraft:overworld");
        MatchSnapshot.DevRegion inner = region("inner", -0.5, -0.25, 0.25, 0.5, 0.75, 1.25,
                0x3000FF00, "minecraft:overworld");
        int[][] palettes = DevRegionRenderer.overlapPalettes(List.of(outer, inner));
        assertNull(palettes[0]);
        assertNull(palettes[1]);
    }

    @Test
    void stripesCycleAtLeastOneSegmentPerColorAndCapLongEdges() {
        assertEquals(2, DevRegionRenderer.stripeSegments(0.1D, 2));
        assertEquals(4, DevRegionRenderer.stripeSegments(3.0D, 2));
        assertEquals(3, DevRegionRenderer.stripeSegments(0.1D, 3));
        assertEquals(128, DevRegionRenderer.stripeSegments(1000.0D, 2));
    }

    private static MatchSnapshot.DevRegion region(String key, double minX, double minY, double minZ,
                                                  double maxX, double maxY, double maxZ,
                                                  int color, String dimension) {
        return new MatchSnapshot.DevRegion(minX, minY, minZ, maxX, maxY, maxZ, color,
                "selection".equals(key) ? "selection" : "team_spawn_region",
                TeamSide.RED, "", "", "", 1, 1, key, dimension);
    }

    @Test
    void singleEntryDoesNotAppendOrdinalSuffix() {
        MatchSnapshot.DevRegion region = new MatchSnapshot.DevRegion(
                1, 60, 2, 5, 70, 8, 0x30FF0000,
                "team_spawn_dot", TeamSide.BLUE, "", "", "", 1, 1,
                "team:blue:1", "minecraft:overworld");
        List<String> compact = DevRegionRenderer.labelLines(region, false);
        assertEquals(1, compact.size());
        assertTrue(!compact.get(0).contains("#1"));
    }
}

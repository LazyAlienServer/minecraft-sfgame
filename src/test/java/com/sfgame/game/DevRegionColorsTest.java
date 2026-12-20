package com.sfgame.game;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DevRegionColorsTest {
    @Test
    void sameTeamTargetsReceiveDifferentColorVariants() {
        DevRegionColors colors = new DevRegionColors();
        int first = colors.next(TeamSide.RED);
        int second = colors.next(TeamSide.RED);
        int third = colors.next(TeamSide.RED);
        assertNotEquals(first, second);
        assertNotEquals(second, third);
        assertNotEquals(first, third);

        Set<Integer> palette = new HashSet<>();
        for (int i = 0; i < 12; i++) palette.add(DevRegionColors.color(TeamSide.RED, i));
        assertEquals(12, palette.size());
        assertTrue(palette.stream().allMatch(color -> ((color >>> 16) & 0xFF) > 0x80));
    }

    @Test
    void eachTeamGetsItsOwnVariantFamily() {
        for (TeamSide side : TeamSide.PLAYABLE) {
            assertEquals(DevRegionColors.color(side, 0), new DevRegionColors().next(side));
            assertNotEquals(DevRegionColors.color(side, 0), DevRegionColors.color(side, 1));
        }
        assertNotEquals(DevRegionColors.color(TeamSide.RED, 1), DevRegionColors.color(TeamSide.BLUE, 1));
    }
}

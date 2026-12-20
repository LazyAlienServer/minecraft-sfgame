package com.sfgame.game;

import java.util.EnumMap;

/**
 * Assigns successive team-family color variants to dev regions so separate
 * targets of the same team stay visually distinguishable.
 */
final class DevRegionColors {
    private static final int[] RED = {
            0xFF5555, 0xFF7070, 0xFF3B6E, 0xD94848, 0xFF854D, 0xFF4FA3,
            0xE05A5A, 0xC93C4A, 0xFF6347, 0xFF7F7F, 0xB94A5A, 0xE87160
    };
    private static final int[] BLUE = {
            0x5555FF, 0x6A8CFF, 0x4DC3FF, 0x4169E1, 0x7B6CFF, 0x4FA8E0,
            0x3A7BD5, 0x6FA8FF, 0x8A7FFF, 0x3D8FD1, 0x5F9EFF, 0x7F7FFF
    };
    private static final int[] YELLOW = {
            0xFFFF55, 0xFFD24A, 0xFFE066, 0xF2C94C, 0xFFB84A, 0xD9E04A,
            0xFFCF70, 0xE6C229, 0xFFE9A0, 0xD4B13A, 0xFFC145, 0xE8D44D
    };
    private static final int[] GREEN = {
            0x55FF55, 0x4AE67A, 0x66FF8A, 0x3ED67C, 0x8AFF55, 0x55E6B8,
            0x2EAA5A, 0x7BD85A, 0x43C98B, 0x9EFF70, 0x3BA776, 0x6BFF6B
    };

    private final EnumMap<TeamSide, Integer> nextOrdinal = new EnumMap<>(TeamSide.class);

    int next(TeamSide team) {
        if (team == null || team == TeamSide.NONE) return 0xFFFFFF;
        int ordinal = nextOrdinal.merge(team, 1, Integer::sum) - 1;
        return color(team, ordinal);
    }

    static int color(TeamSide team, int ordinal) {
        int[] palette = palette(team);
        return palette[Math.floorMod(ordinal, palette.length)];
    }

    private static int[] palette(TeamSide team) {
        if (team == null) return RED;
        return switch (team) {
            case RED -> RED;
            case BLUE -> BLUE;
            case YELLOW -> YELLOW;
            case GREEN -> GREEN;
            case NONE -> RED;
        };
    }
}

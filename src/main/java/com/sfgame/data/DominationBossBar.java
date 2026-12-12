package com.sfgame.data;

import java.util.Locale;

/** Selects the value shown next to a Domination capture point on its bossbar. */
public enum DominationBossBar {
    /** Show the score awarded by the point each scoring interval. */
    SCORE,
    /** Show the configured capture duration. */
    TIME;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static DominationBossBar parse(String value) {
        return valueOf(value.trim().toUpperCase(Locale.ROOT));
    }
}

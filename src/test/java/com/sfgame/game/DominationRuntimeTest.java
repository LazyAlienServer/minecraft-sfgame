package com.sfgame.game;

import com.sfgame.data.DominationBossBar;
import com.sfgame.data.MatchRules;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class DominationRuntimeTest {
    @Test
    void calculatesConfiguredPlayerDifferenceAndCap() {
        MatchRules rules = new MatchRules(GameModeRegistry.DOMINATION);
        rules.captureDifferenceCoefficient(1.5);
        rules.captureMaxMultiplier(4);

        assertEquals(1.5, DominationRuntime.calculateCaptureMultiplier(rules, 3, 2));
        assertEquals(4.0, DominationRuntime.calculateCaptureMultiplier(rules, 5, 1));
    }

    @Test
    void bossBarNameUsesConfiguredScoreOrCaptureTime() {
        MatchRules rules = new MatchRules(GameModeRegistry.DOMINATION);
        rules.scorePerPoint(1000);
        rules.dominationBossBar(DominationBossBar.SCORE);
        var score = (net.minecraft.network.chat.contents.TranslatableContents)
                DominationRuntime.bossBarName(rules, "a").getContents();
        assertEquals("sfgame.point.bossbar.score", score.getKey());
        assertArrayEquals(new Object[]{"A", 1000}, score.getArgs());

        rules.captureTimeSeconds(10);
        rules.dominationBossBar(DominationBossBar.TIME);
        var time = (net.minecraft.network.chat.contents.TranslatableContents)
                DominationRuntime.bossBarName(rules, "a").getContents();
        assertEquals("sfgame.point.bossbar.time", time.getKey());
        assertArrayEquals(new Object[]{"A", "00:10"}, time.getArgs());
    }

    @Test
    void disabledPlayerDifferenceUsesFixedBaseSpeed() {
        MatchRules rules = new MatchRules(GameModeRegistry.DOMINATION);
        rules.captureUsePlayerDifference(false);
        assertEquals(1.0, DominationRuntime.calculateCaptureMultiplier(rules, 10, 1));
    }
}
